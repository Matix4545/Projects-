package app.plainscan.pro

import android.app.Activity
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How often a plan is charged. */
enum class ProPeriod {
  WEEK,
  MONTH,
  YEAR,
}

/** One way to pay for Pro, with the price as Google Play shows it to this person. */
data class ProPlan(
  val period: ProPeriod,
  /** "$99.99". */
  val price: String,
  val micros: Long,
  /** ISO 4217, e.g. "MXN". */
  val currency: String,
  /** Days free before the first charge, when Google Play offers them; 0 otherwise. */
  val trialDays: Int = 0,
  internal val token: String = "",
)

sealed interface ProPlans {
  data object Loading : ProPlans

  /** At most one plan for each period, the longest first. */
  data class Ready(val plans: List<ProPlan>) : ProPlans {
    operator fun get(period: ProPeriod): ProPlan? = plans.find { it.period == period }

    /** The longest free trial there is for this person, in days; 0 if they have had theirs. */
    val trialDays: Int
      get() = plans.maxOfOrNull { it.trialDays } ?: 0
  }

  /** No prices: Google Play is missing, offline, or doesn't sell Pro in this copy of the app. */
  data object Unavailable : ProPlans
}

data class ProState(
  val active: Boolean = false,
  /** Paid in a way that takes a while, such as cash at a shop: Pro starts when it clears. */
  val pending: Boolean = false,
  val plans: ProPlans = ProPlans.Loading,
  /** Whether it goes on after what has been paid, or the trial; false once it has been cancelled. */
  val renews: Boolean = true,
)

/** What came of trying to subscribe. */
enum class ProOutcome {
  ACTIVE,
  PENDING,
  CANCELLED,
  FAILED,
}

/** Who has EscaneaYA Pro, and how to get it. The real one is Google Play's. */
interface ProStore {
  val state: StateFlow<ProState>

  /** Asks again who has paid; cheap enough for every time the app comes to the front. */
  fun refresh()

  /** Fetches the prices, for the screen that shows them. */
  fun loadPlans()

  suspend fun buy(activity: Activity, plan: ProPlan): ProOutcome

  /** Looks for a subscription this Google account already has; true if there is one. */
  suspend fun restore(): Boolean
}

/** Pro for everyone, for trying a build by hand (`-PproUnlocked=true`). Never on Google Play. */
class UnlockedProStore : ProStore {
  override val state: StateFlow<ProState> = MutableStateFlow(ProState(active = true, plans = ProPlans.Unavailable))

  override fun refresh() = Unit

  override fun loadPlans() = Unit

  override suspend fun buy(activity: Activity, plan: ProPlan) = ProOutcome.ACTIVE

  override suspend fun restore() = true
}

/** How much less a year costs than twelve months, in whole percent; null when it isn't less. */
fun yearlySaving(month: ProPlan, year: ProPlan): Int? {
  if (month.currency != year.currency || month.micros <= 0) return null
  val twelve = BigDecimal(month.micros).multiply(BigDecimal(12))
  val saved = twelve - BigDecimal(year.micros)
  return saved.multiply(BigDecimal(100)).divide(twelve, 0, RoundingMode.DOWN).toInt().takeIf { it > 0 }
}
