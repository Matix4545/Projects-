package app.plainscan.ads

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An ad for the list of documents, ready to be drawn. */
@Stable
interface AdCard {
  @Composable fun Content(modifier: Modifier)
}

/**
 * Where ads come from: AdMob, or nowhere in a copy built without them ([NoAds]). It only fetches
 * and shows what [Ads] asks for, and is told nothing about anyone's documents.
 */
interface AdSource {
  /** Whether this copy of the app has ads. */
  val included: Boolean

  /** The ad for the list, once there is one. */
  val card: StateFlow<AdCard?>

  /** Whether this person must be able to change what they answered about their ad data. */
  val privacyChoices: StateFlow<Boolean>

  fun loadCard(activity: Activity)

  fun loadFullScreen(activity: Activity)

  /** Shows the full-screen ad if it has arrived; never waits for it. Calls [onShown] if it does. */
  fun showFullScreen(activity: Activity, onShown: () -> Unit)

  fun openPrivacyChoices(activity: Activity)

  /** Lets go of every ad. */
  fun clear()
}

/** No ads, and no library that could bring them. */
object NoAds : AdSource {
  override val included = false
  override val card: StateFlow<AdCard?> = MutableStateFlow(null).asStateFlow()
  override val privacyChoices: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

  override fun loadCard(activity: Activity) = Unit

  override fun loadFullScreen(activity: Activity) = Unit

  override fun showFullScreen(activity: Activity, onShown: () -> Unit) = Unit

  override fun openPrivacyChoices(activity: Activity) = Unit

  override fun clear() = Unit
}
