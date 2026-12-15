package app.plainscan

import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.data.ExportSize
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Starts the real app in Robolectric and walks through the main screens. */
// A typical phone screen; Robolectric's default is much smaller.
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class AppFlowTest {
  // The v2 rule (StandardTestDispatcher) never goes idle under Robolectric while a text
  // field is focused; the v1 rule drives these flows reliably.
  @Suppress("DEPRECATION")
  val rule = createAndroidComposeRule<MainActivity>()

  // Settings have to be in place before the activity starts: opening the app normally goes
  // straight to the scanner, and text recognition needs Google Play services, which
  // Robolectric doesn't have.
  @get:Rule
  val chain: RuleChain =
    RuleChain.outerRule(
        object : ExternalResource() {
          override fun before() {
            ApplicationProvider.getApplicationContext<PlainScanApp>().container.settings.update {
              it.copy(scanOnStart = false, recognizeText = false)
            }
          }
        }
      )
      .around(rule)

  private val container
    get() = rule.activity.container

  @Before
  fun freshFileProviderPaths() {
    // FileProvider caches folder paths in a static map, but Robolectric gives every test new
    // folders. A real phone has one set of folders, so this only matters here.
    androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.let {
      (it.get(null) as MutableMap<*, *>).clear()
    }
  }

  private fun addDocument(name: String, pages: Int = 1): String = runBlocking {
    val sources = List(pages) { fakeScanPage(rule.activity, "$name-$it") }
    container.store.create(sources, name).id
  }

  // Robolectric measures text oddly, so the button's label can drop out of the merged tree.
  private fun scanButton() = rule.onNodeWithTag("scan")

  private fun waitForText(text: String, substring: Boolean = false) =
    rule.waitUntil(5_000) { rule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }

  @Test
  fun emptyLibraryInvitesYouToScan() {
    waitForText("Aún no hay escaneos")
    scanButton().assertExists()
    rule.onNodeWithText("Sin anuncios. Sin cuenta. Tus escaneos se quedan en tu celular.").assertExists()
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
    rule.onNodeWithText("Busca por nombre o texto").performTextInput("factura")
    waitForText("Factura número 4471, total a pagar 84.20")
    rule.onNodeWithText("Escaneo_15Dic2026").assertExists()
    rule.onNodeWithText("Pasaporte").assertDoesNotExist()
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
    rule.onNodeWithContentDescription("Herramientas").performClick()
    waitForText("Escaneo por lotes")
    rule.onNodeWithText("INE o identificación").assertExists()
    rule.onNodeWithText("Un documento por página").assertExists()
    rule.onNodeWithText("Importar imágenes").assertExists()
    rule.onNodeWithText("Tomar una foto").assertExists()
    rule.onNodeWithText("Escaneo por lotes").performClick()
    // No Play services here, so the scanner explains itself rather than crashing.
    waitForText("No se pudo abrir el escáner")
  }

  @Test
  fun oneDocumentPerPage() {
    waitForText("Aún no hay escaneos")
    // The screen has already created it, so no factory is needed to fetch it.
    val main = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    val pages = List(3) { fakeScanPage(rule.activity, "receipt-$it") }
    rule.runOnUiThread { main.saveEachPage(pages) }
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
    rule.onNodeWithText("Compartir al terminar de escanear").performClick()
    rule.onNodeWithText("Abrir el escáner al iniciar").performClick()
    rule.onNodeWithText("Portal SAT / IMSS").performScrollTo().performClick()
    val saved = app.plainscan.data.AppSettings(rule.activity).current
    assertEquals(app.plainscan.pdf.PaperSize.LETTER, saved.paperSize)
    assertTrue(saved.shareAfterScan)
    // It was turned off for these tests, so the tap turned it back on.
    assertTrue(saved.scanOnStart)
    assertEquals(ExportSize.PORTAL, saved.exportSize)
    assertNotNull(saved)
  }

  @Test
  fun idCardModePutsBothSidesOnOneLetterPage() {
    waitForText("Aún no hay escaneos")
    rule.onNodeWithTag("id_card").assertExists()
    val main = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    // The scanner crops each side to the card: about the INE's 85.6 × 54 mm shape.
    val sides = listOf(fakeScanPage(rule.activity, "frente", 856, 540), fakeScanPage(rule.activity, "vuelta", 856, 540))
    rule.runOnUiThread { main.saveIdCard(sides) }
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
    waitForText("INE_Dic2026")
    rule.onNodeWithText("INE_Dic2026").performClick()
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
    waitForText("PDF original", substring = true)
    rule.onNodeWithText("PDF original", substring = true).performClick()
    rule.onNodeWithText("Portal SAT / IMSS").performClick()
    waitForText("PDF para portal SAT / IMSS (menos de 2 MB)")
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
    waitForText("Constancia_SAT")
    rule.onNodeWithText("Constancia_SAT").performClick()
    waitForText("Compartir PDF")
    rule.onNodeWithContentDescription("Texto").performClick()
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
    waitForText("Firma agregada")
  }

}
