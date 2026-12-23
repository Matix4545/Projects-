package app.plainscan

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.plainscan.ads.AdCard
import app.plainscan.ads.AdSource
import kotlinx.coroutines.flow.MutableStateFlow

/** AdMob, without AdMob: notes what it is asked for and brings an ad only when a test says so. */
class FakeAds : AdSource {
  override var included = BuildConfig.ADS
  override val card = MutableStateFlow<AdCard?>(null)
  override val privacyChoices = MutableStateFlow(false)
  /** "card", "load", "show", "privacy" and "clear", in the order they came. */
  val asked = mutableListOf<String>()
  var loaded = false

  override fun loadCard(activity: Activity) {
    asked += "card"
  }

  override fun loadFullScreen(activity: Activity) {
    asked += "load"
  }

  override fun showFullScreen(activity: Activity, onShown: () -> Unit) {
    asked += "show"
    if (loaded) onShown()
  }

  override fun openPrivacyChoices(activity: Activity) {
    asked += "privacy"
  }

  override fun clear() {
    asked += "clear"
    card.value = null
  }

  object Card : AdCard {
    @Composable
    override fun Content(modifier: Modifier) {
      Box(modifier.fillMaxWidth().height(150.dp).background(Color.LightGray).testTag("ad")) { Text("Anuncio de prueba") }
    }
  }
}
