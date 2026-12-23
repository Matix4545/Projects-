package app.plainscan.statement

import app.plainscan.data.AppLanguage
import app.plainscan.data.DocNames
import app.plainscan.ocr.OcrWord
import app.plainscan.ocr.PageWords
import java.math.BigDecimal
import kotlin.math.abs

/**
 * Reads the movements of bank statements (accounts and credit cards) from the words found on
 * their pages, with their positions. It rebuilds the table rows, finds the date at the start of
 * each row and the amounts on it, and works out which amount is a charge, a credit or the
 * balance from the column headings ("Cargos", "Abonos", "Retiro", "Saldo", "Débito", "Valor",
 * "Withdrawals"…). Where the statement prints balances, each movement is checked against them.
 *
 * It reads statements in Spanish, Portuguese and English, whatever the app's language is. Each
 * has its ways: Brazilian banks mark amounts with C and D or list a day's money in and then out;
 * American ones write the month first and give deposits and withdrawals a table each.
 *
 * It knows no bank in particular, so it copes with most layouts but not perfectly: the app
 * always asks the user to check the result, and flags lines whose balance doesn't follow.
 */
object StatementParser {
  /**
   * [pages] in document order (null for pages that couldn't be read); [today] decides missing
   * years, and [assumed] the language when the pages don't make it clear.
   */
  fun parse(pages: List<PageWords?>, today: Day, assumed: AppLanguage = AppLanguage.SPANISH): Statement {
    val rows = pages.flatMapIndexed { i, page -> if (page == null) emptyList() else rowsOf(page, i + 1) }
    val everything = rows.joinToString("\n") { it.plain }
    val language = languageOf(everything) ?: assumed
    val creditCard = CREDIT_CARD.containsMatchIn(everything)
    val style = Style(language, monthFirst = language == AppLanguage.ENGLISH && !DAY_FIRST.containsMatchIn(everything), wholePesos(rows, language))
    val periods = periodEnds(rows, today, style)
    val reader = Reader(creditCard, today, periods, style, marksChargesOnly = language != AppLanguage.SPANISH && !creditCard && rows.any { style.hasMinus(it) })
    rows.forEachIndexed { i, row -> reader.take(i, row) }
    return reader.finish(bankOf(rows, everything, style), periods.values.flatten())
  }

  /**
   * Whether amounts are printed without cents, as in Chile and Paraguay ("45.900"). Elsewhere
   * such a number is more likely a reference than an amount.
   */
  private fun wholePesos(rows: List<Row>, language: AppLanguage): Boolean {
    if (language != AppLanguage.SPANISH) return false
    val numbers = rows.flatMap { it.words }.map { signs(it.text).trimStart('$', '-', '+') }
    val whole = numbers.count { DOTTED_THOUSANDS.matches(it) }
    // A few rates with decimals ("Tasa 2,50") don't make the amounts have them.
    return whole >= 3 && whole > 4 * numbers.count { MX_MONEY.matches(it) || LATAM_MONEY.matches(it) }
  }

  /** How a statement is written: its language, whether 11/05 is the 5th of November, and whether amounts have no cents. */
  internal class Style(val language: AppLanguage, val monthFirst: Boolean, val wholePesos: Boolean) {
    /** Whether [row] is a movement whose amount has a minus sign. */
    fun hasMinus(row: Row): Boolean {
      val (amounts, rest) = amountsOf(row.words, language, wholePesos)
      return amounts.isNotEmpty() && amounts.first().let { it.negative && it.mark == null } && leadingDates(rest, monthFirst).first.isNotEmpty()
    }
  }

  // ---------------------------------------------------------------------------------------
  // Language

  private val TELLING_WORDS: Map<AppLanguage, Set<String>> =
    mapOf(
      AppLanguage.SPANISH to
        setOf(
          "ESTADO", "CUENTA", "FECHA", "CARGO", "CARGOS", "ABONO", "ABONOS", "RETIRO", "RETIROS", "CONCEPTO", "DESCRIPCION", "COMISION", "PAGO",
          "MOVIMIENTO", "MOVIMIENTOS", "SUCURSAL", "SPEI", "CLABE", "RFC", "TARJETA", "TRANSFERENCIAS", "DEBITOS", "DEL", "Y",
        ),
      AppLanguage.PORTUGUESE to
        setOf(
          "EXTRATO", "LANCAMENTO", "LANCAMENTOS", "HISTORICO", "AGENCIA", "CONTA", "CORRENTE", "DATA", "VALOR", "PAGAMENTO", "PAGTO", "FATURA",
          "CARTAO", "DESCRICAO", "PIX", "CPF", "CNPJ", "TED", "BOLETO", "TARIFA", "RECEBIDO", "RECEBIDA", "ENVIADO", "SAIDA", "SAIDAS", "DO", "E",
        ),
      AppLanguage.ENGLISH to
        setOf(
          "STATEMENT", "BALANCE", "BEGINNING", "ENDING", "DEPOSIT", "DEPOSITS", "WITHDRAWAL", "WITHDRAWALS", "ACCOUNT", "PAYMENT", "DATE",
          "DESCRIPTION", "AMOUNT", "CHECK", "CHECKS", "CARD", "TRANSACTION", "TRANSACTIONS", "FEES", "PURCHASE", "CREDITS", "DEBITS", "AND", "THE",
        ),
    )

  /** The language [plain] is written in, or null if too little of it tells. */
  internal fun languageOf(plain: String): AppLanguage? {
    val words = plain.split(Regex("[^A-ZÑ]+")).toSet()
    val scores = TELLING_WORDS.mapValues { (_, telling) -> telling.count { it in words } }
    val best = scores.values.max()
    return scores.filterValues { it == best }.keys.singleOrNull().takeIf { best >= 2 }
  }

  // ---------------------------------------------------------------------------------------
  // Rows and cells

  internal class Cell(val words: List<OcrWord>) {
    val text = words.joinToString(" ") { it.text }
    val left = words.first().left
    val right = words.last().right
  }

  internal class Row(val page: Int, val words: List<OcrWord>, val cells: List<Cell>, val lineHeight: Float, val pageWidth: Int) {
    val text = cells.joinToString(" ") { it.text }
    val plain = DocNames.plain(text)
    val top = words.minOf { it.top }
    val bottom = words.maxOf { it.bottom }
  }

  /** Groups a page's words into rows (straightening a slightly tilted photo) and each row into cells. */
  internal fun rowsOf(page: PageWords, number: Int): List<Row> {
    val words = page.words.filter { it.text.isNotBlank() && it.height > 0 }
    if (words.isEmpty()) return emptyList()
    val h = median(words.map { it.height.toFloat() })
    val slopes =
      page.lines.mapNotNull { line ->
        val first = line.words.firstOrNull() ?: return@mapNotNull null
        val last = line.words.last()
        val dx = last.centerX - first.centerX
        if (line.words.size < 2 || dx < 3 * h) null else (last.centerY - first.centerY) / dx
      }
    val slope = if (slopes.isEmpty()) 0f else median(slopes).coerceIn(-0.15f, 0.15f)
    fun y(w: OcrWord) = w.centerY - slope * w.centerX

    val rows = mutableListOf<MutableList<OcrWord>>()
    var rowY = 0f
    for (w in words.sortedBy(::y)) {
      val current = rows.lastOrNull()
      if (current != null && abs(y(w) - rowY) <= 0.55f * h) {
        current += w
        rowY += (y(w) - rowY) / current.size
      } else {
        rows += mutableListOf(w)
        rowY = y(w)
      }
    }
    return rows.map { list ->
      val sorted = list.sortedBy { it.left }
      val cells = mutableListOf<MutableList<OcrWord>>()
      for (w in sorted) {
        val cell = cells.lastOrNull()
        if (cell != null && w.left - cell.last().right <= h) cell += w else cells += mutableListOf(w)
      }
      Row(number, sorted, cells.map(::Cell), h, page.width)
    }
  }

  // ---------------------------------------------------------------------------------------
  // Column headings

  internal enum class Col { DATE, DESC, REF, CHARGE, CREDIT, BALANCE, AMOUNT, OTHER }

  private val MONEY_COLS = setOf(Col.CHARGE, Col.CREDIT, Col.BALANCE, Col.AMOUNT)

  private val HEADING_WORDS: Map<String, Col> =
    buildMap {
      fun column(col: Col, vararg words: String) = words.forEach { put(it, col) }
      column(Col.CHARGE, "CARGO", "CARGOS", "RETIRO", "RETIROS", "DEBITO", "DEBITOS", "DEBE", "SALIDAS", "EGRESOS")
      column(Col.CHARGE, "SAIDA", "SAIDAS", "RETIRADA", "RETIRADAS")
      column(Col.CHARGE, "WITHDRAWAL", "WITHDRAWALS", "DEBIT", "DEBITS", "SUBTRACTIONS", "CHARGE", "CHARGES")
      column(Col.CREDIT, "ABONO", "ABONOS", "DEPOSITO", "DEPOSITOS", "CREDITO", "CREDITOS", "HABER", "ENTRADAS", "INGRESOS", "ENTRADA")
      column(Col.CREDIT, "DEPOSIT", "DEPOSITS", "CREDIT", "CREDITS", "ADDITIONS")
      column(Col.BALANCE, "SALDO", "SALDOS", "LIQUIDACION", "BALANCE")
      column(Col.AMOUNT, "MONTO", "IMPORTE", "CANTIDAD", "VALOR", "AMOUNT")
      column(Col.REF, "REFERENCIA", "REF", "FOLIO", "AUTORIZACION", "RASTREO")
      column(Col.REF, "DOCUMENTO", "DOCTO", "DCTO", "DOC", "CHECK", "REFERENCE")
      column(Col.DESC, "DESCRIPCION", "CONCEPTO", "DETALLE", "ESTABLECIMIENTO", "MOVIMIENTO", "MOVIMIENTOS")
      column(Col.DESC, "HISTORICO", "LANCAMENTO", "LANCAMENTOS", "DESCRICAO", "MOVIMENTACAO", "DESCRIPTION", "DETAILS", "TRANSACTION", "TRANSACTIONS")
      column(Col.DATE, "FECHA", "FECHAS", "DIA", "DATA", "DT", "DATE")
      // Printed by Banco do Brasil, of no use in a list of movements.
      column(Col.OTHER, "LOTE", "AG", "ORIGEM")
    }

  // When a heading holds several of these words ("Monto del retiro"), the first in this order wins.
  private val PRIORITY = listOf(Col.CHARGE, Col.CREDIT, Col.BALANCE, Col.AMOUNT, Col.REF, Col.DESC, Col.DATE, Col.OTHER)

  internal class Anchor(val col: Col, val left: Int, val right: Int) {
    val center = (left + right) / 2f
  }

  internal class Header(val anchors: List<Anchor>, val bottom: Int, val page: Int) {
    val money = anchors.filter { it.col in MONEY_COLS }
    val ref = anchors.firstOrNull { it.col == Col.REF }
    val others = anchors.filter { it.col == Col.OTHER }
  }

  private fun wordsOf(text: String) = DocNames.plain(text).split(Regex("[^A-Z]+")).filter { it.isNotEmpty() }

  /** The column each heading cell of [row] names. */
  private fun anchorsOf(row: Row): List<Anchor> =
    row.cells.flatMap { cell ->
      val kinds = cell.words.map { w -> wordsOf(w.text).firstNotNullOfOrNull { HEADING_WORDS[it] } }
      val strong = kinds.filterNotNull().filter { it in listOf(Col.CHARGE, Col.CREDIT, Col.BALANCE) }.distinct()
      if (strong.size > 1) {
        // Two money headings close together ("CARGOS ABONOS"): each word is its own column. A
        // sentence that mentions both ("Deposits and withdrawals made after…") is no heading.
        if (kinds.count { it != null } * 2 < kinds.size) emptyList() else cell.words.zip(kinds).mapNotNull { (w, k) -> k?.let { Anchor(it, w.left, w.right) } }
      } else {
        // "Fecha de cargo" or "Fecha de depósito" heads a date column, not a money one.
        val best = if (kinds.firstOrNull() == Col.DATE) Col.DATE else PRIORITY.firstOrNull { it in kinds }
        // "Operación" heads a balance column (BBVA's "Saldo operación") only when it stands alone.
        val col = best ?: if (wordsOf(cell.text) == listOf("OPERACION")) Col.BALANCE else null
        listOfNotNull(col?.let { Anchor(it, cell.left, cell.right) })
      }
    }

  private fun isHeading(row: Row, anchors: List<Anchor>): Boolean {
    val kinds = anchors.map { it.col }.toSet()
    return kinds.size >= 2 && kinds.any { it in MONEY_COLS } && amountsOf(row.words).first.isEmpty()
  }

  // ---------------------------------------------------------------------------------------
  // Amounts

  /** [mark] is the side a letter after the amount puts it on: "500.00 CR", or "500,00 D" in Brazil. */
  internal class Amount(
    val value: BigDecimal,
    val negative: Boolean,
    val left: Int,
    val right: Int,
    val plus: Boolean = false,
    val mark: Col? = null,
  )

  private val MX_MONEY = Regex("""^\d{1,3}(,\d{3})+\.\d{2}$|^\d+\.\d{2}$""")
  private val LATAM_MONEY = Regex("""^\d{1,3}(\.\d{3})+,\d{2}$|^\d+,\d{2}$""")
  private val WHOLE_MONEY = Regex("""^\d{1,3}([.,]\d{3})+$""")
  private val DOTTED_THOUSANDS = Regex("""^\d{1,3}(\.\d{3})+$""")
  private val UNDER_A_THOUSAND = Regex("""^\$?\d{1,3}$""")
  private val NUMBERISH = Regex("""^[0-9OoIl,.]+$""")

  /** A sign or a currency written apart from the number that follows: "$", "-", "R$", "-R$". */
  private val BEFORE_AMOUNT = Regex("""^(?=.)[+\-]?((R|US|MX)?\$)?[+\-]?$""")

  private class Money(val value: BigDecimal, val negative: Boolean, val plus: Boolean, val mark: Col?)

  private fun signs(text: String) = text.trim().replace('−', '-').replace('–', '-')

  /** The side a letter after an amount stands for, or null if [text] isn't one. */
  private fun markOf(text: String, language: AppLanguage): Col? =
    when (text) {
      "CR" -> Col.CREDIT
      "DR", "DB" -> Col.CHARGE
      "C" -> Col.CREDIT.takeIf { language == AppLanguage.PORTUGUESE }
      "D" -> Col.CHARGE.takeIf { language == AppLanguage.PORTUGUESE }
      else -> null
    }

  /** Reads "1,234.56", "$1.234,56", "R$ 50,00", "-500.00", "500.00-", "(500.00)", "500.00CR" and "500,00D". */
  private fun money(raw: String, dollarBefore: Boolean, language: AppLanguage, wholePesos: Boolean): Money? {
    var s = signs(raw)
    var negative = false
    var plus = false
    var dollar = dollarBefore
    var mark: Col? = null
    while (s.isNotEmpty()) {
      s =
        when {
          s.startsWith("-") || s.startsWith("(") -> s.drop(1).also { negative = true }
          s.startsWith("+") -> s.drop(1).also { plus = true }
          s.startsWith("$") -> s.drop(1).also { dollar = true }
          s.startsWith("R$") || s.startsWith("US$") || s.startsWith("MX$") -> s.substringAfter('$').also { dollar = true }
          else -> break
        }
    }
    while (s.isNotEmpty()) {
      val letters = s.takeLastWhile(Char::isLetter)
      val side = if (letters.length < s.length) markOf(letters.uppercase(), language) else null
      s =
        when {
          s.endsWith("-") -> s.dropLast(1).also { negative = true }
          s.endsWith(")") -> s.dropLast(1)
          s.endsWith("+") -> s.dropLast(1).also { plus = true }
          side != null -> s.dropLast(letters.length).also { mark = side }
          else -> break
        }
    }
    if (s.length < 3) return null
    // The text recognizer sometimes reads 0 as O and 1 as l or I.
    if (NUMBERISH.matches(s) && s.count(Char::isDigit) >= 2) {
      s = s.replace('O', '0').replace('o', '0').replace('I', '1').replace('l', '1')
    }
    val plain =
      when {
        MX_MONEY.matches(s) -> s.replace(",", "")
        LATAM_MONEY.matches(s) -> s.replace(".", "").replace(',', '.')
        dollar && WHOLE_MONEY.matches(s) || wholePesos && DOTTED_THOUSANDS.matches(s) -> s.replace(",", "").replace(".", "")
        else -> return null
      }
    return Money(BigDecimal(plain).setScale(2), negative, plus, mark)
  }

  /** The amounts on a row, and the words that aren't part of one. */
  internal fun amountsOf(
    words: List<OcrWord>,
    language: AppLanguage = AppLanguage.SPANISH,
    wholePesos: Boolean = false,
  ): Pair<List<Amount>, List<OcrWord>> {
    val amounts = mutableListOf<Amount>()
    val rest = mutableListOf<OcrWord>()
    var i = 0
    while (i < words.size) {
      var at = i
      while (at < words.size && BEFORE_AMOUNT.matches(signs(words[at].text))) at++
      val before = words.subList(i, at).joinToString("") { signs(it.text) }
      val m = if (at < words.size) money(words[at].text, dollarBefore = '$' in before, language, wholePesos) else null
      if (m == null) {
        rest += words[i]
        i++
        continue
      }
      var negative = m.negative || '-' in before
      var mark = m.mark
      var right = words[at].right
      val next = words.getOrNull(at + 1)
      if (next != null && mark == null && next.left - right <= 3 * next.height) {
        val sign = signs(next.text).uppercase()
        val side = markOf(sign, language)
        if (sign == "-" || side != null) {
          if (side == null) negative = true else mark = side
          right = next.right
          at++
        }
      }
      amounts += Amount(m.value, negative || mark == Col.CREDIT && language != AppLanguage.PORTUGUESE, words[i].left, right, m.plus || '+' in before, mark)
      i = at + 1
    }
    return amounts to rest
  }

  // ---------------------------------------------------------------------------------------
  // Dates

  private val MONTHS: Map<String, Int> =
    mapOf(
      "ENE" to 1, "JAN" to 1, "FEB" to 2, "MAR" to 3, "ABR" to 4, "APR" to 4, "MAY" to 5, "JUN" to 6, "JUL" to 7,
      "AGO" to 8, "AUG" to 8, "SEP" to 9, "SEPT" to 9, "SET" to 9, "OCT" to 10, "NOV" to 11, "DIC" to 12, "DEC" to 12,
      "ENERO" to 1, "FEBRERO" to 2, "MARZO" to 3, "ABRIL" to 4, "MAYO" to 5, "JUNIO" to 6, "JULIO" to 7, "AGOSTO" to 8,
      "SEPTIEMBRE" to 9, "SETIEMBRE" to 9, "OCTUBRE" to 10, "NOVIEMBRE" to 11, "DICIEMBRE" to 12,
      "FEV" to 2, "MAI" to 5, "OUT" to 10, "DEZ" to 12,
      "JANEIRO" to 1, "FEVEREIRO" to 2, "MARCO" to 3, "MAIO" to 5, "JUNHO" to 6, "JULHO" to 7,
      "SETEMBRO" to 9, "OUTUBRO" to 10, "NOVEMBRO" to 11, "DEZEMBRO" to 12,
      "JANUARY" to 1, "FEBRUARY" to 2, "MARCH" to 3, "APRIL" to 4, "JUNE" to 6, "JULY" to 7, "AUGUST" to 8,
      "SEPTEMBER" to 9, "OCTOBER" to 10, "NOVEMBER" to 11, "DECEMBER" to 12,
    )

  /** A date as printed: the year may be missing ("05/DIC"). */
  internal data class PrintedDate(val day: Int, val month: Int, val year: Int?)

  private val NUMERIC_DATE = Regex("""^(\d{1,2}) ?[/.\-] ?(\d{1,2}) ?[/.\-] ?(\d{4}|\d{2})$""")
  private val DAY_MONTH = Regex("""^(\d{1,2}) ?/ ?(\d{1,2})$""")
  private val ISO_DATE = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")
  private val NAMED_DATE = Regex("""^(\d{1,2}) ?[/.\-]? ?([A-Z]{3,10})\.?(?: ?[/.\-]? ?(\d{4}|\d{2}))?$""")
  private val MONTH_FIRST = Regex("""^([A-Z]{3,10})\.? ?[/.\-]? ?(\d{1,2})(?:,? ?(\d{4}))?$""")

  private fun year(text: String?): Int? =
    text?.toIntOrNull()?.let { if (text.length == 2) 2000 + it else it }

  /** In English 11/05 is the 5th of November, unless a 25/12 says this bank puts the day first. */
  private val DAY_FIRST = Regex("""(?<![\d/])(?!24/7\b)(1[3-9]|2\d|3[01])/\d{1,2}(?=/\d{2}|\s|$)""")

  /** Reads [text] (already in capitals, without accents) when all of it is one date. */
  internal fun printedDate(text: String, monthFirst: Boolean = false): PrintedDate? {
    val s = fixDigits(text.trim())
    val day = if (monthFirst) 2 else 1
    NUMERIC_DATE.matchEntire(s)?.let { m ->
      return valid(m.groupValues[day].toInt(), m.groupValues[3 - day].toInt(), year(m.groupValues[3]))
    }
    DAY_MONTH.matchEntire(s)?.let { m -> return valid(m.groupValues[day].toInt(), m.groupValues[3 - day].toInt(), null) }
    ISO_DATE.matchEntire(s)?.let { m ->
      return valid(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())
    }
    NAMED_DATE.matchEntire(s)?.let { m ->
      val month = MONTHS[m.groupValues[2]] ?: return null
      return valid(m.groupValues[1].toInt(), month, year(m.groupValues[3].ifEmpty { null }))
    }
    MONTH_FIRST.matchEntire(s)?.let { m ->
      val month = MONTHS[m.groupValues[1]] ?: return null
      return valid(m.groupValues[2].toInt(), month, year(m.groupValues[3].ifEmpty { null }))
    }
    return null
  }

  private fun valid(day: Int, month: Int, year: Int?): PrintedDate? =
    if (Day.of(year ?: 2000, month, day) != null) PrintedDate(day, month, year) else null

  /** O→0 and I/L→1 where the letter sits between digits or separators (but not in "OCT"). */
  private fun fixDigits(s: String): String {
    if (s.none(Char::isDigit)) return s
    val chars = s.toCharArray()
    fun numeric(i: Int) = i < 0 || i >= chars.size || chars[i].isDigit() || chars[i] in "/.- "
    for (i in chars.indices) {
      val c = chars[i]
      if (c !in "OIL") continue
      val digitNear = (i > 0 && chars[i - 1].isDigit()) || (i + 1 < chars.size && chars[i + 1].isDigit())
      if (digitNear && numeric(i - 1) && numeric(i + 1)) chars[i] = if (c == 'O') '0' else '1'
    }
    return String(chars)
  }

  /** The dates (at most two) that a row starts with, and how many of its words they take. */
  private fun leadingDates(words: List<OcrWord>, monthFirst: Boolean): Pair<List<PrintedDate>, Int> {
    val dates = mutableListOf<PrintedDate>()
    var used = 0
    repeat(2) {
      var found: Pair<PrintedDate, Int>? = null
      for (n in minOf(4, words.size - used) downTo 1) {
        val text = DocNames.plain(words.subList(used, used + n).joinToString(" ") { it.text })
        val date = printedDate(text, monthFirst)
        if (date != null) {
          found = date to n
          break
        }
      }
      val (date, n) = found ?: return dates to used
      dates += date
      used += n
    }
    return dates to used
  }

  // ---------------------------------------------------------------------------------------
  // Periods and years

  private val PERIOD = 
    Regex(
      """\bPERIODO\b|\bCORTE\b|\bDEL\b.*\bAL\b|\bDE\b.*\d.*\b(A|ATE)\b.*\d|""" +
        """\bSTATEMENT (PERIOD|DATE)\b|\bCLOSING DATE\b|\bTHROUGH\b|\bFOR\b.*\d.*\bTO\b.*\d"""
    )
  private val FULL_DATES =
    listOf(
      Regex("""\b(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4})\b"""),
      Regex("""\b(\d{1,2})[/.\- ]([A-Z]{3,10})[/.\- ](\d{4}|\d{2})\b"""),
      Regex("""\b(\d{1,2}) DE ([A-Z]+) DE (\d{4})\b"""),
    )

  private val SHORT_YEAR = Regex("""\b(\d{1,2})/(\d{1,2})/(\d{2})\b""")
  private val NAMED_MONTH_FIRST = Regex("""\b([A-Z]{3,10})\.? (\d{1,2}),? (\d{4})\b""")

  /** Dates with a year written on the row, such as a statement period. */
  private fun fullDates(plain: String, style: Style): List<Day> {
    if (style.language == AppLanguage.SPANISH) return dayFirstDates(plain)
    val named = NAMED_MONTH_FIRST.findAll(plain).mapNotNull { m -> MONTHS[m.groupValues[1]]?.let { Day.of(m.groupValues[3].toInt(), it, m.groupValues[2].toInt()) } }
    if (!style.monthFirst) {
      return named.toList() + dayFirstDates(plain) +
        SHORT_YEAR.findAll(plain).mapNotNull { m -> Day.of(year(m.groupValues[3])!!, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }
    }
    val numeric =
      (FULL_DATES[0].findAll(plain) + SHORT_YEAR.findAll(plain)).mapNotNull { m ->
        Day.of(year(m.groupValues[3])!!, m.groupValues[1].toInt(), m.groupValues[2].toInt())
      }
    return (named + numeric).toList()
  }

  private fun dayFirstDates(plain: String): List<Day> =
    FULL_DATES.flatMap { pattern ->
      pattern.findAll(plain).mapNotNull { m ->
        val month = m.groupValues[2].toIntOrNull() ?: MONTHS[m.groupValues[2]] ?: return@mapNotNull null
        Day.of(year(m.groupValues[3]) ?: return@mapNotNull null, month, m.groupValues[1].toInt())
      }.toList()
    }

  /** Row index → the period dates printed on it, for rows that name a period or cut-off date. */
  private fun periodEnds(rows: List<Row>, today: Day, style: Style): Map<Int, List<Day>> {
    val limit = Day(today.year + 1, today.month, minOf(today.day, 28))
    return rows.withIndex()
      .filter { PERIOD.containsMatchIn(it.value.plain) }
      .associate { (i, row) -> i to fullDates(row.plain, style).filter { it <= limit } }
      .filterValues { it.isNotEmpty() }
  }

  // ---------------------------------------------------------------------------------------
  // Reading the rows in order

  private val OPENING =
    Regex("""\bSALDO (ANTERIOR|INICIAL|AL INICIO)\b|\b(BEGINNING|OPENING|PREVIOUS|STARTING) BALANCE\b|\bBALANCE (BROUGHT )?FORWARD\b""")
  private val CARRIED =
    Regex("""\bSALDO (QUE PASA|A LA VUELTA|DE LA HOJA ANTERIOR|A TRANSPORTAR|TRANSPORTADO)\b|\bVIENEN\b|\bPASAN\b|\bBALANCE CARRIED\b""")
  private val CLOSING =
    Regex(
      """\bSALDO (FINAL|ACTUAL|ATUAL|AL CORTE|NUEVO|DEUDOR TOTAL)\b|\bNUEVO SALDO\b|\bS A L D O\b|\bTOTAL (DA|DESTA) FATURA\b|""" +
        """\b(ENDING|CLOSING|NEW) BALANCE\b"""
    )
  /** The balance at the end of a day, on a line of its own among the movements. */
  private val DAY_BALANCE = Regex("""\bSALDO (DO |DEL |NO )?DIA\b|\bSALDO DIARIO\b|\bDAILY BALANCE\b""")
  /** Nubank gives each day the total that came in, what came in, the total that went out, and what went out. */
  private val DAY_TOTAL = Regex("""\bTOTAL DE (ENTRADAS|SAIDAS)\b""")
  private val SKIP =
    Regex(
      """\bTOTAL(ES)?\b|\bSUBTOTAL\b|\bPROMEDIO\b|\bRESUMEN\b|\bPAGINA\b|\bPAG\b|\bHOJA\b|\bLIMITE\b|\bPAGO MINIMO\b|""" +
        """\bPAGO PARA NO GENERAR\b|\bGAT\b|\bCAT\b|\bCOMISIONES COBRADAS\b|\bCONTINUA\b|\bESTIMADO CLIENTE\b|""" +
        """\bTOTAIS\b|\bRESUMO\b|\bSALDO\b.*\bDISPONIVEL\b|\bPAGAMENTO MINIMO\b|\bPAGE\b|\bAVERAGE\b|\bSUMMARY\b|\bCONTINUED\b|\bMINIMUM PAYMENT\b"""
    )
  private val CREDIT_WORDS =
    Regex(
      """\bDEPOSITO\b|\bABONO\b|\bRECIBIDO\b|\bRECIBIDA\b|\bNOMINA\b|\bINTERESES? (GANADOS?|A FAVOR)\b|\bDEVOLUCION\b|""" +
        """\bBONIFICACION\b|\bREEMBOLSO\b|\bSU PAGO\b|\bPAGO RECIBIDO\b|\bGRACIAS\b|""" +
        """\bRECEBID[OA]S?\b|\bRECEBIMENTO\b|\bSALARIO\b|\bESTORNO\b|\bRENDIMENTOS?\b|\bRESGATE\b|\bCREDITO EM CONTA\b|""" +
        """\bDEPOSIT\b|\bRECEIVED\b|\bPAYROLL\b|\bREFUND\b|\bINTEREST (PAID|EARNED|PAYMENT)\b|\bDIRECT DEP\b|\bREVERSAL\b"""
    )

  /** The words that titles of American tables are made of, as in "ATM & DEBIT CARD WITHDRAWALS". */
  private val TITLE_WORDS =
    setOf(
      "DEPOSITS", "DEPOSIT", "CREDITS", "ADDITIONS", "WITHDRAWALS", "DEBITS", "SUBTRACTIONS", "CHECKS", "PAID", "FEES", "CHARGES", "PURCHASES",
      "DEDUCTIONS", "PAYMENTS", "AND", "OTHER", "ELECTRONIC", "ATM", "DEBIT", "CREDIT", "CARD", "ADJUSTMENTS", "SERVICE", "CONTINUED", "ONLINE",
      "ACTIVITY", "BANKING", "INTEREST", "CHARGED",
    )
  private val TITLES_IN = setOf("DEPOSITS", "CREDITS", "ADDITIONS")
  private val TITLES_OUT = setOf("WITHDRAWALS", "DEBITS", "SUBTRACTIONS", "CHECKS", "FEES", "CHARGES", "PURCHASES", "DEDUCTIONS")
  /** "DAILY ENDING BALANCE": a table of balances, not of movements. */
  private val BALANCES_TITLE = Regex("""\bDAILY\b.*\bBALANCES?\b""")

  /** The side of the movements that follow a title such as "DEPOSITS AND ADDITIONS", or null if it isn't one. */
  private fun titleSide(row: Row, creditCard: Boolean): Col? {
    val words = wordsOf(row.text)
    if (words.isEmpty() || words.size > 8 || words.any { it !in TITLE_WORDS }) return null
    val paid = "PAYMENTS" in words
    val into = words.any { it in TITLES_IN } || (paid && creditCard)
    val out = words.any { it in TITLES_OUT } || (paid && !creditCard)
    return if (into == out) null else if (into) Col.CREDIT else Col.CHARGE
  }

  private class Segment {
    var opening: BigDecimal? = null
    var closing: BigDecimal? = null
    /** The last balance printed, unless movements without one came after it. */
    var printed: BigDecimal? = null
    val movements = mutableListOf<Movement>()
  }

  /** A dated row with no amounts yet; the amounts may be on the next row. */
  private class Pending(val date: PrintedDate, val words: List<OcrWord>, val row: Row)

  /** [marksChargesOnly]: money out has a minus sign, so what has none came in. */
  private class Reader(
    val creditCard: Boolean,
    val today: Day,
    val periods: Map<Int, List<Day>>,
    val style: Style,
    val marksChargesOnly: Boolean,
  ) {
    val segments = mutableListOf(Segment())
    var header: Header? = null
    var headerRow: Row? = null
    var balance: BigDecimal? = null
    var lastMovementRow: Row? = null
    var continuations = 0
    var pending: Pending? = null
    var periodEnd: Day? = periods.values.firstOrNull()?.max()
    /** The date of the movements that print none of their own. */
    var day: PrintedDate? = null
    /** The side of the movements of this table, when its title gives it. */
    var side: Col? = null
    /** In a table of daily balances: nothing to read until the next one. */
    var balancesOnly = false

    val segment get() = segments.last()

    fun take(index: Int, row: Row) {
      periods[index]?.let { periodEnd = it.max() }
      val anchors = anchorsOf(row)
      if (style.language == AppLanguage.ENGLISH && amountsOf(row.words, style.language).first.isEmpty()) {
        val title = titleSide(row, creditCard)
        if (title != null || BALANCES_TITLE.containsMatchIn(row.plain) && anchors.none { it.col == Col.DATE }) {
          side = title
          balancesOnly = title == null
          lastMovementRow = null
          pending = null
          return
        }
      }
      if (balancesOnly && anchors.none { it.col == Col.DESC }) return
      if (isHeading(row, anchors)) {
        balancesOnly = false
        val above = headerRow
        // A heading on two lines ("SALDO" over "OPERACIÓN LIQUIDACIÓN"): keep both lines' columns.
        val merged =
          if (above != null && above.page == row.page && row.top - above.bottom < 2.5f * row.lineHeight) {
            anchors + header!!.anchors.filter { a -> anchors.none { it.left < a.right && a.left < it.right } }
          } else {
            anchors
          }
        header = Header(merged.sortedBy { it.left }, row.bottom, row.page)
        headerRow = row
        lastMovementRow = null
        pending = null
        return
      }
      headerRow = null
      val (amounts, rest) = readAmounts(row)
      // A list of checks starts with the number of each, and then its date.
      val skip = if (header?.anchors?.first()?.col == Col.REF && leadingDates(rest, style.monthFirst).first.isEmpty()) 1 else 0
      val (dates, used) = leadingDates(rest.drop(skip), style.monthFirst)
      val words = rest.take(skip) + rest.drop(skip + used)
      val text = DocNames.plain(words.joinToString(" ") { it.text })

      if (amounts.isNotEmpty() && dayTotal(row, text, dates)) return
      if (amounts.isNotEmpty() && labeledBalances(row, text, amounts)) return
      if (PERIOD.containsMatchIn(row.plain) && amounts.isEmpty()) return

      val pend = pending
      when {
        dates.isNotEmpty() && amounts.isNotEmpty() -> movement(dates.first(), words, amounts, row)
        dates.isNotEmpty() -> pending = Pending(dates.first(), words, row)
        amounts.isNotEmpty() && pend != null && close(pend.row, row) && header != null ->
          movement(pend.date, pend.words + words, amounts, row)
        amounts.isNotEmpty() -> {
          // Some statements print the date once per day: an undated line with an amount, right
          // under a movement, is another movement on the same day.
          val date = day
          val lastRow = lastMovementRow
          val reach = if (style.language == AppLanguage.PORTUGUESE) 5f else 3f
          if (date != null && lastRow != null && lastRow.page == row.page && row.top - lastRow.bottom < reach * row.lineHeight &&
            !SKIP.containsMatchIn(text) && text.count(Char::isLetter) >= 3
          ) {
            movement(date, words, amounts, row)
          }
        }
        pend != null && amounts.isEmpty() && close(pend.row, row) -> pending = Pending(pend.date, pend.words + words, row)
        else -> continuation(row, words, text)
      }
      if (dates.isEmpty() && pending?.row !== row) pending = null
    }

    /** The amounts on [row]. Without cents, "900" is one only when it lines up under a money heading. */
    fun readAmounts(row: Row): Pair<List<Amount>, List<OcrWord>> {
      val (amounts, rest) = amountsOf(row.words, style.language, style.wholePesos)
      val columns = header?.money.orEmpty()
      if (!style.wholePesos || columns.isEmpty()) return amounts to rest
      val (small, others) =
        rest.partition { w -> UNDER_A_THOUSAND.matches(w.text) && columns.any { abs(it.right - w.right) <= 1.5f * row.lineHeight } }
      val found = small.map { Amount(BigDecimal(it.text.removePrefix("$")).setScale(2), false, it.left, it.right) }
      return (amounts + found).sortedBy { it.left } to others
    }

    fun close(a: Row, b: Row) = a.page == b.page && b.top - a.bottom < 1.6f * b.lineHeight

    /** "01 DEZ 2026  Total de entradas  + 2.000,00": what follows is of that day, and came in. */
    fun dayTotal(row: Row, text: String, dates: List<PrintedDate>): Boolean {
      val match = DAY_TOTAL.find(text) ?: return false
      side = if (match.groupValues[1] == "ENTRADAS") Col.CREDIT else Col.CHARGE
      (dates.firstOrNull() ?: pending?.date)?.let { day = it }
      pending = null
      lastMovementRow = row
      // The text under this line isn't part of the movement above it.
      continuations = MAX_CONTINUATIONS
      return true
    }

    /** An amount as a balance: what is in the account, or what is owed on the card. */
    fun signed(a: Amount): BigDecimal {
      val below = if (a.mark != null) a.mark == (if (creditCard) Col.CREDIT else Col.CHARGE) else a.negative
      return if (below) a.value.negate() else a.value
    }

    /** Rows such as "SALDO ANTERIOR 5,000.00"; true when the row was one. */
    fun labeledBalances(row: Row, text: String, amounts: List<Amount>): Boolean {
      val opening = OPENING.containsMatchIn(text)
      val closing = CLOSING.containsMatchIn(text)
      val carried = CARRIED.containsMatchIn(text)
      if (!opening && !closing && !carried) {
        if (!DAY_BALANCE.containsMatchIn(text)) return false
        val value = signed(amounts.last())
        val last = segment.movements.lastOrNull()
        // The day doesn't add up, so something in it was misread; the last line stands for it.
        if (last != null && balance != null && (balance!! - value).abs() >= CENT) {
          segment.movements[segment.movements.lastIndex] = last.copy(check = true)
        }
        balance = value
        segment.printed = value
        return true
      }
      if (opening && closing && amounts.size >= 2) {
        // "Saldo anterior 5,000.00   Saldo final 7,000.00" on one line: each label takes the
        // first amount after it.
        val openAt = labelX(row, "ANTERIOR", "INICIAL", "INICIO", "BEGINNING", "OPENING", "PREVIOUS")
        val closeAt = labelX(row, "FINAL", "ACTUAL", "ATUAL", "CORTE", "NUEVO", "TOTAL", "ENDING", "CLOSING", "NEW")
        val openValue = amounts.firstOrNull { it.left > openAt } ?: amounts.first()
        val closeValue = amounts.firstOrNull { it.left > closeAt && it !== openValue } ?: amounts.last()
        open(signed(openValue))
        segment.closing = signed(closeValue)
        return true
      }
      val value = signed(amounts.last())
      when {
        carried -> balance = value
        opening -> open(value)
        else -> segment.closing = value
      }
      return true
    }

    fun labelX(row: Row, vararg labels: String): Int =
      row.words.firstOrNull { DocNames.plain(it.text) in labels }?.left ?: Int.MAX_VALUE

    fun open(value: BigDecimal) {
      val current = segment
      when {
        // The summary and the table both print it: once is enough.
        current.movements.isEmpty() && current.opening != null -> {}
        // The balance carried to a new page, not a new statement.
        current.movements.isNotEmpty() && balance != null && (balance!! - value).abs() < CENT -> {}
        current.movements.isNotEmpty() -> segments += Segment().also { it.opening = value }
        else -> current.opening = value
      }
      if (segment.movements.isEmpty()) balance = value
    }

    fun movement(date: PrintedDate, words: List<OcrWord>, amounts: List<Amount>, row: Row) {
      pending = null
      day = date
      val text = DocNames.plain(words.joinToString(" ") { it.text })
      var charge: BigDecimal? = null
      var credit: BigDecimal? = null
      var printed: BigDecimal? = null
      val loose = mutableListOf<Amount>()
      val h = header
      for (a in amounts) {
        val col = h?.let { column(it, a, row) }
        when (col) {
          Col.CHARGE -> charge = (charge ?: BigDecimal.ZERO) + a.value
          Col.CREDIT -> credit = (credit ?: BigDecimal.ZERO) + a.value
          Col.BALANCE -> if (printed == null) printed = signed(a)
          else -> loose += a
        }
      }
      // Amounts without a column: the last of two or more is the balance; the other is the movement.
      if (loose.size >= 2 && printed == null) printed = signed(loose.removeAt(loose.size - 1))
      val single = loose.lastOrNull()
      if (single != null && charge == null && credit == null) {
        // Without a column to say which way it went: a letter after it does, or the title of the
        // table; a minus means a payment on a card and a charge on an account; otherwise the
        // words decide, and the balance (below) corrects it.
        val isCredit =
          when {
            single.mark != null -> single.mark == Col.CREDIT
            single.negative -> creditCard
            single.plus -> !creditCard
            side != null -> side == Col.CREDIT
            creditCard -> false
            marksChargesOnly -> true
            else -> CREDIT_WORDS.containsMatchIn(text)
          }
        if (isCredit) credit = single.value else charge = single.value
      }
      if (charge == null && credit == null) {
        // Only a balance ("SALDO DEL DÍA"): it still helps check what follows.
        if (printed != null) {
          balance = printed
          segment.printed = printed
        }
        return
      }

      // The balances decide which way the money went, and show where something was misread.
      val before = balance
      var check = false
      if (before != null) {
        val amount = (charge ?: BigDecimal.ZERO) - (credit ?: BigDecimal.ZERO)
        val sign = if (creditCard) BigDecimal.ONE else BigDecimal.ONE.negate()
        if (printed != null) {
          val one = charge == null || credit == null
          val value = charge ?: credit!!
          val asCharge = before + sign * value
          val asCredit = before - sign * value
          when {
            one && (asCharge - printed).abs() < CENT -> {
              charge = value
              credit = null
            }
            one && (asCredit - printed).abs() < CENT -> {
              credit = value
              charge = null
            }
            (before + sign * amount - printed).abs() >= CENT -> check = true
          }
        }
        balance = printed ?: (before + sign * ((charge ?: BigDecimal.ZERO) - (credit ?: BigDecimal.ZERO)))
      } else if (printed != null) {
        balance = printed
      }

      val (reference, description) = split(words)
      segment.movements +=
        Movement(
          date = dayOf(date),
          description = clean(description),
          reference = reference?.let(::clean)?.ifEmpty { null },
          charge = charge,
          credit = credit,
          balance = printed,
          page = row.page,
          check = check,
        )
      segment.printed = printed
      lastMovementRow = row
      continuations = 0
    }

    /** A line of text under a movement: more of its description (or its reference). */
    fun continuation(row: Row, words: List<OcrWord>, text: String) {
      val last = segment.movements.lastOrNull() ?: return
      val lastRow = lastMovementRow ?: return
      if (lastRow.page != row.page || row.top - lastRow.bottom > 1.8f * row.lineHeight || continuations >= MAX_CONTINUATIONS) return
      if (SKIP.containsMatchIn(text) || OPENING.containsMatchIn(text) || CLOSING.containsMatchIn(text)) return
      val (reference, description) = split(words)
      segment.movements[segment.movements.lastIndex] =
        last.copy(
          description = clean(listOf(last.description, description).filter { it.isNotBlank() }.joinToString(" ")),
          reference = listOfNotNull(last.reference, reference?.let(::clean)).filter { it.isNotBlank() }.joinToString(" ").ifEmpty { null },
        )
      lastMovementRow = row
      continuations++
    }

    /** Splits a row's words into the reference column (if the heading has one) and the description. */
    fun split(row: List<OcrWord>): Pair<String?, String> {
      val margin = (row.firstOrNull()?.height ?: 0) / 2
      val anchors = header?.anchors.orEmpty()
      fun under(anchor: Anchor): (OcrWord) -> Boolean {
        val next = anchors.firstOrNull { it.left > anchor.right }
        return { it.left >= anchor.left - margin && (next == null || it.right <= next.left) }
      }
      val words = header?.others.orEmpty().fold(row) { left, other -> left.filterNot(under(other)) }
      val ref = header?.ref ?: return null to words.joinToString(" ") { it.text }
      val inRef = words.filter(under(ref))
      val refText = inRef.joinToString(" ") { it.text }.ifEmpty { null }
      return refText to (words - inRef.toSet()).joinToString(" ") { it.text }
    }

    /** Which money column [a] sits under, if it is clearly under one. */
    fun column(h: Header, a: Amount, row: Row): Col? {
      val center = (a.left + a.right) / 2f
      val best =
        h.money.minByOrNull { minOf(abs(it.center - center), abs(it.right - a.right).toFloat()) } ?: return null
      val distance = minOf(abs(best.center - center), abs(best.right - a.right).toFloat())
      return if (distance <= row.pageWidth * 0.12f) best.col else null
    }

    fun dayOf(date: PrintedDate): Day? {
      date.year?.let { return Day.of(it, date.month, date.day) }
      val ref = periodEnd ?: today
      // A December movement on a statement cut in January belongs to the year before.
      val year = if (date.month > ref.month + 1) ref.year - 1 else ref.year
      return Day.of(year, date.month, date.day)
    }

    fun finish(bank: String?, periodDates: List<Day>): Statement {
      val checks =
        segments.mapNotNull { s ->
          val opening = s.opening ?: return@mapNotNull null
          val closing = s.closing ?: s.printed ?: return@mapNotNull null
          if (s.movements.isEmpty()) return@mapNotNull null
          BalanceCheck(
            opening = opening,
            charges = s.movements.fold(BigDecimal.ZERO) { sum, m -> sum + (m.charge ?: BigDecimal.ZERO) },
            credits = s.movements.fold(BigDecimal.ZERO) { sum, m -> sum + (m.credit ?: BigDecimal.ZERO) },
            closing = closing,
            creditCard = creditCard,
          )
        }
      val firstPeriod = periods.entries.firstOrNull()?.value.orEmpty()
      return Statement(
        bank = bank,
        creditCard = creditCard,
        periodStart = firstPeriod.minOrNull() ?: periodDates.minOrNull(),
        periodEnd = firstPeriod.maxOrNull() ?: periodDates.maxOrNull(),
        movements = segments.flatMap { it.movements },
        checks = checks,
        language = style.language,
      )
    }
  }

  private const val MAX_CONTINUATIONS = 3

  private fun clean(text: String): String = text.replace(Regex("[|¦]"), " ").replace(Regex("\\s+"), " ").trim(' ', '-', '*', '.', ':', ',')

  // ---------------------------------------------------------------------------------------
  // Banks

  private val CREDIT_CARD = 
    Regex(
      """\bTARJETA DE CREDITO\b|\bPAGO MINIMO\b|\bLIMITE DE CREDITO\b|\bFECHA LIMITE DE PAGO\b|""" +
        """\bPAGAMENTO MINIMO\b|\bFATURA (DO|DE) CARTAO\b|\bTOTAL (DA|DESTA) FATURA\b|\bVENCIMENTO DA FATURA\b|""" +
        """\bMINIMUM PAYMENT\b|\bPAYMENT DUE DATE\b|\bCREDIT CARD STATEMENT\b"""
    )

  private val BANKS: List<Pair<Regex, String>> =
    listOf(
      "BBVA" to "BBVA",
      "BANORTE" to "Banorte",
      "SANTANDER" to "Santander",
      "CITIBANAMEX|BANAMEX" to "Banamex",
      "HSBC" to "HSBC",
      "SCOTIABANK" to "Scotiabank",
      "BANCO AZTECA" to "Banco Azteca",
      "INBURSA" to "Inbursa",
      "BANREGIO" to "Banregio",
      "BANBAJIO|BANCO DEL BAJIO" to "BanBajío",
      "AFIRME" to "Afirme",
      "BANCOPPEL" to "BanCoppel",
      "NU MEXICO" to "Nu",
      "NUBANK|NU BANK|NU PAGAMENTOS" to "Nubank",
      "MERCADO PAGO" to "Mercado Pago",
      "HEY BANCO" to "Hey Banco",
      "AMERICAN EXPRESS" to "American Express",
      "BANCO DEL BIENESTAR" to "Banco del Bienestar",
      "SPIN BY OXXO" to "Spin by OXXO",
      "KLAR" to "Klar",
      "STORI" to "Stori",
      "BANCOLOMBIA" to "Bancolombia",
      "DAVIVIENDA" to "Davivienda",
      "BANCO DE CHILE" to "Banco de Chile",
      "GALICIA" to "Galicia",
      "INTERBANK" to "Interbank",
      "BANCOESTADO|BANCO DEL ESTADO DE CHILE" to "BancoEstado",
      "BANCO FALABELLA" to "Banco Falabella",
      "BANCO DE BOGOTA" to "Banco de Bogotá",
      "BANCO DE CREDITO DEL PERU|VIABCP" to "BCP",
      "BANCO (DE LA )?NACION ARGENTINA" to "Banco Nación",
      "BANCO MACRO" to "Banco Macro",
      "BANCO PICHINCHA" to "Banco Pichincha",
      "BANRESERVAS" to "Banreservas",
      "BANCO GENERAL" to "Banco General",
      "ITAU" to "Itaú",
      "BRADESCO" to "Bradesco",
      "BANCO DO BRASIL" to "Banco do Brasil",
      "CAIXA ECONOMICA( FEDERAL)?" to "Caixa",
      "BANCO INTER" to "Banco Inter",
      "C6 BANK|BANCO C6" to "C6 Bank",
      "SICOOB" to "Sicoob",
      "SICREDI" to "Sicredi",
      "BANRISUL" to "Banrisul",
      "BANCO DO NORDESTE" to "Banco do Nordeste",
      "BTG PACTUAL" to "BTG Pactual",
      "PAGBANK|PAGSEGURO" to "PagBank",
      "PICPAY" to "PicPay",
      "BANCO PAN" to "Banco Pan",
      "BANCO SAFRA" to "Safra",
      "BANK OF AMERICA" to "Bank of America",
      "JPMORGAN CHASE|CHASE" to "Chase",
      "WELLS FARGO" to "Wells Fargo",
      "CITIBANK" to "Citibank",
      "U\\.?S\\.? BANK" to "U.S. Bank",
      "CAPITAL ONE" to "Capital One",
      "PNC BANK" to "PNC Bank",
      "TRUIST" to "Truist",
      "TD BANK" to "TD Bank",
      "NAVY FEDERAL" to "Navy Federal",
      "HUNTINGTON" to "Huntington",
      "CHIME" to "Chime",
    ).map { (pattern, name) -> Regex("""\b($pattern)\b""") to name }

  /**
   * The bank whose statement this is: the first named outside the table, because movements name
   * other banks. (The bank's own name is often a drawing, which isn't read.)
   */
  private fun bankOf(rows: List<Row>, everything: String, style: Style): String? {
    val outside =
      rows.filter { amountsOf(it.words, style.language, style.wholePesos).first.isEmpty() && leadingDates(it.words, style.monthFirst).first.isEmpty() }
        .joinToString("\n") { it.plain }
    fun firstIn(text: String) = BANKS.mapNotNull { (pattern, name) -> pattern.find(text)?.let { it.range.first to name } }.minByOrNull { it.first }?.second
    return firstIn(outside) ?: firstIn(everything)
  }

  private fun median(values: List<Float>): Float = values.sorted()[values.size / 2]
}
