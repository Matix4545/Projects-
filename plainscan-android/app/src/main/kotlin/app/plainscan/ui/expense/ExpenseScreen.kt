package app.plainscan.ui.expense

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ScanDocument
import app.plainscan.expense.ExpenseCategory
import app.plainscan.expense.Spot
import app.plainscan.statement.Day
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.ConfirmDeleteDialog
import app.plainscan.ui.common.InkSurface
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.PageImages
import app.plainscan.ui.common.PaperArt
import app.plainscan.ui.common.Pill
import app.plainscan.ui.common.ScanLine
import app.plainscan.ui.common.SideButton
import app.plainscan.ui.common.currencySign
import app.plainscan.ui.common.formatDay
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint
import app.plainscan.ui.theme.accents
import app.plainscan.ui.theme.tabular
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt

/** What was read off a receipt, under the piece of it that says the total, to be corrected and saved. */
@Composable
fun ExpenseScreen(
  doc: ScanDocument?,
  state: ExpenseState,
  /** Whether it was saved before, so it can be deleted too. */
  saved: Boolean,
  repeated: Boolean,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onRetry: () -> Unit,
  onChange: (ExpenseForm) -> Unit,
  onOpenPage: (Int) -> Unit,
  onSave: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val ready = state as? ExpenseState.Ready
  var deleting by rememberSaveable { mutableStateOf(false) }
  Scaffold(
    modifier = modifier.imePadding(),
    topBar = {
      InkTopBar(
        title = stringResource(if (saved) R.string.expense_edit else R.string.expense_new),
        subtitle = doc?.title,
        onBack = onBack,
        busy = ready == null,
        line = ready == null || doc == null,
      )
    },
    bottomBar = {
      if (ready != null) {
        BottomPanel {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (saved) SideButton(R.drawable.ic_delete, stringResource(R.string.delete), { deleting = true })
            MainButton(
              text = stringResource(R.string.expense_save),
              icon = R.drawable.ic_check,
              onClick = onSave,
              enabled = ready.form.amount != null,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    if (ready == null) {
      Reading(Modifier.padding(padding))
    } else {
      Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
        if (doc?.locked == true) LockedPicture { onOpenPage(0) } else if (doc != null) Picture(doc, ready.totalAt, onOpenPage)
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          ready.note?.let { Note(it, onRetry) }
          Fields(ready.form, onChange)
          if (repeated) Doubt(R.string.expense_again)
        }
      }
    }
  }
  if (deleting) {
    ConfirmDeleteDialog(
      title = stringResource(R.string.expense_delete_title),
      body = if (doc != null) stringResource(R.string.expense_delete_body) else null,
      onDismiss = { deleting = false },
      onConfirm = onDelete,
    )
  }
}

@Composable
private fun Reading(modifier: Modifier) {
  Column(modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    PaperArt(working = true)
    Spacer(Modifier.height(28.dp))
    Text(stringResource(R.string.expense_reading), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Text(
      stringResource(R.string.statement_reading_body),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(top = 6.dp, bottom = 22.dp),
    )
    LinearProgressIndicator(Modifier.fillMaxWidth())
  }
}

@Composable
private fun Note(note: ExpenseNote, onRetry: () -> Unit) {
  if (note.doubt) {
    Doubt(note.text)
    if (note.retry) TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
  } else {
    Text(stringResource(note.text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/** Something to look at before saving. */
@Composable
private fun Doubt(text: Int) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(painterResource(R.drawable.ic_alert), contentDescription = null, tint = MaterialTheme.accents.warn, modifier = Modifier.size(22.dp))
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
  }
}

/** In the place of a protected receipt, which opens for its owner like anywhere else. */
@Composable
private fun LockedPicture(onOpen: () -> Unit) {
  InkSurface {
    Column {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 16.dp, vertical = 18.dp),
      ) {
        Icon(painterResource(R.drawable.ic_protect), contentDescription = null, modifier = Modifier.size(26.dp))
        Text(stringResource(R.string.protected_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 14.dp))
      }
      ScanLine(busy = false)
    }
  }
}

/** The part of the receipt that says the total, large enough to compare, or its top if it wasn't found. */
@Composable
private fun Picture(doc: ScanDocument, totalAt: Spot?, onOpenPage: (Int) -> Unit) {
  val page = totalAt?.page?.takeIf { it in doc.pages.indices } ?: 0
  val file = doc.pages.getOrNull(page)?.let(doc::pageFile) ?: return
  val image = pageImage(file)
  val label = stringResource(if (totalAt != null) R.string.expense_total_picture else R.string.page_number, page + 1)
  InkSurface {
    Column {
      Canvas(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
          .fillMaxWidth()
          .height(132.dp)
          .clip(MaterialTheme.shapes.medium)
          .clickable(role = Role.Button) { onOpenPage(page) }
          .semantics { contentDescription = label }
      ) {
        drawRect(Tint.InkRaised)
        val shown = image ?: return@Canvas
        val view = viewOf(shown, totalAt, size)
        drawImage(
          shown,
          srcOffset = IntOffset(view.x.roundToInt(), view.y.roundToInt()),
          srcSize = IntSize((size.width / view.scale).roundToInt(), (size.height / view.scale).roundToInt()),
          dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
          filterQuality = FilterQuality.High,
        )
        if (totalAt != null) {
          fun x(part: Float) = (part * shown.width - view.x) * view.scale
          fun y(part: Float) = (part * shown.height - view.y) * view.scale
          val edge = 3.dp.toPx()
          val from = Offset(x(totalAt.left).coerceAtLeast(edge), y(totalAt.top).coerceAtLeast(edge))
          val to = Offset(x(totalAt.right).coerceAtMost(size.width - edge), y(totalAt.bottom).coerceAtMost(size.height - edge))
          drawRoundRect(Tint.Ink, from, Size(to.x - from.x, to.y - from.y), CornerRadius(6.dp.toPx()), Stroke(2.dp.toPx()))
        }
      }
      ScanLine(busy = false)
    }
  }
}

/** The piece of an image being shown: where it starts, and how much larger it is drawn. */
private class View(val x: Float, val y: Float, val scale: Float)

/** Shows [spot] in the middle of [size], with some paper around it: a till's ticket whole across, a letter closer. */
private fun viewOf(image: ImageBitmap, spot: Spot?, size: Size): View {
  val w = image.width.toFloat()
  val h = image.height.toFloat()
  val wanted = if (spot == null) w else ((spot.right - spot.left) * w * 1.12f).coerceIn(0.5f * w, w)
  // Never past the edges of the page, nor so close that the row doesn't fit.
  val tall = if (spot == null) 0f else (spot.bottom - spot.top) * h * 1.3f
  val width = maxOf(wanted, tall * size.width / size.height).coerceAtMost(minOf(w, h * size.width / size.height))
  val height = width * size.height / size.width
  val middleX = if (spot == null) w / 2 else (spot.left + spot.right) / 2 * w
  val middleY = if (spot == null) 0f else (spot.top + spot.bottom) / 2 * h
  return View((middleX - width / 2).coerceIn(0f, w - width), (middleY - height / 2).coerceIn(0f, h - height), size.width / width)
}

@Composable
private fun pageImage(file: File): ImageBitmap? {
  val image by produceState(PageImages.peek(file, PICTURE_SIDE), file) { if (value == null) value = PageImages.load(file, PICTURE_SIDE) }
  return image
}

/** Long tickets have to stay legible when only a strip of them is shown. */
private const val PICTURE_SIDE = 2400

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Fields(form: ExpenseForm, onChange: (ExpenseForm) -> Unit) {
  val sign = currencySign()
  OutlinedTextField(
    value = form.total,
    onValueChange = { typed -> onChange(form.copy(total = typed.filter { it.isDigit() || it == '.' || it == ',' }.take(14))) },
    label = { Text(stringResource(R.string.expense_total)) },
    prefix = if (sign.isEmpty()) null else ({ Text("$sign ", style = MaterialTheme.typography.headlineMedium) }),
    textStyle = MaterialTheme.typography.headlineMedium.tabular(),
    singleLine = true,
    shape = MaterialTheme.shapes.medium,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
    modifier = Modifier.fillMaxWidth().testTag("expense_total"),
  )
  OutlinedTextField(
    value = form.store,
    onValueChange = { onChange(form.copy(store = it)) },
    label = { Text(stringResource(R.string.expense_store)) },
    singleLine = true,
    shape = MaterialTheme.shapes.medium,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Done),
    modifier = Modifier.fillMaxWidth().testTag("expense_store"),
  )
  DayField(form.day) { onChange(form.copy(day = it)) }
  Text(stringResource(R.string.expense_category), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
  FlowRow(
    Modifier.selectableGroup(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    for (category in ExpenseCategory.entries) {
      Pill(stringResource(category.label), selected = form.category == category, onClick = { onChange(form.copy(category = category)) })
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayField(day: Day, onChange: (Day) -> Unit) {
  var picking by rememberSaveable { mutableStateOf(false) }
  val label = stringResource(R.string.expense_day)
  Box {
    OutlinedTextField(
      value = formatDay(day),
      onValueChange = {},
      readOnly = true,
      label = { Text(label) },
      trailingIcon = { Icon(painterResource(R.drawable.ic_calendar), contentDescription = null) },
      singleLine = true,
      shape = MaterialTheme.shapes.medium,
      modifier = Modifier.fillMaxWidth(),
    )
    // Over the field, which would otherwise take the tap to put a cursor in it.
    Box(Modifier.matchParentSize().clip(MaterialTheme.shapes.medium).clickable(onClickLabel = label, role = Role.Button) { picking = true }.testTag("expense_day"))
  }
  if (picking) {
    val picker = rememberDatePickerState(initialSelectedDateMillis = millisOf(day))
    DatePickerDialog(
      onDismissRequest = { picking = false },
      confirmButton = {
        TextButton(
          onClick = {
            picking = false
            picker.selectedDateMillis?.let { onChange(dayOf(it)) }
          }
        ) {
          Text(stringResource(R.string.save))
        }
      },
      dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) } },
    ) {
      DatePicker(picker, title = null, showModeToggle = false)
    }
  }
}

// The date picker counts in midnights of UTC, wherever the phone is.
private fun utc() = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear() }

internal fun millisOf(day: Day): Long = utc().apply { set(day.year, day.month - 1, day.day) }.timeInMillis

internal fun dayOf(millis: Long): Day =
  utc().run {
    timeInMillis = millis
    Day(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
  }

@Preview(showBackground = true, widthDp = 400, heightDp = 860)
@Composable
private fun ExpensePreview() {
  PlainScanTheme {
    ExpenseScreen(
      doc = null,
      state = ExpenseState.Ready(ExpenseForm("186.00", "Abarrotes La Esperanza", Day(2026, 12, 14), ExpenseCategory.GROCERIES), ExpenseNote(R.string.expense_unsure, doubt = true)),
      saved = true,
      repeated = true,
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onRetry = {},
      onChange = {},
      onOpenPage = {},
      onSave = {},
      onDelete = {},
    )
  }
}
