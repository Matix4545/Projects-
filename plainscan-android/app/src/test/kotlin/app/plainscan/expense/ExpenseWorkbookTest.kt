package app.plainscan.expense

import app.plainscan.data.AppLanguage
import app.plainscan.export.XlsxWriter.Date
import app.plainscan.export.XlsxWriter.Money
import app.plainscan.export.XlsxWriter.Sum
import app.plainscan.export.XlsxWriter.Text
import app.plainscan.export.XlsxWriter.Whole
import app.plainscan.statement.Day
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class ExpenseWorkbookTest {
  private fun expense(day: Int, store: String, total: String, category: ExpenseCategory, document: String? = null) =
    Expense("$day", store, Day(2026, 12, day), BigDecimal(total), category, document, 0, 0)

  @Test
  fun oneRowEachInOrderAndTheTotals() {
    val expenses = listOf(expense(20, "Fonda", "561.00", ExpenseCategory.EATING_OUT, "d1"), expense(3, "Taxi", "90.50", ExpenseCategory.TRANSPORT), expense(5, "Café", "39.00", ExpenseCategory.EATING_OUT))
    val (list, summary) = ExpenseWorkbook.sheets(expenses, { it.name }, { if (it.documentId == "d1") "Recibo Fonda" else null }, AppLanguage.ENGLISH)
    assertEquals("Expenses", list.name)
    assertEquals(listOf("Date", "Where", "Category", "Total", "Document"), list.rows[0].map { (it as Text).text })
    assertEquals(listOf(Date(Day(2026, 12, 3).excelSerial), Text("Taxi"), Text("TRANSPORT"), Money(BigDecimal("90.50")), null), list.rows[1])
    assertEquals(Text("Recibo Fonda"), list.rows[3][4])
    assertEquals(Sum(2, 4, BigDecimal("690.50")), list.rows[4][3])
    assertEquals(listOf(Text("EATING_OUT"), Whole(2), Money(BigDecimal("600.00"))), summary.rows[1])
    assertEquals(Sum(2, 3, BigDecimal("690.50")), summary.rows.last()[2])
  }
}
