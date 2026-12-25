package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageEnhancerTest {
  /**
   * A phone photo of a page: yellowed paper in the shadow of the phone on the left, grey ink,
   * turned [tilt] degrees clockwise, with the dark table showing in the top-left corner.
   */
  private fun photographedPage(tilt: Float, ink: Int = Color.rgb(80, 80, 80), w: Int = 1200, h: Int = 1600): Bitmap {
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paper = Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), 0f, Color.rgb(140, 132, 112), Color.rgb(238, 228, 200), Shader.TileMode.CLAMP) }
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paper)
    canvas.save()
    canvas.rotate(tilt, w / 2f, h / 2f)
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = ink
      textSize = 30f
    }
    var y = 260f
    while (y < h - 200) {
      canvas.drawText("Recibo de pago 0042  Total \$1,250.00  Folio 98765", 120f, y, text)
      y += 52f
    }
    canvas.restore()
    val table = Path().apply {
      moveTo(0f, 0f)
      lineTo(160f, 0f)
      lineTo(0f, 120f)
      close()
    }
    canvas.drawPath(table, Paint().apply { color = Color.rgb(35, 32, 30) })
    return bitmap
  }

  private fun lum(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

  private fun meanLum(b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
    var sum = 0L
    var n = 0
    for (y in y0 until y1) for (x in x0 until x1) {
      sum += lum(b.getPixel(x, y))
      n++
    }
    return (sum / n).toInt()
  }

  private fun minLum(b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
    var min = 255
    for (y in y0 until y1) for (x in x0 until x1) min = minOf(min, lum(b.getPixel(x, y)))
    return min
  }

  @Test
  fun shadowedYellowPaperBecomesWhiteAndInkStaysDark() {
    val photo = photographedPage(tilt = 0f)
    // Before: the shadowed side is a dull grey-brown.
    assertTrue(meanLum(photo, 20, 1450, 100, 1580) < 150)
    val clean = PageEnhancer.enhance(photo, onlyDocuments = true)
    assertNotNull("a page of text is a document", clean)
    clean!!
    assertEquals(photo.width, clean.width)
    assertEquals(photo.height, clean.height)
    // Blank paper, in the shadow and in the light, comes out white.
    assertTrue("shadow side white: ${meanLum(clean, 20, 1450, 100, 1580)}", meanLum(clean, 20, 1450, 100, 1580) > 240)
    assertTrue("light side white", meanLum(clean, 1100, 1450, 1180, 1580) > 240)
    // The writing is still there, and darker than before.
    assertTrue("ink kept", minLum(clean, 120, 230, 1100, 270) < minLum(photo, 120, 230, 1100, 270))
    assertTrue("ink dark", minLum(clean, 120, 230, 1100, 270) < 60)
    // The table showing in the corner is wiped.
    assertTrue("corner wiped: ${meanLum(clean, 2, 2, 40, 30)}", meanLum(clean, 2, 2, 40, 30) > 235)
  }

  @Test
  fun crookedPagesAreStraightened() {
    val photo = photographedPage(tilt = 2f)
    val found = PageEnhancer.analyze(photo, PageEnhancer.Options())
    assertEquals(2f, found.angle, 0.3f)
    val clean = PageEnhancer.enhance(photo)!!
    // Once straightened, there is nothing left to turn.
    assertEquals(0f, PageEnhancer.analyze(clean, PageEnhancer.Options()).angle, 0.3f)
    // A straight page is left as it is.
    assertEquals(0f, PageEnhancer.analyze(photographedPage(tilt = 0f), PageEnhancer.Options()).angle, 0f)
  }

  @Test
  fun fadedReceiptInkIsRecovered() {
    // Thermal paper a few years on: the print is only about 14% darker than the paper.
    val photo = photographedPage(tilt = 0f, ink = Color.argb(36, 0, 0, 0))
    assertTrue(minLum(photo, 600, 230, 860, 270) > 150)
    val strong = PageEnhancer.enhance(photo, PageEnhancer.Options(PageEnhancer.Look.GRAY, PageEnhancer.Strength.STRONG))!!
    assertTrue("faint print darkened: ${minLum(strong, 600, 230, 860, 270)}", minLum(strong, 600, 230, 860, 270) < 90)
    assertTrue("paper white", meanLum(strong, 1100, 1450, 1180, 1580) > 235)
    // Black and white means no colour cast is left.
    val c = strong.getPixel(700, 250)
    assertEquals(Color.red(c), Color.blue(c))
  }

  @Test
  fun halfFadedInkGetsAsDarkAsNearlyGoneInk() {
    val strong = PageEnhancer.Options(PageEnhancer.Look.GRAY, PageEnhancer.Strength.STRONG)
    // From print you can read easily to print you can barely see.
    for (alpha in listOf(110, 90, 75, 60, 48, 36)) {
      val out = PageEnhancer.enhance(photographedPage(tilt = 0f, ink = Color.argb(alpha, 0, 0, 0)), strong)!!
      val darkest = minLum(out, 600, 230, 860, 270)
      assertTrue("ink $alpha came out $darkest", darkest < 90)
      assertTrue("paper white with ink $alpha", meanLum(out, 1100, 1450, 1180, 1580) > 235)
    }
  }

  @Test
  fun photosThatAreNotPaperAreLeftAlone() {
    val random = Random(7)
    val photo = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(photo)
    val paint = Paint()
    for (y in 0 until 1200 step 60) for (x in 0 until 900 step 60) {
      paint.color = Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
      canvas.drawRect(x.toFloat(), y.toFloat(), x + 60f, y + 60f, paint)
    }
    assertFalse(PageEnhancer.analyze(photo, PageEnhancer.Options()).document)
    assertNull(PageEnhancer.enhance(photo, onlyDocuments = true))
  }
}
