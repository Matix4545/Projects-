package app.plainscan.ui.pro

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.plainscan.pro.yearlySaving
import app.plainscan.ui.common.BarIcon
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkSurface
import app.plainscan.ui.common.LightTable
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.ScanLine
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
) {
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
            else -> Plans(state.plans, busy, onBuy, onRetry)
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
          Text(stringResource(R.string.pro_thanks_body), style = MaterialTheme.typography.bodyLarge, color = Tint.OnInkSoft)
        } else if (feature != null) {
          Asked(feature)
          Text(stringResource(R.string.pro_also), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        } else {
          Text(stringResource(R.string.pro_headline), style = MaterialTheme.typography.displaySmall)
        }
        if (removesAds) FeatureRow(R.drawable.ic_no_ads, R.string.pro_no_ads, R.string.pro_no_ads_body)
        for (item in ProFeature.entries) if (state.active || item != feature) FeatureRow(item.icon, item.title, item.body)
        Surface(color = Tint.InkRaised, contentColor = Tint.OnInk, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
          Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_scan), contentDescription = null, tint = Tint.Light)
            Text(stringResource(R.string.pro_free_note), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
          }
        }
      }
    }
  }
}

/** The thing the person was trying to do, large. */
@Composable
private fun Asked(feature: ProFeature) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Box(Modifier.size(64.dp).background(Tint.Marigold, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
      Icon(painterResource(feature.icon), contentDescription = null, tint = Tint.Ink, modifier = Modifier.size(36.dp))
    }
    Text(stringResource(feature.title), style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
    Text(stringResource(feature.body), style = MaterialTheme.typography.bodyLarge, color = Tint.OnInkSoft)
  }
}

@Composable
private fun FeatureRow(icon: Int, title: Int, body: Int) {
  Row(verticalAlignment = Alignment.Top) {
    Icon(painterResource(icon), contentDescription = null, tint = Tint.Light, modifier = Modifier.padding(top = 1.dp).size(24.dp))
    Column(Modifier.padding(start = 14.dp)) {
      Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
      Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = Tint.OnInkSoft)
    }
  }
}

@Composable
private fun Note(text: String) =
  Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))

@Composable
private fun Plans(plans: ProPlans, busy: Boolean, onBuy: (ProPlan) -> Unit, onRetry: () -> Unit) {
  var period by rememberSaveable { mutableStateOf(ProPeriod.YEAR) }
  when (plans) {
    ProPlans.Loading ->
      Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    ProPlans.Unavailable ->
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Note(stringResource(R.string.pro_unavailable))
        MainButton(stringResource(R.string.try_again), onRetry, Modifier.fillMaxWidth())
      }
    is ProPlans.Ready -> {
      val offered = listOfNotNull(plans.year, plans.month)
      val chosen = offered.find { it.period == period } ?: offered.first()
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          for (plan in offered) {
            val saving = if (plan.period == ProPeriod.YEAR && plans.month != null) yearlySaving(plans.month, plan) else null
            PlanCard(plan, saving, selected = plan == chosen, onClick = { period = plan.period }, modifier = Modifier.weight(1f))
          }
        }
        MainButton(
          if (chosen.trialDays > 0) stringResource(R.string.pro_try, chosen.trialDays) else stringResource(R.string.pro_subscribe),
          onClick = { onBuy(chosen) },
          busy = busy,
          modifier = Modifier.fillMaxWidth().testTag("subscribe"),
        )
        val price = stringResource(if (chosen.period == ProPeriod.YEAR) R.string.price_year else R.string.price_month, chosen.price)
        Text(
          if (chosen.trialDays > 0) stringResource(R.string.pro_terms_trial, chosen.trialDays, price) else stringResource(R.string.pro_terms, price),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }
}

@Composable
private fun PlanCard(plan: ProPlan, saving: Int?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Surface(
    selected = selected,
    onClick = onClick,
    color = if (selected) Tint.InkRaised else MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = Tint.OnInk,
    shape = MaterialTheme.shapes.large,
    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Tint.Light else MaterialTheme.colorScheme.outlineVariant),
    modifier = modifier.semantics { role = Role.RadioButton },
  ) {
    Column(Modifier.padding(12.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
          stringResource(if (plan.period == ProPeriod.YEAR) R.string.plan_year else R.string.plan_month),
          style = MaterialTheme.typography.titleSmall,
        )
      }
      Text(plan.price, style = MaterialTheme.typography.headlineSmall.tabular(), modifier = Modifier.padding(top = 6.dp))
      Text(
        if (saving != null) stringResource(R.string.plan_saving, saving) else stringResource(R.string.plan_cancel),
        style = MaterialTheme.typography.labelMedium,
        color = if (saving != null) Tint.Marigold else Tint.OnInkSoft,
      )
    }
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
    month = ProPlan(ProPeriod.MONTH, "$9.99", 9_990_000, "MXN"),
    year = ProPlan(ProPeriod.YEAR, "$99.99", 99_990_000, "MXN"),
  )

@Preview(widthDp = 400, heightDp = 860)
@Composable
private fun ProPreview() = PreviewPro(ProState(plans = SAMPLE_PLANS), ProFeature.STATEMENT)

@Preview(widthDp = 360, heightDp = 780)
@Composable
private fun ProUnavailablePreview() = PreviewPro(ProState(plans = ProPlans.Unavailable), null)
