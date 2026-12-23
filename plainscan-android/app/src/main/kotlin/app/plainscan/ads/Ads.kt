package app.plainscan.ads

import android.app.Activity
import android.content.Context
import androidx.core.content.edit
import app.plainscan.pro.ProStore
import kotlinx.coroutines.flow.StateFlow

/**
 * When the free version shows an ad. There are two and no more:
 *
 * 1. A card among the documents of the home page, once there are a few of them.
 * 2. A full-screen one when someone has sent or saved a PDF and goes back to the home page, at
 *    most once a day and not with their first documents.
 *
 * Never when the app opens, never before scanning, and never with Pro: then the ads library
 * isn't even started.
 */
class Ads(context: Context, private val source: AdSource, private val pro: ProStore, private val now: () -> Long = System::currentTimeMillis) {
  private val prefs = context.getSharedPreferences("ads", Context.MODE_PRIVATE)
  /** Whether a PDF has gone out since the last time the home page was reached. */
  private var sent = false

  val included: Boolean
    get() = source.included

  val card: StateFlow<AdCard?>
    get() = source.card

  val privacyChoices: StateFlow<Boolean>
    get() = source.privacyChoices

  private val paid: Boolean
    get() = pro.state.value.active

  private val shownToday: Boolean
    // A clock that was set back must not keep the ad away for longer than a day.
    get() = now() - prefs.getLong(KEY_LAST_FULL_SCREEN, 0) in 0 until DAY_MS

  /** The home page is in front, with this many documents. */
  fun homeShown(activity: Activity, documents: Int) {
    if (paid) source.clear() else if (documents >= DOCUMENTS_BEFORE_CARD) source.loadCard(activity)
  }

  /** A PDF has just been sent or saved. */
  fun documentSent(activity: Activity) {
    if (!included || paid) return
    val count = prefs.getInt(KEY_SENT, 0) + 1
    prefs.edit { putInt(KEY_SENT, count) }
    if (count < SENT_BEFORE_FULL_SCREEN || shownToday) return
    sent = true
    source.loadFullScreen(activity)
  }

  /** Done with a document, back to the home page. */
  fun documentLeft(activity: Activity) {
    if (!sent) return
    sent = false
    if (paid || shownToday) return
    source.showFullScreen(activity) { prefs.edit { putLong(KEY_LAST_FULL_SCREEN, now()) } }
  }

  fun openPrivacyChoices(activity: Activity) = source.openPrivacyChoices(activity)

  companion object {
    const val DOCUMENTS_BEFORE_CARD = 3
    const val SENT_BEFORE_FULL_SCREEN = 3
    private const val DAY_MS = 24 * 60 * 60_000L
    private const val KEY_SENT = "sent"
    private const val KEY_LAST_FULL_SCREEN = "last_full_screen"
  }
}
