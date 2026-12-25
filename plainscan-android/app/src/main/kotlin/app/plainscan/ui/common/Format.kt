package app.plainscan.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.plainscan.R
import app.plainscan.data.AppLanguage
import app.plainscan.data.ScanDocument
import app.plainscan.expense.Month
import app.plainscan.statement.Day
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale

/** "15 dic 2026" or "Dec 15, 2026", as the app's language writes it. */
fun formatDate(millis: Long): String = formatDay(dayOf(millis))

/** "15 dic" or "Dec 15". */
fun formatDateShort(millis: Long): String = formatDayShort(dayOf(millis))

private fun dayOf(millis: Long): Day =
  Calendar.getInstance().run {
    timeInMillis = millis
    Day(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
  }

/** "850 KB", "1.4 MB": decimal units, as upload forms count them. */
fun formatSize(bytes: Long): String =
  when {
    bytes < 1_000_000 -> "${((bytes + 999) / 1000).coerceAtLeast(1)} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
  }

private fun month(day: Day): String =
  when (AppLanguage.current) {
    AppLanguage.SPANISH -> listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    AppLanguage.ENGLISH -> listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    AppLanguage.PORTUGUESE -> listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")
  }[day.month - 1]

/** "30 nov 2026" or "Nov 30, 2026". */
fun formatDay(day: Day): String =
  if (AppLanguage.current == AppLanguage.ENGLISH) "${month(day)} ${day.day}, ${day.year}" else "${day.day} ${month(day)} ${day.year}"

/** "30 nov" or "Nov 30". */
fun formatDayShort(day: Day): String =
  if (AppLanguage.current == AppLanguage.ENGLISH) "${month(day)} ${day.day}" else "${day.day} ${month(day)}"

/** Spanish-speaking countries that write 1.284,00, and those whose money isn't written with "$". */
private val COMMA_DECIMALS = setOf("AR", "BO", "CL", "CO", "CR", "EC", "ES", "PY", "UY", "VE")
private val NOT_DOLLAR_SIGN = setOf("BO", "CR", "ES", "GT", "HN", "NI", "PE", "PY", "VE")

/** Where amounts have no cents. */
private val NO_CENTS = setOf("CL", "PY")

/**
 * [amount] from a paper in [language], as written in Brazil ("R$ 1.284,00"), the United States
 * ("$1,284.00") or the Spanish-speaking [country]. The paper could be in another currency than
 * the country's, so no other symbol is guessed: Peru gets "1,284.00".
 */
fun formatMoney(amount: BigDecimal, language: AppLanguage = AppLanguage.SPANISH, country: String = AppLanguage.country): String {
  val brazil = language == AppLanguage.PORTUGUESE
  val local = country.takeIf { language == AppLanguage.SPANISH }
  val symbols = DecimalFormatSymbols(Locale.US)
  if (brazil || local in COMMA_DECIMALS) {
    symbols.groupingSeparator = '.'
    symbols.decimalSeparator = ','
  }
  val sign = if (amount.signum() < 0) "−" else ""
  val currency = if (brazil) "R$\u00A0" else if (local in NOT_DOLLAR_SIGN) "" else "$"
  val whole = local in NO_CENTS && amount.stripTrailingZeros().scale() <= 0
  return sign + currency + DecimalFormat(if (whole) "#,##0" else "#,##0.00", symbols).format(amount.abs())
}

/** Where "$" is the country's own sign. Anywhere else the person's own money goes without one. */
private val DOLLAR_SIGN =
  setOf("AR", "AU", "BZ", "CA", "CL", "CO", "CU", "DO", "EC", "HK", "MX", "NZ", "PA", "PR", "SG", "SV", "US", "UY")

/** The sign of the money people have in [country], or nothing if it isn't known. */
fun currencySign(country: String = AppLanguage.country): String = if (country == "BR") "R$" else if (country in DOLLAR_SIGN) "$" else ""

/** [amount] of the person's own money, as it is written where they live: that is a matter of place, not of language. */
fun localMoney(amount: BigDecimal, country: String = AppLanguage.country): String {
  val number = DecimalFormat(if (hasNoCents(amount, country)) "#,##0" else "#,##0.00", symbols(country)).format(amount.abs())
  val sign = currencySign(country).let { if (it.length > 1) it + "\u00A0" else it }
  return (if (amount.signum() < 0) "−" else "") + sign + number
}

/** [amount] as someone would type it, without separators to get in the way of correcting it. */
fun amountToEdit(amount: BigDecimal, country: String = AppLanguage.country): String =
  DecimalFormat(if (hasNoCents(amount, country)) "0" else "0.00", symbols(country)).format(amount)

/** Colombia does have them, but nobody writes them in what they spend. */
private fun hasNoCents(amount: BigDecimal, country: String) = (country in NO_CENTS || country == "CO") && amount.stripTrailingZeros().scale() <= 0

private fun symbols(country: String) =
  DecimalFormatSymbols(Locale.US).apply {
    if (country == "BR" || country in COMMA_DECIMALS) {
      groupingSeparator = '.'
      decimalSeparator = ','
    }
  }

/**
 * The amount in [text] as people type it: "1,234.50", "1.234,50", "345,5" or "12.990". What comes
 * before one or two last digits are the cents, whichever way the country writes them; before
 * three it is thousands. Null if it isn't an amount to be paid.
 */
fun typedAmount(text: String): BigDecimal? {
  val number = text.filter { it.isDigit() || it == '.' || it == ',' }.trimEnd('.', ',')
  if (number.isEmpty()) return null
  val point = number.lastIndexOfAny(charArrayOf('.', ','))
  val cents = if (point >= 0 && number.length - point - 1 <= 2) number.substring(point + 1) else ""
  val whole = (if (cents.isEmpty()) number else number.substring(0, point)).filter(Char::isDigit)
  if (whole.length > 10) return null
  return BigDecimal("${whole.ifEmpty { "0" }}.${cents.ifEmpty { "0" }}").setScale(2).takeIf { it.signum() > 0 }
}

/** "diciembre", "December", "dezembro". */
fun monthName(month: Month): String =
  when (AppLanguage.current) {
    AppLanguage.SPANISH ->
      listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    AppLanguage.ENGLISH ->
      listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
    AppLanguage.PORTUGUESE ->
      listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")
  }[month.month - 1]

/** "Diciembre 2026". */
fun monthTitle(month: Month): String = monthName(month).replaceFirstChar(Char::uppercase) + " " + month.year

@Composable
fun pagesLabel(count: Int): String = pluralStringResource(R.plurals.pages, count, count)

/** "3 páginas · 15 dic 2026 · 1.2 MB" */
@Composable
fun documentSummary(doc: ScanDocument): String =
  stringResource(R.string.doc_summary, pagesLabel(doc.pageCount), formatDate(doc.createdAt), formatSize(doc.size))
