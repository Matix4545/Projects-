package app.plainscan.data

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The outline of a sheet in a photo: its [corners] as fractions of the photo's width and height,
 * clockwise from the top left (x0, y0, x1, y1…), and how its four sides [bends], if they aren't
 * straight. Side i goes from corner i to the next one; its two numbers say how far it strays
 * inwards from the straight line, as a share of its length: evenly, and more near one end.
 */
class PageOutline(val corners: FloatArray, val bends: FloatArray = FloatArray(8)) {
  init {
    require(corners.size == 8 && bends.size == 8) { "Four corners and four sides" }
  }

  fun x(corner: Int) = corners[corner * 2]

  fun y(corner: Int) = corners[corner * 2 + 1]

  /** Whether cutting along it would take anything away, or straighten anything. */
  val cutsSomething: Boolean
    get() = corners.indices.any { abs(corners[it] - WHOLE.corners[it]) > LEAST_CUT } || bends.any { abs(it) > LEAST_CUT }

  /** The outline with one corner moved: the sides that meet there are straight from then on. */
  fun withCorner(corner: Int, x: Float, y: Float): PageOutline {
    val moved = corners.copyOf()
    moved[corner * 2] = x
    moved[corner * 2 + 1] = y
    val straight = bends.copyOf()
    for (side in intArrayOf(corner, (corner + 3) % 4)) {
      straight[side * 2] = 0f
      straight[side * 2 + 1] = 0f
    }
    return PageOutline(moved, straight)
  }

  /** The same outline once the photo has been turned a quarter turn clockwise. */
  fun turned(): PageOutline {
    val turned = FloatArray(8)
    val turnedBends = FloatArray(8)
    for (i in 0 until 4) {
      val from = (i + 3) % 4
      turned[i * 2] = 1 - y(from)
      turned[i * 2 + 1] = x(from)
      turnedBends[i * 2] = bends[from * 2]
      turnedBends[i * 2 + 1] = bends[from * 2 + 1]
    }
    return PageOutline(turned, turnedBends)
  }

  /** Whether the four corners make a shape that can be squared up: not crossed, not a sliver. */
  val usable: Boolean
    get() {
      for (i in 0 until 4) {
        val j = (i + 1) % 4
        val k = (i + 2) % 4
        val ax = x(j) - x(i)
        val ay = y(j) - y(i)
        val bx = x(k) - x(j)
        val by = y(k) - y(j)
        if (hypot(ax, ay) < 0.05f || ax * by - ay * bx < 0.17f * hypot(ax, ay) * hypot(bx, by)) return false
      }
      return true
    }

  /** Whether the point ([x], [y]), as fractions of the photo, is between its four corners. */
  fun surrounds(x: Float, y: Float): Boolean =
    (0 until 4).all { i ->
      val j = (i + 1) % 4
      (x(j) - x(i)) * (y - y(i)) - (y(j) - y(i)) * (x - x(i)) >= 0
    }

  /** Whether what it surrounds in a [width] × [height] photo has the shape of an ID card or a passport page. */
  fun looksLikeCard(width: Int, height: Int): Boolean {
    val (w, h) = PageCutter.size(this, width, height)
    return max(w, h) / min(w, h) in 1.3f..1.75f
  }

  /** Where side [side] is at [t] (0..1) of the way along it, in pixels of a [w] × [h] photo. */
  fun along(side: Int, t: Float, w: Float, h: Float): Pair<Float, Float> {
    val j = (side + 1) % 4
    val ax = x(side) * w
    val ay = y(side) * h
    val dx = x(j) * w - ax
    val dy = y(j) * h - ay
    val off = bends[side * 2] * even(t) + bends[side * 2 + 1] * uneven(t)
    return ax + dx * t - dy * off to ay + dy * t + dx * off
  }

  override fun equals(other: Any?) = other is PageOutline && corners.contentEquals(other.corners) && bends.contentEquals(other.bends)

  override fun hashCode() = corners.contentHashCode() * 31 + bends.contentHashCode()

  override fun toString() = (corners + bends).joinToString(prefix = "PageOutline(", postfix = ")") { "%.3f".format(it) }

  companion object {
    /** The whole photo. */
    val WHOLE = PageOutline(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))

    /** Less than this share of the photo isn't worth cutting. */
    private const val LEAST_CUT = 0.004f

    /** 0 at both ends, 1 in the middle. */
    private fun even(t: Float) = 4 * t * (1 - t)

    /** 0 at both ends and in the middle, about 1 and -1 in between. */
    private fun uneven(t: Float) = 10.4f * t * (1 - t) * (1 - 2 * t)

    /** The bend of a side from ([ax], [ay]) to ([bx], [by]) that passes closest to these points. */
    fun bendThrough(ax: Float, ay: Float, bx: Float, by: Float, xs: FloatArray, ys: FloatArray): FloatArray {
      val dx = bx - ax
      val dy = by - ay
      val square = max(1f, dx * dx + dy * dy)
      var ee = 0.5f
      var eu = 0f
      var uu = 1f
      var eo = 0f
      var uo = 0f
      for (i in xs.indices) {
        val t = ((xs[i] - ax) * dx + (ys[i] - ay) * dy) / square
        if (t < 0 || t > 1) continue
        val off = ((ys[i] - ay) * dx - (xs[i] - ax) * dy) / square
        val e = even(t)
        val u = uneven(t)
        ee += e * e
        eu += e * u
        uu += u * u
        eo += e * off
        uo += u * off
      }
      val det = ee * uu - eu * eu
      return floatArrayOf((eo * uu - uo * eu) / det, (uo * ee - eo * eu) / det)
    }

    /** Four corners in any direction, put clockwise from the one nearest the top left. */
    fun ordered(q: FloatArray): FloatArray {
      var area = 0f
      for (i in 0 until 4) {
        val j = (i + 1) % 4
        area += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1]
      }
      val order = if (area > 0) intArrayOf(0, 1, 2, 3) else intArrayOf(0, 3, 2, 1)
      val left = min(min(q[0], q[2]), min(q[4], q[6]))
      val top = min(min(q[1], q[3]), min(q[5], q[7]))
      val first = order.indices.minBy { hypot(q[order[it] * 2] - left, q[order[it] * 2 + 1] - top) }
      return FloatArray(8) { q[order[(first + it / 2) % 4] * 2 + it % 2] }
    }
  }
}
