package app.plainscan

import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The app opens on its home page, where people pick what they came to do. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class OpensOnTheHomePageTest {
  @get:Rule val flow = FlowRule(pro = false)

  @Test
  fun openingTheAppShowsTheHomePage() {
    flow.waitForText("¿Qué trámite traes hoy?")
    flow.compose.waitForIdle()
    assertFalse(flow.container.settings.current.scanOnStart)
    flow.compose.onNodeWithText("No se pudo abrir el escáner").assertDoesNotExist()
  }
}

/** With "Abrir el escáner al iniciar" on, it goes straight to the scanner instead. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class ScanOnStartTest {
  @get:Rule val flow = FlowRule(pro = false) { app -> app.settings.update { it.copy(scanOnStart = true) } }

  @Test
  fun openingTheAppStartsTheScanner() {
    // Robolectric has no Google Play services, so the scanner's own screen can't appear; the
    // attempt shows up as the dialog that explains why.
    flow.waitForText("No se pudo abrir el escáner")
  }
}
