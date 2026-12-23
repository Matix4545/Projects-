package app.plainscan.ui.statement

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.AppLanguage
import app.plainscan.statement.BalanceCheck
import app.plainscan.statement.Day
import app.plainscan.statement.Movement
import app.plainscan.statement.Statement
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkSurface
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.PaperArt
import app.plainscan.ui.common.Pill
import app.plainscan.ui.common.ScanLine
import app.plainscan.ui.common.SideButton
import app.plainscan.ui.common.formatDay
import app.plainscan.ui.common.formatDayShort
import app.plainscan.ui.common.formatMoney
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint
import app.plainscan.ui.theme.accents
import app.plainscan.ui.theme.tabular
import java.math.BigDecimal
import java.math.RoundingMode

private enum class Show(val label: Int) {
  ALL(R.string.show_all),
  CHARGES(R.string.charges),
  CREDITS(R.string.credits),
  CHECK(R.string.show_check),
}

/** A bank statement's movements as read, whether they add up, and the Excel file. */
@Composable
fun StatementScreen(
  title: String,
  state: StatementState,
  hasWhatsApp: Boolean,
  busy: Boolean,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onRetry: () -> Unit,
  onOpenPage: (Int) -> Unit,
  onSend: () -> Unit,
  onShare: () -> Unit,
  onSave: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val statement = (state as? StatementState.Ready)?.statement?.takeIf { it.movements.isNotEmpty() }
  Scaffold(
    modifier = modifier,
    topBar = {
      InkTopBar(
        title = stringResource(R.string.statement_title),
        subtitle = title,
        onBack = onBack,
        busy = busy || state is StatementState.Reading,
        // With movements to show, the summary carries on in ink and the line goes below it.
        line = statement == null,
      )
    },
    bottomBar = {
      if (statement != null) {
        BottomPanel {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SideButton(R.drawable.ic_download, stringResource(R.string.save_to_device), onSave, enabled = !busy)
            if (hasWhatsApp) SideButton(R.drawable.ic_share, stringResource(R.string.share), onShare, enabled = !busy)
            MainButton(
              text = stringResource(if (hasWhatsApp) R.string.excel_whatsapp else R.string.excel_share),
              icon = R.drawable.ic_excel,
              onClick = if (hasWhatsApp) onSend else onShare,
              busy = busy,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    when {
      state is StatementState.Reading -> Reading(state, Modifier.padding(padding))
      state is StatementState.Failed -> Problem(stringResource(state.message), onRetry, Modifier.padding(padding))
      statement == null -> Problem(stringResource(R.string.statement_none), onRetry, Modifier.padding(padding))
      else ->
          CompositionLocalProvider(LocalStatementLanguage provides statement.language) {
            Movements(statement, busy, padding, onOpenPage)
          }
    }
  }
}

@Composable
private fun Reading(state: StatementState.Reading, modifier: Modifier) {
  Column(modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    PaperArt(working = true)
    Spacer(Modifier.height(28.dp))
    Text(
      if (state.pages == 0) stringResource(R.string.statement_preparing) else stringResource(R.string.statement_reading, state.page, state.pages),
      style = MaterialTheme.typography.headlineSmall,
      textAlign = TextAlign.Center,
    )
    Text(
      stringResource(R.string.statement_reading_body),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(top = 6.dp, bottom = 22.dp),
    )
    if (state.pages > 0) {
      LinearProgressIndicator(progress = { (state.page - 1).coerceAtLeast(0) / state.pages.toFloat() }, modifier = Modifier.fillMaxWidth())
    }
  }
}

@Composable
private fun Problem(message: String, onRetry: () -> Unit, modifier: Modifier) {
  Column(modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    Icon(painterResource(R.drawable.ic_alert), contentDescription = null, tint = MaterialTheme.accents.warn, modifier = Modifier.size(52.dp))
    Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 18.dp))
    MainButton(stringResource(R.string.try_again), onRetry)
  }
}

@Composable
private fun Movements(statement: Statement, busy: Boolean, padding: PaddingValues, onOpenPage: (Int) -> Unit) {
  var show by rememberSaveable { mutableStateOf(Show.ALL) }
  val rows =
    remember(statement, show) {
      statement.movements.filter {
        when (show) {
          Show.ALL -> true
          Show.CHARGES -> it.charge != null
          Show.CREDITS -> it.credit != null
          Show.CHECK -> it.check || it.date == null
        }
      }
    }
  val toCheck = statement.movements.count { it.check || it.date == null }
  LazyColumn(
    contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 12.dp),
    modifier = Modifier.fillMaxSize(),
  ) {
    item(key = "summary") { Summary(statement, busy) }
    item(key = "balance") { BalanceCard(statement, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) }
    item(key = "filters") {
      Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        for (option in Show.entries) {
          val count =
            when (option) {
              Show.ALL -> statement.movements.size
              Show.CHARGES -> statement.movements.count { it.charge != null }
              Show.CREDITS -> statement.movements.count { it.credit != null }
              Show.CHECK -> toCheck
            }
          if (option == Show.CHECK && count == 0) continue
          Pill(stringResource(R.string.filter_count, stringResource(option.label), count), selected = show == option, onClick = { show = option })
        }
      }
    }
    itemsIndexed(rows) { i, movement ->
      Column {
        if (i > 0) HorizontalDivider(Modifier.padding(start = 76.dp), color = MaterialTheme.colorScheme.outlineVariant)
        MovementRow(movement, onClick = { onOpenPage(movement.page - 1) })
      }
    }
    item(key = "note") {
      Text(
        stringResource(R.string.statement_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(16.dp),
      )
    }
  }
}

/** The language of the statement being shown, which decides how its amounts are written. */
private val LocalStatementLanguage = staticCompositionLocalOf { AppLanguage.SPANISH }

@Composable
private fun money(amount: BigDecimal): String = formatMoney(amount, LocalStatementLanguage.current)

@Composable
private fun Summary(statement: Statement, busy: Boolean) {
  InkSurface {
    Column {
      Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp)) {
        Text(statement.bank ?: stringResource(R.string.statement_unknown_bank), style = MaterialTheme.typography.displaySmall)
        val from = statement.periodStart
        val to = statement.periodEnd
        val period =
          when {
            from != null && to != null -> stringResource(R.string.period, formatDay(from), formatDay(to))
            to != null -> stringResource(R.string.period_until, formatDay(to))
            else -> null
          }
        val kind = stringResource(if (statement.creditCard) R.string.credit_card else R.string.account)
        Text(listOfNotNull(kind, period).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = Tint.OnInkSoft)
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Figure(R.string.charges, statement.totalCharges, Modifier.weight(1f))
          Figure(R.string.credits, statement.totalCredits, Modifier.weight(1f))
          statement.closingBalance?.let { Figure(R.string.closing_balance, it, Modifier.weight(1f)) }
        }
      }
      ScanLine(busy = busy)
    }
  }
}

@Composable
private fun Figure(label: Int, amount: BigDecimal, modifier: Modifier) {
  val total = money(amount)
  Column(modifier) {
    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = Tint.OnInkSoft)
    Text(
      money(countingUp(amount)),
      style = MaterialTheme.typography.titleMedium.tabular(),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      // A screen reader says the total, not the numbers on the way to it.
      modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(total) },
    )
  }
}

/** [amount], counted up to from zero the first time it is shown. */
@Composable
private fun countingUp(amount: BigDecimal): BigDecimal {
  var counted by rememberSaveable { mutableStateOf(false) }
  val part = remember { Animatable(if (counted) 1f else 0f) }
  LaunchedEffect(Unit) {
    part.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    counted = true
  }
  return if (part.value >= 1f) amount else amount.multiply(part.value.toBigDecimal()).setScale(amount.scale(), RoundingMode.DOWN)
}

@Composable
private fun BalanceCard(statement: Statement, modifier: Modifier) {
  val colors = MaterialTheme.accents
  val good = statement.addsUp
  Surface(
    color = if (good) MaterialTheme.colorScheme.surfaceContainerLow else colors.warnContainer,
    contentColor = if (good) MaterialTheme.colorScheme.onSurface else colors.onWarnContainer,
    shape = MaterialTheme.shapes.large,
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(Modifier.padding(16.dp)) {
      Icon(
        painterResource(if (good) R.drawable.ic_check else R.drawable.ic_alert),
        contentDescription = null,
        tint = if (good) MaterialTheme.colorScheme.onSurface else colors.warn,
        modifier = Modifier.size(26.dp),
      )
      Spacer(Modifier.width(12.dp))
      Column {
        val checks = statement.checks
        Text(
          when {
            checks.isEmpty() -> stringResource(R.string.balance_unknown)
            good -> stringResource(R.string.balance_ok)
            else -> stringResource(R.string.balance_off, money(checks.maxOf { it.difference.abs() }))
          },
          style = MaterialTheme.typography.titleMedium,
        )
        Text(
          when {
            checks.isEmpty() -> stringResource(R.string.balance_unknown_body)
            checks.size > 1 -> pluralStringResource(R.plurals.balance_many, checks.size, checks.count { it.addsUp }, checks.size)
            else -> balanceLine(checks.single())
          },
          style = MaterialTheme.typography.bodySmall.tabular(),
          modifier = Modifier.padding(top = 3.dp),
        )
        if (!good && checks.isNotEmpty()) {
          Text(stringResource(R.string.balance_off_body), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 5.dp))
        }
      }
    }
  }
}

@Composable
private fun balanceLine(check: BalanceCheck): String =
  stringResource(
    if (check.creditCard) R.string.balance_line_card else R.string.balance_line,
    money(check.opening),
    money(check.charges),
    money(check.credits),
    money(check.expected),
    money(check.closing),
  )

@Composable
private fun MovementRow(movement: Movement, onClick: () -> Unit) {
  val colors = MaterialTheme.accents
  val check = movement.check || movement.date == null
  Row(
    verticalAlignment = Alignment.Top,
    modifier = Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.see_on_page, movement.page), onClick = onClick).padding(16.dp, 12.dp),
  ) {
    Text(
      movement.date?.let { formatDayShort(it) } ?: "—",
      style = MaterialTheme.typography.labelLarge.tabular(),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.width(60.dp),
    )
    Column(Modifier.weight(1f).padding(end = 10.dp)) {
      Text(movement.description, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
      movement.reference?.let {
        Text(
          stringResource(R.string.reference, it),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (check) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
          Icon(painterResource(R.drawable.ic_alert), contentDescription = null, tint = colors.warn, modifier = Modifier.size(15.dp))
          Text(
            stringResource(R.string.check_this),
            style = MaterialTheme.typography.labelMedium,
            color = colors.warn,
            modifier = Modifier.padding(start = 5.dp),
          )
        }
      }
    }
    Column(horizontalAlignment = Alignment.End) {
      movement.credit?.let { Text("+" + money(it), style = MaterialTheme.typography.titleSmall.tabular()) }
      movement.charge?.let { Text("−" + money(it), style = MaterialTheme.typography.titleSmall.tabular(), fontWeight = FontWeight.Normal) }
      movement.balance?.let {
        Text(money(it), style = MaterialTheme.typography.bodySmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

internal fun sampleStatement(): Statement {
  fun m(day: Int, text: String, ref: String?, charge: String?, credit: String?, balance: String, check: Boolean = false) =
    Movement(Day(2026, 11, day), text, ref, charge?.toBigDecimal(), credit?.toBigDecimal(), balance.toBigDecimal(), 1, check)
  return Statement(
    bank = "BBVA",
    creditCard = false,
    periodStart = Day(2026, 11, 1),
    periodEnd = Day(2026, 11, 30),
    movements =
      listOf(
        m(3, "SPEI RECIBIDO CLIENTE DEL NORTE SA DE CV", "0098123", null, "48500.00", "60850.25"),
        m(5, "PAGO CFE SUMINISTRO", "7782", "1284.00", null, "59566.25"),
        m(9, "PAPELERIA LA CENTRAL", null, "642.50", null, "58923.75", check = true),
        m(15, "NOMINA QUINCENA 21", "NOM21", "22400.00", null, "36523.75"),
        m(28, "COMISION MANEJO DE CUENTA", null, "350.00", null, "36173.75"),
      ),
    checks = listOf(BalanceCheck("12350.25".toBigDecimal(), "24676.50".toBigDecimal(), "48500.00".toBigDecimal(), "36173.75".toBigDecimal(), false)),
  )
}

@Composable
private fun PreviewStatement(state: StatementState, dark: Boolean = false) {
  PlainScanTheme(darkTheme = dark) {
    StatementScreen(
      title = "Estado Cuenta BBVA Nov 2026",
      state = state,
      hasWhatsApp = true,
      busy = false,
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onRetry = {},
      onOpenPage = {},
      onSend = {},
      onShare = {},
      onSave = {},
    )
  }
}

@Preview(widthDp = 400, heightDp = 860)
@Composable
private fun StatementPreview() = PreviewStatement(StatementState.Ready(sampleStatement()))

@Preview(widthDp = 400, heightDp = 860)
@Composable
private fun StatementReadingPreview() = PreviewStatement(StatementState.Reading(2, 6), dark = true)
