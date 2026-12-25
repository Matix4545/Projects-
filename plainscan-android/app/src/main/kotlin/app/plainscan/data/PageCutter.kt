package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Cuts the sheet out of a photo along its outline and lays it flat: right angles, straight sides. */
object PageCutter {
  /** The part of [page] inside [outline] as a flat page, no larger than [maxSide]. */
  fun cut(page: Bitmap, outline: PageOutline, maxSide: Int): Bitmap {
    val (w, h) = size(outline, page.width, page.height)
    val scale = min(1f, maxSide / max(w, h))
    val width = max(1, (w * scale).roundToInt())
    val height = max(1, (h * scale).roundToInt())
    return draw(page, mesh(outline, page.width, page.height), COLUMNS, ROWS, width, height)
  }

  /**
   * How big the sheet is once flat, in pixels of a [width] × [height] photo: big enough to keep
   * all the detail, in the sheet's own proportions. What comes out close to a standard size is
   * one.
   */
  internal fun size(outline: PageOutline, width: Int, height: Int): Pair<Float, Float> {
    fun side(a: Int, b: Int) = hypot((outline.x(a) - outline.x(b)) * width, (outline.y(a) - outline.y(b)) * height)
    val w = max(side(0, 1), side(3, 2))
    val h = max(side(0, 3), side(1, 2))
    val toPhoto = FloatArray(9).also { squareTo(outline, width.toFloat(), height.toFloat()).getValues(it) }
    // A sheet seen straight on, or part of one picked by hand, already has its proportions.
    if (abs(toPhoto[Matrix.MPERSP_0]) + abs(toPhoto[Matrix.MPERSP_1]) < SEEN_AT_AN_ANGLE) return w to h
    val ratio = proportions(toPhoto, width, height)
    val lying = if (ratio < 1) 1 / ratio else ratio
    val standard = STANDARD_RATIOS.minBy { abs(it / lying - 1) }
    val shape = if (abs(standard / lying - 1) > NEAR_STANDARD) lying else standard
    val tall = if (ratio < 1) 1 / shape else shape
    return max(w, h / tall).let { it to it * tall }
  }

  /**
   * Height over width of the flat sheet that [toPhoto] shows as it is in the photo. A sheet
   * tilted away looks shorter than it is, by how much depends on the lens; phones see about the
   * same angle with their main camera, so that is what is taken for granted.
   */
  private fun proportions(toPhoto: FloatArray, width: Int, height: Int): Float {
    val focal = LENS * max(width, height)
    fun length(column: Int): Float {
      val z = toPhoto[6 + column]
      return hypot(hypot(toPhoto[column] - z * width / 2, toPhoto[3 + column] - z * height / 2) / focal, z)
    }
    return length(1) / length(0)
  }

  /** From a square of side 1 to the outline's corners in a [w] × [h] photo. */
  private fun squareTo(outline: PageOutline, w: Float, h: Float): Matrix {
    val corners = FloatArray(8) { outline.corners[it] * if (it % 2 == 0) w else h }
    return Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f), 0, corners, 0, 4) }
  }

  /** Where in the photo each point of an even grid over the flat page comes from: x, y, x, y… */
  internal fun mesh(outline: PageOutline, width: Int, height: Int): FloatArray {
    val w = width.toFloat()
    val h = height.toFloat()
    val corners = FloatArray(8) { outline.corners[it] * if (it % 2 == 0) w else h }
    val points = FloatArray((COLUMNS + 1) * (ROWS + 1) * 2)
    var n = 0
    for (row in 0..ROWS) {
      for (col in 0..COLUMNS) {
        points[n++] = col / COLUMNS.toFloat()
        points[n++] = row / ROWS.toFloat()
      }
    }
    squareTo(outline, w, h).mapPoints(points)
    if (outline.bends.all { it == 0f }) return points

    // Where each side strays from the straight line, the inside follows, less and less.
    val straight = points.copyOf()
    fun at(col: Int, row: Int) = (row * (COLUMNS + 1) + col) * 2
    fun stray(side: Int, col: Int, row: Int): Pair<Float, Float> {
      val i = at(col, row)
      val j = (side + 1) % 4
      val dx = corners[j * 2] - corners[side * 2]
      val dy = corners[j * 2 + 1] - corners[side * 2 + 1]
      val t = ((straight[i] - corners[side * 2]) * dx + (straight[i + 1] - corners[side * 2 + 1]) * dy) / max(1f, dx * dx + dy * dy)
      val (x, y) = outline.along(side, t.coerceIn(0f, 1f), w, h)
      return x - straight[i] to y - straight[i + 1]
    }
    for (row in 0..ROWS) {
      val v = row / ROWS.toFloat()
      val right = stray(1, COLUMNS, row)
      val left = stray(3, 0, row)
      for (col in 0..COLUMNS) {
        val u = col / COLUMNS.toFloat()
        val top = stray(0, col, 0)
        val bottom = stray(2, col, ROWS)
        val i = at(col, row)
        points[i] += (1 - v) * top.first + v * bottom.first + (1 - u) * left.first + u * right.first
        points[i + 1] += (1 - v) * top.second + v * bottom.second + (1 - u) * left.second + u * right.second
      }
    }
    return points
  }

  /** A [width] × [height] picture whose even grid of [columns] × [rows] cells is filled from [from] in [page]. */
  internal fun draw(page: Bitmap, from: FloatArray, columns: Int, rows: Int, width: Int, height: Int): Bitmap {
    val to = FloatArray(from.size)
    var n = 0
    for (row in 0..rows) {
      for (col in 0..columns) {
        to[n++] = width * col / columns.toFloat()
        to[n++] = height * row / rows.toFloat()
      }
    }
    val corners = ShortArray(columns * rows * 6)
    n = 0
    for (row in 0 until rows) {
      for (col in 0 until columns) {
        val a = row * (columns + 1) + col
        val c = a + columns + 1
        for (v in intArrayOf(a, a + 1, c, a + 1, c + 1, c)) corners[n++] = v.toShort()
      }
    }
    // A flat page much smaller than it was in the photo would turn fine print to speckle.
    val covered = hypot(from[columns * 2] - from[0], from[columns * 2 + 1] - from[1]) / width
    val source =
      if (covered < 1.6f) page
      else Images.shrink(page, max(1, (page.width / covered).roundToInt()), max(1, (page.height / covered).roundToInt()))
    val texture = if (source === page) from else FloatArray(from.size) { from[it] * if (it % 2 == 0) source.width / page.width.toFloat() else source.height / page.height.toFloat() }
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(Color.WHITE)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    paint.shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    canvas.drawVertices(Canvas.VertexMode.TRIANGLES, to.size, to, 0, texture, 0, null, 0, corners, 0, corners.size, paint)
    if (source !== page) source.recycle()
    return out
  }

  private const val COLUMNS = 24
  private const val ROWS = 32
  /** Letter, A4, legal ("oficio") and ID cards. */
  private val STANDARD_RATIOS = floatArrayOf(11 / 8.5f, 297 / 210f, 13.4f / 8.5f, 14 / 8.5f)
  private const val NEAR_STANDARD = 0.05f
  private const val SEEN_AT_AN_ANGLE = 0.03f
  /** Focal length over the long side of the photo: about 26 mm on a 36 mm frame. */
  private const val LENS = 0.75f
}
