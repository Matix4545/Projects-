package app.plainscan.ocr

import app.plainscan.data.DocNames

/**
 * Finds the identifiers people copy off their paperwork: from Mexico, CURP, RFC, CLABE, NSS and
 * the INE's clave de elector; from Brazil, CPF, CNPJ, PIS and the line of digits that pays a
 * boleto or a bill; tax numbers from Argentina, Chile, Colombia and Peru; and from the United
 * States, routing numbers, EIN and SSN. Each one is checked against its own rules (dates, state
 * codes and check digits) so a random string of letters is never offered; those without a
 * check digit, and those that could be another number, only count next to their name. Common reading mistakes,
 * such as an O read where a 0 belongs, are corrected before checking.
 */
object DataFinder {
  enum class Kind {
    CURP,
    RFC,
    CLABE,
    NSS,
    CLAVE_ELECTOR,
    CPF,
    CNPJ,
    BOLETO,
    PIS,
    CUIT,
    RUT,
    RUC,
    NIT,
    ROUTING,
    EIN,
    SSN,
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
    found += brazil(plain)
    found += southAmerica(plain)
    found += unitedStates(plain)
    return found.toList()
  }

  private fun names(plain: String, vararg labels: String) = Regex("\\b(${labels.joinToString("|")})\\b").containsMatchIn(plain)

  /** Weights [digits] with [weights] and returns the sum. */
  private fun weigh(digits: String, vararg weights: Int): Int = weights.indices.sumOf { (digits[it] - '0') * weights[it] }

  // --- Brazil ------------------------------------------------------------------------------

  private val CPF = Regex("(?<![\\d.])(\\d{3})\\.(\\d{3})\\.(\\d{3}) ?[-/] ?(\\d{2})(?!\\d)")
  private val ELEVEN_DIGITS = Regex("(?<![\\d.])\\d{11}(?!\\d)")
  private val CNPJ = Regex("(?<![A-Z0-9])([A-Z0-9]{2})\\.?([A-Z0-9]{3})\\.?([A-Z0-9]{3}) ?/ ?([A-Z0-9]{4}) ?- ?(\\d{2})(?!\\d)")
  private val FOURTEEN_DIGITS = Regex("(?<![\\d.])\\d{14}(?!\\d)")
  private val PIS = Regex("(?<![\\d.])(\\d{3})\\.?(\\d{5})\\.?(\\d{2})-?(\\d)(?!\\d)")
  private val BANK_SLIP =
    Regex("(?<!\\d)(\\d{5})[. ]?(\\d{5}) ?(\\d{5})[. ]?(\\d{6}) ?(\\d{5})[. ]?(\\d{6}) ?(\\d) ?(\\d{14})(?!\\d)")
  private val UTILITY_SLIP = Regex("(?<!\\d)8\\d{10}[- ]*\\d(?: *\\d{11}[- ]*\\d){3}(?!\\d)")

  private fun brazil(plain: String): List<Found> = buildList {
    for (m in CPF.findAll(plain)) if (cpfValid(m.groupValues.drop(1).joinToString(""))) add(Found(Kind.CPF, cpfText(m.groupValues.drop(1).joinToString(""))))
    if (names(plain, "CPF")) for (m in ELEVEN_DIGITS.findAll(plain)) if (cpfValid(m.value)) add(Found(Kind.CPF, cpfText(m.value)))
    for (m in CNPJ.findAll(plain)) m.groupValues.drop(1).joinToString("").let { if (cnpjValid(it)) add(Found(Kind.CNPJ, cnpjText(it))) }
    if (names(plain, "CNPJ")) for (m in FOURTEEN_DIGITS.findAll(plain)) if (cnpjValid(m.value)) add(Found(Kind.CNPJ, cnpjText(m.value)))
    if (names(plain, "PIS", "PASEP", "NIS")) {
      for (m in PIS.findAll(plain)) {
        val digits = m.groupValues.drop(1).joinToString("")
        if (pisValid(digits)) add(Found(Kind.PIS, digits))
      }
    }
    for (m in BANK_SLIP.findAll(plain) + UTILITY_SLIP.findAll(plain)) {
      val digits = m.value.filter(Char::isDigit)
      if (boletoValid(digits)) add(Found(Kind.BOLETO, digits))
    }
  }

  /** The two check digits of a CPF, a CNPJ and others: [weights] and modulo 11, where 10 counts as 0. */
  private fun mod11(values: List<Int>, weights: List<Int>): Int {
    val rest = values.indices.sumOf { values[it] * weights[it] } % 11
    return if (rest < 2) 0 else 11 - rest
  }

  internal fun cpfValid(digits: String): Boolean {
    if (digits.length != 11 || digits.any { !it.isDigit() } || digits.toSet().size == 1) return false
    val d = digits.map { it - '0' }
    return d[9] == mod11(d.take(9), (10 downTo 2).toList()) && d[10] == mod11(d.take(10), (11 downTo 2).toList())
  }

  /**
   * A company's number. Since July 2026 new ones may have letters; each counts as its place in
   * the ASCII table less 48, so digits are worth themselves and A is 17.
   */
  internal fun cnpjValid(text: String): Boolean {
    if (!Regex("[A-Z0-9]{12}\\d{2}").matches(text) || text.toSet().size == 1) return false
    val v = text.map { it.code - 48 }
    val weights = listOf(6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2)
    return v[12] == mod11(v.take(12), weights.drop(1)) && v[13] == mod11(v.take(13), weights)
  }

  internal fun pisValid(digits: String): Boolean =
    digits.length == 11 && digits.toSet().size > 1 && (digits[10] - '0') == mod11(digits.take(10).map { it - '0' }, listOf(3, 2, 9, 8, 7, 6, 5, 4, 3, 2))

  private fun cpfText(d: String) = "${d.substring(0, 3)}.${d.substring(3, 6)}.${d.substring(6, 9)}-${d.substring(9)}"

  private fun cnpjText(d: String) = "${d.substring(0, 2)}.${d.substring(2, 5)}.${d.substring(5, 8)}/${d.substring(8, 12)}-${d.substring(12)}"

  /** The digits typed to pay a bank slip (47) or a bill for power, water, phone or taxes (48). */
  internal fun boletoValid(digits: String): Boolean =
    when (digits.length) {
      47 -> {
        val fields = listOf(digits.substring(0, 10), digits.substring(10, 21), digits.substring(21, 32))
        val barcode = digits.substring(0, 4) + digits.substring(33) + digits.substring(4, 9) + digits.substring(10, 20) + digits.substring(21, 31)
        val rest = 11 - fromTheRight(barcode) % 11
        fields.all { luhnValid(it) } && digits[32] - '0' == (if (rest in 2..9) rest else 1)
      }
      48 -> {
        val blocks = digits.chunked(12)
        // The third digit says how the check digits were worked out.
        if (digits[2] == '6' || digits[2] == '7') {
          blocks.all(::luhnValid)
        } else {
          blocks.all { block ->
            val rest = fromTheRight(block.dropLast(1)) % 11
            block.last() - '0' == if (rest < 2) 0 else if (rest == 10) 1 else 11 - rest
          }
        }
      }
      else -> false
    }

  /** The digits weighted 2 to 9, over and over, from the last to the first. */
  private fun fromTheRight(digits: String): Int = digits.reversed().mapIndexed { i, c -> (c - '0') * (2 + i % 8) }.sum()

  // --- Argentina, Chile, Peru and Colombia -------------------------------------------------

  private val CUIT = Regex("(?<!\\d)(20|2[3-7]|30|33|34)-?(\\d{8})-?(\\d)(?!\\d)")
  private val RUT = Regex("(?<![\\d.])(\\d{1,2})\\.?(\\d{3})\\.?(\\d{3}) ?- ?([\\dK])(?![\\dA-Z])")
  private val RUC = Regex("(?<!\\d)(10|15|16|17|20)\\d{9}(?!\\d)")
  private val NIT = Regex("(?<![\\d.])(\\d{3})\\.?(\\d{3})\\.?(\\d{3}) ?- ?(\\d)(?!\\d)")

  private fun southAmerica(plain: String): List<Found> = buildList {
    if (names(plain, "CUIT", "CUIL")) {
      for (m in CUIT.findAll(plain)) {
        val (type, number, check) = m.destructured
        // A result of 10 is never given out: those people get another type instead.
        if ((11 - tensWeight(type + number)) % 11 == check.toInt()) add(Found(Kind.CUIT, "$type-$number-$check"))
      }
    }
    if (names(plain, "RUT", "RUN")) {
      for (m in RUT.findAll(plain)) {
        val (millions, thousands, units, check) = m.destructured
        val digits = millions + thousands + units
        val sum = digits.reversed().mapIndexed { i, c -> (c - '0') * (2 + i % 6) }.sum()
        val expected = when (val rest = 11 - sum % 11) { 11 -> "0"; 10 -> "K"; else -> "$rest" }
        if (check == expected) add(Found(Kind.RUT, "$millions.$thousands.$units-$check"))
      }
    }
    if (names(plain, "RUC")) for (m in RUC.findAll(plain)) if ((11 - tensWeight(m.value)) % 10 == m.value.last() - '0') add(Found(Kind.RUC, m.value))
    if (names(plain, "NIT")) {
      for (m in NIT.findAll(plain)) {
        val digits = m.groupValues.subList(1, 4).joinToString("")
        val rest = weigh(digits, 41, 37, 29, 23, 19, 17, 13, 7, 3) % 11
        if ((if (rest < 2) rest else 11 - rest) == m.groupValues[4].toInt()) add(Found(Kind.NIT, "$digits-${m.groupValues[4]}"))
      }
    }
  }

  /** Argentina's CUIT and CUIL and Peru's RUC weigh their first ten digits alike. */
  private fun tensWeight(digits: String): Int = weigh(digits, 5, 4, 3, 2, 7, 6, 5, 4, 3, 2) % 11

  // --- United States -----------------------------------------------------------------------

  private val NINE_DIGITS = Regex("(?<![\\d-])\\d{9}(?![\\d-])")
  private val EIN = Regex("(?<![\\d-])\\d{2}-\\d{7}(?![\\d-])")
  private val SSN = Regex("(?<![\\d-])(?!000|666|9)\\d{3}-(?!00)\\d{2}-(?!0000)\\d{4}(?![\\d-])")

  private fun unitedStates(plain: String): List<Found> = buildList {
    if (names(plain, "ROUTING", "ABA")) for (m in NINE_DIGITS.findAll(plain)) if (routingValid(m.value)) add(Found(Kind.ROUTING, m.value))
    if (names(plain, "EIN", "EMPLOYER IDENTIFICATION", "EMPLOYER ID", "FEDERAL ID", "TAX ID")) for (m in EIN.findAll(plain)) add(Found(Kind.EIN, m.value))
    if (names(plain, "SSN", "SOCIAL SECURITY")) for (m in SSN.findAll(plain)) add(Found(Kind.SSN, m.value))
  }

  internal fun routingValid(digits: String): Boolean =
    digits.take(2).toInt().let { it in 1..12 || it in 21..32 || it in 61..72 } && weigh(digits, 3, 7, 1, 3, 7, 1, 3, 7, 1) % 10 == 0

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
