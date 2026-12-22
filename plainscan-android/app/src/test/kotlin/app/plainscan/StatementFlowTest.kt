package app.plainscan

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.data.LockedPdfException
import app.plainscan.data.PdfPages
import app.plainscan.pdf.JpegInfo
import app.plainscan.pdf.PaperSize
import app.plainscan.pdf.PdfWriter
import app.plainscan.statement.SAMPLE_STATEMENT
import app.plainscan.statement.ScriptedReader
import app.plainscan.statement.statementPage
import java.io.File
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** From the bank's PDF to an Excel file, the way an accountant would. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class StatementFlowTest {
  @get:Rule val flow = FlowRule(pro = true)

  private val rule
    get() = flow.compose

  /** Robolectric can't draw PDFs, so a stand-in draws as many letter pages as were written. */
  private class LetterPages(override val count: Int) : PdfPages {
    override fun size(index: Int) = 612 to 792

    override fun draw(index: Int, target: Bitmap, scale: Float) =
      Canvas(target).drawRect(0f, 0f, 100f * scale, 50f * scale, Paint())

    override fun close() = Unit
  }

  private fun pdf(pages: Int): Uri {
    flow.container.importer.useRenderer { LetterPages(pages) }
    val file = File(flow.app.cacheDir, "Descarga 001.pdf")
    file.outputStream().use { out ->
      val writer = PdfWriter(out, PaperSize.LETTER)
      repeat(pages) {
        val bytes = File(fakeScanPage(flow.app, "hoja $it", 850, 1100).path!!).readBytes()
        writer.addJpegPage(bytes, JpegInfo.parse(bytes)!!)
      }
      writer.finish("banco")
    }
    return Uri.fromFile(file)
  }

  @Test
  fun aBankPdfBecomesAWorkbook() {
    flow.container.text.useReader(ScriptedReader(SAMPLE_STATEMENT))
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithTag("statement").performClick()
    flow.waitForText("Elegir PDF o fotos")
    // The picker is another app; hand over what it would.
    rule.runOnUiThread { flow.main.importFiles(listOf(pdf(2)), ScanPurpose.STATEMENT) }

    flow.waitForText("BBVA", millis = 20_000)
    rule.onNodeWithText("Cuadra al centavo").assertExists()
    rule.onNodeWithText("SPEI ENVIADO BANORTE").assertExists()
    rule.onNodeWithText("−$1,500.00").assertExists()
    rule.onNodeWithText("+$5,000.00").assertExists()
    rule.onNodeWithText("Cargos 2").performClick()
    rule.waitForIdle()
    assertTrue(rule.onAllNodes(hasText("DEPOSITO NOMINA")).fetchSemanticsNodes().isEmpty())

    val doc = flow.container.store.documents.value!!.single()
    assertEquals(2, doc.pageCount)
    assertEquals("Estado_Cuenta_BBVA_Nov2026", doc.name)

    rule.onNodeWithText("Compartir Excel").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(10_000) { shadow.peekNextStartedActivity() != null }
    @Suppress("DEPRECATION") val send = shadow.nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
    assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", send.type)
    @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
    assertTrue(uri.toString(), uri.path!!.endsWith("/Estado_Cuenta_BBVA_Nov2026.xlsx"))
    val parts = mutableListOf<String>()
    ZipInputStream(rule.activity.contentResolver.openInputStream(uri)!!).use { zip ->
      generateSequence { zip.nextEntry }.forEach { parts += it.name }
    }
    assertTrue(parts.toString(), "xl/worksheets/sheet1.xml" in parts && "xl/worksheets/sheet2.xml" in parts)

    // Tapping a movement shows the page it came from.
    rule.onNodeWithText("PAGO TIENDA").performClick()
    flow.waitForText("Página 2 de 2")
  }

  @Test
  fun aPaperWithoutMovementsSaysSo() {
    flow.container.text.useReader(ScriptedReader(listOf(statementPage(listOf(Triple(60, "HOLA MUNDO", false))))))
    flow.waitForText("Aún no hay escaneos")
    val page = listOf(fakeScanPage(flow.app, "hoja"))
    rule.runOnUiThread { flow.main.saveScan(page, ScanPurpose.STATEMENT) }
    flow.waitForText("No encontré movimientos", substring = true, millis = 20_000)
    rule.onNodeWithContentDescription("Atrás").performClick()
    // The scan is kept as a document all the same.
    flow.waitForText("Compartir PDF")
  }

  @Test
  fun aPdfWithAPasswordIsExplained() {
    flow.waitForText("Aún no hay escaneos")
    val file = pdf(1)
    flow.container.importer.useRenderer { throw LockedPdfException() }
    rule.runOnUiThread { flow.main.importFiles(listOf(file), ScanPurpose.STATEMENT) }
    flow.waitForText("Ese PDF tiene contraseña", substring = true)
    assertTrue(flow.container.store.documents.value!!.isEmpty())
  }

  @Test
  fun importedFilesKeepAGoodName() {
    flow.waitForText("Aún no hay escaneos")
    val good = File(flow.app.cacheDir, "Contrato casa.pdf").also { File(pdf(1).path!!).copyTo(it, overwrite = true) }
    rule.runOnUiThread { flow.main.importFiles(listOf(Uri.fromFile(good), fakeScanPage(flow.app, "foto")), ScanPurpose.DOCUMENT) }
    flow.waitForText("Contrato casa", millis = 20_000)
    val doc = flow.container.store.documents.value!!.single()
    assertEquals(2, doc.pageCount)
    // A letter page drawn at about 236 dots per inch.
    val drawn = JpegInfo.parse(doc.pageFile(doc.pages[0]).readBytes())!!
    assertEquals(2009 to 2600, drawn.width to drawn.height)
  }
}
