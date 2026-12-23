package app.plainscan.data

import java.text.Normalizer
import java.util.Calendar

/**
 * Names documents the way people file paperwork, in the app's language: "INE_Dic2026",
 * "Recibo_Luz_Dic2026", "Scan_15Dec2026". Names have no accents or spaces, so the file names
 * they become are accepted by every government and school portal.
 */
object DocNames {
  private fun months(language: AppLanguage): List<String> =
    when (language) {
      AppLanguage.SPANISH -> listOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")
      AppLanguage.ENGLISH -> listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
      AppLanguage.PORTUGUESE -> listOf("Jan", "Fev", "Mar", "Abr", "Mai", "Jun", "Jul", "Ago", "Set", "Out", "Nov", "Dez")
    }

  /** "Dic2026". */
  fun monthYear(millis: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    return monthYear(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
  }

  /** "Dic2026", from a year and a month from 1. */
  fun monthYear(year: Int, month: Int): String = months(AppLanguage.current)[month - 1] + year

  /** [text] as part of a name: no accents, "_" for anything that isn't a letter or digit. */
  fun fileWord(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')

  /** "15Dic2026". */
  fun dayMonthYear(millis: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    return c.get(Calendar.DAY_OF_MONTH).toString() + monthYear(millis)
  }

  /** The name of a scan whose kind isn't known yet. */
  fun scan(millis: Long): String =
    when (AppLanguage.current) {
      AppLanguage.SPANISH -> "Escaneo_"
      AppLanguage.ENGLISH -> "Scan_"
      AppLanguage.PORTUGUESE -> "Digitalizacao_"
    } + dayMonthYear(millis)

  /** The name of a document known to be a [paper], e.g. "INE_Dic2026". */
  fun typed(paper: Paper, millis: Long): String = paper.fileName + "_" + monthYear(millis)

  /** [name], or [name]_2, _3… if another document already has it. */
  fun unique(name: String, taken: Collection<String>): String {
    val used = taken.mapTo(HashSet()) { it.lowercase() }
    if (name.lowercase() !in used) return name
    var n = 2
    while ("${name}_$n".lowercase() in used) n++
    return "${name}_$n"
  }

  /** A date in a name, in any of the languages: the phone's may have changed since. */
  private val STAMP =
    Regex("(?<![A-Za-z])(\\d{1,2})?(${AppLanguage.entries.flatMap(::months).distinct().joinToString("|")})(\\d{4})(?!\\d)")
  private val COPY_NUMBER = Regex("(?<=\\d{4})_(\\d{1,3})$")

  /**
   * [name] as people read it: "Recibo_Luz_Dic2026" → "Recibo Luz Dic 2026", and
   * "Escaneo_15Dic2026_2" → "Escaneo 15 Dic 2026 (2)". Files keep the name as it is.
   */
  fun pretty(name: String): String =
    name
      .replace(COPY_NUMBER) { " (${it.groupValues[1]})" }
      .replace('_', ' ')
      .replace(STAMP) { m -> m.groupValues.drop(1).filter(String::isNotEmpty).joinToString(" ") }
      .trim()

  /** Works out what kind of paper [text] was read from, or null if it isn't clear. */
  fun detect(text: String): Paper? = if (text.isBlank()) null else Paper.of(plain(text))

  /** Upper case, no accents (but Ñ kept), whitespace collapsed: how the rules expect text. */
  internal fun plain(text: String): String {
    val upper = text.uppercase().replace('Ñ', '\u0001')
    val stripped = Normalizer.normalize(upper, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    return stripped.replace('\u0001', 'Ñ').replace(Regex("\\s+"), " ")
  }
}
