package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How a page was made from its untouched photo, which is kept so the page can be made again in
 * another way: which part of the photo it is, and what was done to it.
 */
data class PageSource(
  /** File name of the photo. */
  val photo: String,
  /** The sheet in the photo; null when the page is the whole photo. */
  val outline: PageOutline? = null,
  /** Whether lines bent by folds or curls were straightened. */
  val straighten: Boolean = false,
  /** How it was cleaned up; null when its colours are the photo's. */
  val look: PageEnhancer.Options? = null,
) {
  /** Whether the page is just the photo. */
  val untouched: Boolean
    get() = outline == null && !straighten && look == null
}

/** Turns a photo into a page: cuts the sheet out, lays it flat, straightens its lines, cleans it up. */
object PageMaker {
  /**
   * Makes a page from [photo] (kept as [name]) the way the app thinks best: with [crop], the
   * sheet it finds is cut out and its lines straightened; with [clean], a page that looks like
   * paper is cleaned up. Null when the photo is best left as it is.
   */
  fun auto(photo: Bitmap, name: String, crop: Boolean, clean: Boolean, maxSide: Int): Pair<Bitmap, PageSource>? {
    val outline = if (crop) PageFinder.find(photo)?.takeIf { isSheet(it, photo) } else null
    val sheet = sheet(photo, PageSource(name, outline), maxSide)
    val paper = crop && PageEnhancer.looksLikePaper(sheet)
    val flat = replacing(sheet, photo) { if (paper) PageFlattener.flatten(it) else null }
    var look: PageEnhancer.Options? = null
    val page =
      replacing(flat, photo) {
        val options = PageEnhancer.Options()
        (if (clean) PageEnhancer.enhance(it, options, onlyDocuments = true) else null)?.also { look = options }
      }
    return if (page === photo) null else page to PageSource(name, outline, straighten = paper, look = look)
  }

  /**
   * Whether what [outline] surrounds can be the sheet itself, and not something printed on it: the
   * black stripe on the back of a card, or a block of colour. With nobody looking, leaving some
   * table in is better than leaving half a card out.
   */
  private fun isSheet(outline: PageOutline, photo: Bitmap): Boolean {
    if (outline.looksLikeCard(photo.width, photo.height)) return true
    // Already cut to the edges of a card, so there is no sheet of another shape in it.
    if (max(photo.width, photo.height).toFloat() / min(photo.width, photo.height) in CARD) return false
    val w = 48
    val h = (48 * photo.height / photo.width.toFloat()).roundToInt().coerceIn(12, 192)
    val small = Images.shrink(photo, w, h)
    val inside = mutableListOf<Int>()
    val outside = mutableListOf<Int>()
    for (y in 0 until h) {
      for (x in 0 until w) {
        val c = small.getPixel(x, y)
        (if (outline.surrounds((x + 0.5f) / w, (y + 0.5f) / h)) inside else outside) += Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)
      }
    }
    if (small !== photo) small.recycle()
    if (inside.isEmpty() || outside.isEmpty()) return true
    // Paper may be darker than the table, but not black on white.
    return inside.sorted()[inside.size / 2] >= outside.sorted()[outside.size / 2] * 0.45f
  }

  /** Long side ÷ short side of a card (1.586), give or take how well it was cut. */
  private val CARD = 1.5f..1.68f

  /** Makes a page from [photo] as [source] says. May be [photo] itself. */
  fun make(photo: Bitmap, source: PageSource, maxSide: Int): Bitmap =
    replacing(sheet(photo, source, maxSide), photo) { page -> source.look?.let { PageEnhancer.enhance(page, it) } }

  /** The same without cleaning it up: the sheet, flat, in the photo's own colours. */
  fun sheet(photo: Bitmap, source: PageSource, maxSide: Int): Bitmap {
    val cut = source.outline?.let { PageCutter.cut(photo, it, maxSide) } ?: photo
    return replacing(cut, photo) { if (source.straighten) PageFlattener.flatten(it) else null }
  }

  /** What [step] makes of [page], letting go of [page] unless it is the photo; or [page], when it makes nothing. */
  private inline fun replacing(page: Bitmap, photo: Bitmap, step: (Bitmap) -> Bitmap?): Bitmap {
    val next = step(page) ?: return page
    if (page !== photo && page !== next) page.recycle()
    return next
  }
}
