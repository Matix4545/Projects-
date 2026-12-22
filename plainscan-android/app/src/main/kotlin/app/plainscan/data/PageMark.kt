package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A point on a page, as fractions of its width and height. */
data class MarkPoint(val x: Float, val y: Float)

/**
 * Something drawn on a page in the editor. Places and sizes are fractions of the page (sizes,
 * of its width), so the same marks fit the preview on screen and the full-size page.
 */
sealed interface PageMark {
  /** A line drawn with a finger; see-through and wide when it is a [highlighter]. */
  data class Line(val points: List<MarkPoint>, val color: Int, val width: Float, val highlighter: Boolean) : PageMark

  /** Typed text, with its left end and baseline at [at]. */
  data class Label(val text: String, val at: MarkPoint, val size: Float, val color: Int) : PageMark

  /** A solid black box over something private. */
  data class Cover(val area: RectF) : PageMark

  /**
   * Paper over a stain or a scribble: the paper's own colour beside each corner of [area]
   * (top left, top right, bottom left, bottom right), blended across it.
   */
  data class Patch(val area: RectF, val corners: List<Int>) : PageMark
}

/** Draws [PageMark]s, the same way on screen and on the saved page. */
object PageMarks {
  fun draw(canvas: Canvas, marks: List<PageMark>, width: Float, height: Float) {
    for (mark in marks) {
      when (mark) {
        is PageMark.Line -> line(canvas, mark, width, height)
        is PageMark.Label -> label(canvas, mark, width, height)
        is PageMark.Cover -> canvas.drawRect(scaled(mark.area, width, height), Paint().apply { color = Color.BLACK })
        is PageMark.Patch -> patch(canvas, mark, width, height)
      }
    }
  }

  /** Where [label] is drawn, as fractions of the page, for finding it under a finger. */
  fun bounds(label: PageMark.Label, aspect: Float): RectF {
    val paint = labelPaint(label, 1000f)
    val w = label.text.lines().maxOf { paint.measureText(it) } / 1000f
    val line = label.size * LINE_HEIGHT / aspect
    val top = label.at.y - label.size / aspect
    return RectF(label.at.x, top, label.at.x + w, top + line * label.text.lines().size)
  }

  /** A patch for [area] of [page], matching the paper around it. */
  fun patchFor(page: Bitmap, area: RectF): PageMark.Patch {
    val w = page.width
    val h = page.height
    val reach = max(4, (min(w, h) * 0.012f).roundToInt())
    fun near(x: Float, y: Float): Int {
      val cx = (x * w).roundToInt().coerceIn(0, w - 1)
      val cy = (y * h).roundToInt().coerceIn(0, h - 1)
      return paperColor(page, cx - reach, cy - reach, cx + reach, cy + reach)
    }
    return PageMark.Patch(
      RectF(area),
      listOf(near(area.left, area.top), near(area.right, area.top), near(area.left, area.bottom), near(area.right, area.bottom)),
    )
  }

  /** The colour of the paper in a small square: its brighter pixels, so nearby ink doesn't count. */
  private fun paperColor(page: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Int {
    val l = left.coerceIn(0, page.width - 1)
    val t = top.coerceIn(0, page.height - 1)
    val r = right.coerceIn(l, page.width - 1)
    val b = bottom.coerceIn(t, page.height - 1)
    val pixels = IntArray((r - l + 1) * (b - t + 1))
    page.getPixels(pixels, 0, r - l + 1, l, t, r - l + 1, b - t + 1)
    val sorted = pixels.sortedBy { Color.red(it) * 3 + Color.green(it) * 6 + Color.blue(it) }
    val bright = sorted.subList(sorted.size * 6 / 10, max(sorted.size * 9 / 10, sorted.size * 6 / 10 + 1))
    fun mean(channel: (Int) -> Int) = bright.sumOf(channel) / bright.size
    return Color.rgb(mean(Color::red), mean(Color::green), mean(Color::blue))
  }

  private fun line(canvas: Canvas, mark: PageMark.Line, width: Float, height: Float) {
    val first = mark.points.firstOrNull() ?: return
    val path = Path()
    path.moveTo(first.x * width, first.y * height)
    if (mark.points.size == 1) path.lineTo(first.x * width + 0.1f, first.y * height)
    for (i in 1 until mark.points.size) {
      val a = mark.points[i - 1]
      val b = mark.points[i]
      path.quadTo(a.x * width, a.y * height, (a.x + b.x) / 2 * width, (a.y + b.y) / 2 * height)
    }
    mark.points.last().let { path.lineTo(it.x * width, it.y * height) }
    canvas.drawPath(
      path,
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = mark.width * width
        strokeCap = if (mark.highlighter) Paint.Cap.SQUARE else Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = mark.color
        // Like a real highlighter: the ink underneath stays as dark as it was.
        if (mark.highlighter) xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
      },
    )
  }

  private fun label(canvas: Canvas, mark: PageMark.Label, width: Float, height: Float) {
    val paint = labelPaint(mark, width)
    mark.text.lines().forEachIndexed { i, line ->
      canvas.drawText(line, mark.at.x * width, mark.at.y * height + i * mark.size * LINE_HEIGHT * width, paint)
    }
  }

  private fun labelPaint(mark: PageMark.Label, width: Float) =
    Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
      color = mark.color
      textSize = mark.size * width
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

  private fun patch(canvas: Canvas, mark: PageMark.Patch, width: Float, height: Float) {
    val (tl, tr, bl, br) = mark.corners
    val n = 16
    val pixels = IntArray(n * n)
    for (y in 0 until n) {
      for (x in 0 until n) {
        val u = x / (n - 1f)
        val v = y / (n - 1f)
        fun mix(channel: (Int) -> Int) =
          ((channel(tl) * (1 - u) + channel(tr) * u) * (1 - v) + (channel(bl) * (1 - u) + channel(br) * u) * v).roundToInt()
        pixels[y * n + x] = Color.rgb(mix(Color::red), mix(Color::green), mix(Color::blue))
      }
    }
    val colors = Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888)
    canvas.drawBitmap(colors, null, scaled(mark.area, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
  }

  private fun scaled(area: RectF, width: Float, height: Float) =
    RectF(area.left * width, area.top * height, area.right * width, area.bottom * height)

  private const val LINE_HEIGHT = 1.25f
}
