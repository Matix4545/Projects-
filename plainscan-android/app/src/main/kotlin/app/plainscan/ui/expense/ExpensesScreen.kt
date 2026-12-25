package app.plainscan.ui.expense

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.expense.CategoryTotal
import app.plainscan.expense.Expense
import app.plainscan.expense.ExpenseCategory
import app.plainscan.expense.Month
import app.plainscan.expense.Pace
import app.plainscan.expense.byCategory
import app.plainscan.expense.pace
import app.plainscan.expense.today
import app.plainscan.expense.total
import app.plainscan.statement.Day
import app.plainscan.ui.common.BarIcon
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkSurface
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.NothingHere
import app.plainscan.ui.common.ScanLine
import app.plainscan.ui.common.SectionTitle
import app.plainscan.ui.common.SideButton
import app.plainscan.ui.common.countingUp
import app.plainscan.ui.common.formatDayShort
import app.plainscan.ui.common.localMoney
import app.plainscan.ui.common.monthName
import app.plainscan.ui.common.monthTitle
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint
import app.plainscan.ui.theme.tabular
import java.math.BigDecimal

/** Where the money of a [month] went: the total, what on, and each expense. */
@Composable
fun ExpensesScreen(
  expenses: List<Expense>?,
  month: Month,
  busy: Boolean,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onMonth: (Month) -> Unit,
  onScan: () -> Unit,
  onPick: () -> Unit,
  onAdd: () -> Unit,
  onOpen: (Expense) -> Unit,
  onExcel: (List<Expense>) -> Unit,
  modifier: Modifier = Modifier,
  today: Day = today(),
) {
  val here = remember(expenses, month) { expenses.orEmpty().filter { it.month == month } }
  val totals = remember(here) { here.byCategory() }
  var picked by rememberSaveable(month.index) { mutableStateOf<ExpenseCategory?>(null) }
  // A category whose last expense is gone is no longer there to be picked.
  val only = picked?.takeIf { p -> totals.any { it.category == p } }
  Scaffold(
    modifier = modifier,
    topBar = {
      InkTopBar(stringResource(R.string.expenses_title), onBack, line = false) {
        BarIcon(R.drawable.ic_import, stringResource(R.string.expense_pick), onPick)
        BarIcon(R.drawable.ic_add, stringResource(R.string.expense_add), onAdd)
      }
    },
    bottomBar = {
      BottomPanel {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          if (here.isNotEmpty()) SideButton(R.drawable.ic_excel, stringResource(R.string.expenses_excel), { onExcel(here) }, enabled = !busy)
          MainButton(stringResource(R.string.expense_scan), onScan, Modifier.weight(1f), icon = R.drawable.ic_scan, enabled = !busy)
        }
      }
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    LazyColumn(
      contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
      modifier = Modifier.fillMaxSize().testTag("expenses"),
    ) {
      item(key = "summary") {
        val meaning = remember(expenses, month, today) { expenses.orEmpty().pace(month, today) }
        val before = remember(expenses, month) { expenses.orEmpty().filter { it.month == month.previous }.total() }
        Summary(month, here.total().takeIf { expenses != null }, meaning, before, busy = busy || expenses == null, onMonth)
      }
      if (expenses != null && here.isEmpty()) {
        item(key = "empty") { Empty(month) }
      } else if (here.isNotEmpty()) {
        item(key = "categories") {
          Column(Modifier.padding(top = 10.dp, bottom = 14.dp)) {
            for (t in totals) CategoryRow(t, most = totals.first().total, picked = only == t.category, dimmed = only != null && only != t.category) { picked = if (only == t.category) null else t.category }
          }
        }
        val shown = here.filter { only == null || it.category == only }
        item(key = "title") {
          SectionTitle(
            stringResource(only?.label ?: R.string.expenses_list),
            Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
          )
        }
        itemsIndexed(shown, key = { _, e -> e.id }) { i, expense ->
          Column(Modifier.animateItem()) {
            if (i > 0) HorizontalDivider(Modifier.padding(start = 76.dp), color = MaterialTheme.colorScheme.outlineVariant)
            ExpenseRow(expense) { onOpen(expense) }
          }
        }
      }
    }
  }
}

@Composable
private fun Summary(month: Month, total: BigDecimal?, meaning: Pace?, before: BigDecimal, busy: Boolean, onMonth: (Month) -> Unit) {
  InkSurface {
    Column {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
        BarIcon(R.drawable.ic_chevron_left, stringResource(R.string.month_previous), { onMonth(month.previous) })
        Text(
          monthTitle(month),
          style = MaterialTheme.typography.titleMedium,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f).semantics { heading() },
        )
        BarIcon(R.drawable.ic_chevron_right, stringResource(R.string.month_next), { onMonth(month.next) })
      }
      Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val amount = total ?: BigDecimal.ZERO
        val said = localMoney(amount)
        Text(
          if (total == null) "" else localMoney(countingUp(amount)),
          style = MaterialTheme.typography.displayMedium.tabular(),
          maxLines = 1,
          // A screen reader says the total, not the numbers on the way to it.
          modifier = Modifier.testTag("month_total").clearAndSetSemantics { text = AnnotatedString(said) },
        )
        Text(
          when {
            meaning != null -> say(meaning)
            before.signum() > 0 -> stringResource(R.string.expenses_before, localMoney(before), monthName(month.previous))
            else -> ""
          },
          style = MaterialTheme.typography.bodyMedium,
          color = Tint.OnInkSoft,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(top = 4.dp).testTag("month_meaning"),
        )
      }
      ScanLine(busy = busy)
    }
  }
}

/** What the total means, in a line. */
@Composable
private fun say(pace: Pace): String {
  val month = monthName(pace.before)
  val amount = localMoney(pace.difference.abs())
  return when (pace.difference.signum()) {
    -1 -> stringResource(if (pace.soFar) R.string.pace_less_so_far else R.string.pace_less, amount, month)
    1 -> stringResource(if (pace.soFar) R.string.pace_more_so_far else R.string.pace_more, amount, month)
    else -> stringResource(if (pace.soFar) R.string.pace_same_so_far else R.string.pace_same, month)
  }
}

/** How much of the month went on one thing, against the one that took the most. */
@Composable
private fun CategoryRow(total: CategoryTotal, most: BigDecimal, picked: Boolean, dimmed: Boolean, onClick: () -> Unit) {
  val part by animateFloatAsState(if (most.signum() > 0) (total.total.toFloat() / most.toFloat()).coerceIn(0.015f, 1f) else 0f, tween(350), label = "part")
  val color = MaterialTheme.colorScheme.primary.copy(alpha = if (dimmed) 0.3f else 1f)
  Column(
    Modifier.fillMaxWidth().selectable(selected = picked, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp).testTag("category_" + total.category.name)
  ) {
    Row {
      Text(
        stringResource(total.category.label),
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(end = 12.dp),
      )
      Text(localMoney(total.total), style = MaterialTheme.typography.titleSmall.tabular())
    }
    Box(Modifier.padding(top = 7.dp).fillMaxWidth(part).height(8.dp).background(color, RoundedCornerShape(4.dp)))
  }
}

@Composable
private fun ExpenseRow(expense: Expense, onClick: () -> Unit) {
  Row(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
    Text(
      formatDayShort(expense.day),
      style = MaterialTheme.typography.labelLarge.tabular(),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.width(60.dp),
    )
    Column(Modifier.weight(1f).padding(end = 10.dp)) {
      Text(
        expense.store.ifBlank { stringResource(R.string.expense_no_store) },
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(stringResource(expense.category.label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(localMoney(expense.total), style = MaterialTheme.typography.titleSmall.tabular())
  }
}

@Composable
private fun Empty(month: Month) {
  NothingHere(stringResource(R.string.expenses_none, monthName(month)), stringResource(R.string.expenses_none_body), Modifier.padding(vertical = 36.dp))
}

/** Made-up expenses for previews and pictures. */
internal fun sampleExpenses(): List<Expense> {
  fun e(day: Day, store: String, total: String, category: ExpenseCategory) = Expense(store + day, store, day, total.toBigDecimal(), category, null, 0, 0)
  return listOf(
    e(Day(2026, 12, 20), "Fonda Doña Meche", "561.00", ExpenseCategory.EATING_OUT),
    e(Day(2026, 12, 18), "Gasolinera El Roble", "800.00", ExpenseCategory.TRANSPORT),
    e(Day(2026, 12, 14), "Abarrotes La Esperanza", "1186.00", ExpenseCategory.GROCERIES),
    e(Day(2026, 12, 9), "Papelería Lápiz y Papel", "214.30", ExpenseCategory.WORK),
    e(Day(2026, 12, 3), "Farmacia San José", "329.50", ExpenseCategory.HEALTH),
    e(Day(2026, 11, 28), "Papelería Lápiz y Papel", "145.00", ExpenseCategory.WORK),
    e(Day(2026, 11, 17), "Abarrotes La Esperanza", "1900.00", ExpenseCategory.GROCERIES),
    e(Day(2026, 11, 3), "Gasolinera El Roble", "1495.00", ExpenseCategory.TRANSPORT),
  )
}

@Preview(showBackground = true, widthDp = 400, heightDp = 860)
@Composable
private fun ExpensesPreview() {
  PlainScanTheme {
    ExpensesScreen(
      expenses = sampleExpenses(),
      month = Month(2026, 12),
      busy = false,
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onMonth = {},
      onScan = {},
      onPick = {},
      onAdd = {},
      onOpen = {},
      onExcel = {},
    )
  }
}
