package app.plainscan.data

import android.content.Context
import androidx.core.content.edit
import app.plainscan.pdf.PaperSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
  val paperSize: PaperSize = PaperSize.FIT,
  val galleryImport: Boolean = true,
  val shareAfterScan: Boolean = false,
  val recognizeText: Boolean = true,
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
    )
  }

  private companion object {
    const val KEY_PAPER = "paper_size"
    const val KEY_GALLERY = "gallery_import"
    const val KEY_SHARE_AFTER = "share_after_scan"
    const val KEY_OCR = "recognize_text"
  }
}
