package app.plainscan.data

import android.content.Context
import androidx.core.content.edit
import app.plainscan.pdf.PaperSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How big a shared PDF may be. The limits sit a little under the round numbers, so the file
 * passes whether a portal counts a megabyte as 1,000,000 or 1,048,576 bytes.
 */
enum class ExportSize(val limitBytes: Long?) {
  ORIGINAL(null),
  /** SAT, IMSS, Infonavit and most school portals take files under 2 MB. */
  PORTAL(1_900_000),
  /** Comfortable for email and WhatsApp on a slow connection. */
  CHAT(950_000),
}

data class Settings(
  val paperSize: PaperSize = PaperSize.FIT,
  val galleryImport: Boolean = true,
  val shareAfterScan: Boolean = false,
  val recognizeText: Boolean = true,
  /** Go on with what a scan turns out to be: a receipt to the expenses, a card to a contact… */
  val recognizeScans: Boolean = true,
  /** Open the scanner as soon as the app starts, instead of the home page. */
  val scanOnStart: Boolean = false,
  val exportSize: ExportSize = ExportSize.ORIGINAL,
  /** Cut new scans along the edges of the sheet, and square them up. */
  val autoCrop: Boolean = true,
  /** Clean up new scans: white paper, dark ink, no dark edges. */
  val autoEnhance: Boolean = true,
  /** Ask for the phone's fingerprint, face or PIN before showing anything. */
  val lock: Boolean = false,
  /** The app's language, or null for the phone's. */
  val language: AppLanguage? = null,
  /** When the last copy of everything was saved (see [app.plainscan.backup.Backup]), or 0. */
  val lastCopyAt: Long = 0,
  /** When the person last said "not now" to saving one, or 0. */
  val copyDismissedAt: Long = 0,
  /** Whether the last copy was given a password: the next one starts from there. */
  val copyPassword: Boolean = false,
  /** Ask about protecting ID cards, bank statements and the like when they are opened. */
  val askToProtect: Boolean = true,
  /** Whether someone without Pro has turned down protecting a document: they aren't asked again. */
  val protectDeclined: Boolean = false,
  /** Whether what protecting a document means has been explained. */
  val protectExplained: Boolean = false,
  /** Whether Pro has been shown without being asked for, after the first scan. It is once in a lifetime. */
  val proOffered: Boolean = false,
)

/** User preferences, kept in a small private preferences file. */
class AppSettings(context: Context) {
  private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
  private val _state = MutableStateFlow(read())
  val state: StateFlow<Settings> = _state.asStateFlow()

  val current: Settings
    get() = _state.value

  fun update(change: (Settings) -> Settings) {
    val next = change(_state.value)
    prefs.edit {
      putString(KEY_PAPER, next.paperSize.name)
      putBoolean(KEY_GALLERY, next.galleryImport)
      putBoolean(KEY_SHARE_AFTER, next.shareAfterScan)
      putBoolean(KEY_OCR, next.recognizeText)
      putBoolean(KEY_RECOGNIZE, next.recognizeScans)
      putBoolean(KEY_SCAN_ON_START, next.scanOnStart)
      putString(KEY_EXPORT_SIZE, next.exportSize.name)
      putBoolean(KEY_AUTO_CROP, next.autoCrop)
      putBoolean(KEY_AUTO_ENHANCE, next.autoEnhance)
      putBoolean(KEY_LOCK, next.lock)
      putString(KEY_LANGUAGE, next.language?.name)
      putLong(KEY_LAST_COPY, next.lastCopyAt)
      putLong(KEY_COPY_DISMISSED, next.copyDismissedAt)
      putBoolean(KEY_COPY_PASSWORD, next.copyPassword)
      putBoolean(KEY_ASK_TO_PROTECT, next.askToProtect)
      putBoolean(KEY_PROTECT_DECLINED, next.protectDeclined)
      putBoolean(KEY_PROTECT_EXPLAINED, next.protectExplained)
      putBoolean(KEY_PRO_OFFERED, next.proOffered)
    }
    _state.value = next
  }

  private fun read(): Settings {
    val defaults = Settings()
    return Settings(
      paperSize = prefs.getString(KEY_PAPER, null)?.let { runCatching { PaperSize.valueOf(it) }.getOrNull() } ?: defaults.paperSize,
      galleryImport = prefs.getBoolean(KEY_GALLERY, defaults.galleryImport),
      shareAfterScan = prefs.getBoolean(KEY_SHARE_AFTER, defaults.shareAfterScan),
      recognizeText = prefs.getBoolean(KEY_OCR, defaults.recognizeText),
      recognizeScans = prefs.getBoolean(KEY_RECOGNIZE, defaults.recognizeScans),
      scanOnStart = prefs.getBoolean(KEY_SCAN_ON_START, defaults.scanOnStart),
      exportSize =
        prefs.getString(KEY_EXPORT_SIZE, null)?.let { runCatching { ExportSize.valueOf(it) }.getOrNull() } ?: defaults.exportSize,
      autoCrop = prefs.getBoolean(KEY_AUTO_CROP, defaults.autoCrop),
      autoEnhance = prefs.getBoolean(KEY_AUTO_ENHANCE, defaults.autoEnhance),
      lock = prefs.getBoolean(KEY_LOCK, defaults.lock),
      language = prefs.getString(KEY_LANGUAGE, null)?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() },
      lastCopyAt = prefs.getLong(KEY_LAST_COPY, 0),
      copyDismissedAt = prefs.getLong(KEY_COPY_DISMISSED, 0),
      copyPassword = prefs.getBoolean(KEY_COPY_PASSWORD, defaults.copyPassword),
      askToProtect = prefs.getBoolean(KEY_ASK_TO_PROTECT, defaults.askToProtect),
      protectDeclined = prefs.getBoolean(KEY_PROTECT_DECLINED, defaults.protectDeclined),
      protectExplained = prefs.getBoolean(KEY_PROTECT_EXPLAINED, defaults.protectExplained),
      proOffered = prefs.getBoolean(KEY_PRO_OFFERED, defaults.proOffered),
    )
  }

  private companion object {
    const val KEY_PAPER = "paper_size"
    const val KEY_GALLERY = "gallery_import"
    const val KEY_SHARE_AFTER = "share_after_scan"
    const val KEY_OCR = "recognize_text"
    const val KEY_RECOGNIZE = "recognize_scans"
    /** Until 1.3 "scan_on_start" was on by default and saved as such, so that says nothing about what people want. */
    const val KEY_SCAN_ON_START = "open_scanner_at_start"
    const val KEY_EXPORT_SIZE = "export_size"
    const val KEY_AUTO_CROP = "auto_crop"
    const val KEY_AUTO_ENHANCE = "auto_enhance"
    const val KEY_LOCK = "lock"
    const val KEY_LANGUAGE = "language"
    const val KEY_LAST_COPY = "last_copy_at"
    const val KEY_COPY_DISMISSED = "copy_dismissed_at"
    const val KEY_COPY_PASSWORD = "copy_password"
    const val KEY_ASK_TO_PROTECT = "ask_to_protect"
    const val KEY_PROTECT_DECLINED = "protect_declined"
    const val KEY_PROTECT_EXPLAINED = "protect_explained"
    const val KEY_PRO_OFFERED = "pro_offered"
  }
}
