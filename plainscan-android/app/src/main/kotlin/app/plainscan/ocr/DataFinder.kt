package app.plainscan.ocr

import app.plainscan.data.DocNames

/**
 * Finds the Mexican identifiers people copy off their paperwork: CURP, RFC, CLABE, NSS and
 * the INE's clave de elector. Each one is checked against its own rules (dates, state codes
 * and check digits) so a random string of letters is never offered. Common reading mistakes,
 * such as an O read where a 0 belongs, are corrected before checking.
 */
object DataFinder {
  enum class Kind {
    CURP,
    RFC,
    CLABE,
    NSS,
    CLAVE_ELECTOR,
  }

  data class Found(val kind: Kind, val value: String)

  fun find(text: String): List<Found> {
    if (text.isBlank()) return emptyList()
    val plain = DocNames.plain(text)
    val found = LinkedHashSet<Found>()
    val tokens = Regex("[A-ZÑ&0-9]+").findAll(plain).map { it.value }.toList()

    for (token in tokens) {
      if (token.length < 18) continue
      // Read a little past the edges: OCR often glues a label on, as in "CURPGODE5612…".
      for (start in 0..token.length - 18) {
        val window = token.substring(start, start + 18)
        curp(window)?.let { found += Found(Kind.CURP, it) }
        claveElector(window)?.let { found += Found(Kind.CLAVE_ELECTOR, it) }
      }
    }
    // RFCs only as whole words: the first ten characters of every CURP look like an RFC.
    for (token in tokens) rfc(token)?.let { found += Found(Kind.RFC, it) }

    for (group in Regex("\\d(?:[ \\-]?\\d)+").findAll(plain)) {
      val digits = group.value.filter(Char::isDigit)
      if (digits.length == 18 && clabeValid(digits)) found += Found(Kind.CLABE, digits)
      if (digits.length == 11 && luhnValid(digits) && mentionsNss(plain)) found += Found(Kind.NSS, digits)
    }
    return found.toList()
  }

  // --- CURP --------------------------------------------------------------------------------

  private const val CURP_DICT = "0123456789ABCDEFGHIJKLMNÑOPQRSTUVWXYZ"
  private val STATES =
    setOf(
      "AS", "BC", "BS", "CC", "CL", "CM", "CS", "CH", "DF", "DG", "GT", "GR", "HG", "JC", "MC", "MN", "MS", "NT",
      "NL", "OC", "PL", "QT", "QR", "SP", "SL", "SR", "TC", "TS", "TL", "VZ", "YN", "ZS", "NE",
    )
  private val CURP_SHAPE = Regex("[A-Z][AEIOUX][A-Z]{2}\\d{6}[HMX][A-Z]{2}[B-DF-HJ-NP-TV-Z]{3}[A-Z0-9]\\d")

  /** L = letter, D = digit, A = either. */
  private const val CURP_CLASSES = "LLLLDDDDDDLLLLLLAD"

  internal fun curp(candidate: String): String? {
    val c = fix(candidate, CURP_CLASSES)
    if (!CURP_SHAPE.matches(c)) return null
    if (c.substring(11, 13) !in STATES) return null
    if (!validDate(c.substring(4, 10))) return null
    val sum = (0 until 17).sumOf { CURP_DICT.indexOf(c[it]) * (18 - it) }
    val check = (10 - sum % 10) % 10
    return c.takeIf { check == c[17] - '0' }
  }

  // --- RFC ---------------------------------------------------------------------------------

  private const val RFC_DICT = "0123456789ABCDEFGHIJKLMN&OPQRSTUVWXYZ Ñ"
  private val GENERIC_RFCS = setOf("XAXX010101000", "XEXX010101000")

  internal fun rfc(candidate: String): String? {
    if (candidate.length != 12 && candidate.length != 13) return null
    val letters = candidate.length - 9
    val c = fix(candidate, "L".repeat(letters) + "DDDDDD" + "AAA")
    if (c in GENERIC_RFCS) return c
    if (!Regex("[A-ZÑ&]{$letters}\\d{6}[A-Z0-9]{3}").matches(c)) return null
    if (!validDate(c.substring(letters, letters + 6))) return null
    val padded = if (c.length == 12) " $c" else c
    val sum = (0 until 12).sumOf { RFC_DICT.indexOf(padded[it]) * (13 - it) }
    val rest = sum % 11
    val check = when (rest) {
      0 -> '0'
      1 -> 'A'
      else -> '0' + (11 - rest)
    }
    return c.takeIf { check == c.last() }
  }

  // --- Clave de elector (INE) --------------------------------------------------------------

  internal fun claveElector(candidate: String): String? {
    val c = fix(candidate, "LLLLLLDDDDDDDDLDDD")
    if (!Regex("[A-Z]{6}\\d{8}[HM]\\d{3}").matches(c)) return null
    // Characters 7–12 are the birth date as YYMMDD.
    return c.takeIf { validDate(c.substring(6, 12)) }
  }

  // --- CLABE and NSS -----------------------------------------------------------------------

  internal fun clabeValid(digits: String): Boolean {
    if (digits.length != 18 || digits.any { !it.isDigit() }) return false
    val weights = intArrayOf(3, 7, 1)
    val sum = (0 until 17).sumOf { ((digits[it] - '0') * weights[it % 3]) % 10 }
    return (10 - sum % 10) % 10 == digits[17] - '0'
  }

  internal fun luhnValid(digits: String): Boolean {
    var sum = 0
    digits.reversed().forEachIndexed { i, ch ->
      var d = ch - '0'
      if (i % 2 == 1) {
        d *= 2
        if (d > 9) d -= 9
      }
      sum += d
    }
    return sum % 10 == 0
  }

  private fun mentionsNss(plain: String) = "NSS" in plain || "SEGURO SOCIAL" in plain || "AFILIACION" in plain

  // --- helpers -----------------------------------------------------------------------------

  /** Swaps look-alike characters where the format says a letter or a digit must be. */
  private fun fix(s: String, classes: String): String {
    val sb = StringBuilder(s.length)
    for (i in s.indices) {
      val ch = s[i]
      sb.append(
        when (classes.getOrNull(i)) {
          'D' -> when (ch) {
            'O', 'Q', 'D' -> '0'
            'I', 'L' -> '1'
            'Z' -> '2'
            'S' -> '5'
            'G' -> '6'
            'B' -> '8'
            else -> ch
          }
          'L' -> when (ch) {
            '0' -> 'O'
            '1' -> 'I'
            '2' -> 'Z'
            '5' -> 'S'
            '8' -> 'B'
            else -> ch
          }
          else -> ch
        }
      )
    }
    return sb.toString()
  }

  /** YYMMDD with a real month and day. */
  private fun validDate(yymmdd: String): Boolean {
    if (yymmdd.length != 6 || yymmdd.any { !it.isDigit() }) return false
    val month = yymmdd.substring(2, 4).toInt()
    val day = yymmdd.substring(4, 6).toInt()
    return month in 1..12 && day in 1..31
  }
}
