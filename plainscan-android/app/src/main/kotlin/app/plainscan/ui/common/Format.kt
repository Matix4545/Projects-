package app.plainscan.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.plainscan.R
import app.plainscan.data.AppLanguage
import app.plainscan.data.ScanDocument
import app.plainscan.statement.Day
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale

/** "15 dic 2026" or "Dec 15, 2026", as the app's language writes it. */
fun formatDate(millis: Long): String =
  Calendar.getInstance().run {
    timeInMillis = millis
    formatDay(Day(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH)))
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

/** "$1,284.00", as amounts are written in Mexico. */
fun formatMoney(amount: BigDecimal): String =
  (if (amount.signum() < 0) "−$" else "$") + DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US)).format(amount.abs())

@Composable
fun pagesLabel(count: Int): String = pluralStringResource(R.plurals.pages, count, count)

/** "3 páginas · 15 dic 2026 · 1.2 MB" */
@Composable
fun documentSummary(doc: ScanDocument): String =
  stringResource(R.string.doc_summary, pagesLabel(doc.pageCount), formatDate(doc.createdAt), formatSize(doc.size))
