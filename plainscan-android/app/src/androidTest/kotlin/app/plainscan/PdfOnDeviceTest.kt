package app.plainscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.plainscan.data.Importer
import app.plainscan.data.LockedPdfException
import app.plainscan.pdf.JpegInfo
import app.plainscan.pdf.PaperSize
import app.plainscan.pdf.PdfWriter
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Android's own PDF drawing, which only exists on a phone or emulator. */
@RunWith(AndroidJUnit4::class)
class PdfOnDeviceTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()

  /** A made-up statement exported by an office suite, like the PDFs banks send. */
  private fun asset(name: String): Uri {
    val file = File(context.cacheDir, name)
    InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { input -> file.outputStream().use { input.copyTo(it) } }
    return Uri.fromFile(file)
  }

  private fun darkShare(page: Bitmap): Float {
    var dark = 0
    var all = 0
    for (y in 0 until page.height step 3) for (x in 0 until page.width step 3) {
      all++
      if (Color.green(page.getPixel(x, y)) < 100) dark++
    }
    return dark / all.toFloat()
  }

  @Test
  fun readsAStatementPdfSharpEnoughForSmallPrint() = runBlocking {
    val imported = Importer(context).read(listOf(asset("estado.pdf")))
    assertTrue(imported.fromPdf)
    assertEquals("estado", imported.name)
    val page = BitmapFactory.decodeFile(imported.pages.single().path)
    // A4, 595 x 842 points.
    assertEquals(2600, page.height)
    assertTrue("width ${page.width}", page.width in 1830..1845)
    val ink = darkShare(page)
    assertTrue("ink $ink", ink in 0.002f..0.2f)
    assertEquals(Color.WHITE, page.getPixel(5, page.height - 5))
  }

  @Test
  fun tellsLockedPdfsFromBrokenOnes() {
    assertThrows(LockedPdfException::class.java) { runBlocking { Importer(context).read(listOf(asset("estado-con-clave.pdf"))) } }
    val broken = File(context.cacheDir, "roto.pdf").apply { writeText("%PDF-1.4 nada") }
    assertThrows(IOException::class.java) { runBlocking { Importer(context).read(listOf(Uri.fromFile(broken))) } }
  }

  @Test
  fun androidOpensThePdfsThisAppWrites() = runBlocking {
    val page = File(Importer(context).read(listOf(asset("estado.pdf"))).pages.single().path!!).readBytes()
    val out = File(context.cacheDir, "salida.pdf")
    out.outputStream().use { stream ->
      PdfWriter(stream, PaperSize.LETTER).apply {
        repeat(2) { addJpegPage(page, JpegInfo.parse(page)!!) }
        finish("Estado de cuenta")
      }
    }
    PdfRenderer(ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
      assertEquals(2, pdf.pageCount)
      pdf.openPage(1).use {
        assertEquals(612 to 792, it.width to it.height)
        val drawn = Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        it.render(drawn, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        assertTrue(darkShare(drawn) > 0.001f)
      }
    }
  }
}
