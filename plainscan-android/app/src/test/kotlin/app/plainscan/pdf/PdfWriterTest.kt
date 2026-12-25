package app.plainscan.pdf

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfWriterTest {
  private fun jpeg(width: Int, height: Int, type: Int = BufferedImage.TYPE_INT_RGB): ByteArray {
    val img = BufferedImage(width, height, type)
    val g = img.createGraphics()
    g.color = java.awt.Color.WHITE
    g.fillRect(0, 0, width, height)
    g.color = java.awt.Color.BLACK
    g.drawString("PlainScan test page", 10, height / 2)
    g.dispose()
    val out = ByteArrayOutputStream()
    check(ImageIO.write(img, "jpg", out))
    return out.toByteArray()
  }

  @Test
  fun readsJpegSizeAndComponents() {
    assertEquals(JpegInfo(320, 480, 3), JpegInfo.parse(jpeg(320, 480)))
    assertEquals(JpegInfo(50, 40, 1), JpegInfo.parse(jpeg(50, 40, BufferedImage.TYPE_BYTE_GRAY)))
  }

  @Test
  fun rejectsNonJpeg() {
    assertNull(JpegInfo.parse(byteArrayOf()))
    assertNull(JpegInfo.parse("%PDF-1.4".toByteArray()))
    val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", it) }
    assertNull(JpegInfo.parse(png.toByteArray()))
  }

  @Test
  fun crossReferenceTablePointsAtEveryObject() {
    val pages = listOf(jpeg(600, 800), jpeg(800, 600), jpeg(300, 300, BufferedImage.TYPE_BYTE_GRAY))
    val bytes = ByteArrayOutputStream().use { out ->
      val writer = PdfWriter(out, PaperSize.A4)
      pages.forEach { writer.addJpegPage(it) }
      writer.finish("Récépissé – 2026")
      out.toByteArray()
    }
    val text = String(bytes, Charsets.ISO_8859_1)
    assertTrue(text.startsWith("%PDF-1.4\n"))
    assertTrue(text.endsWith("%%EOF\n"))

    val startXref = text.substringAfterLast("startxref\n").substringBefore("\n").toInt()
    assertTrue(text.startsWith("xref\n", startXref))
    val xrefLines = text.substring(startXref).lines()
    val count = xrefLines[1].split(" ")[1].toInt()
    // catalog + pages + info + 3 objects per page
    assertEquals(1 + 3 + pages.size * 3, count)
    for (obj in 1 until count) {
      val entry = xrefLines[2 + obj]
      // Every entry is exactly 20 bytes; lines() drops the trailing LF.
      assertEquals("entry $obj length", 19, entry.length)
      val offset = entry.substring(0, 10).toInt()
      assertTrue("object $obj at $offset", text.startsWith("$obj 0 obj\n", offset))
    }
    assertTrue(text.contains("/Count 3"))
    assertTrue(text.contains("/ColorSpace /DeviceGray"))
    assertTrue(text.contains("/MediaBox [0 0 595.28 841.89]"))
    assertTrue(text.contains("/MediaBox [0 0 841.89 595.28]"))
    assertTrue(text.contains("/Title <FEFF"))

    // Leave a copy for inspection with external PDF tools.
    File("build/test-pdf").apply { mkdirs() }.resolve("sample.pdf").writeBytes(bytes)
  }

  @Test
  fun numbersAlwaysUseADot() {
    val previous = java.util.Locale.getDefault()
    try {
      java.util.Locale.setDefault(java.util.Locale.GERMANY)
      assertEquals("595.28", PdfWriter.num(595.28))
      assertEquals("12", PdfWriter.num(12.0))
      assertEquals("0.5", PdfWriter.num(0.5))
      assertEquals("0", PdfWriter.num(-0.001))
    } finally {
      java.util.Locale.setDefault(previous)
    }
  }

  @Test
  fun layoutKeepsProportionsAndCentres() {
    val fit = PageLayout.of(1000, 2000, PaperSize.FIT)
    assertEquals(841.89, fit.pageHeight, 0.01)
    assertEquals(420.945, fit.pageWidth, 0.01)

    val a4 = PageLayout.of(1000, 1000, PaperSize.A4)
    assertEquals(595.28, a4.width, 0.01)
    assertEquals((841.89 - 595.28) / 2, a4.y, 0.01)
    assertEquals(0.0, a4.x, 0.01)

    val letterLandscape = PageLayout.of(2200, 1700, PaperSize.LETTER)
    assertEquals(792.0, letterLandscape.pageWidth, 0.01)
    assertEquals(612.0, letterLandscape.pageHeight, 0.01)
    assertNotNull(letterLandscape)
  }
}
