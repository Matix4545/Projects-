package app.plainscan.statement

import app.plainscan.data.DocNames
import app.plainscan.ocr.OcrWord
import app.plainscan.ocr.PageWords
import java.math.BigDecimal
import kotlin.math.abs

/**
 * Reads the movements of bank statements (accounts and credit cards) from the words found on
 * their pages, with their positions. It rebuilds the table rows, finds the date at the start of
 * each row and the amounts on it, and works out which amount is a charge, a credit or the
 * balance from the column headings ("Cargos", "Abonos", "Depósito", "Retiro", "Saldo",
 * "Monto"…). Where the statement prints balances, each movement is checked against them.
 *
 * It knows no bank in particular, so it copes with most layouts but not perfectly: the app
 * always asks the user to check the result, and flags lines whose balance doesn't follow.
 */
object StatementParser {
  /** [pages] in document order (null for pages that couldn't be read); [today] decides missing years. */
  fun parse(pages: List<PageWords?>, today: Day): Statement {
    val rows = pages.flatMapIndexed { i, page -> if (page == null) emptyList() else rowsOf(page, i + 1) }
    val everything = rows.joinToString("\n") { it.plain }
    val creditCard = CREDIT_CARD.containsMatchIn(everything)
    val bank = BANKS.firstOrNull { (pattern, _) -> pattern.containsMatchIn(everything) }?.second
    val periods = periodEnds(rows, today)
    val reader = Reader(creditCard, today, periods)
    rows.forEachIndexed { i, row -> reader.take(i, row) }
    return reader.finish(bank, periods.values.flatten())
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

  internal enum class Col { DATE, DESC, REF, CHARGE, CREDIT, BALANCE, AMOUNT }

  private val MONEY_COLS = setOf(Col.CHARGE, Col.CREDIT, Col.BALANCE, Col.AMOUNT)

  private val HEADING_WORDS: Map<String, Col> =
    buildMap {
      for (w in listOf("CARGO", "CARGOS", "RETIRO", "RETIROS", "DEBITO", "DEBITOS", "DEBE", "SALIDAS", "EGRESOS")) put(w, Col.CHARGE)
      for (w in listOf("ABONO", "ABONOS", "DEPOSITO", "DEPOSITOS", "CREDITO", "CREDITOS", "HABER", "ENTRADAS", "INGRESOS")) {
        put(w, Col.CREDIT)
      }
      for (w in listOf("SALDO", "SALDOS", "LIQUIDACION")) put(w, Col.BALANCE)
      for (w in listOf("MONTO", "IMPORTE", "CANTIDAD")) put(w, Col.AMOUNT)
      for (w in listOf("REFERENCIA", "REF", "FOLIO", "AUTORIZACION", "RASTREO")) put(w, Col.REF)
      for (w in listOf("DESCRIPCION", "CONCEPTO", "DETALLE", "ESTABLECIMIENTO", "MOVIMIENTO", "MOVIMIENTOS")) put(w, Col.DESC)
      for (w in listOf("FECHA", "FECHAS", "DIA")) put(w, Col.DATE)
    }

  // When a heading holds several of these words ("Monto del retiro"), the first in this order wins.
  private val PRIORITY = listOf(Col.CHARGE, Col.CREDIT, Col.BALANCE, Col.AMOUNT, Col.REF, Col.DESC, Col.DATE)

  internal class Anchor(val col: Col, val left: Int, val right: Int) {
    val center = (left + right) / 2f
  }

  internal class Header(val anchors: List<Anchor>, val bottom: Int, val page: Int) {
    val money = anchors.filter { it.col in MONEY_COLS }
    val ref = anchors.firstOrNull { it.col == Col.REF }
  }

  private fun wordsOf(text: String) = DocNames.plain(text).split(Regex("[^A-Z]+")).filter { it.isNotEmpty() }

  /** The column each heading cell of [row] names. */
  private fun anchorsOf(row: Row): List<Anchor> =
    row.cells.flatMap { cell ->
      val kinds = cell.words.map { w -> wordsOf(w.text).firstNotNullOfOrNull { HEADING_WORDS[it] } }
      val strong = kinds.filterNotNull().filter { it in listOf(Col.CHARGE, Col.CREDIT, Col.BALANCE) }.distinct()
      if (strong.size > 1) {
        // Two money headings close together ("CARGOS ABONOS"): each word is its own column.
        cell.words.zip(kinds).mapNotNull { (w, k) -> k?.let { Anchor(it, w.left, w.right) } }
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

  internal class Amount(val value: BigDecimal, val negative: Boolean, val left: Int, val right: Int)

  private val MX_MONEY = Regex("""^\d{1,3}(,\d{3})+\.\d{2}$|^\d+\.\d{2}$""")
  private val LATAM_MONEY = Regex("""^\d{1,3}(\.\d{3})+,\d{2}$|^\d+,\d{2}$""")
  private val WHOLE_MONEY = Regex("""^\d{1,3}([.,]\d{3})+$""")
  private val NUMBERISH = Regex("""^[0-9OoIl,.]+$""")

  private class Money(val value: BigDecimal, val negative: Boolean)

  /** Reads "1,234.56", "$1.234,56", "-500.00", "500.00-", "(500.00)" and "500.00CR". */
  private fun money(raw: String, dollarBefore: Boolean): Money? {
    var s = raw.trim()
    var negative = false
    var dollar = dollarBefore
    while (s.isNotEmpty()) {
      s =
        when {
          s.startsWith("-") || s.startsWith("(") -> s.drop(1).also { negative = true }
          s.startsWith("+") -> s.drop(1)
          s.startsWith("$") -> s.drop(1).also { dollar = true }
          else -> break
        }
    }
    while (s.isNotEmpty()) {
      s =
        when {
          s.endsWith("-") -> s.dropLast(1).also { negative = true }
          s.endsWith(")") -> s.dropLast(1)
          s.endsWith("+") -> s.dropLast(1)
          s.uppercase().endsWith("CR") -> s.dropLast(2).also { negative = true }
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
        dollar && WHOLE_MONEY.matches(s) -> s.replace(",", "").replace(".", "")
        else -> return null
      }
    return Money(BigDecimal(plain).setScale(2), negative)
  }

  /** The amounts on a row, and the words that aren't part of one. */
  internal fun amountsOf(words: List<OcrWord>): Pair<List<Amount>, List<OcrWord>> {
    val amounts = mutableListOf<Amount>()
    val rest = mutableListOf<OcrWord>()
    var i = 0
    while (i < words.size) {
      val w = words[i]
      val t = w.text.trim()
      // "$" or "-" written apart from the number that follows.
      if ((t == "$" || t == "-" || t == "+" || t == "-$" || t == "$-") && i + 1 < words.size) {
        val next = money(words[i + 1].text, dollarBefore = '$' in t)
        if (next != null) {
          var negative = next.negative || '-' in t
          var right = words[i + 1].right
          var used = 2
          if (i + 2 < words.size && words[i + 2].text.trim().uppercase() in TRAILING_SIGNS) {
            negative = true
            right = words[i + 2].right
            used = 3
          }
          amounts += Amount(next.value, negative, w.left, right)
          i += used
          continue
        }
      }
      val m = money(t, dollarBefore = false)
      if (m != null) {
        var negative = m.negative
        var right = w.right
        if (i + 1 < words.size && words[i + 1].text.trim().uppercase() in TRAILING_SIGNS) {
          negative = true
          right = words[i + 1].right
          i++
        }
        amounts += Amount(m.value, negative, w.left, right)
      } else {
        rest += w
      }
      i++
    }
    return amounts to rest
  }

  private val TRAILING_SIGNS = setOf("-", "CR")

  // ---------------------------------------------------------------------------------------
  // Dates

  private val MONTHS: Map<String, Int> =
    mapOf(
      "ENE" to 1, "JAN" to 1, "FEB" to 2, "MAR" to 3, "ABR" to 4, "APR" to 4, "MAY" to 5, "JUN" to 6, "JUL" to 7,
      "AGO" to 8, "AUG" to 8, "SEP" to 9, "SEPT" to 9, "SET" to 9, "OCT" to 10, "NOV" to 11, "DIC" to 12, "DEC" to 12,
      "ENERO" to 1, "FEBRERO" to 2, "MARZO" to 3, "ABRIL" to 4, "MAYO" to 5, "JUNIO" to 6, "JULIO" to 7, "AGOSTO" to 8,
      "SEPTIEMBRE" to 9, "SETIEMBRE" to 9, "OCTUBRE" to 10, "NOVIEMBRE" to 11, "DICIEMBRE" to 12,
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

  /** Reads [text] (already in capitals, without accents) when all of it is one date. */
  internal fun printedDate(text: String): PrintedDate? {
    val s = fixDigits(text.trim())
    NUMERIC_DATE.matchEntire(s)?.let { m ->
      return valid(m.groupValues[1].toInt(), m.groupValues[2].toInt(), year(m.groupValues[3]))
    }
    DAY_MONTH.matchEntire(s)?.let { m -> return valid(m.groupValues[1].toInt(), m.groupValues[2].toInt(), null) }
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
  private fun leadingDates(words: List<OcrWord>): Pair<List<PrintedDate>, Int> {
    val dates = mutableListOf<PrintedDate>()
    var used = 0
    repeat(2) {
      var found: Pair<PrintedDate, Int>? = null
      for (n in minOf(4, words.size - used) downTo 1) {
        val text = DocNames.plain(words.subList(used, used + n).joinToString(" ") { it.text })
        val date = printedDate(text)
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

  private val PERIOD = Regex("""\bPERIODO\b|\bCORTE\b|\bDEL\b.*\bAL\b""")
  private val FULL_DATES =
    listOf(
      Regex("""\b(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4})\b"""),
      Regex("""\b(\d{1,2})[/.\- ]([A-Z]{3,10})[/.\- ](\d{4}|\d{2})\b"""),
      Regex("""\b(\d{1,2}) DE ([A-Z]+) DE (\d{4})\b"""),
    )

  /** Dates with a year written on the row, such as a statement period. */
  private fun fullDates(plain: String): List<Day> =
    FULL_DATES.flatMap { pattern ->
      pattern.findAll(plain).mapNotNull { m ->
        val month = m.groupValues[2].toIntOrNull() ?: MONTHS[m.groupValues[2]] ?: return@mapNotNull null
        Day.of(year(m.groupValues[3]) ?: return@mapNotNull null, month, m.groupValues[1].toInt())
      }.toList()
    }

  /** Row index → the period dates printed on it, for rows that name a period or cut-off date. */
  private fun periodEnds(rows: List<Row>, today: Day): Map<Int, List<Day>> {
    val limit = Day(today.year + 1, today.month, minOf(today.day, 28))
    return rows.withIndex()
      .filter { PERIOD.containsMatchIn(it.value.plain) }
      .associate { (i, row) -> i to fullDates(row.plain).filter { it <= limit } }
      .filterValues { it.isNotEmpty() }
  }

  // ---------------------------------------------------------------------------------------
  // Reading the rows in order

  private val OPENING = Regex("""\bSALDO (ANTERIOR|INICIAL|AL INICIO)\b""")
  private val CARRIED = Regex("""\bSALDO (QUE PASA|A LA VUELTA|DE LA HOJA ANTERIOR)\b|\bVIENEN\b|\bPASAN\b""")
  private val CLOSING = Regex("""\bSALDO (FINAL|ACTUAL|AL CORTE|NUEVO|DEUDOR TOTAL)\b|\bNUEVO SALDO\b""")
  private val SKIP =
    Regex(
      """\bTOTAL(ES)?\b|\bSUBTOTAL\b|\bPROMEDIO\b|\bRESUMEN\b|\bPAGINA\b|\bPAG\b|\bHOJA\b|\bLIMITE\b|\bPAGO MINIMO\b|""" +
        """\bPAGO PARA NO GENERAR\b|\bGAT\b|\bCAT\b|\bCOMISIONES COBRADAS\b|\bCONTINUA\b|\bESTIMADO CLIENTE\b"""
    )
  private val CREDIT_WORDS =
    Regex(
      """\bDEPOSITO\b|\bABONO\b|\bRECIBIDO\b|\bRECIBIDA\b|\bNOMINA\b|\bINTERESES? (GANADOS?|A FAVOR)\b|\bDEVOLUCION\b|""" +
        """\bBONIFICACION\b|\bREEMBOLSO\b|\bSU PAGO\b|\bPAGO RECIBIDO\b|\bGRACIAS\b"""
    )

  private class Segment {
    var opening: BigDecimal? = null
    var closing: BigDecimal? = null
    val movements = mutableListOf<Movement>()
  }

  /** A dated row with no amounts yet; the amounts may be on the next row. */
  private class Pending(val date: PrintedDate, val words: List<OcrWord>, val row: Row)

  private class Reader(val creditCard: Boolean, val today: Day, val periods: Map<Int, List<Day>>) {
    val segments = mutableListOf(Segment())
    var header: Header? = null
    var headerRow: Row? = null
    var balance: BigDecimal? = null
    var lastMovementRow: Row? = null
    var continuations = 0
    var pending: Pending? = null
    var periodEnd: Day? = periods.values.firstOrNull()?.max()

    val segment get() = segments.last()

    fun take(index: Int, row: Row) {
      periods[index]?.let { periodEnd = it.max() }
      val anchors = anchorsOf(row)
      if (isHeading(row, anchors)) {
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
      val (amounts, rest) = amountsOf(row.words)
      val (dates, used) = leadingDates(rest)
      val words = rest.drop(used)
      val text = DocNames.plain(words.joinToString(" ") { it.text })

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
          val last = segment.movements.lastOrNull()
          val lastRow = lastMovementRow
          if (last?.date != null && lastRow != null && lastRow.page == row.page && row.top - lastRow.bottom < 3f * row.lineHeight &&
            !SKIP.containsMatchIn(text) && text.count(Char::isLetter) >= 3
          ) {
            movement(PrintedDate(last.date.day, last.date.month, last.date.year), words, amounts, row)
          }
        }
        pend != null && amounts.isEmpty() && close(pend.row, row) -> pending = Pending(pend.date, pend.words + words, row)
        else -> continuation(row, words, text)
      }
      if (dates.isEmpty() && pending?.row !== row) pending = null
    }

    fun close(a: Row, b: Row) = a.page == b.page && b.top - a.bottom < 1.6f * b.lineHeight

    /** Rows such as "SALDO ANTERIOR 5,000.00"; true when the row was one. */
    fun labeledBalances(row: Row, text: String, amounts: List<Amount>): Boolean {
      val opening = OPENING.containsMatchIn(text)
      val closing = CLOSING.containsMatchIn(text)
      val carried = CARRIED.containsMatchIn(text)
      if (!opening && !closing && !carried) return false
      if (opening && closing && amounts.size >= 2) {
        // "Saldo anterior 5,000.00   Saldo final 7,000.00" on one line: each label takes the
        // first amount after it.
        val openAt = labelX(row, "ANTERIOR", "INICIAL", "INICIO")
        val closeAt = labelX(row, "FINAL", "ACTUAL", "CORTE", "NUEVO", "TOTAL")
        val openValue = amounts.firstOrNull { it.left > openAt } ?: amounts.first()
        val closeValue = amounts.firstOrNull { it.left > closeAt && it !== openValue } ?: amounts.last()
        open(openValue.value)
        segment.closing = closeValue.value
        return true
      }
      val value = amounts.last().value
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
          Col.BALANCE -> if (printed == null) printed = if (a.negative) a.value.negate() else a.value
          else -> loose += a
        }
      }
      // Amounts without a column: the last of two or more is the balance; the other is the movement.
      if (loose.size >= 2 && printed == null) printed = loose.removeAt(loose.size - 1).let { if (it.negative) it.value.negate() else it.value }
      val single = loose.lastOrNull()
      if (single != null && charge == null && credit == null) {
        // Without a column to say which way it went: a minus means a payment on a card and a
        // charge on an account; otherwise the words decide, and the balance (below) corrects it.
        val isCredit =
          when {
            single.negative -> creditCard
            creditCard -> false
            else -> CREDIT_WORDS.containsMatchIn(text)
          }
        if (isCredit) credit = single.value else charge = single.value
      }
      if (charge == null && credit == null) {
        // Only a balance ("SALDO DEL DÍA"): it still helps check what follows.
        if (printed != null) balance = printed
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
      lastMovementRow = row
      continuations = 0
    }

    /** A line of text under a movement: more of its description (or its reference). */
    fun continuation(row: Row, words: List<OcrWord>, text: String) {
      val last = segment.movements.lastOrNull() ?: return
      val lastRow = lastMovementRow ?: return
      if (lastRow.page != row.page || row.top - lastRow.bottom > 1.8f * row.lineHeight || continuations >= 3) return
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
    fun split(words: List<OcrWord>): Pair<String?, String> {
      val ref = header?.ref ?: return null to words.joinToString(" ") { it.text }
      val anchors = header!!.anchors
      val next = anchors.firstOrNull { it.left > ref.right }
      val margin = (words.firstOrNull()?.height ?: 0) / 2
      val inRef = words.filter { it.left >= ref.left - margin && (next == null || it.right <= next.left) }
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
          val closing = s.closing ?: s.movements.lastOrNull { it.balance != null }?.balance ?: return@mapNotNull null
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
      )
    }
  }

  private fun clean(text: String): String = text.replace(Regex("[|¦]"), " ").replace(Regex("\\s+"), " ").trim(' ', '-', '*', '.', ':', ',')

  // ---------------------------------------------------------------------------------------
  // Banks

  private val CREDIT_CARD = Regex("""\bTARJETA DE CREDITO\b|\bPAGO MINIMO\b|\bLIMITE DE CREDITO\b|\bFECHA LIMITE DE PAGO\b""")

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
      "NU MEXICO|NUBANK|NU BANK" to "Nu",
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
    ).map { (pattern, name) -> Regex("""\b($pattern)\b""") to name }

  private fun median(values: List<Float>): Float = values.sorted()[values.size / 2]
}
