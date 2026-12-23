package app.plainscan.data

import android.content.Context
import androidx.core.os.ConfigurationCompat
import java.util.Locale

/** The languages the app speaks, each with its own name for itself. */
enum class AppLanguage(tag: String, val label: String) {
  SPANISH("es-MX", "Español"),
  ENGLISH("en-US", "English"),
  PORTUGUESE("pt-BR", "Português");

  /** Decides the texts, and how dates are written. */
  val locale: Locale = Locale.forLanguageTag(tag)

  companion object {
    /** The one in use: chosen in Settings, or the phone's. */
    @Volatile
    var current: AppLanguage = SPANISH
      internal set

    /** The first of the phone's languages that the app speaks, or English. */
    fun ofPhone(context: Context): AppLanguage {
      val locales = ConfigurationCompat.getLocales(context.resources.configuration)
      for (i in 0 until locales.size()) {
        entries.firstOrNull { it.locale.language == locales[i]?.language }?.let { return it }
      }
      return ENGLISH
    }
  }
}
