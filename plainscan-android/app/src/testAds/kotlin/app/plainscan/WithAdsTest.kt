package app.plainscan

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.ads.NativeCard
import app.plainscan.data.AppLanguage
import app.plainscan.pro.ProState
import app.plainscan.ui.library.LibraryScreen
import app.plainscan.ui.library.sampleDocuments
import app.plainscan.ui.pro.ProScreen
import app.plainscan.ui.theme.PlainScanTheme
import com.google.android.libraries.ads.mobile.sdk.common.Image
import com.google.android.libraries.ads.mobile.sdk.nativead.MediaContent
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAd
import java.io.File
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What only the version with ads has: its permissions, its texts and the real ad card. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class WithAdsTest {
  @get:Rule val rule = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Test
  fun hasTheInternetForAdsOnly() {
    assertTrue(BuildConfig.ADS)
    assertTrue("tests must never ask for ads that pay", BuildConfig.SAMPLE_ADS)
    val packages = context.packageManager
    val asked = packages.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
    assertTrue(Manifest.permission.INTERNET in asked)
    val app = packages.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
    assertEquals(BuildConfig.ADMOB_APP, app.metaData.getString("com.google.android.gms.ads.APPLICATION_ID"))
    // The scanner's own statistics have nowhere to go.
    val uploads = ComponentName(context, "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery")
    val backends = packages.getServiceInfo(uploads, PackageManager.GET_META_DATA).metaData
    assertTrue(backends == null || backends.keySet().none { it.startsWith("backend:") })
  }

  @Test
  fun noTextPromisesAnAppWithoutAds() {
    val container = ApplicationProvider.getApplicationContext<TestApp>().container
    val promises = Regex("sin anuncios|ni tiene anuncios|no ads and|shows no ads|no ads\\.|sem anúncios|nem tem anúncios|permis\\w+ (para|to) us", RegexOption.IGNORE_CASE)
    for (language in AppLanguage.entries) {
      container.settings.update { it.copy(language = language) }
      for (id in listOf(R.string.tagline, R.string.about_privacy, R.string.pro_free_note)) {
        val text = container.getString(id)
        // "With Pro there are no ads" is true.
        assertFalse("$language: $text", promises.containsMatchIn(text.replace(Regex("(With Pro|Con Pro|Com o Pro)[^.]*\\."), "")))
      }
    }
  }

  @Test
  @Config(qualifiers = "es-rMX-w411dp-h891dp-xxhdpi")
  fun theCardFitsAmongTheDocuments() {
    rule.setContent {
      PlainScanTheme {
        LibraryScreen(
          documents = sampleDocuments(), query = "", onQueryChange = {}, saving = false, pro = false,
          snackbarHostState = remember { SnackbarHostState() }, onScan = {}, onErrand = {}, onTools = {}, onPro = {}, onOpen = {},
          onShare = {}, onRename = { _, _ -> }, onDelete = {}, onSettings = {}, ad = NativeCard(madeUpAd(picture = false)),
        )
      }
    }
    rule.onNodeWithTag("library").performScrollToNode(hasTestTag("ad"))
    rule.onNodeWithTag("ad").assertIsDisplayed()
    save("ad-home")
  }

  @Test
  @Config(qualifiers = "pt-rBR-w411dp-h891dp-night-xxhdpi")
  fun theCardAlsoWorksInTheDark() {
    rule.setContent {
      PlainScanTheme {
        Column(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) {
          NativeCard(madeUpAd(picture = true)).Content(Modifier)
          NativeCard(madeUpAd(picture = false)).Content(Modifier.padding(top = 16.dp))
        }
      }
    }
    save("ad-dark")
  }

  @Test
  @Config(qualifiers = "es-rMX-w411dp-h891dp-xxhdpi")
  fun proOffersToTakeThemAway() {
    rule.setContent {
      PlainScanTheme {
        ProScreen(
          state = ProState(plans = FakeProStore.PLANS), feature = null, busy = false, snackbarHostState = remember { SnackbarHostState() },
          onBuy = {}, onRestore = {}, onManage = {}, onRetry = {}, onClose = {}, removesAds = true,
        )
      }
    }
    rule.onNodeWithText("Sin anuncios").assertIsDisplayed()
    save("ad-pro")
  }

  /** With `-PscreenshotsDir=/some/folder`, keeps a picture to look at. */
  private fun save(name: String) {
    rule.waitForIdle()
    val dir = System.getProperty("screenshots.dir")?.takeIf { it.isNotBlank() } ?: return
    val image = rule.onRoot().captureToImage().asAndroidBitmap()
    File(dir).mkdirs()
    File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun picture(side: Int) =
    BitmapDrawable(
      context.resources,
      Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawColor(Color.rgb(250, 180, 60))
      },
    )

  /** An ad for a shop that doesn't exist. */
  private fun madeUpAd(picture: Boolean): NativeAd {
    val media = answers<MediaContent>("getMainImage" to if (picture) picture(300) else null, "getHasVideoContent" to false, "getAspectRatio" to 1f)
    return answers<NativeAd>(
      "getHeadline" to "Papelería La Esquina: útiles y copias a media cuadra de tu casa",
      "getBody" to "Arma tu lista en línea y recógela hoy mismo en la sucursal que te quede más cerca.",
      "getCallToAction" to "Ver tienda",
      "getAdvertiser" to "La Esquina",
      "getIcon" to Image(picture(96), Uri.EMPTY, 1.0),
      "getMediaContent" to media,
    )
  }

  private inline fun <reified T> answers(vararg values: Pair<String, Any?>): T {
    val known = values.toMap()
    return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { self, method, args ->
      when (method.name) {
        "equals" -> self === args?.get(0)
        "hashCode" -> System.identityHashCode(self)
        "toString" -> T::class.java.simpleName
        else -> known[method.name]
      }
    } as T
  }
}
