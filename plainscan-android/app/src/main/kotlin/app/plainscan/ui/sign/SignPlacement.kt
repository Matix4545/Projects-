package app.plainscan.ui.sign

import android.graphics.RectF
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow

/** Where a signature sits on a page: its centre and its width, as fractions of the page's. */
data class SignPlacement(val centerX: Float = 0.5f, val centerY: Float = 0.82f, val width: Float = 0.36f) {
  companion object {
    val Saver: Saver<SignPlacement, Any> = listSaver(save = { listOf(it.centerX, it.centerY, it.width) }, restore = { SignPlacement(it[0], it[1], it[2]) })
  }
}

/**
 * Moves and sizes a signature so that all of it stays on the page. [ratio] is the signature's
 * height ÷ width, and [pageAspect] the page's.
 */
data class SignFrame(val ratio: Float, val pageAspect: Float) {
  /** The page is taller than wide, so the same length is a smaller fraction of its height. */
  private val heightPerWidth = ratio / pageAspect

  private val largest = min(MOST, MOST / heightPerWidth)
  private val smallest = min(LEAST, largest)

  fun fit(place: SignPlacement): SignPlacement {
    val w = place.width.coerceIn(smallest, largest)
    val h = w * heightPerWidth
    return SignPlacement(place.centerX.coerceIn(w / 2, 1 - w / 2), place.centerY.coerceIn(h / 2, 1 - h / 2), w)
  }

  fun box(place: SignPlacement): RectF {
    val h = place.width * heightPerWidth
    return RectF(place.centerX - place.width / 2, place.centerY - h / 2, place.centerX + place.width / 2, place.centerY + h / 2)
  }

  /** Pulls the bottom right corner by [dx] and [dy], fractions of the page, while the opposite one stays put. */
  fun pull(place: SignPlacement, dx: Float, dy: Float): SignPlacement {
    val from = box(fit(place))
    // How far the finger went along the signature's diagonal, both ways measured in page widths.
    val along = (dx + dy * pageAspect * ratio) / (1 + ratio * ratio)
    val room = min(1 - from.left, (1 - from.top) / heightPerWidth)
    val w = (from.width() + along).coerceIn(smallest, min(largest, room).coerceAtLeast(smallest))
    return fit(SignPlacement(from.left + w / 2, from.top + w * heightPerWidth / 2, w))
  }

  /** The size as a position on a slider, 0 to 1. Each step changes it by the same proportion, so small sizes are easy to pick too. */
  fun sliderOf(place: SignPlacement): Float =
    if (largest <= smallest) 0f else (ln(place.width.coerceIn(smallest, largest) / smallest) / ln(largest / smallest)).coerceIn(0f, 1f)

  fun resize(place: SignPlacement, slider: Float): SignPlacement =
    fit(fit(place).copy(width = smallest * (largest / smallest).pow(slider.coerceIn(0f, 1f))))

  private companion object {
    const val LEAST = 0.05f
    const val MOST = 0.96f
  }
}
