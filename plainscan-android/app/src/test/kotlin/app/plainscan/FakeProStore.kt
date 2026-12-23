package app.plainscan

import android.app.Activity
import app.plainscan.pro.ProOutcome
import app.plainscan.pro.ProPeriod
import app.plainscan.pro.ProPlan
import app.plainscan.pro.ProPlans
import app.plainscan.pro.ProState
import app.plainscan.pro.ProStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Google Play's subscription, without Google Play: [active] says who has paid. */
class FakeProStore : ProStore {
  override val state = MutableStateFlow(ProState())
  var outcome = ProOutcome.ACTIVE
  val bought = mutableListOf<ProPlan>()

  /** What Google Play answers when asked for the plans. */
  var plans: ProPlans = PLANS

  var active: Boolean
    get() = state.value.active
    set(value) = state.update { it.copy(active = value) }

  override fun refresh() = Unit

  override fun loadPlans() = state.update { it.copy(plans = plans) }

  override suspend fun buy(activity: Activity, plan: ProPlan): ProOutcome {
    bought += plan
    if (outcome == ProOutcome.ACTIVE) active = true
    return outcome
  }

  override suspend fun restore() = active

  companion object {
    val PLANS =
      ProPlans.Ready(
        listOf(
          ProPlan(ProPeriod.YEAR, "$90.00", 90_000_000, "MXN", trialDays = 7),
          ProPlan(ProPeriod.MONTH, "$10.00", 10_000_000, "MXN"),
          ProPlan(ProPeriod.WEEK, "$5.00", 5_000_000, "MXN", trialDays = 7),
        )
      )
  }
}
