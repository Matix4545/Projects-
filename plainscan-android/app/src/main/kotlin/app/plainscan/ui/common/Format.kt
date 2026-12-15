package app.plainscan.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.plainscan.R
import app.plainscan.data.ScanDocument
import java.text.DateFormat
import java.util.Date

fun formatDate(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

fun formatDateTime(millis: Long): String =
  DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

@Composable
fun pagesLabel(count: Int): String = pluralStringResource(R.plurals.pages, count, count)

/** "3 pages · Dec 15, 2026" */
@Composable
fun documentSummary(doc: ScanDocument): String =
  stringResource(R.string.doc_summary, pagesLabel(doc.pageCount), formatDate(doc.createdAt))
