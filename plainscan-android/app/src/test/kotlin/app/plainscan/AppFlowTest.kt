package app.plainscan

import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.data.ExportSize
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Starts the real app in Robolectric and walks through the main screens. */
// A typical phone screen; Robolectric's default is much smaller.
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class AppFlowTest {
  @get:Rule val flow = FlowRule(pro = true)

  private val rule
    get() = flow.compose

  private val container
    get() = flow.container

  private fun addDocument(name: String, pages: Int = 1) = flow.addDocument(name, pages)

  private fun waitForText(text: String, substring: Boolean = false) = flow.waitForText(text, substring)

  // Robolectric measures text oddly, so the button's label can drop out of the merged tree.
  private fun scanButton() = rule.onNodeWithTag("scan")

  @Test
  fun emptyLibraryInvitesYouToScan() {
    waitForText("Aún no hay escaneos")
    scanButton().assertExists()
    rule.onNodeWithText("Tus escaneos se quedan en tu celular.", substring = true).assertExists()
  }

  @Test
  fun openDocumentAndSharePdf() {
    addDocument("Recibo de luz", pages = 2)
    waitForText("Recibo de luz")
    rule.onNodeWithText("2 páginas", substring = true).assertExists()

    rule.onNodeWithText("Recibo de luz").performClick()
    // No WhatsApp on this phone, so the main button opens the share sheet.
    waitForText("Compartir PDF")
    rule.onNodeWithText("Agregar páginas").assertExists()

    rule.onNodeWithText("Compartir PDF").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    val chooser = shadow.nextStartedActivity
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
    assertEquals(Intent.ACTION_SEND, send.action)
    assertEquals("application/pdf", send.type)
    @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
    assertEquals("content", uri.scheme)
    assertEquals("com.escaneaya.app.files", uri.authority)
    assertTrue(uri.toString(), uri.path!!.endsWith("/Recibo de luz.pdf"))
    assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    // The shared file is a real PDF the receiving app can read.
    val bytes = rule.activity.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    assertTrue(String(bytes, 0, 8, Charsets.US_ASCII).startsWith("%PDF-1.4"))
  }

  /** Android only prints for a screen: it closes the app if what asks is anything else. */
  @Test
  fun androidAcceptsPrintingFromTheApp() {
    val manager = rule.activity.getSystemService(android.print.PrintManager::class.java)
    // Here a screen's own context is the app's; on a phone it is the screen. Never one made for the language.
    val asks = org.robolectric.util.ReflectionHelpers.getField<android.content.Context>(manager, "mContext")
    assertEquals(rule.activity.application, asks)
    addDocument("Contrato")
    waitForText("Contrato")
    rule.onNodeWithText("Contrato").performClick()
    waitForText("Imprimir")
    rule.onNodeWithText("Imprimir").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Compartir PDF").assertExists()
  }

  @Test
  fun shareFromTheListInOneTap() {
    addDocument("Ticket")
    waitForText("Ticket")
    rule.onNodeWithContentDescription("Compartir PDF").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    assertEquals(Intent.ACTION_CHOOSER, shadow.nextStartedActivity.action)
  }

  @Test
  fun searchFindsTextInsideScans() {
    val id = addDocument("Escaneo_15Dic2026")
    addDocument("Pasaporte")
    runBlocking {
      val doc = container.store.get(id)!!
      container.store.setPageText(id, mapOf(doc.pages[0] to "Factura número 4471, total a pagar 84.20"))
    }
    waitForText("Pasaporte")
    rule.onNodeWithContentDescription("Buscar").performClick()
    rule.onNodeWithText("Busca un documento").performTextInput("factura")
    waitForText("Factura número 4471, total a pagar 84.20")
    rule.onNodeWithText("Escaneo 15 Dic 2026").assertExists()
    rule.onNodeWithText("Pasaporte").assertDoesNotExist()
  }

  @Test
  fun aSearchThatFindsNothingOffersToScanIt() {
    addDocument("Contrato")
    waitForText("Contrato")
    rule.onNodeWithContentDescription("Buscar").performClick()
    rule.onNodeWithText("Busca un documento").performTextInput("pasaporte")
    waitForText("No encontré «pasaporte»")
    rule.onNodeWithTag("scan_missing").performClick()
    // The scanner is Google's, and these tests don't have it: asking for it is what counts.
    waitForText("No se pudo abrir el escáner")
  }

  // Renaming is covered by DocumentStoreTest: Robolectric never settles while the rename
  // dialog's text field has focus, so the dialog itself is not driven here.
  @Test
  fun deleteFromTheDocumentScreen() {
    val id = addDocument("Contrato")
    waitForText("Contrato")
    rule.onNodeWithText("Contrato").performClick()
    waitForText("Compartir PDF")

    rule.onNodeWithContentDescription("Más opciones").performClick()
    rule.onNodeWithText("Eliminar").performClick() // menu item
    waitForText("¿Eliminar este documento?")
    rule.onNodeWithText("Eliminar").performClick() // confirm
    rule.waitUntil(5_000) { container.store.get(id) == null }
    waitForText("Aún no hay escaneos")
  }

  @Test
  fun survivesRecreationOnTheDocumentScreen() {
    addDocument("Declaracion", pages = 3)
    waitForText("Declaracion")
    rule.onNodeWithText("Declaracion").performClick()
    waitForText("Compartir PDF")
    rule.activityRule.scenario.recreate()
    waitForText("Compartir PDF")
    rule.onNodeWithText("3 páginas", substring = true).assertExists()
  }

  @Test
  fun withoutPlayServicesYouCanStillTakeAPhoto() {
    // Robolectric has no working Google Play services, so the scanner can't open. Instead of a dead
    // end, the user is told why and can use the camera app or pick pictures.
    waitForText("Aún no hay escaneos")
    scanButton().performClick()
    waitForText("No se pudo abrir el escáner")
    // The technical reason is shown too, so it can be reported.
    rule.onNodeWithText("Detalles: ", substring = true).assertExists()
    rule.onNodeWithText("Elegir imágenes").assertExists()

    rule.onNodeWithText("Tomar una foto").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    val capture = shadow.nextStartedActivity
    assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, capture.action)
    @Suppress("DEPRECATION") val output = capture.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT)!!
    assertEquals("com.escaneaya.app.files", output.authority)
    assertTrue(output.toString(), output.path!!.startsWith("/capture/"))
    rule.onNodeWithText("No se pudo abrir el escáner").assertDoesNotExist()
  }

  @Test
  fun toolsOfferBatchScanAndImport() {
    waitForText("Aún no hay escaneos")
    rule.onNodeWithText("Ver todo").performClick()
    waitForText("Escaneo por lotes")
    rule.onNodeWithText("INE o identificación").assertExists()
    rule.onNodeWithText("Un documento por página").assertExists()
    rule.onNodeWithText("Pasaporte").assertExists()
    rule.onNodeWithText("Tomar una foto").assertExists()
    rule.onNodeWithTag("tools_list").performScrollToNode(hasText("Unir documentos"))
    rule.onNodeWithText("Importar PDF o fotos").assertExists()
    // Not to the node: that can leave it behind the top bar.
    rule.onNodeWithTag("tools_list").performScrollToIndex(0)
    rule.onNodeWithText("Escaneo por lotes").performClick()
    // No Play services here, so the scanner explains itself rather than crashing.
    waitForText("No se pudo abrir el escáner")
  }

  @Test
  fun oneDocumentPerPage() {
    waitForText("Aún no hay escaneos")
    val pages = List(3) { fakeScanPage(rule.activity, "receipt-$it") }
    rule.runOnUiThread { flow.main.saveScan(pages, ScanPurpose.EACH_PAGE) }
    waitForText("3 documentos guardados")
    val docs = container.store.documents.value!!
    assertEquals(3, docs.size)
    assertTrue(docs.all { it.pageCount == 1 })
    // Newest first, so the list reads _1, _2, _3 from the top.
    assertTrue(docs.all { it.name.startsWith("Escaneo_") })
    assertEquals(listOf("1", "2", "3"), docs.map { it.name.substringAfterLast('_') })
  }

  @Test
  fun settingsArePersisted() {
    waitForText("Aún no hay escaneos")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    waitForText("Tamaño de página")
    rule.onNodeWithText("Carta").performScrollTo().performClick()
    rule.onNodeWithText("Compartir al terminar de escanear").performScrollTo().performClick()
    rule.onNodeWithText("Abrir el escáner al iniciar").performScrollTo().performClick()
    rule.onNodeWithText("Portal SAT / IMSS").performScrollTo().performClick()
    val saved = app.plainscan.data.AppSettings(rule.activity).current
    assertEquals(app.plainscan.pdf.PaperSize.LETTER, saved.paperSize)
    assertTrue(saved.shareAfterScan)
    // Off unless asked for: the app opens on its home page.
    assertTrue(saved.scanOnStart)
    assertEquals(ExportSize.PORTAL, saved.exportSize)
    assertNotNull(saved)
  }

  @Test
  fun idCardModePutsBothSidesOnOneLetterPage() {
    waitForText("Aún no hay escaneos")
    rule.onNodeWithTag("id_card").assertExists()
    // The scanner crops each side to the card: about the INE's 85.6 × 54 mm shape.
    val sides = listOf(fakeScanPage(rule.activity, "frente", 856, 540), fakeScanPage(rule.activity, "vuelta", 856, 540))
    rule.runOnUiThread { flow.main.saveScan(sides, ScanPurpose.ID_CARD) }
    waitForText("Marca «Solo para trámite»")
    val doc = container.store.documents.value!!.single()
    assertTrue(doc.name, doc.name.startsWith("INE_"))
    assertEquals(1, doc.pageCount)
    val sheet = doc.pageFile(doc.pages.single())
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(sheet.path, bounds)
    // Letter size at 300 dpi.
    assertEquals(2550 to 3300, bounds.outWidth to bounds.outHeight)

    rule.onNodeWithText("Marca «Solo para trámite»").performClick()
    rule.waitUntil(10_000) { container.store.get(doc.id)?.idCard?.watermark == "SOLO PARA TRÁMITE" }
    val marked = container.store.get(doc.id)!!
    assertNotEquals(doc.pages, marked.pages)
    assertEquals(marked.idCard!!.sheet, marked.pages.single())
  }

  @Test
  fun sendsStraightToWhatsAppWhenInstalled() {
    val whatsApp = android.content.ComponentName("com.whatsapp", "com.whatsapp.ContactPicker")
    shadowOf(rule.activity.packageManager).apply {
      addActivityIfNotPresent(whatsApp)
      addIntentFilterForActivity(
        whatsApp,
        android.content.IntentFilter(Intent.ACTION_SEND).apply {
          addCategory(Intent.CATEGORY_DEFAULT)
          addDataType("application/pdf")
        },
      )
    }
    addDocument("INE_Dic2026")
    waitForText("INE Dic 2026")
    rule.onNodeWithText("INE Dic 2026").performClick()
    waitForText("Enviar por WhatsApp")
    rule.onNodeWithText("Enviar por WhatsApp").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    val send = shadow.nextStartedActivity
    // Straight to WhatsApp's chat picker, no share sheet in between.
    assertEquals(Intent.ACTION_SEND, send.action)
    assertEquals("com.whatsapp", send.`package`)
    @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
    assertTrue(uri.toString(), uri.path!!.endsWith("/INE_Dic2026.pdf"))
  }

  @Test
  fun portalSizeIsPickedOnTheDocumentScreen() {
    addDocument("Constancia")
    waitForText("Constancia")
    rule.onNodeWithText("Constancia").performClick()
    waitForText("Calidad completa", substring = true)
    rule.onNodeWithText("SAT / IMSS").performClick()
    waitForText("Menos de 2 MB, con el texto legible")
    assertEquals(ExportSize.PORTAL, container.settings.current.exportSize)
  }

  @Test
  fun copiesCurpAndRfcFromTheText() {
    val id = addDocument("Constancia_SAT")
    runBlocking {
      val doc = container.store.get(id)!!
      container.store.setPageText(
        id,
        mapOf(doc.pages[0] to "CONSTANCIA DE SITUACIÓN FISCAL\nRFC: CFE370814QI0\nCURP: HEGG560427MVZRRL04"),
      )
    }
    waitForText("Constancia SAT")
    rule.onNodeWithText("Constancia SAT").performClick()
    waitForText("Compartir PDF")
    rule.onNodeWithText("Texto").performClick()
    waitForText("Datos encontrados")
    rule.onNodeWithText("CFE370814QI0").assertExists()
    rule.onNodeWithText("HEGG560427MVZRRL04").performClick()
    val clipboard = rule.activity.getSystemService(android.content.ClipboardManager::class.java)
    assertEquals("HEGG560427MVZRRL04", clipboard.primaryClip!!.getItemAt(0).text.toString())
  }

  @Test
  fun signAPageWithAFinger() {
    val id = addDocument("Contrato", pages = 2)
    val before = container.store.get(id)!!.pages
    waitForText("Contrato")
    rule.onNodeWithText("Contrato").performClick()
    waitForText("Compartir PDF")
    rule.onNodeWithContentDescription("Página 1").performClick()
    waitForText("Firmar")
    rule.onNodeWithText("Firmar").performClick()
    // No signature saved yet, so the pad opens straight away.
    waitForText("Dibuja tu firma")
    rule.onNodeWithTag("signature_pad").performTouchInput {
      swipe(Offset(width * 0.2f, height * 0.6f), Offset(width * 0.5f, height * 0.4f), 200)
      swipe(Offset(width * 0.5f, height * 0.4f), Offset(width * 0.8f, height * 0.7f), 200)
    }
    rule.onNodeWithText("Listo").performClick()
    rule.waitUntil(5_000) { container.signatures.signatures.value.size == 1 }
    waitForText("Poner la firma")
    rule.waitUntil(5_000) { rule.onAllNodes(hasText("Poner la firma") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithText("Poner la firma").performClick()
    rule.waitUntil(10_000) { container.store.get(id)!!.pages[0] != before[0] }
    // Only the signed page changed.
    assertEquals(before[1], container.store.get(id)!!.pages[1])
    waitForText("Listo, quedó firmado")
  }

  @Test
  fun aSignatureCanBeMadeToFit() {
    addDocument("Contrato")
    waitForText("Contrato")
    rule.onNodeWithText("Contrato").performClick()
    waitForText("Compartir PDF")
    rule.onNodeWithContentDescription("Página 1").performClick()
    waitForText("Firmar")
    rule.onNodeWithText("Firmar").performClick()
    waitForText("Dibuja tu firma")
    rule.onNodeWithTag("signature_pad").performTouchInput { swipe(Offset(width * 0.1f, height * 0.3f), Offset(width * 0.9f, height * 0.7f), 200) }
    rule.onNodeWithText("Listo").performClick()
    rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("signature_placed")).fetchSemanticsNodes().isNotEmpty() }
    fun placed() = rule.onNodeWithTag("signature_placed").fetchSemanticsNode().boundsInRoot
    val first = placed()

    rule.onNodeWithContentDescription("Agrandar la firma").performClick()
    val larger = placed()
    assertTrue("$first $larger", larger.width > first.width)
    assertEquals(first.width / first.height, larger.width / larger.height, 0.05f)
    repeat(3) { rule.onNodeWithContentDescription("Achicar la firma").performClick() }
    val smaller = placed()
    assertTrue("$first $smaller", smaller.width < first.width)

    // One finger on the corner sizes it; the other corner stays where it was.
    rule.onNodeWithTag("signature_handle").performTouchInput { swipe(center, center + Offset(width * 1f, height * 0.4f), 300) }
    val pulled = placed()
    assertTrue("$smaller $pulled", pulled.width > smaller.width + 20)
    assertEquals(smaller.left, pulled.left, 2f)
    assertEquals(smaller.top, pulled.top, 2f)

    // The slider goes from tiny to as wide as the page.
    rule.onNodeWithTag("signature_size").performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
    val tiny = placed()
    rule.onNodeWithTag("signature_size").performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
    val huge = placed()
    assertTrue("$tiny $huge", huge.width > tiny.width * 10)
    rule.onNodeWithContentDescription("Agrandar la firma").assertIsNotEnabled()

    // One finger anywhere else on the page moves it, without changing its size.
    rule.onNodeWithTag("signature_size").performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
    val middle = placed()
    rule.onNodeWithTag("signature_placed").performTouchInput { swipe(center, center - Offset(0f, 300f), 300) }
    val moved = placed()
    assertTrue("$middle $moved", moved.top < middle.top - 100)
    assertEquals(middle.width, moved.width, 2f)
  }

  @Test
  fun coversPrivateDataForGood() {
    val id = addDocument("Contrato")
    val before = container.store.get(id)!!.pages.single()
    runBlocking { container.store.setPageText(id, mapOf(before to "CURP HEGG560427MVZRRL04")) }
    waitForText("Contrato")
    rule.onNodeWithText("Contrato").performClick()
    flow.waitForDescription("Página 1")
    rule.onNodeWithContentDescription("Página 1").performClick()
    waitForText("Editar")
    rule.onNodeWithText("Editar").performClick()
    waitForText("Tapar")
    rule.onNodeWithText("Tapar").performClick()
    flow.waitForDescription("Página en edición")
    rule.onNodeWithTag("edit_page").performTouchInput {
      swipe(Offset(width * 0.3f, height * 0.45f), Offset(width * 0.7f, height * 0.55f), 200)
    }
    rule.waitUntil(5_000) { rule.onAllNodes(hasText("Guardar página") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithText("Guardar página").performClick()
    rule.waitUntil(10_000) { container.store.get(id)!!.pages.single() != before }
    waitForText("Página guardada")
    val doc = container.store.get(id)!!
    // Neither the picture nor the words of the page before it was covered are left.
    assertTrue(doc.pageText.isEmpty())
    assertEquals(false, doc.pageFile(before).exists())
    val page = android.graphics.BitmapFactory.decodeFile(doc.pageFile(doc.pages.single()).path)
    assertTrue(android.graphics.Color.red(page.getPixel(page.width / 2, page.height / 2)) < 20)
    assertTrue(android.graphics.Color.red(page.getPixel(page.width / 2, page.height * 9 / 10)) > 235)
  }

  @Test
  fun joinsDocumentsInTheOrderTheyAreTapped() {
    val one = addDocument("Contrato", pages = 2)
    val two = addDocument("Anexo")
    waitForText("Anexo")
    rule.onNodeWithText("Ver todo").performClick()
    waitForText("Escaneo por lotes")
    rule.onNodeWithTag("tools_list").performScrollToNode(hasText("Unir documentos"))
    rule.onNodeWithText("Unir documentos").performClick()
    waitForText("Elige al menos dos")
    rule.onNodeWithText("Anexo").performClick()
    rule.onNodeWithText("Contrato").performClick()
    rule.onNodeWithText("Unir 2 documentos · 3 páginas").performClick()
    waitForText("Expediente", substring = true)
    val docs = container.store.documents.value!!
    val joined = docs.first { it.name.startsWith("Expediente") }
    val expected = (container.store.get(two)!!.let { d -> d.pages.map(d::pageFile) } + container.store.get(one)!!.let { d -> d.pages.map(d::pageFile) })
    assertEquals(expected.map { it.readBytes().toList() }, joined.pages.map { joined.pageFile(it).readBytes().toList() })
    assertEquals(3, docs.size)
  }

  @Test
  fun aPassportGoesOnOnePage() {
    waitForText("Aún no hay escaneos")
    val page = listOf(fakeScanPage(rule.activity, "pasaporte", 1250, 880))
    rule.runOnUiThread { flow.main.saveScan(page, ScanPurpose.PASSPORT) }
    waitForText("Marca «Solo para trámite»")
    val doc = container.store.documents.value!!.single()
    assertTrue(doc.name, doc.name.startsWith("Pasaporte_"))
    assertEquals(1, doc.pageCount)
  }

  @Test
  fun cropsAPageByItsCorners() {
    val id = addDocument("Contrato")
    val before = container.store.get(id)!!.pages.single()
    waitForText("Contrato")
    rule.onNodeWithText("Contrato").performClick()
    flow.waitForDescription("Página 1")
    rule.onNodeWithContentDescription("Página 1").performClick()
    waitForText("Recortar")
    rule.onNodeWithText("Recortar").performClick()
    flow.waitForDescription("Esquina inferior derecha")
    // This page fills its photo, so there is nothing to find.
    rule.onNodeWithText("Automático").performClick()
    waitForText("Aquí no encontré las orillas", substring = true)
    // The bottom corners go up to the middle of the page.
    for (corner in listOf("Esquina inferior derecha", "Esquina inferior izquierda")) {
      val from = rule.onNodeWithContentDescription(corner).fetchSemanticsNode().boundsInRoot.center
      val top = rule.onNodeWithContentDescription("Esquina superior izquierda").fetchSemanticsNode().boundsInRoot.center
      val origin = rule.onNodeWithTag("crop_photo").fetchSemanticsNode().boundsInRoot.topLeft
      rule.onNodeWithTag("crop_photo").performTouchInput {
        swipe(from - origin, Offset(from.x, (from.y + top.y) / 2) - origin, 400)
      }
    }
    rule.onNodeWithText("Guardar página").performClick()
    rule.waitUntil(10_000) { container.store.get(id)!!.pages.single() != before }
    waitForText("Página guardada")
    val doc = container.store.get(id)!!
    val page = android.graphics.BitmapFactory.decodeFile(doc.pageFile(doc.pages.single()).path)
    // 600 × 800 before; now half as tall, give or take what a finger needs to start a drag.
    assertEquals(600.0, page.width.toDouble(), 6.0)
    assertEquals(400.0, page.height.toDouble(), 40.0)
    assertTrue("the photo is kept", doc.pageFile(before).exists())
  }

  @Test
  fun aPdfForPortalsOpensWithTheirSizePicked() {
    waitForText("¿Qué trámite traes hoy?")
    rule.onNodeWithTag("portal").performClick()
    waitForText("Elegir PDF o fotos")
    rule.onNodeWithText("Escanear hojas").assertExists()
    val page = fakeScanPage(rule.activity, "constancia")
    rule.runOnUiThread { flow.main.saveScan(listOf(page), ScanPurpose.PORTAL) }
    waitForText("Menos de 2 MB, con el texto legible")
    assertEquals(ExportSize.PORTAL, container.settings.current.exportSize)
  }

  @Test
  fun changesLanguageOnTheSpot() {
    waitForText("¿Qué trámite traes hoy?")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    waitForText("Idioma")
    rule.onNodeWithText("Idioma").performClick()
    rule.onNodeWithText("English").performClick()
    waitForText("Settings")
    rule.onNodeWithText("Language").performClick()
    rule.onNodeWithText("Português").performClick()
    waitForText("Configurações")
    rule.onNodeWithContentDescription("Voltar").performClick()
    waitForText("O que você precisa resolver?")
    assertEquals(app.plainscan.data.AppLanguage.PORTUGUESE, app.plainscan.data.AppSettings(rule.activity).current.language)
    // New documents are named in the language chosen.
    val page = fakeScanPage(rule.activity, "folha")
    rule.runOnUiThread { flow.main.saveScan(listOf(page), ScanPurpose.DOCUMENT) }
    rule.waitUntil(5_000) { container.store.documents.value.orEmpty().isNotEmpty() }
    assertTrue(container.store.documents.value!!.single().name.startsWith("Digitaliza"))
  }
}
