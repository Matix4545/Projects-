package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.printedSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Cards scanned right up to their edges, with the bands and blocks that could pass for the edge of a sheet. */
@RunWith(AndroidJUnit4::class)
class CardCutTest {
  private val ink = Paint().apply { color = Color.rgb(30, 30, 38) }
  private val gray = Paint().apply { color = Color.rgb(150, 150, 165) }

  private fun card(w: Int = 1284, h: Int = 810, draw: Canvas.() -> Unit): Bitmap =
    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
      Canvas(it).apply { drawColor(Color.rgb(224, 230, 236)); draw() }
    }

  private fun Canvas.barcode(top: Float, bottom: Float, left: Float = 60f, right: Float = 1224f) {
    val random = java.util.Random(5)
    var x = left
    while (x < right) {
      val bar = 3f + random.nextInt(7)
      drawRect(x, top, x + bar, bottom, ink)
      x += bar + 3f + random.nextInt(7)
    }
  }

  private fun cards(w: Int = 1284, h: Int = 810) =
    mapOf(
      "stripe at the top" to card(w, h) { drawRect(0f, 70f, 1284f, 230f, ink); barcode(420f, 700f) },
      "stripe on the edge" to card(w, h) { drawRect(0f, 0f, 1284f, 150f, ink); barcode(420f, 700f) },
      "stripe in the middle" to card(w, h) { drawRect(0f, 330f, 1284f, 470f, ink) },
      "stripe at the foot" to card(w, h) { drawRect(0f, 600f, 1284f, 760f, ink) },
      "blocks" to card(w, h) { drawRect(76f, 100f, 420f, 420f, ink); for (i in 0..2) drawRect(76f, 480f + i * 76, 1208f, 518f + i * 76, gray) },
      "coloured half" to card(w, h) { drawRect(0f, 0f, 1284f, 330f, Paint().apply { color = Color.rgb(20, 80, 140) }); barcode(500f, 700f) },
      "coloured side" to card(w, h) { drawRect(0f, 0f, 420f, 810f, Paint().apply { color = Color.rgb(180, 60, 40) }) },
      "barcode" to card(w, h) { barcode(60f, 330f); barcode(560f, 720f, 60f, 700f) },
    )

  private fun cut(page: Bitmap) = PageMaker.auto(page, "p", crop = true, clean = false, maxSide = 4000)?.second?.outline

  private fun assertWhole(pages: Map<String, Bitmap>) {
    val cut = pages.mapNotNull { (name, page) -> cut(page)?.let { name to it.corners.map { c -> (c * 100).toInt() } } }
    assertTrue(cut.joinToString("\n"), cut.isEmpty())
  }

  @Test
  fun `a card that fills its picture is never cut at a stripe`() = assertWhole(cards())

  @Test
  fun `nor when the picture has another shape`() = assertWhole(cards(1284, 960))

  @Test
  fun `a page is never cut at what is printed on it`() {
    fun page(draw: Canvas.() -> Unit) = printedSheet().also { Canvas(it).draw() }
    assertWhole(
      mapOf(
        "band at the top" to page { drawRect(0f, 0f, 850f, 100f, ink) },
        "band below the top" to page { drawRect(0f, 30f, 850f, 100f, ink) },
        "band at the foot" to page { drawRect(0f, 1010f, 850f, 1080f, ink) },
        "photo" to page { drawRect(80f, 300f, 480f, 620f, ink) },
        "wide photo" to page { drawRect(0f, 300f, 850f, 700f, ink) },
        "gray box" to page { drawRect(60f, 700f, 790f, 1000f, gray) },
      )
    )
  }

  /** A card of [color] with some print, lying on a table of another. */
  private fun onTable(table: Int, color: Int, print: Int): Bitmap =
    Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).also {
      Canvas(it).apply {
        drawColor(table)
        drawRect(260f, 240f, 1340f, 921f, Paint().apply { this.color = color })
        for (i in 0..3) drawRect(340f, 340f + i * 80, 800f + i * 60, 366f + i * 80, Paint().apply { this.color = print })
      }
    }

  @Test
  fun `a card on a table is still cut out, dark or light`() {
    for ((table, card) in listOf(Color.rgb(70, 55, 45) to Color.rgb(230, 228, 222), Color.rgb(232, 230, 226) to Color.rgb(28, 30, 44))) {
      val outline = cut(onTable(table, card, Color.rgb(128, 128, 128)))
      assertNotNull(outline)
      assertEquals(260 / 1600f, outline!!.x(0), 0.01f)
      assertEquals(921 / 1200f, outline.y(2), 0.01f)
    }
  }
}
