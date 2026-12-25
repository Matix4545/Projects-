package app.plainscan.pdf

/** Paper size used when building a PDF. Sizes are in PDF points (1/72 inch). */
enum class PaperSize {
  /** Page is shaped like the scan itself, with the long side as long as A4's. */
  FIT,
  A4,
  LETTER,
}

/** Where a page image sits on its PDF page, in points, origin at the bottom left. */
data class PageLayout(
  val pageWidth: Double,
  val pageHeight: Double,
  val x: Double,
  val y: Double,
  val width: Double,
  val height: Double,
) {
  companion object {
    private const val A4_SHORT = 595.28
    private const val A4_LONG = 841.89
    private const val LETTER_SHORT = 612.0
    private const val LETTER_LONG = 792.0

    fun of(imageWidth: Int, imageHeight: Int, paper: PaperSize): PageLayout {
      require(imageWidth > 0 && imageHeight > 0) { "Empty image" }
      val landscape = imageWidth > imageHeight
      if (paper == PaperSize.FIT) {
        val scale = A4_LONG / maxOf(imageWidth, imageHeight)
        val w = imageWidth * scale
        val h = imageHeight * scale
        return PageLayout(w, h, 0.0, 0.0, w, h)
      }
      val (short, long) =
        when (paper) {
          PaperSize.A4 -> A4_SHORT to A4_LONG
          else -> LETTER_SHORT to LETTER_LONG
        }
      val pageW = if (landscape) long else short
      val pageH = if (landscape) short else long
      // Fit inside the page, centred, keeping the scan's proportions.
      val scale = minOf(pageW / imageWidth, pageH / imageHeight)
      val w = imageWidth * scale
      val h = imageHeight * scale
      return PageLayout(pageW, pageH, (pageW - w) / 2, (pageH - h) / 2, w, h)
    }
  }
}
