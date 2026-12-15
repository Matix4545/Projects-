package app.plainscan.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.plainscan.APP_LOCALE
import app.plainscan.R
import app.plainscan.data.ScanDocument
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** "15 dic 2026", in Spanish whatever the phone's language. */
fun formatDate(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM, APP_LOCALE).format(Date(millis))

/** "850 KB", "1.4 MB": decimal units, as upload forms count them. */
fun formatSize(bytes: Long): String =
  when {
    bytes < 1_000_000 -> "${((bytes + 999) / 1000).coerceAtLeast(1)} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
  }

@Composable
fun pagesLabel(count: Int): String = pluralStringResource(R.plurals.pages, count, count)

/** "3 páginas · 15 dic 2026 · 1.2 MB" */
@Composable
fun documentSummary(doc: ScanDocument): String =
  stringResource(R.string.doc_summary, pagesLabel(doc.pageCount), formatDate(doc.createdAt), formatSize(doc.size))
