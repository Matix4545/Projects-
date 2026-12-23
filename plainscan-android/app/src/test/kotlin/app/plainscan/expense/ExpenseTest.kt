package app.plainscan.expense

import app.plainscan.statement.Day
import app.plainscan.ui.common.amountToEdit
import app.plainscan.ui.common.localMoney
import app.plainscan.ui.common.typedAmount
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExpenseTest {
  private fun expense(total: String, category: ExpenseCategory, day: Day = Day(2026, 12, 1)) =
    Expense(Expense.newId(), "X", day, BigDecimal(total), category, null, 0, 0)

  @Test
  fun amountsAsPeopleTypeThem() {
    val same = mapOf("1,234.50" to "1234.50", "1.234,50" to "1234.50", "345,5" to "345.50", "345.5" to "345.50", "12.990" to "12990.00", "12,990" to "12990.00", "85" to "85.00", "$ 85." to "85.00", ".50" to "0.50", "1.234.567" to "1234567.00")
    for ((typed, amount) in same) assertEquals(typed, BigDecimal(amount), typedAmount(typed))
    for (none in listOf("", "0", "0.00", ".", "abc", "123456789012")) assertNull(none, typedAmount(none))
  }

  @Test
  fun moneyIsWrittenAsInTheCountry() {
    val amount = BigDecimal("1284.00")
    assertEquals("$1,284.00", localMoney(amount, "MX"))
    assertEquals("$1,284.00", localMoney(amount, "US"))
    assertEquals("R$\u00A01.284,00", localMoney(amount, "BR"))
    assertEquals("$1.284", localMoney(amount, "CL"))
    assertEquals("$1.284", localMoney(amount, "CO"))
    assertEquals("1,284.00", localMoney(amount, "PE"))
    assertEquals("1,284.00", localMoney(amount, "GB"))
    // What goes in the field comes back as it was, everywhere.
    for (country in listOf("MX", "US", "BR", "CL", "AR", "PE")) for (a in listOf("1284.00", "85.50", "0.05")) {
      assertEquals(BigDecimal(a), typedAmount(amountToEdit(BigDecimal(a), country)))
    }
  }

  @Test
  fun monthsFollowEachOther() {
    assertEquals(Month(2027, 1), Month(2026, 12).next)
    assertEquals(Month(2025, 12), Month(2026, 1).previous)
    assertEquals(Month(2026, 7), Month.at(Month(2026, 7).index))
  }

  @Test
  fun totalsByCategoryMostFirst() {
    val list = listOf(expense("100.10", ExpenseCategory.HOME), expense("300.20", ExpenseCategory.GROCERIES), expense("250.05", ExpenseCategory.HOME))
    assertEquals(BigDecimal("650.35"), list.total())
    assertEquals(listOf(CategoryTotal(ExpenseCategory.HOME, BigDecimal("350.15"), 2), CategoryTotal(ExpenseCategory.GROCERIES, BigDecimal("300.20"), 1)), list.byCategory())
    assertEquals(BigDecimal("0.00"), emptyList<Expense>().total())
  }
}
