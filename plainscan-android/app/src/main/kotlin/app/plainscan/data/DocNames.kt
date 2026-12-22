package app.plainscan.data

import java.text.Normalizer
import java.util.Calendar

/**
 * Names documents the way people file paperwork in Mexico: "INE_Dic2026", "Recibo_Luz_Dic2026",
 * "Escaneo_15Dic2026". Names have no accents or spaces, so the file names they become are
 * accepted by every government and school portal.
 */
object DocNames {
  private val MONTHS = arrayOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")

  /** "Dic2026". */
  fun monthYear(millis: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    return monthYear(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
  }

  /** "Dic2026", from a year and a month from 1. */
  fun monthYear(year: Int, month: Int): String = MONTHS[month - 1] + year

  /** [text] as part of a name: no accents, "_" for anything that isn't a letter or digit. */
  fun fileWord(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')

  /** "15Dic2026". */
  fun dayMonthYear(millis: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    return c.get(Calendar.DAY_OF_MONTH).toString() + monthYear(millis)
  }

  /** The name of a scan whose kind isn't known yet. */
  fun scan(millis: Long): String = "Escaneo_" + dayMonthYear(millis)

  /** The name of a document of a known [kind], e.g. "INE_Dic2026". */
  fun typed(kind: String, millis: Long): String = kind + "_" + monthYear(millis)

  /** [name], or [name]_2, _3… if another document already has it. */
  fun unique(name: String, taken: Collection<String>): String {
    val used = taken.mapTo(HashSet()) { it.lowercase() }
    if (name.lowercase() !in used) return name
    var n = 2
    while ("${name}_$n".lowercase() in used) n++
    return "${name}_$n"
  }

  private val STAMP = Regex("(?<![A-Za-z])(\\d{1,2})?(Ene|Feb|Mar|Abr|May|Jun|Jul|Ago|Sep|Oct|Nov|Dic)(\\d{4})(?!\\d)")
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

  /** Kinds offered as one-tap names when renaming. */
  val SUGGESTIONS =
    listOf(
      "INE",
      "Comprobante_Domicilio",
      "Recibo_Luz",
      "Constancia_SAT",
      "CURP",
      "Acta_Nacimiento",
      "Estado_Cuenta",
      "Licencia",
      "Pasaporte",
      "Factura",
    )

  private class Rule(val kind: String, val test: (String) -> Boolean)

  private fun has(vararg words: String): (String) -> Boolean = { text -> words.any { it in text } }

  private fun all(vararg words: String): (String) -> Boolean = { text -> words.all { it in text } }

  /** Most specific first: a bank statement or a CFE bill is also a CFDI, for example. */
  private val RULES =
    listOf(
      Rule("INE", has("INSTITUTO NACIONAL ELECTORAL", "CREDENCIAL PARA VOTAR", "INSTITUTO FEDERAL ELECTORAL")),
      Rule("Pasaporte", { t -> "PASAPORTE" in t && ("MEXICO" in t || "P<MEX" in t) }),
      Rule("Licencia", has("LICENCIA DE CONDUCIR", "LICENCIA PARA CONDUCIR", "LICENCIA DE MANEJO")),
      Rule("Cedula_Profesional", has("CEDULA PROFESIONAL")),
      Rule("Constancia_SAT", has("CONSTANCIA DE SITUACION FISCAL")),
      Rule("Semanas_IMSS", has("SEMANAS COTIZADAS")),
      Rule("CURP", has("CLAVE UNICA DE REGISTRO DE POBLACION", "CONSTANCIA DE LA CLAVE UNICA")),
      Rule("Acta_Nacimiento", has("ACTA DE NACIMIENTO")),
      Rule("Acta_Matrimonio", has("ACTA DE MATRIMONIO")),
      Rule("Recibo_Luz", { t -> "COMISION FEDERAL DE ELECTRICIDAD" in t || ("CFE" in t && ("KWH" in t || "SUMINISTRADOR" in t)) }),
      Rule("Recibo_Telmex", has("TELMEX", "TELEFONOS DE MEXICO")),
      Rule("Recibo_Internet", has("TOTALPLAY", "MEGACABLE", "IZZI TELECOM")),
      Rule("Recibo_Agua", has("SISTEMA DE AGUAS", "SACMEX", "SERVICIO DE AGUA POTABLE", "AGUA POTABLE Y ALCANTARILLADO")),
      Rule("Recibo_Gas", has("GAS NATURAL", "NATURGY")),
      Rule("Recibo_Nomina", { t -> "RECIBO DE NOMINA" in t || ("NOMINA" in t && "PERCEPCIONES" in t) }),
      Rule("Estado_Cuenta", has("ESTADO DE CUENTA")),
      Rule("Factura", has("COMPROBANTE FISCAL DIGITAL", "FOLIO FISCAL", "CFDI")),
      Rule("Certificado_Estudios", has("CERTIFICADO DE ESTUDIOS", "CERTIFICADO DE TERMINACION DE ESTUDIOS")),
      Rule("IMSS", has("INSTITUTO MEXICANO DEL SEGURO SOCIAL")),
      Rule("Contrato", all("CONTRATO", "CLAUSULA")),
    )

  /** Works out what kind of paper [text] was read from, or null if it isn't clear. */
  fun detect(text: String): String? {
    if (text.isBlank()) return null
    val plain = plain(text)
    return RULES.firstOrNull { it.test(plain) }?.kind
  }

  /** Upper case, no accents (but Ñ kept), whitespace collapsed: how the rules expect text. */
  internal fun plain(text: String): String {
    val upper = text.uppercase().replace('Ñ', '\u0001')
    val stripped = Normalizer.normalize(upper, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    return stripped.replace('\u0001', 'Ñ').replace(Regex("\\s+"), " ")
  }
}
