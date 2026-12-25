package app.plainscan.data

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Finds the sheet of paper (or card) in a photo, entirely on the phone: the straight borders
 * where the picture changes from one surface to another, and the four of them that make the
 * most believable sheet.
 *
 * Print is ignored on purpose. Thin dark marks are painted over with the paper around them
 * before looking for borders, so a ruled frame isn't mistaken for the edge of the page; and a
 * border that carries on past a corner (the bottom of a coloured heading that spans the page,
 * say) counts against that corner.
 */
object PageFinder {
  /**
   * The outline of the sheet in [page], or null when there is nothing to cut: no sheet stands
   * out from what is around it, or it already fills the picture.
   */
  fun find(page: Bitmap): PageOutline? {
    val scale = min(1f, FINE_SIDE.toFloat() / max(page.width, page.height))
    val fine = Images.shrink(page, max(1, (page.width * scale).roundToInt()), max(1, (page.height * scale).roundToInt()))
    val w = fine.width
    val h = fine.height
    val px = IntArray(w * h)
    fine.getPixels(px, 0, w, 0, 0, w, h)
    if (fine !== page) fine.recycle()
    return find(px, w, h)
  }

  internal fun find(px: IntArray, w: Int, h: Int): PageOutline? {
    if (min(w, h) < MIN_SIDE) return null
    val factor = max(1, (max(w, h) / COARSE_SIDE.toFloat()).roundToInt())
    val coarse = Edges(Planes.of(px, w, h, factor))
    val quad = bestQuad(coarse, lines(coarse)) ?: return null
    val fine = Edges(Planes.of(px, w, h, 1))
    return followSides(refine(quad, fine, factor.toFloat()), fine).takeIf { it.cutsSomething }
  }

  /**
   * The library's own `hypot` guards against numbers far larger than any here, and is many times
   * slower: this runs for every point of the picture.
   */
  private fun hypot(x: Float, y: Float) = sqrt(x * x + y * y)

  /** The picture as three planes, shrunk by averaging [factor]×[factor] blocks. */
  internal class Planes(val w: Int, val h: Int, val c: Array<FloatArray>) {
    companion object {
      fun of(px: IntArray, w: Int, h: Int, factor: Int): Planes {
        val sw = w / factor
        val sh = h / factor
        val c = Array(3) { FloatArray(sw * sh) }
        val n = factor * factor
        for (y in 0 until sh) {
          for (x in 0 until sw) {
            var r = 0
            var g = 0
            var b = 0
            for (dy in 0 until factor) {
              val row = (y * factor + dy) * w + x * factor
              for (dx in 0 until factor) {
                val p = px[row + dx]
                r += (p shr 16) and 255
                g += (p shr 8) and 255
                b += p and 255
              }
            }
            val i = y * sw + x
            c[0][i] = r / n.toFloat()
            c[1][i] = g / n.toFloat()
            c[2][i] = b / n.toFloat()
          }
        }
        return Planes(sw, sh, c)
      }
    }
  }

  /** How strongly, and in which direction, the picture changes at each point, print aside. */
  internal class Edges(planes: Planes) {
    val w = planes.w
    val h = planes.h
    val gx = FloatArray(w * h)
    val gy = FloatArray(w * h)
    /** 0..1: how sure it is that something ends here. */
    val strength = FloatArray(w * h)
    /** Every change, on the sheet or around it. */
    val busy = BooleanArray(w * h)
    /** Where there is print: thin marks clearly darker than what is around them. */
    val print = BooleanArray(w * h)
    /** The change in brightness (0..255) that is as likely to be a border as not. */
    val soft: Float

    init {
      val radius = max(2, (max(w, h) * PRINT_WIDTH).roundToInt())
      for (plane in planes.c) {
        val closed = close(plane, w, h, radius)
        for (i in print.indices) if (closed[i] - plane[i] > max(closed[i] * PRINT_CONTRAST, 12f)) print[i] = true
        val p = smooth(closed, w, h)
        for (y in 1 until h - 1) {
          for (x in 1 until w - 1) {
            val i = y * w + x
            val dx = (p[i + 1] - p[i - 1]) * 0.5f + (p[i + 1 - w] - p[i - 1 - w] + p[i + 1 + w] - p[i - 1 + w]) * 0.25f
            val dy = (p[i + w] - p[i - w]) * 0.5f + (p[i + w - 1] - p[i - w - 1] + p[i + w + 1] - p[i - w + 1]) * 0.25f
            if (dx * dx + dy * dy > gx[i] * gx[i] + gy[i] * gy[i]) {
              gx[i] = dx
              gy[i] = dy
            }
          }
        }
      }
      val sizes = IntArray(256)
      for (i in strength.indices) {
        strength[i] = hypot(gx[i], gy[i])
        sizes[min(255, (strength[i] * 8).toInt())]++
      }
      // On a smooth table the faint line where white paper ends is worth something; on rough
      // stone it is one of thousands.
      var half = strength.size / 2
      var typical = 0
      while (typical < 255 && half > sizes[typical]) half -= sizes[typical++]
      soft = (typical / 8f * 4f).coerceIn(MIN_SOFT_STEP, MAX_SOFT_STEP)
      for (i in strength.indices) {
        strength[i] = strength[i] / (strength[i] + soft)
        busy[i] = strength[i] > 0.5f
      }
      favourPlainSides()
    }

    /**
     * The edge of a sheet has something plain on at least one side: the paper. A line between two
     * busy areas is one of the many in a cloth, a floor or a piece of wood, and is worth less.
     */
    private fun favourPlainSides() {
      val sums = IntArray((w + 1) * (h + 1))
      for (y in 0 until h) {
        var row = 0
        for (x in 0 until w) {
          if (busy[y * w + x]) row++
          sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + row
        }
      }
      val r = max(2, (max(w, h) * SIDE_BLOCK).roundToInt())
      fun busyAround(x: Int, y: Int): Float {
        val x0 = (x - r).coerceIn(0, w)
        val x1 = (x + r + 1).coerceIn(0, w)
        val y0 = (y - r).coerceIn(0, h)
        val y1 = (y + r + 1).coerceIn(0, h)
        val n = (x1 - x0) * (y1 - y0)
        if (n <= 0) return 1f
        return (sums[y1 * (w + 1) + x1] - sums[y0 * (w + 1) + x1] - sums[y1 * (w + 1) + x0] + sums[y0 * (w + 1) + x0]) / n.toFloat()
      }
      val away = r + 3f
      for (y in 0 until h) {
        for (x in 0 until w) {
          val i = y * w + x
          if (strength[i] < 0.1f) continue
          val m = hypot(gx[i], gy[i])
          val dx = (gx[i] / m * away).roundToInt()
          val dy = (gy[i] / m * away).roundToInt()
          val plain = min(busyAround(x + dx, y + dy), busyAround(x - dx, y - dy)) / PLAIN_ENOUGH
          strength[i] /= 1 + plain * plain
        }
      }
    }
  }

  /** Paints thin dark marks over with the lighter paper around them. */
  private fun close(src: FloatArray, w: Int, h: Int, r: Int): FloatArray = extreme(extreme(src, w, h, r, 1f), w, h, r, -1f)

  /** The largest ([sign] 1) or smallest (-1) value within [r] of each point. */
  private fun extreme(src: FloatArray, w: Int, h: Int, r: Int, sign: Float): FloatArray {
    val across = FloatArray(w * h)
    val padded = FloatArray(w + 2 * r)
    val back = FloatArray(w + 2 * r)
    for (y in 0 until h) slide(src, across, y * w, w, r, sign, padded, back)
    return slideDown(across, w, h, r, sign)
  }

  /**
   * One row of [extreme]: running extremes over blocks of `2r + 1`, forwards and backwards, so
   * the cost doesn't depend on [r]. The result is still multiplied by [sign].
   */
  private fun slide(src: FloatArray, dst: FloatArray, start: Int, n: Int, r: Int, sign: Float, padded: FloatArray, back: FloatArray) {
    val block = 2 * r + 1
    val size = n + 2 * r
    for (i in 0 until r) padded[i] = src[start] * sign
    for (i in 0 until n) padded[i + r] = src[start + i] * sign
    for (i in n + r until size) padded[i] = src[start + n - 1] * sign
    for (i in size - 1 downTo 0) back[i] = if (i == size - 1 || (i + 1) % block == 0) padded[i] else max(back[i + 1], padded[i])
    for (i in 1 until size) if (i % block != 0) padded[i] = max(padded[i - 1], padded[i])
    for (i in 0 until n) dst[start + i] = max(back[i], padded[i + 2 * r])
  }

  /**
   * The same down every column, but a whole row at a time: walking a large picture column by
   * column spends most of its time waiting for memory. [src] comes multiplied by [sign].
   */
  private fun slideDown(src: FloatArray, w: Int, h: Int, r: Int, sign: Float): FloatArray {
    val block = 2 * r + 1
    val out = FloatArray(w * h)
    // Row k: the extremes from row k of this block to its end.
    val back = FloatArray(block * w)
    // The extremes from the start of the next block on.
    val ahead = FloatArray(w)
    fun row(i: Int) = (i - r).coerceIn(0, h - 1) * w
    var top = 0
    while (top < h) {
      src.copyInto(back, (block - 1) * w, row(top + block - 1), row(top + block - 1) + w)
      for (k in block - 2 downTo 0) {
        val from = row(top + k)
        val at = k * w
        for (x in 0 until w) back[at + x] = max(back[at + w + x], src[from + x])
      }
      for (k in 0 until min(block, h - top)) {
        if (k > 0) {
          val from = row(top + block + k - 1)
          if (k == 1) src.copyInto(ahead, 0, from, from + w) else for (x in 0 until w) ahead[x] = max(ahead[x], src[from + x])
        }
        val at = k * w
        val to = (top + k) * w
        if (k == 0) for (x in 0 until w) out[to + x] = back[at + x] * sign
        else for (x in 0 until w) out[to + x] = max(back[at + x], ahead[x]) * sign
      }
      top += block
    }
    return out
  }

  private fun smooth(src: FloatArray, w: Int, h: Int): FloatArray {
    val tmp = FloatArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
      val i = y * w + x
      tmp[i] = (src[if (x > 0) i - 1 else i] + 2 * src[i] + src[if (x < w - 1) i + 1 else i]) / 4
    }
    val out = FloatArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
      val i = y * w + x
      out[i] = (tmp[if (y > 0) i - w else i] + 2 * tmp[i] + tmp[if (y < h - 1) i + w else i]) / 4
    }
    return out
  }

  /**
   * A straight line `nx·x + ny·y = rho`. [along] adds up, from one end of the picture to the
   * other, how much of the line is really a border: [light] where it gets lighter in the
   * direction of the normal, [dark] where it gets darker.
   */
  internal class Line(val nx: Float, val ny: Float, val rho: Float, val border: Boolean) {
    var from = 0
    lateinit var light: FloatArray
    lateinit var dark: FloatArray

    /** Position of a point along the line. */
    fun at(x: Float, y: Float) = -ny * x + nx * y

    /** The share of the stretch from [a] to [b] that is a border. */
    fun support(a: Float, b: Float): Float {
      val i = (min(a, b) - from).roundToInt().coerceIn(0, light.size - 1)
      val j = (max(a, b) - from).roundToInt().coerceIn(0, light.size - 1)
      if (j <= i) return 0f
      val l = (light[j] - light[i]) / (j - i)
      val d = (dark[j] - dark[i]) / (j - i)
      return max(l, d) - min(l, d) * OTHER_WAY
    }
  }

  private fun trace(line: Line, e: Edges) {
    val reach = e.w + e.h
    line.from = -reach
    val size = reach * 2 + 1
    line.light = FloatArray(size)
    line.dark = FloatArray(size)
    var l = 0f
    var d = 0f
    for (i in 0 until size) {
      val t = (i - reach).toFloat()
      val x = line.nx * line.rho - line.ny * t
      val y = line.ny * line.rho + line.nx * t
      if (x >= 0 && y >= 0 && x <= e.w - 1 && y <= e.h - 1) {
        var bl = 0f
        var bd = 0f
        for (k in -2..2) {
          val px = (x + line.nx * k).roundToInt()
          val py = (y + line.ny * k).roundToInt()
          if (px < 0 || py < 0 || px >= e.w || py >= e.h) continue
          val o = py * e.w + px
          val s = e.strength[o]
          if (s < 0.1f) continue
          val dot = e.gx[o] * line.nx + e.gy[o] * line.ny
          val m = hypot(e.gx[o], e.gy[o])
          if (abs(dot) < m * ALIGNED) continue
          if (dot > 0) bl = max(bl, s) else bd = max(bd, s)
        }
        l += bl
        d += bd
      }
      line.light[i] = l
      line.dark[i] = d
    }
  }

  /** The straight borders in the picture, strongest first, and the picture's own four sides. */
  private fun lines(e: Edges): List<Line> {
    val w = e.w
    val h = e.h
    val angles = ANGLE_STEPS
    val cosA = FloatArray(angles) { cos(Math.PI * it / angles).toFloat() }
    val sinA = FloatArray(angles) { sin(Math.PI * it / angles).toFloat() }
    val offset = (hypot(w.toFloat(), h.toFloat())).toInt() + 2
    val rhos = offset * 2 + 1
    val votes = FloatArray(angles * rhos)
    val spread = angles * VOTE_SPREAD / 180
    for (y in 1 until h - 1) {
      for (x in 1 until w - 1) {
        val i = y * w + x
        val s = e.strength[i]
        if (s < MIN_STRENGTH) continue
        var a = (atan2(e.gy[i], e.gx[i]) / Math.PI * angles).roundToInt()
        if (a < 0) a += angles
        for (k in a - spread..a + spread) {
          val t = ((k % angles) + angles) % angles
          val r = (x * cosA[t] + y * sinA[t]).roundToInt() + offset
          votes[t * rhos + r] += s
        }
      }
    }
    val found = mutableListOf<Line>()
    val minVotes = min(w, h) * MIN_LINE
    val wide = angles * 4 / 180
    while (found.size < MAX_LINES) {
      var best = -1
      var most = minVotes
      for (i in votes.indices) {
        if (votes[i] > most) {
          most = votes[i]
          best = i
        }
      }
      if (best < 0) break
      val a = best / rhos
      val r = best % rhos
      found += straightest(e, cosA[a], sinA[a], (r - offset).toFloat())
      for (k in a - wide..a + wide) {
        val wrapped = k < 0 || k >= angles
        val t = ((k % angles) + angles) % angles
        // Past half a turn the same line comes back with its normal reversed.
        val centre = if (wrapped) 2 * offset - r else r
        for (q in max(0, centre - NEAR)..min(rhos - 1, centre + NEAR)) votes[t * rhos + q] = 0f
      }
    }
    found += Line(1f, 0f, 0f, border = true)
    found += Line(1f, 0f, w - 1f, border = true)
    found += Line(0f, 1f, 0f, border = true)
    found += Line(0f, 1f, h - 1f, border = true)
    found.forEach { trace(it, e) }
    return found
  }

  /** Settles a line onto the edge points close to it. */
  private fun straightest(e: Edges, nx0: Float, ny0: Float, rho0: Float): Line {
    var nx = nx0
    var ny = ny0
    var rho = rho0
    repeat(2) {
      var sw = 0.0
      var sx = 0.0
      var sy = 0.0
      var sxx = 0.0
      var sxy = 0.0
      var syy = 0.0
      val steps = e.w + e.h
      for (t in -steps..steps) {
        val x = nx * rho - ny * t
        val y = ny * rho + nx * t
        if (x < 0 || y < 0 || x > e.w - 1 || y > e.h - 1) continue
        for (k in -3..3) {
          val px = (x + nx * k).roundToInt()
          val py = (y + ny * k).roundToInt()
          if (px < 0 || py < 0 || px >= e.w || py >= e.h) continue
          val o = py * e.w + px
          val m = hypot(e.gx[o], e.gy[o])
          if (e.strength[o] < MIN_STRENGTH || abs(e.gx[o] * nx + e.gy[o] * ny) < m * ALIGNED) continue
          val v = (e.strength[o] * e.strength[o]).toDouble()
          sw += v
          sx += v * px
          sy += v * py
          sxx += v * px * px
          sxy += v * px * py
          syy += v * py * py
        }
      }
      if (sw < 5) return@repeat
      val mx = sx / sw
      val my = sy / sw
      val a = sxx / sw - mx * mx
      val b = sxy / sw - mx * my
      val c = syy / sw - my * my
      // The normal is the direction the points spread the least in.
      val angle = 0.5 * atan2(2 * b, a - c) + Math.PI / 2
      var fx = cos(angle)
      var fy = sin(angle)
      if (fx * nx + fy * ny < 0) {
        fx = -fx
        fy = -fy
      }
      if (fx * nx + fy * ny < 0.995) return@repeat
      nx = fx.toFloat()
      ny = fy.toFloat()
      rho = (fx * mx + fy * my).toFloat()
    }
    return Line(nx, ny, rho, border = false)
  }

  /** The four lines that make the most believable sheet: its corners, clockwise, or null. */
  private fun bestQuad(e: Edges, lines: List<Line>): FloatArray? {
    val w = e.w.toFloat()
    val h = e.h.toFloat()
    val pairs = mutableListOf<IntArray>()
    val apart = min(w, h) * MIN_SHEET_SIDE
    for (i in lines.indices) {
      for (j in i + 1 until lines.size) {
        val a = lines[i]
        val b = lines[j]
        if (abs(a.nx * b.nx + a.ny * b.ny) < OPPOSITE) continue
        // Distance between them, measured through the middle of the picture.
        val da = a.nx * w / 2 + a.ny * h / 2 - a.rho
        val db = b.nx * w / 2 + b.ny * h / 2 - b.rho
        val same = if (a.nx * b.nx + a.ny * b.ny > 0) da - db else da + db
        if (abs(same) < apart) continue
        pairs += intArrayOf(i, j)
      }
    }
    val q = FloatArray(8)
    var best: Array<Line>? = null
    var bestScore = MIN_SCORE
    for (m in pairs.indices) {
      val a = lines[pairs[m][0]]
      val b = lines[pairs[m][1]]
      for (n in m + 1 until pairs.size) {
        val c = lines[pairs[n][0]]
        val d = lines[pairs[n][1]]
        if (abs(a.nx * c.nx + a.ny * c.ny) > ACROSS || abs(b.nx * d.nx + b.ny * d.ny) > ACROSS) continue
        if (a.border && b.border && c.border && d.border) continue
        if (!cross(a, c, q, 0) || !cross(c, b, q, 2) || !cross(b, d, q, 4) || !cross(d, a, q, 6)) continue
        if (!inside(q, w, h)) continue
        val area = area(q)
        if (abs(area) < w * h * MIN_AREA) continue
        if (!convex(q)) continue
        // The corners are where a meets c, c meets b, b meets d and d meets a.
        val sides = arrayOf(c, b, d, a)
        var s = score(q, sides, abs(area) / (w * h))
        if (s <= bestScore) continue
        s -= printCost(q, sides, e)
        if (s <= bestScore) continue
        s -= unlikePaper(q, e)
        if (s <= bestScore) continue
        bestScore = s
        best = sides
      }
    }
    return best?.let(::corners)?.let { PageOutline.ordered(wholeSheet(it, lines, e)) }
  }

  private fun corners(sides: Array<Line>): FloatArray? {
    val q = FloatArray(8)
    for (i in 0 until 4) if (!cross(sides[(i + 3) % 4], sides[i], q, i * 2)) return null
    return q
  }

  /**
   * A coloured heading or a box can end in a line as good as the sheet's own edge. But then the
   * two sides next to it carry on past it, up to the real edge: if they do, that one is used.
   */
  private fun wholeSheet(start: FloatArray, lines: List<Line>, e: Edges): FloatArray {
    var q = start
    val w = e.w.toFloat()
    val h = e.h.toFloat()
    repeat(4) { i ->
      val j = (i + 1) % 4
      val k = (i + 2) % 4
      val m = (i + 3) % 4
      val dx = q[j * 2] - q[i * 2]
      val dy = q[j * 2 + 1] - q[i * 2 + 1]
      val len = max(1f, hypot(dx, dy))
      val before = through(q, m, i)
      val after = through(q, k, j)
      val size = abs(area(q))
      var best: FloatArray? = null
      var bestWorth = 0f
      for (line in lines) {
        if (line.border || abs(line.nx * -dy + line.ny * dx) < OPPOSITE * len) continue
        val o = q.copyOf()
        if (!cross(before, line, o, i * 2) || !cross(line, after, o, j * 2)) continue
        if (!inside(o, w, h) || !convex(o) || abs(area(o)) < size * 1.02f) continue
        // Outwards, not across the sheet to its other side.
        if (!farther(q, o, m, i) || !farther(q, o, k, j)) continue
        val worth = line.support(line.at(o[i * 2], o[i * 2 + 1]), line.at(o[j * 2], o[j * 2 + 1]))
        if (worth < MIN_SIDE_SUPPORT) continue
        val left = carriesOn(q, i, o, line, e)
        val right = carriesOn(q, j, o, line, e)
        if (min(left, right) < CARRIES_ON || left + right + worth < CARRIES_ON * 4) continue
        val total = left + right + worth * 2
        if (total > bestWorth) {
          bestWorth = total
          best = o
        }
      }
      best?.let { q = it }
    }
    return q
  }

  private fun through(q: FloatArray, a: Int, b: Int): Line {
    val dx = q[b * 2] - q[a * 2]
    val dy = q[b * 2 + 1] - q[a * 2 + 1]
    val len = max(1f, hypot(dx, dy))
    return Line(-dy / len, dx / len, (-dy * q[a * 2] + dx * q[a * 2 + 1]) / len, border = false)
  }

  /**
   * How much of the way from corner [c] of [q] to [line] is a border. Paper bends, so the corner
   * is looked for a little to either side of where the straight side would end, and [o] gets it.
   */
  private fun carriesOn(q: FloatArray, c: Int, o: FloatArray, line: Line, e: Edges): Float {
    val x = o[c * 2]
    val y = o[c * 2 + 1]
    var best = 0f
    val reach = min(10f, hypot(x - q[c * 2], y - q[c * 2 + 1]) * 0.35f).toInt()
    for (s in -reach..reach) {
      val cx = x - line.ny * s
      val cy = y + line.nx * s
      val v = borderBetween(q[c * 2], q[c * 2 + 1], cx, cy, e) - abs(s) * 0.005f
      if (v > best) {
        best = v
        o[c * 2] = cx
        o[c * 2 + 1] = cy
      }
    }
    return best
  }

  private fun borderBetween(ax: Float, ay: Float, bx: Float, by: Float, e: Edges): Float {
    val len = hypot(bx - ax, by - ay)
    if (len < 2) return 0f
    val nx = -(by - ay) / len
    val ny = (bx - ax) / len
    val steps = len.toInt()
    var l = 0f
    var d = 0f
    for (s in 0..steps) {
      val x = ax + (bx - ax) * s / steps
      val y = ay + (by - ay) * s / steps
      var bl = 0f
      var bd = 0f
      for (k in -1..1) {
        val px = (x + nx * k).roundToInt()
        val py = (y + ny * k).roundToInt()
        if (px < 0 || py < 0 || px >= e.w || py >= e.h) continue
        val o = py * e.w + px
        val dot = e.gx[o] * nx + e.gy[o] * ny
        if (abs(dot) < hypot(e.gx[o], e.gy[o]) * ALIGNED) continue
        if (dot > 0) bl = max(bl, e.strength[o]) else bd = max(bd, e.strength[o])
      }
      l += bl
      d += bd
    }
    return (max(l, d) - min(l, d) * OTHER_WAY) / (steps + 1)
  }

  /** Lines that writing runs across aren't the edge of anything: they are shadows and creases. */
  private fun printCost(q: FloatArray, sides: Array<Line>, e: Edges): Float {
    var cost = 0f
    for (i in 0 until 4) {
      if (sides[i].border) continue
      val j = (i + 1) % 4
      cost += PRINT_COST * max(0f, printAcross(q[i * 2], q[i * 2 + 1], q[j * 2], q[j * 2 + 1], e) - 0.02f)
    }
    return cost
  }

  /** Whether corner [c] of [o] lies beyond that of [q], seen from corner [from]. */
  private fun farther(q: FloatArray, o: FloatArray, from: Int, c: Int): Boolean {
    val dx = q[c * 2] - q[from * 2]
    val dy = q[c * 2 + 1] - q[from * 2 + 1]
    return dx * (o[c * 2] - q[c * 2]) + dy * (o[c * 2 + 1] - q[c * 2 + 1]) >= -2 * hypot(dx, dy)
  }

  /**
   * How unlike a sheet the inside of [q] is. Take the print away and paper is plain, unlike
   * cloth or wood. And a box with nothing on it, surrounded by print, is a picture on a page.
   */
  private fun unlikePaper(q: FloatArray, e: Edges): Float {
    val o = PageOutline.ordered(q)
    var inN = 0
    var inPrint = 0
    var inEdges = 0
    var outN = 0
    var outPrint = 0
    val margin = 4f
    val sx = FloatArray(4)
    val sy = FloatArray(4)
    val sc = FloatArray(4)
    for (i in 0 until 4) {
      val j = (i + 1) % 4
      val dx = o[j * 2] - o[i * 2]
      val dy = o[j * 2 + 1] - o[i * 2 + 1]
      val len = max(1f, hypot(dx, dy))
      sx[i] = -dy / len
      sy[i] = dx / len
      sc[i] = sx[i] * o[i * 2] + sy[i] * o[i * 2 + 1]
    }
    for (y in 0 until e.h step 2) {
      for (x in 0 until e.w step 2) {
        var depth = Float.MAX_VALUE
        for (i in 0 until 4) depth = min(depth, sx[i] * x + sy[i] * y - sc[i])
        val at = y * e.w + x
        if (depth > margin) {
          inN++
          if (e.print[at]) inPrint++
          if (e.busy[at]) inEdges++
        } else if (depth < -margin) {
          outN++
          if (e.print[at]) outPrint++
        }
      }
    }
    if (inN == 0) return 1f
    var cost = TEXTURE_COST * inEdges / inN
    if (outN > 0) {
      val within = inPrint / inN.toFloat()
      val around = outPrint / outN.toFloat()
      if (within < NO_PRINT && around > NO_PRINT && around > within * 3) cost += BLANK_COST
    }
    return cost
  }

  /** The share of the way from ([ax], [ay]) to ([bx], [by]) where there is print on both sides, close by. */
  private fun printAcross(ax: Float, ay: Float, bx: Float, by: Float, e: Edges): Float {
    val len = max(1f, hypot(bx - ax, by - ay))
    val nx = -(by - ay) / len
    val ny = (bx - ax) / len
    val steps = max(1, (len / 2).toInt())
    var hits = 0
    for (s in 0..steps) {
      val x = ax + (bx - ax) * s / steps
      val y = ay + (by - ay) * s / steps
      var sides = 0
      for (sign in intArrayOf(-1, 1)) {
        for (k in 1..4) {
          val px = (x + nx * k * sign).roundToInt()
          val py = (y + ny * k * sign).roundToInt()
          if (px in 0 until e.w && py in 0 until e.h && e.print[py * e.w + px]) {
            sides++
            break
          }
        }
      }
      if (sides == 2) hits++
    }
    return hits / (steps + 1f)
  }

  /** Where [a] meets [b], written at [at]; false when they hardly do. */
  private fun cross(a: Line, b: Line, q: FloatArray, at: Int): Boolean {
    val det = a.nx * b.ny - a.ny * b.nx
    if (abs(det) < 0.3f) return false
    q[at] = (a.rho * b.ny - b.rho * a.ny) / det
    q[at + 1] = (a.nx * b.rho - b.nx * a.rho) / det
    return true
  }

  private fun inside(q: FloatArray, w: Float, h: Float): Boolean {
    val mx = w * OUTSIDE
    val my = h * OUTSIDE
    for (i in 0 until 4) if (q[i * 2] < -mx || q[i * 2] > w + mx || q[i * 2 + 1] < -my || q[i * 2 + 1] > h + my) return false
    return true
  }

  private fun area(q: FloatArray): Float {
    var s = 0f
    for (i in 0 until 4) {
      val j = (i + 1) % 4
      s += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1]
    }
    return s / 2
  }

  private fun convex(q: FloatArray): Boolean {
    var sign = 0
    for (i in 0 until 4) {
      val j = (i + 1) % 4
      val k = (i + 2) % 4
      val ax = q[j * 2] - q[i * 2]
      val ay = q[j * 2 + 1] - q[i * 2 + 1]
      val bx = q[k * 2] - q[j * 2]
      val by = q[k * 2 + 1] - q[j * 2 + 1]
      val cross = ax * by - ay * bx
      val lengths = hypot(ax, ay) * hypot(bx, by)
      // No sheet looks this pointed: corners between about 50° and 130°.
      if (abs(cross) < lengths * 0.76f) return false
      val s = if (cross > 0) 1 else -1
      if (sign == 0) sign = s else if (s != sign) return false
    }
    return true
  }

  /** [sides]\[i] runs from corner i to corner i+1. */
  private fun score(q: FloatArray, sides: Array<Line>, areaShare: Float): Float {
    var length = 0f
    var sum = 0f
    var beyond = 0f
    var real = 0
    for (i in 0 until 4) {
      val j = (i + 1) % 4
      val side = sides[i]
      val a = side.at(q[i * 2], q[i * 2 + 1])
      val b = side.at(q[j * 2], q[j * 2 + 1])
      val len = abs(b - a)
      length += len
      if (side.border) {
        sum += len * BORDER_SUPPORT
        continue
      }
      real++
      val s = side.support(a, b)
      if (s < MIN_SIDE_SUPPORT) return 0f
      // The edge of a sheet is there from corner to corner; a box on a card or the side of
      // something else only covers a stretch of it.
      var weakest = s
      for (k in 0 until 4) weakest = min(weakest, side.support(a + (b - a) * k / 4, a + (b - a) * (k + 1) / 4))
      val worth = s - GAP_COST * (s - weakest)
      if (worth < MIN_SIDE_WORTH) return 0f
      sum += len * worth
      // A real corner is where the border stops.
      val step = max(10f, len * 0.1f)
      val out = if (b > a) step else -step
      beyond += side.support(a - out, a - out * 0.15f) + side.support(b + out * 0.15f, b + out)
    }
    if (real < 2) return 0f
    return sum / length - BEYOND_COST * beyond / (real * 2) + AREA_BONUS * sqrt(areaShare)
  }

  /**
   * Moves the outline found on the small copy ([factor] times smaller) onto the exact border in
   * the larger one, side by side, and returns the new corners.
   */
  private fun refine(quad: FloatArray, e: Edges, factor: Float): FloatArray {
    val q = FloatArray(8) { (quad[it] + 0.5f) * factor - 0.5f }
    val sides = Array(4) { i -> refineSide(q, i, e, factor) }
    val out = FloatArray(8)
    for (i in 0 until 4) {
      val before = sides[(i + 3) % 4]
      val next = sides[i]
      if (!cross(before, next, out, i * 2)) return q
      // A side that slipped onto something else would move the corner a long way.
      if (hypot(out[i * 2] - q[i * 2], out[i * 2 + 1] - q[i * 2 + 1]) > factor * 8) {
        out[i * 2] = q[i * 2]
        out[i * 2 + 1] = q[i * 2 + 1]
      }
    }
    return out
  }

  private fun refineSide(q: FloatArray, i: Int, e: Edges, factor: Float): Line {
    val j = (i + 1) % 4
    val ax = q[i * 2]
    val ay = q[i * 2 + 1]
    val dx = q[j * 2] - ax
    val dy = q[j * 2 + 1] - ay
    val len = max(1f, hypot(dx, dy))
    var nx = -dy / len
    var ny = dx / len
    var rho = nx * ax + ny * ay
    val old = Line(nx, ny, rho, border = false)
    val onBorder =
      (max(ax, q[j * 2]) < factor * 1.5f) ||
        (min(ax, q[j * 2]) > e.w - 1 - factor * 1.5f) ||
        (max(ay, q[j * 2 + 1]) < factor * 1.5f) ||
        (min(ay, q[j * 2 + 1]) > e.h - 1 - factor * 1.5f)
    if (onBorder) return old
    val reach = (factor * 3).roundToInt()
    val count = SAMPLES
    val xs = FloatArray(count)
    val ys = FloatArray(count)
    val ws = FloatArray(count)
    // Which way the picture gets lighter across this side, by majority.
    var sign = 0f
    val offsets = FloatArray(count)
    for (pass in 0..1) {
      for (s in 0 until count) {
        val t = 0.04f + 0.92f * (s + 0.5f) / count
        val x = ax + dx * t
        val y = ay + dy * t
        var bestW = 0f
        var bestK = 0
        var bestDot = 0f
        for (k in -reach..reach) {
          val px = (x + nx * k).roundToInt()
          val py = (y + ny * k).roundToInt()
          if (px < 0 || py < 0 || px >= e.w || py >= e.h) continue
          val o = py * e.w + px
          val dot = e.gx[o] * nx + e.gy[o] * ny
          if (abs(dot) < hypot(e.gx[o], e.gy[o]) * 0.8f) continue
          if (pass == 1 && dot * sign < 0) continue
          val v = abs(dot) * (1 - 0.4f * abs(k) / reach)
          if (v > bestW) {
            bestW = v
            bestK = k
            bestDot = dot
          }
        }
        offsets[s] = bestK.toFloat()
        ws[s] = bestW / (bestW + e.soft)
        if (pass == 0) sign += if (bestDot > 0) ws[s] else -ws[s]
        xs[s] = x + nx * bestK
        ys[s] = y + ny * bestK
      }
    }
    // A straight line through the points, giving less and less say to those far from it.
    var a = 0f
    var b = 0f
    val say = ws.copyOf()
    repeat(6) {
      var s0 = 0f
      var s1 = 0f
      var s2 = 0f
      var o0 = 0f
      var o1 = 0f
      for (s in 0 until count) {
        val t = (s + 0.5f) / count - 0.5f
        s0 += say[s]
        s1 += say[s] * t
        s2 += say[s] * t * t
        o0 += say[s] * offsets[s]
        o1 += say[s] * offsets[s] * t
      }
      val det = s0 * s2 - s1 * s1
      if (det > 1e-6f) {
        a = (o0 * s2 - o1 * s1) / det
        b = (o1 * s0 - o0 * s1) / det
      }
      for (s in 0 until count) {
        val t = (s + 0.5f) / count - 0.5f
        val off = (offsets[s] - a - b * t) / (factor * 0.6f)
        say[s] = ws[s] / (1 + off * off)
      }
    }
    var kept = 0
    for (s in 0 until count) if (ws[s] > 0.2f && abs(offsets[s] - a - b * ((s + 0.5f) / count - 0.5f)) < factor) kept++
    if (kept < count / 3) return old
    val mx = ax + dx * 0.5f + nx * a
    val my = ay + dy * 0.5f + ny * a
    val tx = dx * 0.92f + nx * b
    val ty = dy * 0.92f + ny * b
    val tl = hypot(tx, ty)
    nx = -ty / tl
    ny = tx / tl
    rho = nx * mx + ny * my
    return Line(nx, ny, rho, border = false)
  }

  /**
   * Paper that was folded or curls up has curved sides. Follows each one along the picture's
   * edge, moves the corners to where they really are, and notes how the sides bend.
   */
  private fun followSides(q: FloatArray, e: Edges): PageOutline {
    val curves = Array(4) { followSide(q, it, e) }
    val corners = q.copyOf()
    for (i in 0 until 4) {
      // Close to a corner, a side is as good as straight: the corner is where the two meet.
      val before = curves[(i + 3) % 4]?.endingLine() ?: through(q, (i + 3) % 4, i)
      val next = curves[i]?.startingLine() ?: through(q, i, (i + 1) % 4)
      val at = FloatArray(2)
      if (!cross(before, next, at, 0)) continue
      if (hypot(at[0] - q[i * 2], at[1] - q[i * 2 + 1]) > max(e.w, e.h) * 0.03f) continue
      corners[i * 2] = at[0]
      corners[i * 2 + 1] = at[1]
    }
    val bends = FloatArray(8)
    for (i in 0 until 4) {
      val curve = curves[i] ?: continue
      val j = (i + 1) % 4
      val bend = PageOutline.bendThrough(corners[i * 2], corners[i * 2 + 1], corners[j * 2], corners[j * 2 + 1], curve.xs, curve.ys)
      bends[i * 2] = bend[0]
      bends[i * 2 + 1] = bend[1]
    }
    return PageOutline(FloatArray(8) { corners[it] / (if (it % 2 == 0) e.w else e.h) }, bends)
  }

  /** Points along a side, from one end to the other. */
  private class Curve(val xs: FloatArray, val ys: FloatArray) {
    fun startingLine() = line(0, xs.size / 6)

    fun endingLine() = line(xs.size - 1 - xs.size / 6, xs.size - 1)

    private fun line(a: Int, b: Int) = through(floatArrayOf(xs[a], ys[a], xs[b], ys[b]), 0, 1)
  }

  /** The path the picture's edge takes near side [i], or null if the straight side does as well. */
  private fun followSide(q: FloatArray, i: Int, e: Edges): Curve? {
    val j = (i + 1) % 4
    val ax = q[i * 2]
    val ay = q[i * 2 + 1]
    val dx = q[j * 2] - ax
    val dy = q[j * 2 + 1] - ay
    val len = hypot(dx, dy)
    if (len < 40) return null
    val nx = -dy / len
    val ny = dx / len
    val reach = (len * MAX_BEND).roundToInt()
    val steps = 2 * reach + 1
    // How good an edge there is at each step across the side, at each sample along it.
    val found = Array(SAMPLES) { FloatArray(steps) }
    var sign = 0f
    for (pass in 0..1) {
      for (s in 0 until SAMPLES) {
        val t = (s + 0.5f) / SAMPLES
        for (k in -reach..reach) {
          val x = (ax + dx * t + nx * k).roundToInt()
          val y = (ay + dy * t + ny * k).roundToInt()
          var v = 0f
          if (x >= 0 && y >= 0 && x < e.w && y < e.h) {
            val o = y * e.w + x
            val dot = e.gx[o] * nx + e.gy[o] * ny
            val m = hypot(e.gx[o], e.gy[o])
            if (abs(dot) > m * 0.85f) v = dot / (m + e.soft)
          }
          if (pass == 0) {
            if (abs(k) <= max(2, reach / 4)) sign += v
          } else {
            found[s][k + reach] = max(0f, v * sign)
          }
        }
      }
      sign = if (sign >= 0) 1f else -1f
    }
    // The best path from one end to the other that doesn't jump about.
    val cost = Array(SAMPLES) { FloatArray(steps) }
    val from = Array(SAMPLES) { IntArray(steps) }
    val jump = max(1, (len / SAMPLES * 0.12f).roundToInt())
    for (s in 0 until SAMPLES) {
      for (k in 0 until steps) {
        val here = found[s][k] - 0.15f * abs(k - reach) / reach
        if (s == 0) {
          cost[s][k] = here
          continue
        }
        var best = -Float.MAX_VALUE
        for (p in max(0, k - jump)..min(steps - 1, k + jump)) {
          val v = cost[s - 1][p] - 0.12f * abs(p - k) / jump
          if (v > best) {
            best = v
            from[s][k] = p
          }
        }
        cost[s][k] = here + best
      }
    }
    val path = IntArray(SAMPLES)
    path[SAMPLES - 1] = cost[SAMPLES - 1].indices.maxBy { cost[SAMPLES - 1][it] }
    for (s in SAMPLES - 1 downTo 1) path[s - 1] = from[s][path[s]]
    var onPath = 0
    for (s in 0 until SAMPLES) if (found[s][path[s]] > 0.35f) onPath++
    if (onPath < SAMPLES * 0.7f) return null
    // Each point settles among its neighbours: paper curves gently.
    val offsets = FloatArray(SAMPLES) { s ->
      var w = 0f
      var o = 0f
      for (k in max(0, s - 4)..min(SAMPLES - 1, s + 4)) {
        val v = 0.02f + found[k][path[k]]
        w += v
        o += v * (path[k] - reach)
      }
      o / w
    }
    return Curve(
      FloatArray(SAMPLES) { ax + dx * (it + 0.5f) / SAMPLES + nx * offsets[it] },
      FloatArray(SAMPLES) { ay + dy * (it + 0.5f) / SAMPLES + ny * offsets[it] },
    )
  }

  /** The search runs on a copy about this big, and the borders settle on one about [FINE_SIDE]. */
  private const val COARSE_SIDE = 400
  private const val FINE_SIDE = 1600
  private const val MIN_SIDE = 160
  /** Dark marks thinner than about twice this share of the picture count as print. */
  private const val PRINT_WIDTH = 0.007f
  private const val MIN_SOFT_STEP = 2.5f
  private const val MAX_SOFT_STEP = 9f
  private const val MIN_STRENGTH = 0.3f
  /** Cosine: a border's gradient points within about 20° of the line's normal. */
  private const val ALIGNED = 0.94f
  private const val ANGLE_STEPS = 360
  private const val VOTE_SPREAD = 5
  private const val NEAR = 5
  private const val MAX_LINES = 40
  /** The shortest line worth trying, as a share of the picture's short side. */
  private const val MIN_LINE = 0.12f
  private const val MIN_SHEET_SIDE = 0.12f
  private const val MIN_AREA = 0.06f
  /** Opposite sides are within about 30° of parallel; neighbours at least 50° apart. */
  private const val OPPOSITE = 0.86f
  private const val ACROSS = 0.64f
  /** How far outside the picture a corner may fall. */
  private const val OUTSIDE = 0.12f
  /** What a side that runs along the edge of the picture is worth: neither proof nor doubt. */
  private const val BORDER_SUPPORT = 0.45f
  /**
   * Paper is lighter (or darker) than the table all along a side; a chequered cloth keeps
   * changing its mind. How much each stretch that goes the other way counts against a side.
   */
  private const val OTHER_WAY = 0.5f
  private const val MIN_SIDE_SUPPORT = 0.3f
  private const val MIN_SIDE_WORTH = 0.32f
  private const val GAP_COST = 0.5f
  private const val BEYOND_COST = 0.6f
  private const val AREA_BONUS = 0.25f
  private const val MIN_SCORE = 0.5f
  /** A mark this much darker than the paper around it is print. */
  private const val PRINT_CONTRAST = 0.18f
  /** Less than this share of marks is as good as none. */
  private const val NO_PRINT = 0.004f
  private const val BLANK_COST = 0.6f
  private const val PRINT_COST = 3f
  private const val TEXTURE_COST = 1f
  private const val CARRIES_ON = 0.28f
  /** How far to each side of a border to look for plain paper, and how busy it may be. */
  private const val SIDE_BLOCK = 0.012f
  private const val PLAIN_ENOUGH = 0.15f
  private const val SAMPLES = 72
  /** How far a curved side may stray from the straight one, as a share of its length. */
  private const val MAX_BEND = 0.045f
}
