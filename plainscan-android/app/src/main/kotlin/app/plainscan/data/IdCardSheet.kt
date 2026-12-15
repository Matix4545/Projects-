package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min

/**
 * Lays out the front and back of an ID card on one letter-size (or A4) page, at the card's real
 * size, the way a photocopier's ID-copy mode does. Printing the page at 100% gives a true-size
 * copy. Optionally stamps a see-through "SOLO PARA TRÁMITE" mark across both sides, so a copy
 * handed in for one errand can't be reused for another.
 */
object IdCardSheet {
  private const val DPI = 300f
  private const val MM_PER_INCH = 25.4f

  /** Page sizes at 300 dpi. */
  const val LETTER_WIDTH = 2550
  const val LETTER_HEIGHT = 3300
  const val A4_WIDTH = 2480
  const val A4_HEIGHT = 3508

  /** ID-1 cards (INE, driving licences, bank cards): 85.6 × 54 mm. */
  const val ID1_LONG_MM = 85.6f

  /** ID-3 (passport data pages): 125 × 88 mm. */
  const val ID3_LONG_MM = 125f

  /** Long side ÷ short side: ID-1 is 1.586, ID-3 is 1.42. Anything squarer is treated as ID-3. */
  private const val ID1_MIN_RATIO = 1.5f

  /** Where the centre of each side goes, as a fraction of the page height. */
  private const val FRONT_CENTER = 0.28f
  private const val BACK_CENTER = 0.62f

  const val DEFAULT_WATERMARK = "SOLO PARA TRÁMITE"

  fun mmToPx(mm: Float): Float = mm / MM_PER_INCH * DPI

  /** The size, in page pixels, that a scanned side should be drawn at. */
  fun realSize(width: Int, height: Int): Pair<Float, Float> {
    val long = max(width, height).toFloat()
    val short = min(width, height).toFloat().coerceAtLeast(1f)
    val longMm = if (long / short >= ID1_MIN_RATIO) ID1_LONG_MM else ID3_LONG_MM
    val scale = mmToPx(longMm) / long
    return width * scale to height * scale
  }

  /**
   * Composes [front] and, if given, [back] onto a white page. [watermark] is the text to stamp
   * across the card, or null for none; [date] is added after it.
   */
  fun compose(front: Bitmap, back: Bitmap?, a4: Boolean, watermark: String?, date: String = ""): Bitmap {
    val width = if (a4) A4_WIDTH else LETTER_WIDTH
    val height = if (a4) A4_HEIGHT else LETTER_HEIGHT
    val page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(page)
    canvas.drawColor(Color.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val outline =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.rgb(0xD0, 0xD0, 0xD0)
      }
    fun place(side: Bitmap, centerY: Float) {
      val (w, h) = realSize(side.width, side.height)
      val left = (width - w) / 2f
      val top = centerY - h / 2f
      val rect = RectF(left, top, left + w, top + h)
      canvas.drawBitmap(side, null, rect, paint)
      // A faint outline shows where to cut, even for cards with white edges.
      canvas.drawRect(rect, outline)
      if (!watermark.isNullOrBlank()) stamp(canvas, rect, listOf(watermark.trim(), date).filter { it.isNotBlank() }.joinToString(" · "))
    }
    place(front, height * FRONT_CENTER)
    if (back != null) place(back, height * BACK_CENTER)
    return page
  }

  /** Repeats [text] diagonally across [rect], see-through so the card stays readable. */
  private fun stamp(canvas: Canvas, rect: RectF, text: String) {
    val paint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(0x55, 0xC6, 0x28, 0x28)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = rect.height() / 9f
      }
    // Long custom texts get smaller so each line still fits across the card.
    val maxWidth = rect.width() * 1.05f
    val measured = paint.measureText(text)
    if (measured > maxWidth) paint.textSize *= maxWidth / measured
    canvas.save()
    canvas.clipRect(rect)
    canvas.rotate(-22f, rect.centerX(), rect.centerY())
    val step = paint.textSize * 2.6f
    var y = rect.centerY() - step * 2
    while (y <= rect.centerY() + step * 2) {
      canvas.drawText(text, rect.centerX(), y + paint.textSize / 3, paint)
      y += step
    }
    canvas.restore()
  }
}
