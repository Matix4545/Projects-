package app.plainscan

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.data.ScanDocument
import app.plainscan.ui.library.LibraryScreen
import app.plainscan.ui.statement.StatementScreen
import app.plainscan.ui.statement.StatementState
import app.plainscan.ui.text.TextScreen
import app.plainscan.ui.theme.PlainScanTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Saves the screens between other screens, to look at them: loading, reading, nothing found and
 * something wrong, in light and dark. Skipped unless run with `-PscreenshotsDir=/some/folder`.
 */
@RunWith(AndroidJUnit4::class)
class StateScreenshots {
  @get:Rule @Suppress("DEPRECATION") val rule = createAndroidComposeRule<MainActivity>()

  @Test @Config(qualifiers = "es-rMX-w411dp-h891dp-xxhdpi") fun light() = capture("estados", dark = false)

  @Test @Config(qualifiers = "es-rMX-w411dp-h891dp-night-xxhdpi") fun dark() = capture("estados-noche", dark = true)

  private fun capture(folder: String, dark: Boolean) {
    val root = System.getProperty("screenshots.dir")
    assumeTrue(!root.isNullOrEmpty())
    val dir = File(root, folder).apply { mkdirs() }
    // The reading screens never stop moving, so the clock is moved by hand.
    rule.mainClock.autoAdvance = false
    var shown by mutableStateOf<@Composable () -> Unit>({})
    rule.runOnUiThread { rule.activity.setContent { PlainScanTheme(darkTheme = dark) { shown() } } }
    fun shoot(name: String, content: @Composable () -> Unit) {
      rule.runOnUiThread {
        shown = content
        Snapshot.sendApplyNotifications()
      }
      // Frames to put the new screen in place and draw it, and time for it to settle.
      repeat(4) {
        rule.mainClock.advanceTimeBy(250)
        shadowOf(Looper.getMainLooper()).idle()
      }
      File(dir, "$name.png").outputStream().use {
        rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
      }
    }
    val doc = ScanDocument("a", "Contrato", 0, 0, listOf("1.jpg", "2.jpg"), dir = rule.activity.cacheDir)
    shoot("cargando") { Home(null, "") }
    shoot("sin-resultados") { Home(listOf(doc), "pasaporte") }
    shoot("leyendo-texto") { TextScreen(doc, true, SnackbarHostState(), {}, {}, {}, {}, { _, _ -> }) }
    shoot("sin-texto") { TextScreen(doc, false, SnackbarHostState(), {}, {}, {}, {}, { _, _ -> }) }
    shoot("leyendo-estado") { State(StatementState.Reading(2, 3)) }
    shoot("error") { State(StatementState.Failed(R.string.statement_none)) }
  }

  @Composable
  private fun Home(documents: List<ScanDocument>?, query: String) =
    LibraryScreen(documents, query, {}, false, true, SnackbarHostState(), {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {})

  @Composable
  private fun State(state: StatementState) = StatementScreen("Estado Cuenta Nov 2026", state, true, false, SnackbarHostState(), {}, {}, {}, {}, {}, {})
}
