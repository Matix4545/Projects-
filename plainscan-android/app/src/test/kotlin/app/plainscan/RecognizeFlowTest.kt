package app.plainscan

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.contact.SAMPLE_CARD
import app.plainscan.data.CardFormat
import app.plainscan.data.DocKind
import app.plainscan.data.ScanDocument
import app.plainscan.expense.SAMPLE_RECEIPT
import app.plainscan.ocr.PageReader
import app.plainscan.ocr.PageWords
import app.plainscan.ocr.SAMPLE_INE
import app.plainscan.ocr.SAMPLE_PASSPORT
import app.plainscan.statement.SAMPLE_STATEMENT
import app.plainscan.statement.ScriptedReader
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The button to scan, from the home page: the app sees what it is and goes on by itself. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class RecognizeFlowTest {
  @get:Rule val flow = FlowRule(pro = true)

  private val rule
    get() = flow.compose

  private val documents: List<ScanDocument>
    get() = flow.container.store.documents.value!!

  @Before
  fun readsText() = flow.container.settings.update { it.copy(recognizeText = true) }

  /** The scanner is another app; this hands over what it would when nothing was said about what it is. */
  private fun scan(vararg pages: PageWords, purpose: ScanPurpose = ScanPurpose.DOCUMENT, reader: PageReader = ScriptedReader(pages.toList())) {
    flow.container.text.useReader(reader)
    flow.waitForText("Escanear")
    val photos = pages.mapIndexed { i, page -> fakeScanPage(flow.app, "hoja$i", page.width / 2, page.height / 2) }
    rule.runOnUiThread { flow.main.saveScan(photos, purpose) }
  }

  private fun back() = rule.onNodeWithContentDescription("Atrás").performClick()

  @Test
  fun aBusinessCardOpensTheContactReadyToSave() {
    scan(SAMPLE_CARD)
    flow.waitForText("Guardar en Contactos", millis = 20_000)
    rule.onNode(hasSetTextAction() and hasText("Ana López García")).assertExists()
    rule.onNode(hasSetTextAction() and hasText("55 5555 0199")).assertExists()
    flow.waitForText("Reconocí una tarjeta de presentación")
    assertEquals("Tarjeta_Ana_Lopez_Garcia", documents.single().name)

    // Going back leaves the document, among the contacts.
    back()
    flow.waitForText("Compartir PDF")
    rule.onNodeWithText("Es una tarjeta de presentación").assertExists()
    rule.waitUntil(5_000) { rule.onAllNodes(hasText("Reconocí una tarjeta", substring = true)).fetchSemanticsNodes().isEmpty() }
    assertEquals(DocKind.CONTACT, DocKind.of(documents.single()))
  }

  @Test
  fun aReceiptOpensTheExpenseReadyToSave() {
    scan(SAMPLE_RECEIPT)
    flow.waitForText("Guardar gasto", millis = 20_000)
    rule.onNode(hasSetTextAction() and hasText("186.00")).assertExists()
    assertEquals("Recibo_Abarrotes_la_Esperanza_Dic2026", documents.single().name)
    rule.onNodeWithText("Guardar gasto").performClick()
    flow.waitForText("Guardado. Llevas $186.00 en diciembre")
    flow.waitForText("Ya está en tus gastos")
    assertEquals(documents.single().id, flow.container.expenses.expenses.value!!.single().documentId)
  }

  @Test
  fun whoeverOnlyWantedTheDocumentHasItInOneTap() {
    scan(SAMPLE_RECEIPT)
    flow.waitForText("Reconocí un recibo", millis = 20_000)
    rule.onNodeWithText("Solo el documento").performClick()
    flow.waitForText("Compartir PDF")
    // It can still be added later.
    rule.onNodeWithText("Es un recibo").assertExists()
    assertTrue(flow.container.expenses.expenses.value.orEmpty().isEmpty())
  }

  @Test
  fun aStatementOpensAsATable() {
    scan(*SAMPLE_STATEMENT.toTypedArray())
    flow.waitForText("Reconocí un estado de cuenta", millis = 20_000)
    flow.waitForText("PAGO TIENDA")
    back()
    flow.waitForText("Compartir PDF")
  }

  @Test
  fun bothSidesOfAnIdEndUpOnOnePage() {
    scan(*SAMPLE_INE.toTypedArray())
    flow.waitForText("Reconocí una identificación y la puse a tamaño real", millis = 20_000)
    val laidOut = documents.single()
    assertEquals("INE", laidOut.name.substringBefore('_'))
    assertEquals(1, laidOut.pageCount)
    assertNotNull(laidOut.activeIdCard!!.back)
    assertEquals(CardFormat.CARD, laidOut.idCard!!.format)
    // Both sides can still be found and copied.
    assertTrue("CREDENCIAL PARA VOTAR" in laidOut.fullText && "IDMEX" in laidOut.fullText)
    // It gets the mark like any other ID, and the question about protecting it.
    rule.onNodeWithText("¿Proteger este documento?").assertExists()

    rule.onNodeWithText("Deshacer").performClick()
    rule.waitUntil(10_000) { documents.single().pageCount == 2 }
    assertNull(documents.single().idCard)
    // And again, from what the document offers.
    flow.waitForText("Es una identificación", millis = 10_000)
    rule.onNodeWithText("Es una identificación").performScrollTo().performClick()
    rule.waitUntil(10_000) { documents.single().pageCount == 1 }
    flow.waitForDescription("Más opciones")
    rule.onNodeWithContentDescription("Más opciones").performClick()
    rule.onNodeWithText("Dejar como escaneo normal").performClick()
    rule.waitUntil(10_000) { documents.single().pageCount == 2 }
    val doc = documents.single()
    val kept = doc.dir.list()!!.filter { it.endsWith(".jpg") }.toSet()
    assertEquals("nothing is left behind", (doc.pages + doc.originals.values.map { it.photo }).toSet(), kept)
  }

  @Test
  fun aPassportIsPutAtItsOwnSize() {
    scan(SAMPLE_PASSPORT)
    flow.waitForText("Reconocí un pasaporte y lo puse a tamaño real", millis = 20_000)
    assertEquals(CardFormat.PASSPORT, documents.single().activeIdCard!!.format)
    assertEquals("Pasaporte", documents.single().name.substringBefore('_'))
  }

  @Test
  fun anyOtherPageIsJustADocument() {
    scan(app.plainscan.ocr.sheet("Lista del súper\nleche, huevo, tortillas"))
    flow.waitForText("Compartir PDF", millis = 20_000)
    assertEquals("Escaneo", documents.single().name.substringBefore('_'))
    rule.onNodeWithText("Reconocí", substring = true).assertDoesNotExist()
  }

  @Test
  fun canBeTurnedOff() {
    flow.container.settings.update { it.copy(recognizeScans = false) }
    scan(SAMPLE_CARD)
    // It is still named and filed, and offers the contact.
    flow.waitForText("Es una tarjeta de presentación", millis = 20_000)
    rule.waitUntil(5_000) { documents.single().name == "Tarjeta_Ana_Lopez_Garcia" }
    rule.onNodeWithText("Guardar en Contactos").assertDoesNotExist()
  }

  @Test
  fun sharingStraightAwayIsLeftAlone() {
    scan(SAMPLE_RECEIPT, purpose = ScanPurpose.SHARE)
    flow.waitForText("Es un recibo", millis = 20_000)
    rule.onNodeWithText("Guardar gasto").assertDoesNotExist()
  }

  @Test
  fun aStackOfReceiptsIsNamedOneByOne() {
    scan(SAMPLE_RECEIPT, SAMPLE_RECEIPT, purpose = ScanPurpose.EACH_PAGE)
    rule.waitUntil(20_000) {
      // The pages are saved one after the other on the main thread, which has to be let run.
      rule.waitForIdle()
      documents.size == 2 && documents.all { it.name.startsWith("Recibo_Abarrotes_la_Esperanza_Dic2026") }
    }
  }

  @Test
  fun nobodyWaitsForAPhoneThatIsStillGettingReady() {
    val words = CompletableDeferred<PageWords>()
    val reader =
      object : PageReader {
        override suspend fun prepare() = true

        override suspend fun isReady() = false

        override suspend fun read(file: File) = words.await()
      }
    scan(SAMPLE_RECEIPT, reader = reader)
    flow.waitForText("Compartir PDF", millis = 7_000)
    rule.onNodeWithText("Es un recibo").assertDoesNotExist()
    // Once it can be read, the document says what it is; it doesn't jump to anywhere.
    words.complete(SAMPLE_RECEIPT)
    flow.waitForText("Es un recibo", millis = 10_000)
    rule.onNodeWithText("Guardar gasto").assertDoesNotExist()
  }

  @Test
  fun aSlowReaderDoesntHoldTheDocumentBack() {
    val words = CompletableDeferred<PageWords>()
    val reader =
      object : PageReader {
        override suspend fun prepare() = true

        override suspend fun read(file: File) = words.await()
      }
    scan(SAMPLE_CARD, reader = reader)
    flow.waitForText("Viendo qué es…", millis = 7_000)
    flow.waitForText("Compartir PDF", millis = 15_000)
    words.complete(SAMPLE_CARD)
    flow.waitForText("Es una tarjeta de presentación", millis = 10_000)
  }

  @Test
  fun theLightGoesOverThePageWhileItIsRead() {
    val words = CompletableDeferred<PageWords>()
    val reader =
      object : PageReader {
        override suspend fun prepare() = true

        override suspend fun read(file: File) = words.await()
      }
    scan(SAMPLE_RECEIPT, reader = reader)
    rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("look")).fetchSemanticsNodes().isNotEmpty() }
    // What is under it can't be reached by a screen reader either.
    rule.onNodeWithContentDescription("Ajustes").assertDoesNotExist()
    words.complete(SAMPLE_RECEIPT)
    flow.waitForText("Guardar gasto", millis = 20_000)
    rule.waitUntil(10_000) { flow.main.look.value == null }
    rule.onNodeWithTag("look").assertDoesNotExist()
  }

  @Test
  fun goingBackLeavesTheWorkToItself() {
    val words = CompletableDeferred<PageWords>()
    val reader =
      object : PageReader {
        override suspend fun prepare() = true

        override suspend fun read(file: File) = words.await()
      }
    scan(SAMPLE_CARD, reader = reader)
    rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("look")).fetchSemanticsNodes().isNotEmpty() }
    rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    rule.waitUntil(5_000) { flow.main.look.value == null }
    // Nothing is lost by not watching.
    words.complete(SAMPLE_CARD)
    flow.waitForText("Guardar en Contactos", millis = 20_000)
  }

  @Test
  fun joiningDocumentsIsNotScanning() {
    flow.container.text.useReader(ScriptedReader(listOf(SAMPLE_RECEIPT)))
    val ids = listOf(flow.addDocument("Uno"), flow.addDocument("Dos"))
    flow.waitForText("Dos")
    rule.runOnUiThread { flow.main.merge(ids.take(1)) }
    flow.waitForText("Compartir PDF", millis = 20_000)
    rule.waitForIdle()
    rule.onNodeWithText("Guardar gasto").assertDoesNotExist()
  }

  @Test
  fun theSettingTurnsReadingOnToo() {
    flow.container.settings.update { it.copy(recognizeText = false, recognizeScans = false) }
    flow.waitForDescription("Ajustes")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Reconocer lo que escaneo")
    rule.onNodeWithText("Reconocer lo que escaneo").performScrollTo().performClick()
    rule.waitUntil(5_000) { flow.container.settings.current.recognizeScans }
    assertTrue(flow.container.settings.current.recognizeText)
  }
}
