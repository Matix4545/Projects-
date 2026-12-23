package app.plainscan.data

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shrinks page images so a whole PDF fits under a size limit, such as the 2 MB many
 * government and school portals accept. It lowers resolution and JPEG quality together, one
 * step at a time, and picks the best-looking step that fits. The steps stop at a resolution
 * where ordinary printed text is still readable.
 */
object PageCompressor {
  /** One step of the ladder: longest side in pixels and JPEG quality. */
  data class Step(val longSide: Int, val quality: Int)

  /** Best first. 1240 px on the long side of a letter-size page is about 150 dpi. */
  val STEPS =
    listOf(
      Step(2400, 82),
      Step(2200, 75),
      Step(2000, 68),
      Step(1800, 62),
      Step(1650, 56),
      Step(1500, 52),
      Step(1380, 48),
      Step(1240, 44),
      Step(1120, 40),
      Step(1000, 36),
      Step(900, 32),
      Step(800, 30),
    )

  /** Bytes a PDF adds around its images, per page and in total. Generous on purpose. */
  const val PDF_OVERHEAD_PER_PAGE = 600L
  const val PDF_OVERHEAD = 2_000L

  /** Re-encodes one page at [step]; never makes it larger than it already is. */
  fun encode(source: File, step: Step): ByteArray {
    val bitmap = Images.decodeSampled(source, step.longSide) ?: error("Can't read ${source.name}")
    val longSide = max(bitmap.width, bitmap.height)
    val scaled =
      if (longSide > step.longSide) {
        val s = step.longSide.toFloat() / longSide
        Bitmap.createScaledBitmap(bitmap, (bitmap.width * s).roundToInt(), (bitmap.height * s).roundToInt(), true)
      } else {
        bitmap
      }
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, step.quality, out)
    if (scaled !== bitmap) scaled.recycle()
    bitmap.recycle()
    val bytes = out.toByteArray()
    val original = source.length()
    return if (original in 1..bytes.size.toLong()) Vault.read(source) else bytes
  }

  /** The size a PDF of pages totalling [imageBytes] will have. */
  fun pdfSize(imageBytes: Long, pages: Int): Long = imageBytes + PDF_OVERHEAD + PDF_OVERHEAD_PER_PAGE * pages
}
