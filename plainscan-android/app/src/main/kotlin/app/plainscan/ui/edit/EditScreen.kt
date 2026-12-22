package app.plainscan.ui.edit

import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.MarkPoint
import app.plainscan.data.PageMark
import app.plainscan.data.PageMarks
import app.plainscan.ui.common.BarIcon
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.LightTable
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.TableTool
import app.plainscan.ui.theme.PlainScanTheme
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class EditTool(@param:DrawableRes val icon: Int, @param:StringRes val label: Int, @param:StringRes val hint: Int) {
  MARKER(R.drawable.ic_marker, R.string.tool_marker, R.string.tool_marker_hint),
  PEN(R.drawable.ic_pen, R.string.tool_pen, R.string.tool_pen_hint),
  TEXT(R.drawable.ic_text, R.string.tool_text, R.string.tool_text_hint),
  COVER(R.drawable.ic_cover, R.string.tool_cover, R.string.tool_cover_hint),
  ERASE(R.drawable.ic_eraser, R.string.tool_erase, R.string.tool_erase_hint),
}

private class Ink(val color: Color, val label: Int)

private val MARKER_INKS =
  listOf(
    Ink(Color(0xFFFFE94A), R.string.color_yellow),
    Ink(Color(0xFFA5F57F), R.string.color_green),
    Ink(Color(0xFFFFA8D4), R.string.color_pink),
    Ink(Color(0xFF97EDFF), R.string.color_cyan),
  )
private val PEN_INKS =
  listOf(Ink(Color(0xFF141414), R.string.color_black), Ink(Color(0xFF1B3FCC), R.string.color_blue), Ink(Color(0xFFD0142C), R.string.color_red))

/** Thin, medium and thick, as fractions of the page's width. */
private val MARKER_SIZES = listOf(0.02f, 0.032f, 0.05f)
private val PEN_SIZES = listOf(0.0032f, 0.006f, 0.011f)
private val TEXT_SIZES = listOf(0.022f, 0.032f, 0.05f)

/** What the finger is doing right now. */
private sealed interface Draft {
  data class Mark(val mark: PageMark) : Draft

  /** Carrying the label at [index], now at [label]. */
  data class Move(val index: Int, val label: PageMark.Label) : Draft
}

/** The text dialog: writing a new label at [at], or changing the one at [index]. */
private data class Writing(val at: MarkPoint, val index: Int?, val text: String)

/** Marks up a page: highlighter, pen, typed text, black boxes over private data, stains erased. */
@Composable
fun EditScreen(
  state: EditState,
  snackbarHostState: SnackbarHostState,
  onAdd: (PageMark) -> Unit,
  onReplace: (Int, PageMark?) -> Unit,
  onUndo: () -> Unit,
  onSave: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  initialTool: EditTool = EditTool.MARKER,
) {
  var tool by rememberSaveable { mutableStateOf(initialTool) }
  var markerInk by rememberSaveable { mutableIntStateOf(0) }
  var penInk by rememberSaveable { mutableIntStateOf(0) }
  var size by rememberSaveable { mutableIntStateOf(1) }
  var writing by remember { mutableStateOf<Writing?>(null) }
  var leaving by rememberSaveable { mutableStateOf(false) }
  val leave = { if (state.marks.isEmpty()) onBack() else leaving = true }
  BackHandler(enabled = state.marks.isNotEmpty()) { leaving = true }

  LightTable {
    Scaffold(
      modifier = modifier,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        InkTopBar(stringResource(R.string.edit_title), onBack = leave, subtitle = stringResource(tool.hint), busy = state.saving) {
          BarIcon(R.drawable.ic_undo, stringResource(R.string.undo), onUndo, enabled = state.canUndo && !state.saving)
        }
      },
      bottomBar = {
        BottomPanel {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The row keeps its height with every tool, so the page above never jumps.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
              if (tool == EditTool.COVER || tool == EditTool.ERASE) {
                Text(
                  stringResource(if (tool == EditTool.COVER) R.string.tool_cover_note else R.string.tool_erase_note),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              } else {
                val inks = if (tool == EditTool.MARKER) MARKER_INKS else PEN_INKS
                inks.forEachIndexed { i, ink ->
                  InkDot(ink, selected = i == if (tool == EditTool.MARKER) markerInk else penInk) {
                    if (tool == EditTool.MARKER) markerInk = i else penInk = i
                  }
                }
                Spacer(Modifier.weight(1f))
                for (i in 0..2) SizeDot(i, selected = size == i, onClick = { size = i })
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              for (option in EditTool.entries) {
                TableTool(option.icon, stringResource(option.label), { tool = option }, Modifier.weight(1f), selected = tool == option)
              }
            }
            MainButton(
              stringResource(R.string.save_page),
              onClick = onSave,
              icon = R.drawable.ic_check,
              enabled = state.marks.isNotEmpty(),
              busy = state.saving,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      },
    ) { padding ->
      Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
          !state.readable -> Text(stringResource(R.string.error_generic), textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
          state.page != null ->
            PageTable(
              state = state,
              tool = tool,
              lineColor = if (tool == EditTool.MARKER) MARKER_INKS[markerInk].color else PEN_INKS[penInk].color,
              lineSize = if (tool == EditTool.MARKER) MARKER_SIZES[size] else PEN_SIZES[size],
              onAdd = onAdd,
              onReplace = onReplace,
              onWrite = { writing = it },
            )
        }
      }
    }
  }

  writing?.let { now ->
    TextDialog(
      initial = now.text,
      onDismiss = { writing = null },
      onDone = { text ->
        writing = null
        val old = now.index?.let { state.marks.getOrNull(it) as? PageMark.Label }
        when {
          old != null -> onReplace(now.index, old.copy(text = text).takeIf { text.isNotBlank() })
          text.isNotBlank() -> onAdd(PageMark.Label(text, now.at, TEXT_SIZES[size], PEN_INKS[penInk].color.toArgb()))
        }
      },
    )
  }
  if (leaving) {
    AlertDialog(
      onDismissRequest = { leaving = false },
      title = { Text(stringResource(R.string.discard_title)) },
      text = { Text(stringResource(R.string.discard_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            leaving = false
            onBack()
          }
        ) {
          Text(stringResource(R.string.discard))
        }
      },
      dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.keep_editing)) } },
    )
  }
}

/** The page under the user's finger: one finger works, two fingers zoom and move. */
@Composable
private fun PageTable(
  state: EditState,
  tool: EditTool,
  lineColor: Color,
  lineSize: Float,
  onAdd: (PageMark) -> Unit,
  onReplace: (Int, PageMark?) -> Unit,
  onWrite: (Writing) -> Unit,
) {
  val bitmap = state.page ?: return
  val image = remember(bitmap) { bitmap.asImageBitmap() }
  val aspect = bitmap.height.toFloat() / bitmap.width
  var zoom by remember { mutableFloatStateOf(1f) }
  var pan by remember { mutableStateOf(Offset.Zero) }
  var draft by remember { mutableStateOf<Draft?>(null) }
  val marks by rememberUpdatedState(state.marks)
  val currentTool by rememberUpdatedState(tool)
  val currentColor by rememberUpdatedState(lineColor.toArgb())
  val currentSize by rememberUpdatedState(lineSize)
  val locked by rememberUpdatedState(state.saving)
  val add by rememberUpdatedState(onAdd)
  val replace by rememberUpdatedState(onReplace)
  val write by rememberUpdatedState(onWrite)

  BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
    val margin = with(LocalDensity.current) { 14.dp.toPx() }
    val areaW = constraints.maxWidth.toFloat()
    val areaH = constraints.maxHeight.toFloat()
    val pageW = min(areaW - margin * 2, (areaH - margin * 2) / aspect).coerceAtLeast(1f)
    val pageH = pageW * aspect
    val left = (areaW - pageW) / 2
    val top = (areaH - pageH) / 2
    val slop = with(LocalDensity.current) { 6.dp.toPx() }
    val pageLabel = stringResource(R.string.edit_page)

    Canvas(
      Modifier.fillMaxSize()
        .testTag("edit_page")
        .semantics { contentDescription = pageLabel }
        .pointerInput(bitmap, areaW, areaH) {
          fun toPage(p: Offset): MarkPoint {
            val x = (p.x - pan.x) / zoom
            val y = (p.y - pan.y) / zoom
            return MarkPoint((x - left) / pageW, (y - top) / pageH)
          }
          awaitEachGesture {
            val down = awaitFirstDown()
            if (locked) return@awaitEachGesture
            val start = toPage(down.position)
            val working = currentTool
            val held =
              if (working != EditTool.TEXT) null
              else marks.withIndex().lastOrNull { (_, m) -> m is PageMark.Label && under(m, start, aspect) }
            var zooming = false
            var moved = false
            draft = if (working == EditTool.MARKER || working == EditTool.PEN) line(listOf(start), currentColor, currentSize, working) else null
            while (true) {
              val event = awaitPointerEvent()
              val fingers = event.changes.filter { it.pressed }
              if (fingers.isEmpty()) break
              if (fingers.size > 1) {
                zooming = true
                draft = null
                val next = (zoom * event.calculateZoom()).coerceIn(1f, 6f)
                val centre = event.calculateCentroid()
                // Keep what is between the fingers where it is while the page grows.
                val shifted = centre - (centre - pan) * (next / zoom) + event.calculatePan()
                zoom = next
                pan =
                  Offset(
                    shifted.x.coerceIn(areaW * (1 - next), 0f),
                    shifted.y.coerceIn(areaH * (1 - next), 0f),
                  )
              } else if (!zooming) {
                val change = fingers.first()
                if (!moved && (change.position - down.position).getDistance() > slop) moved = true
                val at = toPage(change.position)
                when (working) {
                  EditTool.MARKER,
                  EditTool.PEN -> {
                    val sofar = ((draft as? Draft.Mark)?.mark as? PageMark.Line)?.points.orEmpty()
                    val through = change.historical.map { toPage(it.position) }
                    draft = line(sofar + through + at, currentColor, currentSize, working)
                  }
                  EditTool.COVER -> if (moved) draft = Draft.Mark(PageMark.Cover(area(start, at, aspect)))
                  EditTool.ERASE -> if (moved) draft = Draft.Mark(PageMarks.patchFor(bitmap, area(start, at, aspect)))
                  EditTool.TEXT ->
                    if (moved && held != null) {
                      val label = held.value as PageMark.Label
                      val to = MarkPoint(label.at.x + at.x - start.x, label.at.y + at.y - start.y)
                      draft = Draft.Move(held.index, label.copy(at = to))
                    }
                }
              }
              event.changes.forEach { it.consume() }
            }
            val finished = draft
            draft = null
            when {
              zooming -> Unit
              finished is Draft.Mark -> add(finished.mark)
              finished is Draft.Move -> replace(finished.index, finished.label)
              working == EditTool.TEXT && !moved ->
                if (held != null) write(Writing(start, held.index, (held.value as PageMark.Label).text))
                else if (start.x in 0f..1f && start.y in 0f..1f) write(Writing(start, null, ""))
            }
          }
        }
        .graphicsLayer {
          transformOrigin = TransformOrigin(0f, 0f)
          scaleX = zoom
          scaleY = zoom
          translationX = pan.x
          translationY = pan.y
        }
    ) {
      drawImage(
        image,
        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize(pageW.roundToInt(), pageH.roundToInt()),
      )
      drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val now = draft
        native.save()
        native.translate(left, top)
        native.clipRect(0f, 0f, pageW, pageH)
        val shown =
          when (now) {
            null -> state.marks
            is Draft.Mark -> state.marks + now.mark
            is Draft.Move -> state.marks.mapIndexed { i, m -> if (i == now.index) now.label else m }
          }
        PageMarks.draw(native, shown, pageW, pageH)
        native.restore()
      }
    }
  }
}

private fun line(points: List<MarkPoint>, color: Int, size: Float, tool: EditTool): Draft =
  Draft.Mark(PageMark.Line(points, color, size, highlighter = tool == EditTool.MARKER))

/** The box between two corners, never thinner than a line of small print. */
private fun area(a: MarkPoint, b: MarkPoint, aspect: Float): RectF {
  val least = 0.02f
  val midY = (a.y + b.y) / 2
  val midX = (a.x + b.x) / 2
  val halfH = max(abs(a.y - b.y) / 2, least / aspect / 2)
  val halfW = max(abs(a.x - b.x) / 2, least / 2)
  return RectF(
    (midX - halfW).coerceIn(0f, 1f),
    (midY - halfH).coerceIn(0f, 1f),
    (midX + halfW).coerceIn(0f, 1f),
    (midY + halfH).coerceIn(0f, 1f),
  )
}

/** Whether the finger at [at] is on [mark], with some room around small print. */
private fun under(mark: PageMark, at: MarkPoint, aspect: Float): Boolean {
  if (mark !is PageMark.Label) return false
  val box = PageMarks.bounds(mark, aspect)
  val room = 0.02f
  return at.x in box.left - room..box.right + room && at.y in box.top - room / aspect..box.bottom + room / aspect
}

@Composable
private fun InkDot(ink: Ink, selected: Boolean, onClick: () -> Unit) {
  val name = stringResource(ink.label)
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.size(48.dp).clickable(onClick = onClick).semantics {
        contentDescription = name
        this.selected = selected
        role = Role.RadioButton
      },
  ) {
    Box(
      Modifier.size(34.dp)
        .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
        .padding(if (selected) 6.dp else 4.dp)
        .background(ink.color, CircleShape)
    )
  }
}

@Composable
private fun SizeDot(index: Int, selected: Boolean, onClick: () -> Unit) {
  val name = stringResource(listOf(R.string.size_thin, R.string.size_medium, R.string.size_thick)[index])
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.size(48.dp).clickable(onClick = onClick).semantics {
        contentDescription = name
        this.selected = selected
        role = Role.RadioButton
      },
  ) {
    Box(
      Modifier.size((8 + index * 7).dp)
        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
    )
  }
}

@Composable
private fun TextDialog(initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
  var text by rememberSaveable { mutableStateOf(initial) }
  val focus = remember { FocusRequester() }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.write_text)) },
    text = {
      Column {
        OutlinedTextField(
          value = text,
          onValueChange = { text = it.take(300) },
          maxLines = 5,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
          modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("label_text"),
        )
        Spacer(Modifier.height(8.dp))
        Text(
          stringResource(R.string.write_text_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      LaunchedEffect(Unit) { focus.requestFocus() }
    },
    confirmButton = {
      TextButton(onClick = { onDone(text.trim()) }, enabled = text.isNotBlank() || initial.isNotEmpty()) { Text(stringResource(R.string.done)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

/** A made-up page for previews and store screenshots. */
internal fun samplePage(): android.graphics.Bitmap {
  val bitmap = android.graphics.Bitmap.createBitmap(850, 1100, android.graphics.Bitmap.Config.ARGB_8888)
  val canvas = android.graphics.Canvas(bitmap)
  canvas.drawColor(android.graphics.Color.WHITE)
  val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f }
  listOf("CONTRATO DE ARRENDAMIENTO", "", "Arrendatario: Juan Pérez López", "CURP: PELJ850101HDFRPN09", "Renta mensual: $8,500.00", "Depósito: $8,500.00")
    .forEachIndexed { i, line -> canvas.drawText(line, 90f, 140f + i * 62f, paint) }
  return bitmap
}

@Preview(widthDp = 400, heightDp = 820)
@Composable
private fun EditPreview() {
  val page = samplePage()
  PlainScanTheme {
    EditScreen(
      state =
        EditState(
          page = page,
          marks =
            listOf(
              PageMark.Line(listOf(MarkPoint(0.1f, 0.342f), MarkPoint(0.55f, 0.342f)), 0xFFFFE94A.toInt(), 0.045f, true),
              PageMark.Cover(RectF(0.2f, 0.268f, 0.62f, 0.302f)),
              PageMark.Label("Pagado 15 dic", MarkPoint(0.5f, 0.52f), 0.045f, 0xFF1B3FCC.toInt()),
            ),
          canUndo = true,
        ),
      snackbarHostState = remember { SnackbarHostState() },
      onAdd = {},
      onReplace = { _, _ -> },
      onUndo = {},
      onSave = {},
      onBack = {},
      initialTool = EditTool.COVER,
    )
  }
}
