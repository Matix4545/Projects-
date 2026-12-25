package app.plainscan

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.contact.SAMPLE_CARD
import app.plainscan.ocr.PageWords
import app.plainscan.ocr.SAMPLE_INE
import app.plainscan.statement.ScriptedReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Without Pro the scan is named and filed all the same, and what comes next is offered without getting in the way. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class RecognizeFreeFlowTest {
  @get:Rule val flow = FlowRule(pro = false)

  private val rule
    get() = flow.compose

  private fun scan(vararg pages: PageWords) {
    flow.container.settings.update { it.copy(recognizeText = true) }
    flow.container.text.useReader(ScriptedReader(pages.toList()))
    flow.waitForText("Aún no hay escaneos")
    val photos = pages.mapIndexed { i, page -> fakeScanPage(flow.app, "hoja$i", page.width / 2, page.height / 2) }
    rule.runOnUiThread { flow.main.saveScan(photos, ScanPurpose.DOCUMENT) }
  }

  @Test
  fun aCardIsFiledAndTheContactOffered() {
    scan(SAMPLE_CARD)
    flow.waitForText("Es una tarjeta de presentación", millis = 20_000)
    rule.onNodeWithText("Compartir PDF").assertExists()
    rule.waitUntil(5_000) { flow.container.store.documents.value!!.single().name == "Tarjeta_Ana_Lopez_Garcia" }
    rule.onNodeWithText("Es una tarjeta de presentación").performClick()
    flow.waitForText("Ya soy Pro")
    rule.onNodeWithText("Tarjetas de presentación a Contactos").assertExists()
  }

  @Test
  fun anIdStaysAsItWasScanned() {
    scan(*SAMPLE_INE.toTypedArray())
    flow.waitForText("Es una identificación", millis = 20_000)
    assertEquals(2, flow.container.store.documents.value!!.single().pageCount)
  }

  @Test
  fun theSettingExplainsPro() {
    flow.waitForDescription("Ajustes")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Reconocer lo que escaneo")
    rule.onNodeWithText("Reconocer lo que escaneo").performScrollTo().performClick()
    flow.waitForText("Ya soy Pro")
    rule.onNode(hasText("Reconoce lo que escaneas")).assertExists()
    assertFalse(flow.container.recognizes)
  }
}
