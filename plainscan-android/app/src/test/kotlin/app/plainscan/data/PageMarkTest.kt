package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageMarkTest {
  private val paper = Color.rgb(240, 232, 210)

  /** Cream paper with a bar of black print and a coffee stain. */
  private fun page(): Bitmap {
    val bitmap = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(paper)
    canvas.drawRect(100f, 100f, 500f, 130f, Paint().apply { color = Color.BLACK })
    canvas.drawCircle(300f, 500f, 60f, Paint().apply { color = Color.rgb(140, 90, 40) })
    return bitmap
  }

  private fun near(expected: Int, actual: Int, slack: Int = 6) {
    val far = listOf(Color.red(expected) - Color.red(actual), Color.green(expected) - Color.green(actual), Color.blue(expected) - Color.blue(actual))
    assertTrue("expected ${Integer.toHexString(expected)}, was ${Integer.toHexString(actual)}", far.all { kotlin.math.abs(it) <= slack })
  }

  @Test
  fun highlighterKeepsPrintBlack() {
    val page = page()
    val yellow = 0xFFFFE94A.toInt()
    PageMarks.draw(Canvas(page), listOf(PageMark.Line(listOf(MarkPoint(0.1f, 0.144f), MarkPoint(0.9f, 0.144f)), yellow, 0.1f, true)), 600f, 800f)
    assertEquals(Color.BLACK, page.getPixel(300, 115))
    val lit = page.getPixel(300, 95)
    assertTrue("the paper beside it is yellow", Color.blue(lit) < 90 && Color.red(lit) > 220)
    assertEquals(paper, page.getPixel(300, 300))
  }

  @Test
  fun erasingAStainLeavesPaper() {
    val page = page()
    val patch = PageMarks.patchFor(page, RectF(0.38f, 0.53f, 0.62f, 0.72f))
    PageMarks.draw(Canvas(page), listOf(patch), 600f, 800f)
    near(paper, page.getPixel(300, 500))
    near(paper, page.getPixel(345, 520))
    assertEquals(Color.BLACK, page.getPixel(300, 115))
  }

  @Test
  fun textAndCoversLandWhereTheyArePut() {
    val page = page()
    val label = PageMark.Label("PAGADO", MarkPoint(0.2f, 0.4f), 0.06f, Color.RED)
    PageMarks.draw(Canvas(page), listOf(label, PageMark.Cover(RectF(0f, 0f, 1f, 0.2f))), 600f, 800f)
    assertEquals(Color.BLACK, page.getPixel(20, 20))
    val box = PageMarks.bounds(label, 800f / 600f)
    val red = (box.top * 800).toInt()..(box.bottom * 800).toInt()
    var found = 0
    for (y in red) for (x in (box.left * 600).toInt()..(box.right * 600).toInt()) if (Color.red(page.getPixel(x, y)) > 200 && Color.green(page.getPixel(x, y)) < 60) found++
    assertTrue("found $found red pixels", found > 200)
  }
}
