package app.plainscan.expense

import app.plainscan.data.AppLanguage
import app.plainscan.data.DocNames
import app.plainscan.ocr.OcrWord
import app.plainscan.ocr.PageWords
import app.plainscan.statement.Day
import app.plainscan.statement.StatementParser
import app.plainscan.statement.StatementParser.Row
import java.math.BigDecimal

/** A stretch of page [page] (from 0), as fractions of its width and height. */
data class Spot(val page: Int, val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * What could be read off a receipt; what couldn't is null, or blank for the [store]. [totalAt] is
 * the line the [total] is printed on, to compare them. [sure] is false when no word like "Total"
 * says that this amount is it.
 */
data class Receipt(
  val store: String,
  val day: Day?,
  val total: BigDecimal?,
  val totalAt: Spot?,
  val sure: Boolean,
  val category: ExpenseCategory?,
) {
  val isEmpty: Boolean
    get() = store.isBlank() && day == null && total == null
}

/**
 * Finds the shop, the day and the total on a receipt, from the words read on it with their
 * positions: a till's ticket, a card slip, a restaurant's bill, a service's. In Spanish,
 * Portuguese and English. What it finds is a proposal: receipts are faded, creased and all
 * different, so the app always shows it next to the paper to be confirmed.
 */
object ReceiptParser {
  fun parse(pages: List<PageWords?>, today: Day, country: String = AppLanguage.country): Receipt {
    val rows = pages.flatMapIndexed { i, page -> if (page == null) emptyList() else StatementParser.rowsOf(page, i) }
    val total = totalOf(rows, wholeMoney = country in NO_CENTS)
    val shop = Shops.find(rows)
    val store = shop?.name ?: storeOf(rows)
    return Receipt(
      store = store,
      day = dayOf(rows, today, monthFirst = country == "US"),
      total = total?.amount,
      totalAt = total?.let { spot(it.row, pages) },
      sure = total != null && total.rank >= SURE,
      category = shop?.category ?: Shops.categoryOf(store, rows),
    )
  }

  /** Whether [text] is what a till, a card terminal, a waiter or an office hands over. */
  fun looksLikeReceipt(text: String): Boolean {
    if (text.length > 4_000) return false
    val plain = DocNames.plain(text)
    if (NOT_PAID.containsMatchIn(plain)) return false
    val till = TILL_WORDS.findAll(plain).map { it.value }.distinct().count()
    val total = TOTAL.containsMatchIn(plain)
    if (total && till >= 2) return true
    // Card slips have no total, and what an office gives for a payment says little about the till.
    if (!MONEY.containsMatchIn(plain)) return false
    val around = PAYMENT_WORDS.findAll(plain).map { it.value }.distinct().count()
    return total && till + around >= 3 || AMOUNT.containsMatchIn(plain) && (till >= 2 && around >= 1 || "RECIBO" in plain && around >= 3)
  }

  /** What a price is asked with, or a salary is paid with. */
  private val NOT_PAID =
    Regex("\\b(?:COTIZACION|PRESUPUESTO|PROFORMA|ORCAMENTO|QUOTATION|QUOTE|ESTIMATE|ORDEN DE COMPRA|PEDIDO DE COMPRA|PURCHASE ORDER|PERCEPCIONES|DEDUCCIONES|CLAUSULAS?)\\b")

  private val MONEY = Regex("\\$ ?\\d|\\b\\d{1,3}(?:[.,]\\d{3})*[.,]\\d{2}\\b")

  /** What surrounds the amount on something that has been paid. Any one of them could be on another paper. */
  private val PAYMENT_WORDS =
    Regex(
      "\\b(RECIBO|FOLIO|FECHA|RFC|CAJA|SUCURSAL|CANT|CANTIDAD|PRECIO|IMPORTE|PAGO|PAGADO|CONTRIBUYENTE|OPERACION|AUTORIZACION|AUT|AFILIACION|TERMINAL|COMERCIO|MESA|" +
        "VENTA|COMPRA|LITROS|DATA|VALOR|PAGAMENTO|AUTORIZACAO|ESTABELECIMENTO|QTD|DATE|AMOUNT|SALE|ORDER|QTY|AUTH|MERCHANT|REGISTER|SERVER|TABLE)\\b"
    )

  private val TILL_WORDS =
    Regex(
      "\\b(SUB ?TOTAL|IVA|CAMBIO|EFECTIVO|TICKET|CAJERO|CAJERA|MESERO|PROPINA|TARJETA|GRACIAS POR SU COMPRA|VUELTO|" +
        "TROCO|DINHEIRO|CUPOM|CNPJ|CARTAO|GARCOM|CASH|CHANGE|TAX|RECEIPT|CASHIER|TIP|VISA|MASTERCARD|APPROVED|APROBADA|APROVADO)\\b"
    )

  /** Where nobody writes cents. */
  private val NO_CENTS = setOf("CL", "CO", "PY")

  // ---------------------------------------------------------------------------------------
  // The total

  private class Total(val row: Row, val amount: BigDecimal, val rank: Int)

  private const val SURE = 2

  private val TOTAL = Regex("\\bT[O0]TA[L1I]\\b")

  /** What is left to pay, after discounts and tips: it wins over any other total. */
  private val TO_PAY =
    Regex(
      "\\b(?:TOTAL|VALOR|IMPORTE|MONTO|NETO|SALDO)(?: TOTAL)? (?:A|POR) PAGAR\\b|\\b(?:TOTAL|AMOUNT|BALANCE) DUE\\b|" +
        "\\bGRAN(?:D)? TOTAL\\b|\\bTOTAL (?:PAGADO|PAGO|PAID|CON PROPINA|GENERAL|GERAL)\\b"
    )

  /** Totals of something else: articles, taxes, savings, points. */
  private val OTHER_TOTAL =
    Regex(
      "\\bSUB ?-? ?T[O0]TA[L1I]|" +
        "\\bTOTAL\\W*(?:DE |OF |EN |IN )?(?:LOS |LAS )?(?:ART|ITEM|ITEN|PIEZA|PZA|PROD|UNID|PUNTO|PONTO|POINT|I\\.?V\\.?A\\b(?!\\W*INC)|IEPS|IMPUEST|IMPOST|TAX|TRIBUT|" +
        "AHORR|DESCUENT|DESCONT|SAVING|SAVED|DISCOUNT|NUMBER|TRANSAC|LITRO|KG|PROPINA|TIP\\b|GRATUITY|GRAVAD|EXENT|BASE|CAMBIO|CHANGE|EFECTIVO|CASH|DINHEIRO)|" +
        "\\b(?:QTD\\.?|QUANTIDADE|AHORRO|DESCUENTO|DESCONTO|SAVINGS|IVA|TAX|PUNTOS|ARTICULOS|ITEMS)\\W*TOTAL\\b"
    )

  /** What a card slip, a transfer or a pump calls the amount. */
  private val AMOUNT = Regex("\\b(?:IMPORTE|MONTO|VENTA|CARGO|A PAGAR|PAGO|PAGADO|AMOUNT|SALE|VALOR|PAID|PAYMENT)\\b")

  private val CASH = Regex("\\b(?:EFECTIVO|CASH|DINHEIRO|RECIBIDO|RECEBIDO|PAGO CON|TENDERED?|TEND)\\b")
  private val CHANGE = Regex("\\b(?:CAMBIO|CHANGE|TROCO|VUELTO|VUELTAS)\\b")

  private fun totalOf(rows: List<Row>, wholeMoney: Boolean): Total? {
    val amounts = rows.map { row -> StatementParser.amountsOf(row.words, wholePesos = wholeMoney).first.filter { !it.negative && it.value.signum() > 0 } }
    val found =
      rows.mapIndexedNotNull { i, row ->
        val plain = row.plain
        val rank =
          when {
            OTHER_TOTAL.containsMatchIn(plain) -> return@mapIndexedNotNull null
            TO_PAY.containsMatchIn(plain) -> 3
            TOTAL.containsMatchIn(plain) -> SURE
            CASH.containsMatchIn(plain) || CHANGE.containsMatchIn(plain) -> return@mapIndexedNotNull null
            AMOUNT.containsMatchIn(plain) -> 1
            else -> 0
          }
        val here = amounts[i].lastOrNull()?.value
        if (here != null) return@mapIndexedNotNull Total(row, here, rank)
        if (rank < SURE) return@mapIndexedNotNull null
        brokenAmount(row, wholeMoney)?.let { return@mapIndexedNotNull Total(row, it, rank) }
        // The amount alone on the line below its label.
        val below = rows.getOrNull(i + 1)?.takeIf { it.page == row.page && row.words.size <= 4 && plain.none(Char::isDigit) }
        if (below == null || amounts[i + 1].size != 1 || below.plain.count(Char::isLetter) > 4) null else Total(below, amounts[i + 1].single().value, rank)
      }
    val best = found.maxOfOrNull { it.rank } ?: return null
    val candidates = found.filter { it.rank == best }
    if (best == 0) return candidates.maxBy { it.amount }
    // The till says it again: what was charged to the card, or the cash less the change.
    val cash = rows.indices.filter { CASH.containsMatchIn(rows[it].plain) }.mapNotNull { amounts[it].lastOrNull()?.value }
    val change = rows.indices.filter { CHANGE.containsMatchIn(rows[it].plain) }.mapNotNull { amounts[it].lastOrNull()?.value }
    fun saidAgain(t: Total) =
      rows.indices.any { i -> rows[i] !== t.row && !OTHER_TOTAL.containsMatchIn(rows[i].plain) && !isItem(rows[i], amounts[i].size) && amounts[i].any { it.value.compareTo(t.amount) == 0 } } ||
        cash.any { c -> change.any { (c - it).compareTo(t.amount) == 0 } }
    val confirmed = candidates.filter(::saidAgain).ifEmpty { candidates }
    val last = confirmed.last()
    val largest = confirmed.maxBy { it.amount }
    // After a discount the last total is the one paid. One far smaller is the total of something else.
    return if (last.amount * BigDecimal(2) < largest.amount) largest else last
  }

  /** A line of what was bought, which can cost as much as it all does when it is the only one. */
  private fun isItem(row: Row, amounts: Int): Boolean =
    amounts > 0 && !AMOUNT.containsMatchIn(row.plain) && !CASH.containsMatchIn(row.plain) && !TILL_WORDS.containsMatchIn(row.plain) && !TOTAL.containsMatchIn(row.plain)

  private val WHOLE = Regex("^\\d{1,3}(?:[.,]\\d{3})+$|^\\d{1,6}$")

  /** The amount after a label when it was read in pieces ("345 .50"), or has no cents ("$150"). */
  private fun brokenAmount(row: Row, wholeMoney: Boolean): BigDecimal? {
    val words = row.words
    val label = words.indexOfLast { w -> DocNames.plain(w.text).count(Char::isLetter) >= 3 }
    val after = words.drop(label + 1).filter { w -> w.text.any(Char::isDigit) || w.text.all { it in ".,$" } }
    if (after.isEmpty()) return null
    val text = after.joinToString("") { it.text }.trimStart('$', ':', '.', '-', ' ')
    val first = after.first()
    StatementParser.amountsOf(listOf(OcrWord(text, first.left, first.top, after.last().right, first.bottom)), wholePesos = wholeMoney).first.firstOrNull()?.let { return it.value }
    if (after.size > 2 || !WHOLE.matches(text)) return null
    return BigDecimal(text.replace(",", "").replace(".", "")).setScale(2).takeIf { it.signum() > 0 }
  }

  private fun spot(row: Row, pages: List<PageWords?>): Spot? {
    val page = pages.getOrNull(row.page) ?: return null
    val w = page.width.toFloat()
    val h = page.height.toFloat()
    // Tickets are printed tight: any more above or below would run into the lines around it.
    val across = row.lineHeight * 0.8f
    val along = row.lineHeight * 0.25f
    return Spot(
      page = row.page,
      left = ((row.words.minOf { it.left } - across) / w).coerceIn(0f, 1f),
      top = ((row.top - along) / h).coerceIn(0f, 1f),
      right = ((row.words.maxOf { it.right } + across) / w).coerceIn(0f, 1f),
      bottom = ((row.bottom + along) / h).coerceIn(0f, 1f),
    )
  }

  // ---------------------------------------------------------------------------------------
  // The day

  private val YEAR_FIRST = Regex("(?<!\\d)(\\d{4})[/.\\-](\\d{1,2})[/.\\-](\\d{1,2})(?!\\d)")
  private val NUMBERS = Regex("(?<![\\d/.\\-])(\\d{1,2}) ?[/.\\-] ?(\\d{1,2}) ?[/.\\-] ?(\\d{4}|\\d{2})(?![\\d])")
  private val DAY_NAMED = Regex("(?<!\\d)\\d{1,2}[ /.\\-]{0,3}[A-Z]{3,10}[ ,/.\\-]{0,3}(?:\\d{4}|\\d{2})(?!\\d)")
  private val MONTH_NAMED = Regex("\\b[A-Z]{3,10}\\.? ?\\d{1,2},? ?\\d{4}(?!\\d)")

  private val DAY_LABEL = Regex("\\bFECHA|\\bDATE\\b|\\bDATA\\b|\\bEMISI|\\bEMISS|\\bFEC\\b|\\bEXPED")
  private val OTHER_DAY = Regex("VENC|VIGEN|VALID|CADUC|EXPIR|LIMITE|NACIM|RESOLUC|AUTORIZADO|HASTA|UNTIL|THROUGH|ATE \\d|CORTE")

  private const val RECENT_DAYS = 400
  private const val OLDEST_DAYS = 3_660

  private fun dayOf(rows: List<Row>, today: Day, monthFirst: Boolean): Day? {
    var best: Day? = null
    var bestScore = Int.MIN_VALUE
    for (row in rows) {
      val label = if (OTHER_DAY.containsMatchIn(row.plain)) -5 else if (DAY_LABEL.containsMatchIn(row.plain)) 2 else 0
      daysIn(row.plain, monthFirst).forEachIndexed { i, day ->
        val ago = today.excelSerial - day.excelSerial
        if (ago < -1 || ago > OLDEST_DAYS) return@forEachIndexed
        val score = label + (if (ago <= RECENT_DAYS) 4 else 0) + (if (i == 0) 1 else 0)
        if (score > bestScore) {
          best = day
          bestScore = score
        }
      }
    }
    return best
  }

  /** Every way to read a date in [plain], the usual one in the country first. */
  private fun daysIn(plain: String, monthFirst: Boolean): List<Day> {
    val digits = plain.replace(Regex("(?<=[\\d/.\\-])O|O(?=\\d)"), "0").replace(Regex("(?<=[\\d/.\\-])[IL|](?=[\\d/.\\-])"), "1")
    val found = mutableListOf<Day?>()
    for (m in YEAR_FIRST.findAll(digits)) {
      val (y, mo, d) = m.destructured
      found += Day.of(y.toInt(), mo.toInt(), d.toInt())
    }
    for (m in NUMBERS.findAll(digits)) {
      val (a, b, c) = m.destructured
      val year = if (c.length == 2) 2000 + c.toInt() else c.toInt()
      val dayMonth = Day.of(year, b.toInt(), a.toInt())
      val monthDay = Day.of(year, a.toInt(), b.toInt())
      found += if (monthFirst) monthDay else dayMonth
      found += if (monthFirst) dayMonth else monthDay
      if (c.length == 2) found += Day.of(2000 + a.toInt(), b.toInt(), c.toInt())
    }
    val named = plain.replace(Regex("\\b(?:DE|DEL|OF)\\b ?"), "").replace(Regex(" +"), " ")
    for (m in DAY_NAMED.findAll(named) + MONTH_NAMED.findAll(named)) {
      val printed = StatementParser.printedDate(m.value.replace(".", "").replace(Regex("(?<=\\d),(?=\\d)"), ", ")) ?: continue
      found += printed.year?.let { Day.of(it, printed.month, printed.day) }
    }
    return found.filterNotNull()
  }

  // ---------------------------------------------------------------------------------------
  // The shop

  /** Lines at the top that say something other than whose receipt it is. */
  private val NOT_A_NAME =
    Regex(
      "\\b(?:R\\.?F\\.?C|CNPJ|NIT|RUT|RUC|CUIT|CPF|IE|SUCURSAL|SUC|TICKET|TIQUETE|FOLIO|FACTURA|BOLETA|RECIBO|COMPROBANTE|CUPOM|FISCAL|CAJA|CAJERO|CAJERA|MESA|MESERO|FECHA|HORA|" +
        "TELS?|TELEFONOS?|CALLE|CLL|CRA|CARRERA|AV|AVE|AVENIDA|COL|COLONIA|C\\.?P|BLVD|CARRETERA|KM|ESQ|PISO|WWW|HTTPS?|GRACIAS|BIENVENID[OA]S?|THANKS?|WELCOME|REGISTER|CASHIER|DATE|DATA|TIME|" +
        "RUA|BAIRRO|CEP|CLIENTE|CUSTOMER|REGIMEN|ORDEN|ORDER|TABLE|SERVER|TRANSACCION|TRANSACTION|DOCUMENTO|AUXILIAR|CONSUMIDOR|ELETRONICA|PRODUCTO|DESCRIPCION|CANT|PRECIO|TOTAL|SUBTOTAL|" +
        "IMPORTE|EFECTIVO|CAMBIO|PAGO|EXPEDIDO|MATRIZ|DOMICILIO|PHONE|MANAGER|VENTA|RECEIPT|APROBADA|APROVADA|APPROVED|COMERCIO|AFILIACION|TERMINAL)\\b|" +
        "\\bNOTA (?:DE|FISCAL)|\\bSTORE ?(?:#|NO|NUM|\\d)|\\b(?:ST|RD|DR|SUITE)\\.? \\d|\\d+ [A-Z ]+ (?:ST|RD|AVE|DR|BLVD|HWY)\\b|@"
    )
  private val LEGAL =
    Regex("[ ,]+(?:S\\.? ?A\\.?(?: ?P\\.? ?I\\.?)?(?: ?DE ?C\\.? ?V\\.?)?|S\\.? ?DE ?R\\.? ?L\\.?(?: ?DE ?C\\.? ?V\\.?)?|S\\.? ?A\\.? ?S\\.?|S/A|S\\.? ?R\\.? ?L\\.?|LTDA\\.?|EIRELI|ME|EPP|INC\\.?|LLC|CORP\\.?)\\.?$", RegexOption.IGNORE_CASE)

  private fun storeOf(rows: List<Row>): String {
    val firstPrice = rows.indexOfFirst { StatementParser.amountsOf(it.words).first.isNotEmpty() }.let { if (it < 0) rows.size else it }
    val top = rows.take(minOf(firstPrice, 9).coerceAtLeast(1)).mapNotNull(::headingOf)
    val first = top.firstOrNull() ?: return ""
    // The name is what is printed largest, or else what is printed first.
    val largest = top.maxBy { it.size }
    val heading = if (largest.size > 1.25 * first.size) largest else top.firstOrNull { !LEGAL.containsMatchIn(it.text) } ?: first
    return tidy(heading.text)
  }

  private class Heading(val text: String, val size: Int)

  /** What in [row] could be a name: all of it, or on a bill, the company in large letters beside what kind of paper it is. */
  private fun headingOf(row: Row): Heading? {
    if (StatementParser.amountsOf(row.words).first.isNotEmpty()) return null
    if (couldBeName(row.plain)) return Heading(row.text, sizeOf(row.words))
    val (names, rest) = row.cells.partition { couldBeName(DocNames.plain(it.text)) }
    if (names.isEmpty() || rest.isEmpty()) return null
    val size = names.minOf { sizeOf(it.words) }
    return if (size > 1.25 * rest.maxOf { sizeOf(it.words) }) Heading(names.joinToString(" ") { it.text }, size) else null
  }

  private fun couldBeName(plain: String): Boolean {
    val letters = plain.count(Char::isLetter)
    return letters >= 3 && plain.count(Char::isDigit) * 2 <= letters && !NOT_A_NAME.containsMatchIn(plain) && !PERIOD.matches(plain.trim())
  }

  private fun sizeOf(words: List<OcrWord>): Int = words.map { it.height }.sorted().let { it[it.size / 2] }

  /** "DICIEMBRE 2026", "PERIODO: NOV - DIC 2026": what a bill is for, in the place where a shop has its name. */
  private val PERIOD =
    Regex(
      "(?:(?:PERIODO|MES|MONTH|PERIOD|FACTURADO|FATURA|REFERENCIA|REF|DE|DEL|DO|AL?|TO|E|Y|" +
        "ENE(?:RO)?|FEB(?:RERO)?|MAR(?:ZO)?|ABR(?:IL)?|MAYO?|JUN(?:IO)?|JUL(?:IO)?|AGO(?:STO)?|SEP(?:T|TIEMBRE)?|SETIEMBRE|OCT(?:UBRE)?|NOV(?:IEMBRE)?|DIC(?:IEMBRE)?|" +
        "JAN(?:UARY|EIRO)?|FEBRUARY|FEV(?:EREIRO)?|MARCH|MARCO|APR(?:IL)?|MAIO?|JUNE|JUNHO|JULY|JULHO|AUG(?:UST)?|SET(?:EMBRO)?|SEPTEMBER|OCTOBER|OUT(?:UBRO)?|NOVEMBER|NOVEMBRO|DEC(?:EMBER)?|DEZ(?:EMBRO)?)" +
        "\\b[ .:/-]*|\\d++[ .:/-]*)+"
    )

  private val SMALL_WORDS = setOf("DE", "DEL", "LA", "LAS", "LOS", "EL", "Y", "E", "DO", "DA", "DOS", "DAS", "OF", "THE", "AND", "EN")

  /** "FARMACIA SAN JOSÉ S.A. DE C.V." → "Farmacia San José". */
  private fun tidy(text: String): String {
    val name = text.replace(LEGAL, "").trim { !it.isLetterOrDigit() && it != '(' && it != ')' }
    val shouting = name.count(Char::isUpperCase) > name.count(Char::isLowerCase)
    val words =
      name.split(Regex("\\s+")).mapIndexed { i, word ->
        when {
          !shouting -> word
          i > 0 && word in SMALL_WORDS -> word.lowercase()
          // Initials stay as they are.
          word.length <= 3 && word !in SMALL_WORDS && word.none { it in "AEIOUÁÉÍÓÚ" } -> word
          else -> word.lowercase().replaceFirstChar(Char::uppercase)
        }
      }
    return words.joinToString(" ").take(48).trim()
  }
}
