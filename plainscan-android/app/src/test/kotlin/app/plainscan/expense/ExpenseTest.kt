package app.plainscan.expense

import app.plainscan.statement.Day
import app.plainscan.ui.common.amountToEdit
import app.plainscan.ui.common.localMoney
import app.plainscan.ui.common.typedAmount
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
  fun aMonthThatIsntOverIsComparedWithTheSameDaysOfTheOther() {
    fun e(month: Int, day: Int, total: String) = expense(total, ExpenseCategory.OTHER, Day(2026, month, day))
    val all = listOf(e(11, 2, "500"), e(11, 10, "300"), e(11, 28, "2540"), e(12, 3, "350"), e(12, 9, "150"))
    val december = Month(2026, 12)
    // 500 up to the 9th of December against 500 up to the 9th of November…
    assertEquals(Pace(BigDecimal("0.00"), december.previous, soFar = true), all.pace(december, Day(2026, 12, 9)))
    // …and 300 less by the 10th, without the 2,540 that came at the end.
    assertEquals(BigDecimal("-300.00"), all.pace(december, Day(2026, 12, 10))!!.difference)
    // Once it is over, all of it counts.
    val whole = all.pace(december, Day(2027, 1, 4))!!
    assertEquals(BigDecimal("-2840.00"), whole.difference)
    assertFalse(whole.soFar)
  }

  @Test
  fun nothingIsSaidOfAMonthThatCantBeCompared() {
    fun e(month: Int, day: Int, total: String) = expense(total, ExpenseCategory.OTHER, Day(2026, month, day))
    val december = Month(2026, 12)
    val today = Day(2026, 12, 20)
    assertNull(emptyList<Expense>().pace(december, today))
    assertNull("nothing this month", listOf(e(11, 2, "500")).pace(december, today))
    assertNull("nothing the month before", listOf(e(10, 2, "500"), e(12, 2, "500")).pace(december, today))
    assertNull("began halfway through it", listOf(e(11, 15, "500"), e(12, 2, "900")).pace(december, today))
    assertNull("nothing by that day", listOf(e(10, 1, "5"), e(11, 25, "500"), e(12, 2, "900")).pace(december, Day(2026, 12, 3)))
    assertNull("a month to come", listOf(e(11, 2, "500"), e(12, 2, "500")).pace(december, Day(2026, 11, 20)))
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
