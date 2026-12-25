package app.plainscan.expense

import androidx.annotation.StringRes
import app.plainscan.R
import app.plainscan.data.DocNames
import app.plainscan.statement.Day
import java.math.BigDecimal
import java.util.Calendar
import java.util.UUID

/** What money is spent on. The names are saved, so they can't change; the order is the one shown. */
enum class ExpenseCategory(@param:StringRes val label: Int) {
  GROCERIES(R.string.category_groceries),
  EATING_OUT(R.string.category_eating_out),
  TRANSPORT(R.string.category_transport),
  HOME(R.string.category_home),
  HEALTH(R.string.category_health),
  SHOPPING(R.string.category_shopping),
  WORK(R.string.category_work),
  OTHER(R.string.category_other),
}

/**
 * Money spent, as the person confirmed it: [total] at [store] on [day]. [documentId] is the scan
 * of the receipt, which may have been deleted since, or null for one that was typed in.
 */
data class Expense(
  val id: String,
  val store: String,
  val day: Day,
  val total: BigDecimal,
  val category: ExpenseCategory,
  val documentId: String?,
  val createdAt: Long,
  val updatedAt: Long,
) {
  val month: Month
    get() = Month(day.year, day.month)

  companion object {
    fun newId(): String = UUID.randomUUID().toString()
  }
}

/** A month of a year, [month] from 1. */
data class Month(val year: Int, val month: Int) : Comparable<Month> {
  override fun compareTo(other: Month): Int = compareValuesBy(this, other, Month::year, Month::month)

  /** Months since the year 0, to keep one as a number. */
  val index: Int
    get() = year * 12 + month - 1

  val next: Month
    get() = at(index + 1)

  val previous: Month
    get() = at(index - 1)

  companion object {
    fun at(index: Int): Month = Month(index / 12, index % 12 + 1)
  }
}

/** What was spent on one thing. */
data class CategoryTotal(val category: ExpenseCategory, val total: BigDecimal, val count: Int)

fun List<Expense>.total(): BigDecimal = fold(BigDecimal.ZERO.setScale(2)) { sum, e -> sum + e.total }

/** What went on each thing, most money first. */
fun List<Expense>.byCategory(): List<CategoryTotal> =
  groupBy { it.category }.map { (category, some) -> CategoryTotal(category, some.total(), some.size) }.sortedWith(compareBy({ -it.total }, { it.category }))

/** How a month is going against [before], the previous one: [difference] is what was spent over it, or under it if negative. */
data class Pace(val difference: BigDecimal, val before: Month, val soFar: Boolean)

/**
 * What the total of [month] means next to the one before. A month that isn't over is compared
 * with the same days of the other, not with all of it. Null when there is nothing to compare, or
 * it would mislead: someone who began writing down their expenses halfway through that month
 * would seem to be spending far more now.
 */
fun List<Expense>.pace(month: Month, today: Day): Pace? {
  val now = Month(today.year, today.month)
  if (month > now) return null
  val here = filter { it.month == month }.total()
  val before = month.previous
  val since = minOfOrNull { it.day } ?: return null
  if (here.signum() <= 0 || since > Day(before.year, before.month, SETTLED)) return null
  val soFar = month == now
  val there = filter { it.month == before && (!soFar || it.day.day <= today.day) }.total()
  if (there.signum() <= 0) return null
  return Pace(here - there, before, soFar)
}

/** Whoever wrote down an expense by this day of the month has been at it all month. */
private const val SETTLED = 7

/** Whether two names are the same shop: "Oxxo Reforma" is "OXXO REFORMA". */
internal fun sameStore(a: String, b: String): Boolean = DocNames.plain(a).trim() == DocNames.plain(b).trim()

/** The day it is, on this phone. */
fun today(millis: Long = System.currentTimeMillis()): Day =
  Calendar.getInstance().run {
    timeInMillis = millis
    Day(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
  }
