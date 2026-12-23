package app.plainscan.data

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Straightens the lines of a page that was folded or curled when its photo was taken. Looks at
 * which way the lines of text and the ruled lines run in each part of the page, works out the
 * smooth shape that explains them, and undoes it; then does the same with margins and vertical
 * lines. Pages without enough lines, or whose lines are
 * already straight, are left alone.
 */
object PageFlattener {
  /** [page] with its lines straight, or null when there is nothing to straighten. */
  fun flatten(page: Bitmap): Bitmap? {
    val scale = min(1f, LOOK_SIDE.toFloat() / max(page.width, page.height))
    val small = Images.shrink(page, max(1, (page.width * scale).roundToInt()), max(1, (page.height * scale).roundToInt()))
    val w = small.width
    val h = small.height
    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    if (small !== page) small.recycle()
    val bend = bend(px, w, h) ?: return null
    return PageCutter.draw(page, bend.mesh(page.width, page.height), COLUMNS, ROWS, page.width, page.height)
  }

  /** What to undo: how the rows of the page are bent and, once those are level, its columns. */
  internal class Bend(private val rows: Shape?, private val columns: Shape?) {
    /** Where each point of an even grid over the flat page comes from: x, y, x, y… */
    fun mesh(width: Int, height: Int): FloatArray {
      val points = FloatArray((COLUMNS + 1) * (ROWS + 1) * 2)
      var n = 0
      for (row in 0..ROWS) {
        for (col in 0..COLUMNS) {
          var x = 2.0 * col / COLUMNS - 1
          val y = 2.0 * row / ROWS - 1
          if (columns != null) x = (x + 2 * columns.shift(y, x, height) / width).coerceIn(-1.0, 1.0)
          val down = rows?.shift(x, y, width) ?: 0.0
          points[n++] = ((x + 1) / 2 * width).toFloat()
          points[n++] = ((y + 1) / 2 * height + down).toFloat().coerceIn(0f, height.toFloat())
        }
      }
      return points
    }
  }

  internal fun bend(px: IntArray, w: Int, h: Int): Bend? {
    val rows = shape(px, w, h)
    val level =
      if (rows == null) px
      else IntArray(px.size) { i ->
        val x = i % w
        val y = i / w
        val from = (y + rows.shift(2.0 * x / w - 1, 2.0 * y / h - 1, w)).roundToInt().coerceIn(0, h - 1)
        px[from * w + x]
      }
    // The page on its side: its columns are now rows.
    val columns = shape(IntArray(px.size) { level[(it % h) * w + it / h] }, h, w)
    return if (rows == null && columns == null) null else Bend(rows, columns)
  }

  /** How far up or down each point of the page was moved by the bend, as a share of its height. */
  internal class Shape(private val a: DoubleArray, private val aspect: Double) {
    /** The slope (dy/dx, in pixels) that lines have at ([x], [y]), both from -1 to 1. */
    fun slope(x: Double, y: Double): Double {
      var s = 0.0
      for (n in TERMS.indices) s += a[n] * slopeTerm(n, x, y)
      return s
    }

    /** The displacement in pixels of a page [width] pixels wide. */
    fun shift(x: Double, y: Double, width: Int): Double {
      var s = 0.0
      for (n in TERMS.indices) {
        val (i, j) = TERMS[n]
        // Rows stay, on average, at the height they had.
        val mean = if (i % 2 == 0) 1.0 / (i + 1) else 0.0
        s += a[n] * (x.pow(i) - mean) * y.pow(j)
      }
      return s * width / 2
    }

    /** The most any point moves, as a share of the page's height. */
    val most: Double
      get() {
        var m = 0.0
        for (r in -8..8) for (c in -8..8) m = max(m, abs(shift(c / 8.0, r / 8.0, 2000)) / (2000 * aspect))
        return m
      }
  }

  private class Block(val x: Double, val y: Double, val slope: Double, val say: Double)

  internal fun shape(px: IntArray, w: Int, h: Int): Shape? {
    if (min(w, h) < 200) return null
    val marks = marks(px, w, h)
    val blocks = mutableListOf<Block>()
    val bw = w / 4
    val bh = max(60, h / 9)
    for (r in 0 until BLOCK_ROWS) {
      for (c in 0 until BLOCK_COLUMNS) {
        val x0 = (w - bw) * c / (BLOCK_COLUMNS - 1)
        val y0 = (h - bh) * r / (BLOCK_ROWS - 1)
        slopeIn(marks, w, x0, y0, bw, bh)?.let { (slope, say) ->
          blocks += Block(2.0 * (x0 + bw / 2) / w - 1, 2.0 * (y0 + bh / 2) / h - 1, slope, say)
        }
      }
    }
    if (blocks.size < MIN_BLOCKS) return null
    val shape = fit(blocks, h.toDouble() / w) ?: return null
    if (shape.most < WORTH_IT || shape.most > TOO_MUCH) return null
    // The proof: with the bend undone, the rows of the page stand out more.
    val before = rows(marks, w, h, null)
    val after = rows(marks, w, h, shape)
    return shape.takeIf { after > before * MUST_IMPROVE }
  }

  /** Where there is ink: the list of rows with a mark for each column, as packed positions. */
  private fun marks(px: IntArray, w: Int, h: Int): Array<IntArray> {
    val gray = IntArray(w * h) { ((px[it] shr 16 and 255) * 3 + (px[it] shr 8 and 255) * 6 + (px[it] and 255)) / 10 }
    // The paper around each point: the mean of a square, from running sums.
    val sums = LongArray((w + 1) * (h + 1))
    for (y in 0 until h) {
      var row = 0L
      for (x in 0 until w) {
        row += gray[y * w + x]
        sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + row
      }
    }
    val r = max(6, max(w, h) / 70)
    val found = IntArray(h)
    return Array(w) { x ->
      var n = 0
      for (y in 0 until h) {
        val x0 = max(0, x - r)
        val x1 = min(w, x + r + 1)
        val y0 = max(0, y - r)
        val y1 = min(h, y + r + 1)
        val mean = (sums[y1 * (w + 1) + x1] - sums[y0 * (w + 1) + x1] - sums[y1 * (w + 1) + x0] + sums[y0 * (w + 1) + x0]) / ((x1 - x0) * (y1 - y0))
        if (gray[y * w + x] < mean * 0.84) found[n++] = y
      }
      found.copyOf(n)
    }
  }

  /** The slope the lines in a block have, and how sure that is; null if there are no lines. */
  private fun slopeIn(marks: Array<IntArray>, w: Int, x0: Int, y0: Int, bw: Int, bh: Int): Pair<Double, Double>? {
    val xs = IntArray(bw * bh / 2)
    val ys = IntArray(bw * bh / 2)
    var n = 0
    for (x in x0 until min(w, x0 + bw)) {
      for (y in marks[x]) {
        if (y < y0 || y >= y0 + bh || n == xs.size) continue
        xs[n] = x - x0 - bw / 2
        ys[n] = y - y0
        n++
      }
    }
    if (n < bw * bh / 100 || n == xs.size) return null
    val pad = (bw * MAX_SLOPE).roundToInt() + 2
    val profile = FloatArray(bh + 2 * pad)
    fun sharpness(slope: Double): Double {
      profile.fill(0f)
      for (k in 0 until n) {
        val at = ys[k] - slope * xs[k] + pad
        val i = at.toInt()
        val f = (at - i).toFloat()
        profile[i] += 1 - f
        profile[i + 1] += f
      }
      return contrast(profile)
    }
    var best = 0.0
    var most = 0.0
    var sum = 0.0
    val steps = (MAX_SLOPE / COARSE_STEP).toInt()
    for (k in -steps..steps) {
      val v = sharpness(k * COARSE_STEP)
      sum += v
      if (v > most) {
        most = v
        best = k * COARSE_STEP
      }
    }
    val clear = most / (sum / (2 * steps + 1))
    if (clear < CLEAR_LINES || abs(best) > MAX_SLOPE - COARSE_STEP * 1.5) return null
    var fine = best
    for (k in -4..4) {
      val slope = best + k * COARSE_STEP / 5
      val v = sharpness(slope)
      if (v > most) {
        most = v
        fine = slope
      }
    }
    return fine to min(3.0, clear - 1)
  }

  /** The smoothest shape that has the slopes seen in [blocks]; those that don't fit in count less and less. */
  private fun fit(blocks: List<Block>, aspect: Double): Shape? {
    val count = TERMS.size
    val say = DoubleArray(blocks.size) { blocks[it].say }
    var shape: Shape? = null
    repeat(8) {
      val m = Array(count) { DoubleArray(count + 1) }
      var total = 0.0
      for ((k, b) in blocks.withIndex()) {
        total += say[k]
        val t = DoubleArray(count) { slopeTerm(it, b.x, b.y) }
        for (i in 0 until count) {
          for (j in 0 until count) m[i][j] += say[k] * t[i] * t[j]
          m[i][count] += say[k] * t[i] * b.slope
        }
      }
      for (i in 0 until count) {
        val (px, py) = TERMS[i]
        m[i][i] += total * STIFFNESS * (px - 1 + py).toDouble().pow(2) + 1e-9
      }
      val a = solve(m) ?: return null
      val now = Shape(a, aspect)
      for ((k, b) in blocks.withIndex()) {
        val off = (now.slope(b.x, b.y) - b.slope) / OUTLIER
        say[k] = b.say / (1 + off * off).pow(2)
      }
      shape = now
    }
    val fits = blocks.count { abs(shape!!.slope(it.x, it.y) - it.slope) < OUTLIER * 1.5 }
    return shape.takeIf { fits >= blocks.size * MOST_FIT }
  }

  /** Term n of the slope: the derivative along x of x^i · y^j. */
  private fun slopeTerm(n: Int, x: Double, y: Double): Double {
    val (i, j) = TERMS[n]
    return i * x.pow(i - 1) * y.pow(j)
  }

  private fun solve(m: Array<DoubleArray>): DoubleArray? {
    val n = m.size
    for (c in 0 until n) {
      val p = (c until n).maxBy { abs(m[it][c]) }
      if (abs(m[p][c]) < 1e-12) return null
      val t = m[c]
      m[c] = m[p]
      m[p] = t
      for (r in 0 until n) {
        if (r == c) continue
        val f = m[r][c] / m[c][c]
        for (k in c..n) m[r][k] -= f * m[c][k]
      }
    }
    return DoubleArray(n) { m[it][n] / m[it][it] }
  }

  /** How much the rows of the page stand out, once [shape] is undone. */
  private fun rows(marks: Array<IntArray>, w: Int, h: Int, shape: Shape?): Double {
    val pad = h / 8
    val profile = FloatArray(h + 2 * pad + 2)
    for (x in 0 until w step 2) {
      for (y in marks[x]) {
        val at = y + pad - (shape?.shift(2.0 * x / w - 1, 2.0 * y / h - 1, w) ?: 0.0)
        val i = at.toInt()
        if (i < 0 || i + 1 >= profile.size) continue
        val f = (at - i).toFloat()
        profile[i] += 1 - f
        profile[i + 1] += f
      }
    }
    return contrast(profile)
  }

  /**
   * How much a profile goes up and down. Over three steps, not one: marks that fall between two
   * rows are shared out, and that alone would make exactly level lines look the sharpest.
   */
  private fun contrast(profile: FloatArray): Double {
    var s = 0.0
    for (i in 3 until profile.size) {
      val d = profile[i] + profile[i - 1] - profile[i - 2] - profile[i - 3]
      s += (d * d).toDouble()
    }
    return s
  }

  /** Powers of x and y: tilt, fan, and up to an S across the page that changes on the way down. */
  private val TERMS =
    listOf(1 to 0, 1 to 1, 1 to 2, 1 to 3, 1 to 4, 2 to 0, 2 to 1, 2 to 2, 2 to 3, 3 to 0, 3 to 1, 3 to 2, 4 to 0, 4 to 1)

  private const val LOOK_SIDE = 1100
  private const val BLOCK_COLUMNS = 8
  private const val BLOCK_ROWS = 17
  private const val COLUMNS = 24
  private const val ROWS = 40
  private const val MIN_BLOCKS = 14
  private const val MAX_SLOPE = 0.09
  private const val COARSE_STEP = 0.005
  private const val CLEAR_LINES = 1.35
  private const val STIFFNESS = 0.0008
  private const val OUTLIER = 0.012
  private const val MOST_FIT = 0.6
  /** Between about a third of a line of text and more than any fold does. */
  private const val WORTH_IT = 0.0025
  private const val TOO_MUCH = 0.09
  private const val MUST_IMPROVE = 1.08
}
