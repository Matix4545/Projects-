package app.plainscan.statement

import app.plainscan.data.AppLanguage
import java.math.BigDecimal

/** A calendar day. (The app supports Android 7, which has no java.time.) */
data class Day(val year: Int, val month: Int, val day: Int) : Comparable<Day> {
  override fun compareTo(other: Day): Int = compareValuesBy(this, other, Day::year, Day::month, Day::day)

  /** The day as Excel stores it: days since 30 December 1899. */
  val excelSerial: Long
    get() = epochDay(year, month, day) - epochDay(1899, 12, 30)

  /** "2026-12-05". */
  val iso: String
    get() = "%04d-%02d-%02d".format(year, month, day)

  /** "05/12/2026". */
  override fun toString(): String = "%02d/%02d/%04d".format(day, month, year)

  companion object {
    /** The day, if [day] exists in that month. */
    fun of(year: Int, month: Int, day: Int): Day? =
      if (year in 1900..2200 && month in 1..12 && day in 1..daysIn(year, month)) Day(year, month, day) else null

    private fun daysIn(year: Int, month: Int): Int =
      when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
      }

    // Days since 1970-01-01 (Howard Hinnant's days_from_civil).
    private fun epochDay(y0: Int, m: Int, d: Int): Long {
      val y = if (m <= 2) y0 - 1 else y0
      val era = (if (y >= 0) y else y - 399) / 400
      val yoe = y - era * 400
      val doy = (153 * (if (m > 2) m - 3 else m + 9) + 2) / 5 + d - 1
      val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
      return era * 146097L + doe - 719468
    }
  }
}

/**
 * One line of a bank statement: money out ([charge]) or in ([credit]), and the balance after
 * it when the statement prints one. Amounts are positive.
 */
data class Movement(
  val date: Day?,
  val description: String,
  val reference: String?,
  val charge: BigDecimal?,
  val credit: BigDecimal?,
  val balance: BigDecimal?,
  /** Page of the document it is on, from 1. */
  val page: Int,
  /** The printed balance doesn't follow from the one before: something here may be misread. */
  val check: Boolean = false,
)

/**
 * Whether one statement adds up: for an account, opening − charges + credits = closing; for a
 * credit card (where the balance is what is owed), opening + charges − credits = closing.
 */
data class BalanceCheck(
  val opening: BigDecimal,
  val charges: BigDecimal,
  val credits: BigDecimal,
  val closing: BigDecimal,
  val creditCard: Boolean,
) {
  val expected: BigDecimal
    get() = if (creditCard) opening + charges - credits else opening - charges + credits

  /** How far the printed closing balance is from [expected]; zero when it adds up. */
  val difference: BigDecimal
    get() = closing - expected

  val addsUp: Boolean
    get() = difference.abs() < CENT
}

/** What was read from a document holding one or more bank statements. */
data class Statement(
  val bank: String?,
  val creditCard: Boolean,
  val periodStart: Day?,
  val periodEnd: Day?,
  val movements: List<Movement>,
  /** One per statement in the document whose opening and closing balances were found. */
  val checks: List<BalanceCheck>,
  /** The one it is written in, which also tells the currency: reais, or pesos and dollars. */
  val language: AppLanguage = AppLanguage.SPANISH,
) {
  val totalCharges: BigDecimal
    get() = movements.fold(BigDecimal.ZERO) { sum, m -> sum + (m.charge ?: BigDecimal.ZERO) }

  val totalCredits: BigDecimal
    get() = movements.fold(BigDecimal.ZERO) { sum, m -> sum + (m.credit ?: BigDecimal.ZERO) }

  val openingBalance: BigDecimal?
    get() = checks.firstOrNull()?.opening

  val closingBalance: BigDecimal?
    get() = checks.lastOrNull()?.closing

  /** True when there are balances to check and every statement adds up. */
  val addsUp: Boolean
    get() = checks.isNotEmpty() && checks.all { it.addsUp }

  /** The total by which the statements don't add up (zero when they do). */
  val difference: BigDecimal
    get() = checks.fold(BigDecimal.ZERO) { sum, c -> sum + c.difference }

  val toCheck: Int
    get() = movements.count { it.check }
}

internal val CENT = BigDecimal("0.01")
