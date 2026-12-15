package app.plainscan

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Opening the app from the home screen goes straight to the scanner: open, scan, send. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class ScanOnStartTest {
  @Suppress("DEPRECATION")
  @get:Rule
  val rule = createAndroidComposeRule<MainActivity>()

  @Test
  fun openingTheAppStartsTheScanner() {
    // Robolectric has no Google Play services, so the scanner's own screen can't appear; the
    // attempt shows up as the dialog that explains why.
    rule.waitUntil(5_000) { rule.onAllNodes(hasText("No se pudo abrir el escáner")).fetchSemanticsNodes().isNotEmpty() }
  }
}
