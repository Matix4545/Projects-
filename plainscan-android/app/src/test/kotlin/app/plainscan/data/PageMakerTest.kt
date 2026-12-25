package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.SHEET_CORNERS
import app.plainscan.photoOfSheet
import app.plainscan.printedSheet
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** From a photo to a flat, straight page. */
@RunWith(AndroidJUnit4::class)
class PageMakerTest {
  /** How each corner strays from where the sheet really is, as a share of the photo's height. */
  private fun strays(outline: PageOutline) =
    List(8) { (outline.corners[it] - SHEET_CORNERS[it] / (if (it % 2 == 0) 1200f else 1600f)).let { d -> if (d < 0) -d else d } }

  @Test
  fun findsTheSheetOnTheTable() {
    val outline = PageFinder.find(photoOfSheet())!!
    assertTrue("$outline", strays(outline).all { it < 0.006f })
    // The same photo at half the size, and as a JPEG.
    val photo = photoOfSheet()
    val jpeg = ByteArrayOutputStream().also { Bitmap.createScaledBitmap(photo, 600, 800, true).compress(Bitmap.CompressFormat.JPEG, 70, it) }
    val small = BitmapFactory.decodeByteArray(jpeg.toByteArray(), 0, jpeg.size())
    assertTrue(strays(PageFinder.find(small)!!).all { it < 0.01f })
  }

  @Test
  fun leavesAPageThatFillsThePictureAlone() {
    assertNull(PageFinder.find(printedSheet()))
    assertNull(PageMaker.auto(printedSheet(), "p", crop = true, clean = false, maxSide = 4000))
    assertNull(PageFinder.find(Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }))
  }

  @Test
  fun laysTheSheetFlat() {
    val photo = photoOfSheet()
    val flat = PageCutter.cut(photo, PageOutline(FloatArray(8) { SHEET_CORNERS[it] / (if (it % 2 == 0) 1200f else 1600f) }), 4000)
    assertEquals(11 / 8.5, flat.height.toDouble() / flat.width, 0.01)
    // Paper right up to the corners, and the lines of print where they were on the sheet.
    val sheet = printedSheet()
    for (x in listOf(0.01f, 0.99f)) for (y in listOf(0.01f, 0.99f)) assertTrue(Color.red(at(flat, x, y)) > 200)
    var same = 0
    var all = 0
    for (row in 1 until 100) {
      for (col in 1 until 60) {
        val x = col / 60f
        val y = row / 100f
        all++
        if ((ink(flat, x, y) > 0.25f) == (ink(sheet, x, y) > 0.25f)) same++
      }
    }
    assertTrue("$same of $all", same > all * 0.93)
    // Never more pixels than asked for.
    assertEquals(500, PageCutter.cut(photo, PageOutline.WHOLE, 500).height)
  }

  @Test
  fun givesTheSheetItsOwnProportions() {
    fun ratio(outline: PageOutline, w: Int, h: Int) = PageCutter.size(outline, w, h).let { it.second / it.first }
    // Seen at an angle a letter page looks almost square; its sides alone would say 1.09.
    assertEquals(11 / 8.5f, ratio(PageFinder.find(photoOfSheet())!!, 1200, 1600), 0.001f)
    // Part of a page picked by hand keeps its shape exactly, near a standard one or not.
    assertEquals(0.6f, ratio(PageOutline(floatArrayOf(0f, 0f, 1f, 0f, 1f, .5f, 0f, .5f)), 1000, 1200), 0.0001f)
  }

  private fun at(b: Bitmap, x: Float, y: Float) = b.getPixel((x * b.width).toInt(), (y * b.height).toInt())

  /** The share of dark pixels in a small square around a point. */
  private fun ink(b: Bitmap, x: Float, y: Float): Float {
    val r = b.width / 170
    val cx = (x * b.width).toInt()
    val cy = (y * b.height).toInt()
    var dark = 0
    var all = 0
    for (dy in -r..r) {
      for (dx in -r..r) {
        val p = b.getPixel((cx + dx).coerceIn(0, b.width - 1), (cy + dy).coerceIn(0, b.height - 1))
        all++
        if (Color.red(p) < 150) dark++
      }
    }
    return dark / all.toFloat()
  }

  @Test
  fun straightensLinesBentByAFold() {
    // Each line dips 18 pixels in the middle, about the height of the print.
    val bent = printedSheet { x -> 18f * sin(x * PI.toFloat()) }
    val flat = PageFlattener.flatten(bent)
    assertNotNull(flat)
    assertTrue("before ${dip(bent)}", dip(bent) >= 11)
    assertTrue("after ${dip(flat!!)}", dip(flat) < 4)
    assertEquals(bent.width to bent.height, flat.width to flat.height)
    // Straight lines, a blank page and one with hardly any print are left as they are.
    assertNull(PageFlattener.flatten(printedSheet()))
    assertNull(PageFlattener.flatten(printedSheet(lines = 1)))
    assertNull(PageFlattener.flatten(printedSheet(lines = 0)))
  }

  /** How much lower the fifth line is in the middle of the page than near its start. */
  private fun dip(page: Bitmap): Int {
    fun top(from: Int): Int {
      for (y in 320 until 400) for (x in from until from + 40) if (Color.red(page.getPixel(x, y)) < 110) return y
      return -1
    }
    return top(410) - top(90)
  }

  @Test
  fun saysWhatWasDone() {
    val (page, source) = PageMaker.auto(photoOfSheet(), "foto.jpg", crop = true, clean = true, maxSide = 4000)!!
    assertNotNull(source.outline)
    assertTrue(source.straighten)
    assertEquals(PageEnhancer.Options(), source.look)
    // Doing what it says gives the same page again.
    assertTrue(PageMaker.make(photoOfSheet(), source, 4000).sameAs(page))
    // With the crop off only the colours change.
    val clean = PageMaker.auto(printedSheet(), "foto.jpg", crop = false, clean = true, maxSide = 4000)!!.second
    assertEquals(PageSource("foto.jpg", look = PageEnhancer.Options()), clean)
    assertFalse(clean.untouched)
  }

  @Test
  fun anOutlineTurnsWithItsPhoto() {
    val photo = photoOfSheet()
    val outline = PageFinder.find(photo)!!
    val turned = outline.turned()
    val found = PageFinder.find(Images.rotate(photo, 90f))!!
    for (i in 0 until 8) assertEquals(found.corners[i], turned.corners[i], 0.006f)
    val round = turned.turned().turned().turned()
    for (i in 0 until 8) assertEquals(outline.corners[i], round.corners[i], 1e-5f)
  }

  @Test
  fun movingACornerStraightensTheSidesThatMeetThere() {
    val curved = PageOutline(PageOutline.WHOLE.corners, floatArrayOf(.02f, 0f, .03f, .01f, .04f, 0f, .05f, 0f))
    val moved = curved.withCorner(1, 0.9f, 0.1f)
    assertEquals(listOf(0f, 0f, 0f, 0f, .04f, 0f, .05f, 0f), moved.bends.toList())
    assertEquals(0.9f, moved.x(1), 0f)
    assertTrue(moved.usable)
    // A corner dragged across the sheet would turn it inside out.
    assertFalse(PageOutline.WHOLE.withCorner(0, 0.9f, 0.95f).usable)
  }
}
