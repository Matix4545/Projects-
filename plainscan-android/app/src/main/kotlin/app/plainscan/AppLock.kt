package app.plainscan

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import app.plainscan.data.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keeps the scans behind the phone's own lock (fingerprint, face, pattern or PIN) when the user
 * asks for it. Android does the checking and only says yes or no, so the app never sees a
 * fingerprint or a PIN and needs no permission.
 */
class AppLock(private val context: Context, private val settings: AppSettings) {
  private val _locked = MutableStateFlow(settings.current.lock)
  val locked: StateFlow<Boolean> = _locked.asStateFlow()

  private var leftAt: Long? = null
  private var confirmedAt: Long? = null

  private val keyguard: KeyguardManager?
    get() = context.getSystemService(KeyguardManager::class.java)

  /** Whether this phone has a screen lock to ask for. */
  val available: Boolean
    get() = keyguard?.isDeviceSecure == true

  fun onLeave() {
    leftAt = SystemClock.elapsedRealtime()
  }

  /**
   * Locks again after a while away, and says whether it has been that long. Scanning and sharing
   * leave the app too, so not at once.
   */
  fun onReturn(): Boolean {
    val away = leftAt?.let { SystemClock.elapsedRealtime() - it } ?: return false
    leftAt = null
    if (away < GRACE_MS) return false
    if (settings.current.lock) _locked.value = true
    return true
  }

  fun unlock() {
    _locked.value = false
    confirmedAt = SystemClock.elapsedRealtime()
  }

  /** Whether the owner opened the app a moment ago, so as not to ask twice in a row. */
  val justUnlocked: Boolean
    get() = confirmedAt?.let { SystemClock.elapsedRealtime() - it < JUST_NOW_MS } == true

  /** Android's screen asking for the fingerprint or PIN; null if the phone has no lock any more. */
  @Suppress("DEPRECATION") // Its replacement needs a permission; this offers the same screen.
  fun request(title: String, body: String): Intent? =
    keyguard?.takeIf { it.isDeviceSecure }?.createConfirmDeviceCredentialIntent(title, body)

  private companion object {
    const val GRACE_MS = 2 * 60_000L
    const val JUST_NOW_MS = 10_000L
  }
}
