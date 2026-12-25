package app.plainscan.ads

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.plainscan.BuildConfig
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAd
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdEventCallback
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAd
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdLoader
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdLoaderCallback
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdRequest
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ads from AdMob. Nothing here runs, and nothing connects to the internet, until [Ads] asks for
 * the first ad. The library calls back on threads of its own; everything else stays on the main
 * one.
 */
class AdMobSource(private val context: Context) : AdSource {
  /** An ad that doesn't arrive is no reason to bother anyone, let alone to close the app. */
  private val scope =
    CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> Log.w(TAG, "No ad this time", e) })
  private val consent: ConsentInformation by lazy { UserMessagingPlatform.getConsentInformation(context) }
  private var starting: Deferred<Boolean>? = null

  private val _card = MutableStateFlow<NativeCard?>(null)
  private var cardUntil = 0L
  private var loadingCard = false
  private var fullScreen: InterstitialAd? = null
  private var fullScreenUntil = 0L
  private var loadingFullScreen = false
  private val _privacyChoices = MutableStateFlow(false)

  override val included = true
  override val card: StateFlow<AdCard?> = _card.asStateFlow()
  override val privacyChoices: StateFlow<Boolean> = _privacyChoices.asStateFlow()

  /** Asks about ad data where the law requires it and starts the library; true if ads may be asked for. */
  private suspend fun ready(activity: Activity): Boolean {
    val start =
      starting
        ?: scope
          .async {
            askConsent(activity)
            _privacyChoices.value =
              consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
            // Offline, perhaps: it is worth asking again later.
            if (consent.canRequestAds()) withContext(Dispatchers.IO) { startLibrary() } else starting = null
            true
          }
          .also { starting = it }
    start.await()
    return consent.canRequestAds()
  }

  private suspend fun askConsent(activity: Activity) {
    val done = CompletableDeferred<Unit>()
    consent.requestConsentInfoUpdate(
      activity,
      ConsentRequestParameters.Builder().build(),
      { UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { done.complete(Unit) } },
      { done.complete(Unit) },
    )
    done.await()
  }

  private fun startLibrary() {
    // Only ads fit for everyone: people open this app in front of a clerk.
    val requests =
      RequestConfiguration.Builder().setMaxAdContentRating(RequestConfiguration.MaxAdContentRating.MAX_AD_CONTENT_RATING_G).build()
    val config = InitializationConfig.Builder(BuildConfig.ADMOB_APP).setRequestConfiguration(requests)
    // Over a sample ad the library would open a report for developers.
    if (BuildConfig.SAMPLE_ADS) config.setNativeValidatorDisabled()
    MobileAds.initialize(context, config.build())
  }

  override fun loadCard(activity: Activity) {
    if (loadingCard || (_card.value != null && SystemClock.elapsedRealtime() < cardUntil)) return
    loadingCard = true
    scope.launch {
      try {
        val ad = if (ready(activity)) fetchNative() else null
        if (ad != null) {
          replaceCard(NativeCard(ad))
          cardUntil = SystemClock.elapsedRealtime() + LIFE_MS
        }
      } finally {
        loadingCard = false
      }
    }
  }

  private suspend fun fetchNative(): NativeAd? {
    val answer = CompletableDeferred<NativeAd?>()
    val request =
      NativeAdRequest.Builder(BuildConfig.ADMOB_NATIVE, listOf(NativeAd.NativeAdType.NATIVE))
        .setMediaAspectRatio(NativeAd.NativeMediaAspectRatio.SQUARE)
        .build()
    NativeAdLoader.load(
      request,
      object : NativeAdLoaderCallback {
        override fun onNativeAdLoaded(nativeAd: NativeAd) {
          answer.complete(nativeAd)
        }

        override fun onAdFailedToLoad(adError: LoadAdError) {
          Log.i(TAG, "No card: ${adError.message}")
          answer.complete(null)
        }
      },
    )
    return answer.await()
  }

  private fun replaceCard(next: NativeCard?) {
    val old = _card.value ?: return run { _card.value = next }
    _card.value = next
    scope.launch {
      // Once it has left the screen.
      delay(1_000)
      old.ad.destroy()
    }
  }

  override fun loadFullScreen(activity: Activity) {
    if (loadingFullScreen || (fullScreen != null && SystemClock.elapsedRealtime() < fullScreenUntil)) return
    loadingFullScreen = true
    scope.launch {
      try {
        fullScreen = if (ready(activity)) fetchInterstitial() else null
        fullScreenUntil = SystemClock.elapsedRealtime() + LIFE_MS
      } finally {
        loadingFullScreen = false
      }
    }
  }

  private suspend fun fetchInterstitial(): InterstitialAd? {
    val answer = CompletableDeferred<InterstitialAd?>()
    InterstitialAd.load(
      AdRequest.Builder(BuildConfig.ADMOB_INTERSTITIAL).build(),
      object : AdLoadCallback<InterstitialAd> {
        override fun onAdLoaded(ad: InterstitialAd) {
          answer.complete(ad)
        }

        override fun onAdFailedToLoad(adError: LoadAdError) {
          Log.i(TAG, "No full-screen ad: ${adError.message}")
          answer.complete(null)
        }
      },
    )
    return answer.await()
  }

  override fun showFullScreen(activity: Activity, onShown: () -> Unit) {
    val ad = fullScreen?.takeIf { SystemClock.elapsedRealtime() < fullScreenUntil } ?: return
    fullScreen = null
    ad.adEventCallback =
      object : InterstitialAdEventCallback {
        override fun onAdShowedFullScreenContent() = onShown()
      }
    ad.show(activity)
  }

  override fun openPrivacyChoices(activity: Activity) {
    UserMessagingPlatform.showPrivacyOptionsForm(activity) { if (!consent.canRequestAds()) clear() }
  }

  override fun clear() {
    replaceCard(null)
    fullScreen = null
  }

  private companion object {
    const val TAG = "EscaneaYA ads"
    /** AdMob doesn't pay for ads shown an hour after they were asked for. */
    const val LIFE_MS = 55 * 60_000L
  }
}
