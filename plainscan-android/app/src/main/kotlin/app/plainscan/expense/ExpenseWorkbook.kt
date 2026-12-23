package app.plainscan.expense

import app.plainscan.data.AppLanguage
import app.plainscan.export.XlsxWriter
import app.plainscan.export.XlsxWriter.Date
import app.plainscan.export.XlsxWriter.Money
import app.plainscan.export.XlsxWriter.Sheet
import app.plainscan.export.XlsxWriter.Sum
import app.plainscan.export.XlsxWriter.Text
import app.plainscan.export.XlsxWriter.Value
import app.plainscan.export.XlsxWriter.Whole
import java.io.OutputStream

/** Expenses as an Excel workbook, with real dates and numbers: one row each, and a sheet of totals by category. */
object ExpenseWorkbook {
  private class Words(val expenses: String, val headings: List<String>, val byCategory: String, val count: String)

  private fun words(language: AppLanguage) =
    when (language) {
      AppLanguage.SPANISH -> Words("Gastos", listOf("Fecha", "Dónde", "Categoría", "Total", "Documento"), "Por categoría", "Cuántos")
      AppLanguage.ENGLISH -> Words("Expenses", listOf("Date", "Where", "Category", "Total", "Document"), "By category", "How many")
      AppLanguage.PORTUGUESE -> Words("Gastos", listOf("Data", "Onde", "Categoria", "Total", "Documento"), "Por categoria", "Quantos")
    }

  /** What the file is called before the month: "Gastos". */
  fun name(language: AppLanguage = AppLanguage.current): String = words(language).expenses

  /** [label] gives a category its name on screen, and [document] the name of an expense's scan, if it is still kept. */
  fun write(out: OutputStream, expenses: List<Expense>, title: String, label: (ExpenseCategory) -> String, document: (Expense) -> String?) =
    XlsxWriter.write(out, title, sheets(expenses, label, document), monthFirst = AppLanguage.current == AppLanguage.ENGLISH && AppLanguage.country == "US")

  internal fun sheets(
    expenses: List<Expense>,
    label: (ExpenseCategory) -> String,
    document: (Expense) -> String?,
    language: AppLanguage = AppLanguage.current,
  ): List<Sheet> {
    val words = words(language)
    // In the order they happened, as an accountant reads them.
    val sorted = expenses.sortedWith(compareBy(Expense::day, Expense::createdAt))
    val rows = mutableListOf<List<Value?>>(words.headings.map { Text(it) })
    for (e in sorted) rows += listOf(Date(e.day.excelSerial), Text(e.store), Text(label(e.category)), Money(e.total), document(e)?.let { Text(it) })
    rows += listOf(null, null, Text("Total", bold = true), Sum(2, sorted.size + 1, expenses.total()), null)

    val totals = expenses.byCategory()
    val summary = mutableListOf<List<Value?>>(listOf(Text(words.headings[2]), Text(words.count), Text(words.headings[3])))
    for (t in totals) summary += listOf(Text(label(t.category)), Whole(t.count.toLong()), Money(t.total))
    summary += listOf(Text("Total", bold = true), null, Sum(2, totals.size + 1, expenses.total()))
    return listOf(Sheet(words.expenses, listOf(12, 34, 24, 14, 34), rows, heading = true), Sheet(words.byCategory, listOf(26, 11, 14), summary, heading = true))
  }
}
