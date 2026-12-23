package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Makes a scanned page look like a clean copy, entirely on the phone:
 * - the paper becomes evenly white, without shadows, yellowing or stains, because each part
 *   of the page is compared with the paper around it rather than with one global level;
 * - ink comes out darker and sharper, so faded receipts and old photocopies become readable;
 * - dark slivers of table or floor left along the edges are wiped;
 * - a page that is still a little crooked is turned straight.
 *
 * Nothing is invented: every mark on the result comes from the photo, only lighter or darker.
 * That matters for receipts and statements, where a "smart" filter must not change a digit.
 */
object PageEnhancer {
  /** [COLOR] keeps stamps, logos and highlighter; [GRAY] is black ink on white paper. */
  enum class Look {
    COLOR,
    GRAY,
  }

  /**
   * How hard to push. [white]: how close to the paper a pixel must be to turn pure white.
   * [gamma]: how much darker mid-tones (faint ink) become. [blackCap]: the most of the faint
   * end that may be stretched to black. [sharpen]: how much edges are crisped. When all the ink
   * on a page is faint, the white point moves toward the paper instead, by [faintReach] of the
   * way, and the ink [faintBlack] below the faintest-but-one percent becomes black: faint print
   * is never wiped out with the paper.
   */
  enum class Strength(
    internal val white: Float,
    internal val gamma: Float,
    internal val blackCap: Float,
    internal val sharpen: Float,
    internal val faintReach: Float,
    internal val faintBlack: Float,
  ) {
    SOFT(0.95f, 1.15f, 0.15f, 0.3f, 0.85f, 0.45f),
    NORMAL(0.90f, 1.35f, 0.30f, 0.5f, 0.80f, 0.30f),
    STRONG(0.84f, 1.75f, 0.50f, 0.9f, 0.70f, 0.02f),
  }

  data class Options(val look: Look = Look.COLOR, val strength: Strength = Strength.NORMAL)

  /**
   * Returns a cleaned-up copy of [page]. With [onlyDocuments], returns null when the picture
   * doesn't look like a sheet of paper (a photo of a person, a dark room…): such pictures are
   * better left as they are.
   */
  fun enhance(page: Bitmap, options: Options = Options(), onlyDocuments: Boolean = false): Bitmap? {
    val analysis = analyze(page, options)
    if (onlyDocuments && !analysis.document) return null
    val cleaned = render(page, analysis, options)
    if (analysis.angle == 0f) return cleaned
    return straighten(cleaned, analysis.angle).also { cleaned.recycle() }
  }

  /** Whether [page] looks like a sheet of paper, rather than a photo of a person or a dark room. */
  fun looksLikePaper(page: Bitmap): Boolean = analyze(page, Options()).document

  /** What [analyze] learned from a small copy of the page. */
  internal class Analysis(
    /** Size of the small copy the analysis ran on. */
    val smallW: Int,
    val smallH: Int,
    /** Side of a grid cell, in small-copy pixels, and the grid's size. */
    val cell: Int,
    val gridW: Int,
    val gridH: Int,
    /** The colour of bare paper in each cell, 0..1. */
    val bgR: FloatArray,
    val bgG: FloatArray,
    val bgB: FloatArray,
    /** Brightness relative to the paper that becomes black, and that becomes white. */
    val black: Float,
    val white: Float,
    /** Whether this looks like a sheet of paper at all. */
    val document: Boolean,
    /** Degrees the content is turned clockwise; 0 when straight enough. */
    val angle: Float,
    /** Small-copy pixels to wipe white: dark slivers touching the edges. */
    val mask: BooleanArray?,
  )

  internal fun analyze(page: Bitmap, options: Options): Analysis {
    val w = page.width
    val h = page.height
    val scale = min(1f, ANALYSIS_SIDE.toFloat() / max(w, h))
    val sw = max(1, (w * scale).roundToInt())
    val sh = max(1, (h * scale).roundToInt())
    val small = if (sw == w && sh == h) page else Bitmap.createScaledBitmap(page, sw, sh, true)
    val px = IntArray(sw * sh)
    small.getPixels(px, 0, sw, 0, 0, sw, sh)
    if (small !== page) small.recycle()

    // 1. The paper's colour in each cell: the average of its brightest pixels.
    val cell = max(6, max(sw, sh) / GRID_CELLS)
    val gw = (sw + cell - 1) / cell
    val gh = (sh + cell - 1) / cell
    val n = gw * gh
    val r = FloatArray(n)
    val g = FloatArray(n)
    val b = FloatArray(n)
    val hist = IntArray(256)
    for (gy in 0 until gh) {
      for (gx in 0 until gw) {
        val x0 = gx * cell
        val x1 = min(sw, x0 + cell)
        val y0 = gy * cell
        val y1 = min(sh, y0 + cell)
        hist.fill(0)
        for (y in y0 until y1) for (x in x0 until x1) hist[lum(px[y * sw + x])]++
        var need = max(1, ((x1 - x0) * (y1 - y0) * PAPER_SHARE).toInt())
        var t = 255
        while (t > 0) {
          need -= hist[t]
          if (need <= 0) break
          t--
        }
        var sr = 0L
        var sg = 0L
        var sb = 0L
        var k = 0
        for (y in y0 until y1) {
          for (x in x0 until x1) {
            val p = px[y * sw + x]
            if (lum(p) >= t) {
              sr += (p shr 16) and 255
              sg += (p shr 8) and 255
              sb += p and 255
              k++
            }
          }
        }
        val c = gy * gw + gx
        r[c] = sr / (255f * k)
        g[c] = sg / (255f * k)
        b[c] = sb / (255f * k)
      }
    }
    val roughness = roughness(r, g, b, gw, gh)

    // 2. Cells filled by a logo, a photo or a coloured box don't show the paper: take the
    // paper colour from the cells around them. Shadows keep their hue and fade gradually, so
    // they are left alone and get evened out.
    repeat(2) { fillInkCells(r, g, b, gw, gh) }
    blur(r, gw, gh)
    blur(g, gw, gh)
    blur(b, gw, gh)

    // 3. Each small pixel relative to its paper, and the tone curve that follows from it.
    val gxOf = IntArray(sw)
    val gx1Of = IntArray(sw)
    val wxOf = FloatArray(sw)
    for (x in 0 until sw) {
      val f = (x + 0.5f) / cell - 0.5f
      val i0 = floor(f).toInt().coerceIn(0, gw - 1)
      gxOf[x] = i0
      gx1Of[x] = min(i0 + 1, gw - 1)
      wxOf[x] = (f - i0).coerceIn(0f, 1f)
    }
    val rel = FloatArray(sw * sh)
    val rowL = FloatArray(gw)
    for (y in 0 until sh) {
      val f = (y + 0.5f) / cell - 0.5f
      val j0 = floor(f).toInt().coerceIn(0, gh - 1)
      val j1 = min(j0 + 1, gh - 1)
      val wy = (f - j0).coerceIn(0f, 1f)
      for (i in 0 until gw) {
        val a = j0 * gw + i
        val c = j1 * gw + i
        rowL[i] = lumOf(r[a], g[a], b[a]) * (1 - wy) + lumOf(r[c], g[c], b[c]) * wy
      }
      for (x in 0 until sw) {
        val bg = rowL[gxOf[x]] * (1 - wxOf[x]) + rowL[gx1Of[x]] * wxOf[x]
        rel[y * sw + x] = lum(px[y * sw + x]) / (255f * max(bg, MIN_PAPER))
      }
    }

    // 4. Dark slivers along the edges; the levels come from what is left; then how crooked
    // the remaining ink is.
    val mask = edgeMask(BooleanArray(sw * sh) { rel[it] < EDGE_DARK }, sw, sh)
    val (black, white) = levels(rel, mask, options.strength)
    val lut = curve(black, white, options.strength)
    val dark = BooleanArray(sw * sh) { lut[index(rel[it])] < DARK }
    var paper = 0
    var counted = 0
    for (i in rel.indices) {
      if (mask != null && mask[i]) continue
      counted++
      if (rel[i] >= PAPER_LEVEL) paper++
    }
    val bgLums = FloatArray(n) { lumOf(r[it], g[it], b[it]) }.sorted()
    val document =
      counted > 0 && paper >= counted * MIN_PAPER_SHARE && roughness <= MAX_ROUGHNESS && bgLums[n / 2] >= MIN_PAPER_LUM
    val angle = skew(dark, mask, sw, sh)
    return Analysis(sw, sh, cell, gw, gh, r, g, b, black, white, document, angle, mask?.let { dilate(it, sw, sh) })
  }

  /** Applies the analysis to every pixel of [page], a band of rows at a time. */
  private fun render(page: Bitmap, a: Analysis, options: Options): Bitmap {
    val w = page.width
    val h = page.height
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val lut = curve(a.black, a.white, options.strength)
    val gray = options.look == Look.GRAY
    val sharpen = options.strength.sharpen
    val sx = a.smallW.toFloat() / w
    val sy = a.smallH.toFloat() / h
    val gw = a.gridW
    val ix0 = IntArray(w)
    val ix1 = IntArray(w)
    val wx = FloatArray(w)
    val maskX = IntArray(w)
    for (x in 0 until w) {
      val f = (x + 0.5f) * sx / a.cell - 0.5f
      val i0 = floor(f).toInt().coerceIn(0, gw - 1)
      ix0[x] = i0
      ix1[x] = min(i0 + 1, gw - 1)
      wx[x] = (f - i0).coerceIn(0f, 1f)
      maskX[x] = min(a.smallW - 1, ((x + 0.5f) * sx).toInt())
    }
    val rowR = FloatArray(gw)
    val rowG = FloatArray(gw)
    val rowB = FloatArray(gw)
    val src = IntArray(w * (STRIP + 2))
    val er = IntArray(src.size)
    val eg = IntArray(src.size)
    val eb = IntArray(src.size)
    val el = IntArray(src.size)
    val dst = IntArray(w * STRIP)
    val mask = a.mask
    // A hair-thin frame is always paper: it hides what is left of the paper's own edge.
    val frame = max(1, (min(w, h) * FRAME).roundToInt())

    var y0 = 0
    while (y0 < h) {
      val y1 = min(h, y0 + STRIP)
      val a0 = max(0, y0 - 1)
      val a1 = min(h, y1 + 1)
      page.getPixels(src, 0, w, 0, a0, w, a1 - a0)
      for (ry in 0 until a1 - a0) {
        val y = a0 + ry
        val f = (y + 0.5f) * sy / a.cell - 0.5f
        val j0 = floor(f).toInt().coerceIn(0, a.gridH - 1)
        val j1 = min(j0 + 1, a.gridH - 1)
        val wy = (f - j0).coerceIn(0f, 1f)
        for (i in 0 until gw) {
          rowR[i] = a.bgR[j0 * gw + i] * (1 - wy) + a.bgR[j1 * gw + i] * wy
          rowG[i] = a.bgG[j0 * gw + i] * (1 - wy) + a.bgG[j1 * gw + i] * wy
          rowB[i] = a.bgB[j0 * gw + i] * (1 - wy) + a.bgB[j1 * gw + i] * wy
        }
        val maskRow = min(a.smallH - 1, ((y + 0.5f) * sy).toInt()) * a.smallW
        val base = ry * w
        for (x in 0 until w) {
          val o = base + x
          if ((mask != null && mask[maskRow + maskX[x]]) || x < frame || x >= w - frame || y < frame || y >= h - frame) {
            er[o] = 255
            eg[o] = 255
            eb[o] = 255
            el[o] = 255
            continue
          }
          val p = src[o]
          val t = wx[x]
          val i0 = ix0[x]
          val i1 = ix1[x]
          val vr = ((p shr 16) and 255) / (255f * max(rowR[i0] * (1 - t) + rowR[i1] * t, MIN_PAPER))
          val vg = ((p shr 8) and 255) / (255f * max(rowG[i0] * (1 - t) + rowG[i1] * t, MIN_PAPER))
          val vb = (p and 255) / (255f * max(rowB[i0] * (1 - t) + rowB[i1] * t, MIN_PAPER))
          if (gray) {
            val e = lut[index(lumOf(vr, vg, vb))]
            er[o] = e
            eg[o] = e
            eb[o] = e
            el[o] = e
          } else {
            val cr = lut[index(vr)]
            val cg = lut[index(vg)]
            val cb = lut[index(vb)]
            er[o] = cr
            eg[o] = cg
            eb[o] = cb
            el[o] = (cr * 299 + cg * 587 + cb * 114) / 1000
          }
        }
      }
      for (y in y0 until y1) {
        val ry = y - a0
        val inner = y > 0 && y < h - 1
        for (x in 0 until w) {
          val o = ry * w + x
          var cr = er[o]
          var cg = eg[o]
          var cb = eb[o]
          if (inner && x > 0 && x < w - 1) {
            val up = o - w
            val dn = o + w
            val sum = el[up - 1] + el[up] + el[up + 1] + el[o - 1] + el[o] + el[o + 1] + el[dn - 1] + el[dn] + el[dn + 1]
            val d = (sharpen * (el[o] - sum / 9f)).roundToInt()
            if (d != 0) {
              cr = (cr + d).coerceIn(0, 255)
              cg = (cg + d).coerceIn(0, 255)
              cb = (cb + d).coerceIn(0, 255)
            }
          }
          dst[(y - y0) * w + x] = (0xFF shl 24) or (cr shl 16) or (cg shl 8) or cb
        }
      }
      out.setPixels(dst, 0, w, 0, y0, w, y1 - y0)
      y0 = y1
    }
    return out
  }

  /** Turns [bitmap] by [angle] degrees counter-clockwise onto white paper of the same size. */
  private fun straighten(bitmap: Bitmap, angle: Float): Bitmap {
    val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(Color.WHITE)
    val matrix = Matrix().apply { postRotate(-angle, bitmap.width / 2f, bitmap.height / 2f) }
    canvas.drawBitmap(bitmap, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    return out
  }

  /** Share of neighbouring cells whose paper differs a lot: high for photos, low for paper. */
  private fun roughness(r: FloatArray, g: FloatArray, b: FloatArray, gw: Int, gh: Int): Float {
    var pairs = 0
    var rough = 0
    fun compare(a: Int, c: Int) {
      val la = lumOf(r[a], g[a], b[a])
      val lc = lumOf(r[c], g[c], b[c])
      pairs++
      if (abs(la - lc) / max(max(la, lc), 0.05f) > ROUGH_STEP) rough++
    }
    for (y in 0 until gh) {
      for (x in 0 until gw) {
        if (x + 1 < gw) compare(y * gw + x, y * gw + x + 1)
        if (y + 1 < gh) compare(y * gw + x, (y + 1) * gw + x)
      }
    }
    return if (pairs == 0) 0f else rough.toFloat() / pairs
  }

  /**
   * Replaces cells much darker than, or a different colour from, the cells around them with
   * the paper colour of their neighbourhood.
   */
  private fun fillInkCells(r: FloatArray, g: FloatArray, b: FloatArray, gw: Int, gh: Int) {
    val n = gw * gh
    val l = FloatArray(n) { lumOf(r[it], g[it], b[it]) }
    val u = FloatArray(n) { (r[it] - l[it]) / max(l[it], 0.05f) }
    val v = FloatArray(n) { (b[it] - l[it]) / max(l[it], 0.05f) }
    val nr = r.copyOf()
    val ng = g.copyOf()
    val nb = b.copyOf()
    val ls = FloatArray(25)
    val us = FloatArray(25)
    val vs = FloatArray(25)
    for (y in 0 until gh) {
      for (x in 0 until gw) {
        var k = 0
        for (dy in -2..2) {
          val yy = y + dy
          if (yy !in 0 until gh) continue
          for (dx in -2..2) {
            val xx = x + dx
            if (xx !in 0 until gw) continue
            val c = yy * gw + xx
            ls[k] = l[c]
            us[k] = u[c]
            vs[k] = v[c]
            k++
          }
        }
        val ml = median(ls, k)
        val mu = median(us, k)
        val mv = median(vs, k)
        val c = y * gw + x
        if (l[c] < ml * INK_CELL_DARKER || hypot(u[c] - mu, v[c] - mv) > INK_CELL_HUE) {
          val cr = ml * (1 + mu)
          val cb = ml * (1 + mv)
          nr[c] = cr.coerceIn(0f, 1f)
          nb[c] = cb.coerceIn(0f, 1f)
          ng[c] = ((ml - 0.299f * cr - 0.114f * cb) / 0.587f).coerceIn(0f, 1f)
        }
      }
    }
    nr.copyInto(r)
    ng.copyInto(g)
    nb.copyInto(b)
  }

  private fun median(values: FloatArray, count: Int): Float {
    val sorted = values.copyOf(count)
    sorted.sort()
    return sorted[count / 2]
  }

  /** A 3×3 weighted blur of a grid, so the paper estimate changes smoothly. */
  private fun blur(values: FloatArray, gw: Int, gh: Int) {
    val copy = values.copyOf()
    for (y in 0 until gh) {
      for (x in 0 until gw) {
        var sum = 0f
        var weight = 0f
        for (dy in -1..1) {
          val yy = (y + dy).coerceIn(0, gh - 1)
          for (dx in -1..1) {
            val xx = (x + dx).coerceIn(0, gw - 1)
            val wgt = (if (dx == 0) 2f else 1f) * (if (dy == 0) 2f else 1f)
            sum += copy[yy * gw + xx] * wgt
            weight += wgt
          }
        }
        values[y * gw + x] = sum / weight
      }
    }
  }

  /**
   * The levels that become black and white. Normally the darkest 1% of the page becomes black
   * (but a page with little ink is only stretched so far) and the paper turns white at the
   * strength's white point. If even the darkest ink is lighter than that, the ink is faint
   * (thermal paper, a pale photocopy): the levels then close in on it, so it gets darker
   * instead of vanishing.
   */
  private fun levels(rel: FloatArray, mask: BooleanArray?, strength: Strength): Pair<Float, Float> {
    val hist = IntArray(LUT_SIZE)
    var total = 0
    for (i in rel.indices) {
      if (mask != null && mask[i]) continue
      hist[index(rel[i])]++
      total++
    }
    if (total == 0) return 0f to strength.white
    fun percentile(share: Float): Float {
      var need = max(1, (total * share).toInt())
      var i = 0
      while (i < LUT_SIZE - 1) {
        need -= hist[i]
        if (need <= 0) break
        i++
      }
      return i / LUT_SCALE
    }
    val ink = percentile(0.01f)
    val paper = percentile(0.5f)
    if (ink > strength.white - FAINT_MARGIN && ink < paper - MIN_INK_CONTRAST) {
      val white = min(min(ink + (1 - ink) * strength.faintReach, paper - PAPER_NOISE), MAX_WHITE)
      return max(0f, ink - strength.faintBlack) to max(white, ink + 0.02f)
    }
    val black = min(ink, strength.blackCap)
    // Pale but not that pale: without this, a half-faded receipt would come out greyer than a
    // nearly blank one.
    val paleBlack = ink - strength.faintBlack
    if (paleBlack > black && ink < paper - MIN_INK_CONTRAST) {
      return paleBlack to max(strength.white, min(ink + (1 - ink) * strength.faintReach, paper - PAPER_NOISE))
    }
    return black to strength.white
  }

  /** Maps a pixel's brightness relative to its paper to the output level, 0..255. */
  private fun curve(black: Float, white: Float, strength: Strength): IntArray {
    val span = max(white - black, 0.02f)
    return IntArray(LUT_SIZE) { i ->
      val t = ((i / LUT_SCALE - black) / span).coerceIn(0f, 1f)
      (t.pow(strength.gamma) * 255f + 0.5f).toInt().coerceIn(0, 255)
    }
  }

  /**
   * Dark areas that run along the edge of the picture, such as the table showing past a
   * crooked crop or the shadow of a curled or wavy paper edge, kept within a band along the
   * edges. "Along the edge" means within a hair of it ([EDGE_SEED]) for a stretch: lines and
   * letters that merely reach the edge are too short there to count.
   */
  private fun edgeMask(dark: BooleanArray, w: Int, h: Int): BooleanArray? {
    val band = max(3, (min(w, h) * EDGE_BAND).roundToInt())
    val minContact = max(4, (max(w, h) * EDGE_CONTACT).roundToInt())
    val seed = max(2, (min(w, h) * EDGE_SEED).roundToInt())
    val seen = BooleanArray(w * h)
    val mask = BooleanArray(w * h)
    val queue = IntArray(w * h)
    var any = false
    fun flood(start: Int) {
      if (!dark[start] || seen[start]) return
      var head = 0
      var tail = 0
      queue[tail++] = start
      seen[start] = true
      var contact = 0
      while (head < tail) {
        val p = queue[head++]
        val x = p % w
        val y = p / w
        if (x < seed || y < seed || x >= w - seed || y >= h - seed) contact++
        for (d in 0 until 4) {
          val nx = x + DX[d]
          val ny = y + DY[d]
          if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
          if (nx >= band && ny >= band && nx < w - band && ny < h - band) continue
          val q = ny * w + nx
          if (seen[q] || !dark[q]) continue
          seen[q] = true
          queue[tail++] = q
        }
      }
      if (contact >= minContact) {
        any = true
        for (i in 0 until tail) mask[queue[i]] = true
      }
    }
    for (y in 0 until h) {
      if (y < seed || y >= h - seed) {
        for (x in 0 until w) flood(y * w + x)
      } else {
        for (x in 0 until seed) {
          flood(y * w + x)
          flood(y * w + w - 1 - x)
        }
      }
    }
    return if (any) mask else null
  }

  private val DX = intArrayOf(1, -1, 0, 0)
  private val DY = intArrayOf(0, 0, 1, -1)

  /** Grows [mask] by one pixel, so the wiped edge doesn't leave a grey seam. */
  private fun dilate(mask: BooleanArray, w: Int, h: Int): BooleanArray {
    val out = mask.copyOf()
    for (y in 0 until h) {
      for (x in 0 until w) {
        if (!mask[y * w + x]) continue
        if (x > 0) out[y * w + x - 1] = true
        if (x < w - 1) out[y * w + x + 1] = true
        if (y > 0) out[(y - 1) * w + x] = true
        if (y < h - 1) out[(y + 1) * w + x] = true
      }
    }
    return out
  }

  /**
   * How many degrees clockwise the lines of ink run: the angle at which projecting the ink
   * onto the side of the page gives the sharpest peaks (one per line of text or ruled line).
   * 0 when the page is straight enough, has too little ink, or no angle is clearly better.
   */
  private fun skew(dark: BooleanArray, mask: BooleanArray?, w: Int, h: Int): Float {
    var count = 0
    for (i in dark.indices) if (dark[i] && (mask == null || !mask[i])) count++
    if (count < MIN_INK) return 0f
    val step = max(1, count / MAX_INK_SAMPLES)
    val xs = FloatArray(count / step + 1)
    val ys = FloatArray(xs.size)
    var n = 0
    var seen = 0
    for (i in dark.indices) {
      if (!dark[i] || (mask != null && mask[i])) continue
      if (seen++ % step != 0 || n >= xs.size) continue
      xs[n] = i % w - w / 2f
      ys[n] = i / w - h / 2f
      n++
    }
    val offset = (w + h) / 2 + 2
    val bins = IntArray(offset * 2 + 1)
    fun score(degrees: Float): Double {
      bins.fill(0)
      val rad = Math.toRadians(degrees.toDouble())
      val s = sin(rad).toFloat()
      val c = cos(rad).toFloat()
      for (i in 0 until n) bins[(ys[i] * c - xs[i] * s).roundToInt() + offset]++
      var sum = 0.0
      for (v in bins) sum += v.toDouble() * v
      return sum
    }
    val straight = score(0f)
    var best = 0f
    var bestScore = straight
    var a = -MAX_ANGLE
    while (a <= MAX_ANGLE + 1e-3f) {
      val s = score(a)
      if (s > bestScore) {
        bestScore = s
        best = a
      }
      a += COARSE_STEP
    }
    val center = best
    a = center - COARSE_STEP
    while (a <= center + COARSE_STEP + 1e-3f) {
      val s = score(a)
      if (s > bestScore) {
        bestScore = s
        best = a
      }
      a += FINE_STEP
    }
    if (abs(best) < MIN_ANGLE || bestScore < straight * MIN_GAIN) return 0f
    return best
  }

  private fun lum(p: Int): Int = (((p shr 16) and 255) * 299 + ((p shr 8) and 255) * 587 + (p and 255) * 114) / 1000

  private fun lumOf(r: Float, g: Float, b: Float): Float = 0.299f * r + 0.587f * g + 0.114f * b

  private fun index(v: Float): Int = (v * LUT_SCALE).toInt().coerceIn(0, LUT_SIZE - 1)

  /** The analysis runs on a copy about this big: plenty to see the paper and the lines. */
  private const val ANALYSIS_SIDE = 1000
  /** Grid cells across the long side; each is a few lines of text tall. */
  private const val GRID_CELLS = 32
  /** The brightest tenth of a cell is taken to be bare paper. */
  private const val PAPER_SHARE = 0.10f
  private const val MIN_PAPER = 0.04f
  private const val INK_CELL_DARKER = 0.6f
  private const val INK_CELL_HUE = 0.15f
  private const val ROUGH_STEP = 0.2f
  private const val MAX_ROUGHNESS = 0.3f
  private const val PAPER_LEVEL = 0.75f
  private const val MIN_PAPER_SHARE = 0.5f
  private const val MIN_PAPER_LUM = 0.2f
  /** Relative brightness below which an area touching the edge may be table, not paper. */
  private const val EDGE_DARK = 0.5f
  /** Ink within this much of the white point is at risk of vanishing. */
  private const val FAINT_MARGIN = 0.06f
  /** Below this much contrast with the paper, "ink" is just paper texture. */
  private const val MIN_INK_CONTRAST = 0.06f
  /** How far under typical paper the white point stays, so paper grain stays white. */
  private const val PAPER_NOISE = 0.03f
  private const val MAX_WHITE = 0.97f
  /** Output levels below this count as ink. */
  private const val DARK = 128
  private const val EDGE_BAND = 0.06f
  private const val EDGE_CONTACT = 0.02f
  private const val EDGE_SEED = 0.012f
  private const val FRAME = 0.008f
  private const val MIN_INK = 200
  private const val MAX_INK_SAMPLES = 60_000
  private const val MAX_ANGLE = 5f
  private const val COARSE_STEP = 0.25f
  private const val FINE_STEP = 0.05f
  internal const val MIN_ANGLE = 0.3f
  private const val MIN_GAIN = 1.03
  private const val LUT_SCALE = 512f
  private const val LUT_SIZE = 1024
  private const val STRIP = 64
}
