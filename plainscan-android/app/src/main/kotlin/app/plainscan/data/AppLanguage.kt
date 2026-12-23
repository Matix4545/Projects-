package app.plainscan.data

import android.content.Context
import androidx.core.os.ConfigurationCompat
import java.util.Locale

/**
 * The languages the app speaks, each with its own name for itself. Each is written for a place,
 * not just translated: Spanish for Mexico (with wording for the rest of Latin America in
 * `values-es`), Portuguese for Brazil and English for the United States.
 */
enum class AppLanguage(private val code: String, private val home: String, val label: String) {
  SPANISH("es", "MX", "Español"),
  ENGLISH("en", "US", "English"),
  PORTUGUESE("pt", "BR", "Português");

  /**
   * The country whose paperwork the app expects on a phone set to [phoneCountry]. Many phones
   * sold in Mexico are set to the Spanish of the United States, so that counts as Mexico.
   */
  fun countryFor(phoneCountry: String): String =
    when (this) {
      SPANISH -> phoneCountry.takeIf { it in OTHER_SPANISH_COUNTRIES } ?: home
      ENGLISH -> phoneCountry.takeIf { it.length == 2 } ?: home
      PORTUGUESE -> home
    }

  /**
   * Decides the texts. Spanish outside Mexico leaves the country out: for "es-CO" Android takes
   * Mexico's texts as closer than plain Spanish's, and people in Colombia would read about the INE.
   */
  fun localeIn(country: String): Locale = if (this == SPANISH && country != home) Locale(code) else Locale(code, country)

  /** "es-CO": how a document says what language it is in. */
  fun tagIn(country: String): String = "$code-$country"

  companion object {
    private val OTHER_SPANISH_COUNTRIES =
      setOf("AR", "BO", "CL", "CO", "CR", "CU", "DO", "EC", "ES", "GT", "HN", "NI", "PA", "PE", "PR", "PY", "SV", "UY", "VE")

    /** Where people print on letter-size paper; everywhere else it is A4. */
    private val LETTER_COUNTRIES = setOf("BZ", "CA", "CL", "CO", "CR", "DO", "GT", "HN", "MX", "NI", "PA", "PH", "PR", "SV", "US", "VE")

    /** The one in use: chosen in Settings, or the phone's. */
    @Volatile
    var current: AppLanguage = SPANISH
      internal set

    /** The country whose paperwork is expected: "MX", "BR", "US"… */
    @Volatile
    var country: String = "MX"
      internal set

    val printsOnA4: Boolean
      get() = country !in LETTER_COUNTRIES

    /** Uses [language] on the phone [context] is on, and returns the locale for its texts. */
    fun use(language: AppLanguage, context: Context): Locale {
      current = language
      country = language.countryFor(phoneLocales(context).firstOrNull()?.country.orEmpty())
      return language.localeIn(country)
    }

    /** The first of the phone's languages that the app speaks, or English. */
    fun ofPhone(context: Context): AppLanguage =
      phoneLocales(context).firstNotNullOfOrNull { locale -> entries.firstOrNull { it.code == locale.language } } ?: ENGLISH

    private fun phoneLocales(context: Context): List<Locale> {
      val locales = ConfigurationCompat.getLocales(context.resources.configuration)
      return (0 until locales.size()).mapNotNull { locales[it] }
    }
  }
}
