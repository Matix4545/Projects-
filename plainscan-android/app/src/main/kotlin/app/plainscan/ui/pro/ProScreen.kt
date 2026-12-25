package app.plainscan.ui.pro

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.pro.ProFeature
import app.plainscan.pro.ProPeriod
import app.plainscan.pro.ProPlan
import app.plainscan.pro.ProPlans
import app.plainscan.pro.ProState
import app.plainscan.pro.RunningTrial
import app.plainscan.pro.Trial
import app.plainscan.pro.priceOf
import app.plainscan.pro.yearlySaving
import app.plainscan.ui.common.BarIcon
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkSurface
import app.plainscan.ui.common.LightTable
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.ScanLine
import app.plainscan.ui.common.SectionTitle
import app.plainscan.ui.common.formatDate
import app.plainscan.ui.common.formatDateShort
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint
import app.plainscan.ui.theme.tabular

/**
 * What EscaneaYA Pro is and what it costs. [feature] is what the person tapped to get here, so
 * it goes first. Prices always come from Google Play, never from the app.
 */
@Composable
fun ProScreen(
  state: ProState,
  feature: ProFeature?,
  busy: Boolean,
  snackbarHostState: SnackbarHostState,
  onBuy: (ProPlan) -> Unit,
  onRestore: () -> Unit,
  onManage: () -> Unit,
  onRetry: () -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
  /** Whether the free version has ads for Pro to take away. */
  removesAds: Boolean = false,
  /** Whether nobody asked for it: it is being shown after the first scan. */
  first: Boolean = false,
  /** The free trial they are in, for someone who has Pro. */
  trial: RunningTrial? = null,
) {
  var period by rememberSaveable { mutableStateOf(ProPeriod.YEAR) }
  val offered = (state.plans as? ProPlans.Ready)?.takeIf { !state.active && !state.pending }
  val chosen = offered?.let { it[period] ?: it.plans.first() }
  LightTable {
    Scaffold(
      modifier = modifier,
      containerColor = Tint.InkDeep,
      contentColor = Tint.OnInk,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        InkSurface {
          Column(Modifier.statusBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 64.dp).padding(horizontal = 4.dp)) {
              BarIcon(R.drawable.ic_close, stringResource(R.string.close), onClose)
              Text(
                stringResource(R.string.pro_name),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
              )
              if (!state.active) TextButton(onClick = onRestore, enabled = !busy) { Text(stringResource(R.string.pro_restore_purchase)) }
            }
            ScanLine(busy = busy)
          }
        }
      },
      bottomBar = {
        BottomPanel {
          when {
            state.active -> MainButton(stringResource(R.string.pro_manage), onManage, Modifier.fillMaxWidth())
            state.pending -> Note(stringResource(R.string.pro_pending))
            else -> Offer(state.plans, chosen, busy, onBuy, onRetry, onClose)
          }
        }
      },
    ) { padding ->
      Column(
        Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (state.active) {
          Text(stringResource(R.string.pro_thanks), style = MaterialTheme.typography.displaySmall)
          val until = trial?.let { formatDate(it.endsAt) }
          Text(
            when {
              trial == null || until == null -> stringResource(R.string.pro_thanks_body)
              state.renews -> stringResource(R.string.pro_trial_ends, until, LocalContext.current.priceOf(trial.price, trial.period))
              else -> stringResource(R.string.pro_trial_cancelled, until)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = Tint.OnInkSoft,
          )
        } else if (feature != null) {
          Asked(feature)
        } else if (first) {
          Text(stringResource(R.string.pro_first_title), style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
          Text(stringResource(R.string.pro_first_body), style = MaterialTheme.typography.bodyLarge, color = Tint.OnInkSoft)
        } else {
          Text(stringResource(R.string.pro_headline), style = MaterialTheme.typography.displaySmall)
        }
        if (offered != null) PlanList(offered, chosen, onChoose = { period = it.period })
        if (chosen != null && chosen.trialDays > 0) TrialLine(chosen)
        if (!state.active) SectionTitle(stringResource(if (feature != null) R.string.pro_also else R.string.pro_includes))
        if (removesAds) FeatureRow(R.drawable.ic_no_ads, R.string.pro_no_ads)
        for (item in ProFeature.entries) if (state.active || item != feature) FeatureRow(item.icon, item.title)
        if (!state.active) {
          SectionTitle(stringResource(R.string.pro_free_plan), Modifier.padding(top = 8.dp))
          Text(stringResource(R.string.pro_free_note), style = MaterialTheme.typography.bodyMedium, color = Tint.OnInkSoft)
        }
      }
    }
  }
}

/** The thing the person was trying to do, large. */
@Composable
private fun Asked(feature: ProFeature) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Icon(painterResource(feature.icon), contentDescription = null, modifier = Modifier.size(40.dp))
    Text(stringResource(feature.title), style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
    Text(stringResource(feature.body), style = MaterialTheme.typography.bodyLarge, color = Tint.OnInkSoft)
  }
}

@Composable
private fun FeatureRow(icon: Int, title: Int) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(22.dp))
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp))
  }
}

@Composable
private fun Note(text: String) =
  Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))

/** The ways to pay, all in sight, the longest first. */
@Composable
private fun PlanList(offered: ProPlans.Ready, chosen: ProPlan?, onChoose: (ProPlan) -> Unit) {
  Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val month = offered[ProPeriod.MONTH]
    for (plan in offered.plans) {
      val saving = if (plan.period == ProPeriod.YEAR && month != null) yearlySaving(month, plan) else null
      PlanRow(plan, saving, selected = plan == chosen, onClick = { onChoose(plan) })
    }
  }
}

@Composable private fun priceOf(plan: ProPlan): String = LocalContext.current.priceOf(plan.price, plan.period)

/** What happens from today until the first charge, with its dates: nothing about it should come as a surprise. */
@Composable
private fun TrialLine(plan: ProPlan) {
  val start = remember { System.currentTimeMillis() }
  val steps =
    listOfNotNull(
      stringResource(R.string.trial_today) to stringResource(R.string.trial_today_body),
      Trial.noticeAt(start, plan.trialDays)?.let { formatDateShort(it) to stringResource(R.string.trial_notice_step) },
      formatDateShort(start + plan.trialDays * 86_400_000L) to stringResource(R.string.trial_charge_step, priceOf(plan)),
    )
  Column(Modifier.padding(vertical = 4.dp).testTag("trial_line")) {
    steps.forEachIndexed { i, (day, what) ->
      Row(
        Modifier.semantics(mergeDescendants = true) {}
          .drawBehind {
            val x = 6.dp.toPx()
            val y = 11.dp.toPx()
            // To the next one, and the first is where they are now.
            if (i < steps.lastIndex) drawLine(Tint.OnInkSoft.copy(alpha = 0.5f), Offset(x, y), Offset(x, y + size.height), strokeWidth = 2.dp.toPx())
            drawCircle(if (i == 0) Tint.OnInk else Tint.InkDeep, 6.dp.toPx(), Offset(x, y))
            if (i > 0) drawCircle(Tint.OnInkSoft, 5.dp.toPx(), Offset(x, y), style = Stroke(2.dp.toPx()))
          }
          .padding(start = 28.dp, bottom = if (i < steps.lastIndex) 14.dp else 0.dp)
      ) {
        Text(day, style = MaterialTheme.typography.titleSmall.tabular(), modifier = Modifier.widthIn(min = 62.dp).alignByBaseline())
        Text(what, style = MaterialTheme.typography.bodyMedium, color = Tint.OnInkSoft, modifier = Modifier.weight(1f).padding(start = 10.dp).alignByBaseline())
      }
    }
  }
}

@Composable
private fun PlanRow(plan: ProPlan, saving: Int?, selected: Boolean, onClick: () -> Unit) {
  Surface(
    selected = selected,
    onClick = onClick,
    color = if (selected) Tint.InkRaised else Color.Transparent,
    contentColor = Tint.OnInk,
    shape = MaterialTheme.shapes.large,
    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Tint.OnInk else Tint.OnInkSoft.copy(alpha = 0.4f)),
    modifier = Modifier.fillMaxWidth().testTag("plan_" + plan.period.name.lowercase()).semantics { role = Role.RadioButton },
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp)) {
      RadioButton(selected = selected, onClick = null, modifier = Modifier.size(20.dp))
      FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.weight(1f).padding(start = 14.dp),
      ) {
        Column(Modifier.padding(end = 12.dp)) {
          Text(
            stringResource(
              when (plan.period) {
                ProPeriod.WEEK -> R.string.plan_week
                ProPeriod.MONTH -> R.string.plan_month
                ProPeriod.YEAR -> R.string.plan_year
              }
            ),
            style = MaterialTheme.typography.titleMedium,
          )
          val good =
            listOfNotNull(
              if (plan.trialDays > 0) stringResource(R.string.plan_trial, plan.trialDays) else null,
              saving?.let { stringResource(R.string.plan_saving, it) },
            )
          if (good.isNotEmpty()) Text(good.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Tint.OnInkSoft)
        }
        Text(priceOf(plan), style = MaterialTheme.typography.titleSmall.tabular())
      }
    }
  }
}

/** What happens on tapping the button, and when money changes hands. The way out is always there. */
@Composable
private fun Offer(plans: ProPlans, chosen: ProPlan?, busy: Boolean, onBuy: (ProPlan) -> Unit, onRetry: () -> Unit, onStayFree: () -> Unit) {
  Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
    if (chosen != null) {
      MainButton(
        if (chosen.trialDays > 0) stringResource(R.string.pro_try, chosen.trialDays) else stringResource(R.string.pro_subscribe),
        onClick = { onBuy(chosen) },
        busy = busy,
        modifier = Modifier.fillMaxWidth().testTag("subscribe"),
      )
      val price = priceOf(chosen)
      val firstCharge = remember(chosen.trialDays) { formatDate(System.currentTimeMillis() + chosen.trialDays * 86_400_000L) }
      Text(
        if (chosen.trialDays > 0) stringResource(R.string.pro_terms_trial, firstCharge, price) else stringResource(R.string.pro_terms, price),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
      )
    } else if (plans == ProPlans.Loading) {
      Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else {
      Note(stringResource(R.string.pro_unavailable))
      MainButton(stringResource(R.string.try_again), onRetry, Modifier.fillMaxWidth())
    }
    TextButton(onClick = onStayFree, enabled = !busy) { Text(stringResource(R.string.pro_stay_free), color = Tint.OnInkSoft) }
  }
}

@Composable
private fun PreviewPro(state: ProState, feature: ProFeature?) {
  PlainScanTheme {
    ProScreen(
      state = state,
      feature = feature,
      busy = false,
      snackbarHostState = remember { SnackbarHostState() },
      onBuy = {},
      onRestore = {},
      onManage = {},
      onRetry = {},
      onClose = {},
    )
  }
}

internal val SAMPLE_PLANS =
  ProPlans.Ready(
    listOf(
      ProPlan(ProPeriod.YEAR, "$99.99", 99_990_000, "MXN", trialDays = 7),
      ProPlan(ProPeriod.MONTH, "$9.99", 9_990_000, "MXN", trialDays = 7),
      ProPlan(ProPeriod.WEEK, "$5.00", 5_000_000, "MXN", trialDays = 7),
    )
  )

@Preview(widthDp = 400, heightDp = 860)
@Composable
private fun ProPreview() = PreviewPro(ProState(plans = SAMPLE_PLANS), ProFeature.STATEMENT)

@Preview(widthDp = 360, heightDp = 780)
@Composable
private fun ProUnavailablePreview() = PreviewPro(ProState(plans = ProPlans.Unavailable), null)
