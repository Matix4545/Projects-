package app.plainscan.data

import android.graphics.Bitmap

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
    val outline = if (crop) PageFinder.find(photo) else null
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
