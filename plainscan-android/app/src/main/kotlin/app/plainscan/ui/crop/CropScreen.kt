package app.plainscan.ui.crop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.PageOutline
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.LightTable
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.TableTool
import app.plainscan.ui.edit.samplePage
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint
import kotlin.math.min
import kotlin.math.roundToInt

private val CORNERS = listOf(R.string.corner_top_left, R.string.corner_top_right, R.string.corner_bottom_right, R.string.corner_bottom_left)

/** Placing the four corners of the sheet on the photo it was taken in. */
@Composable
fun CropScreen(
  state: CropState,
  snackbarHostState: SnackbarHostState,
  onMoveCorner: (corner: Int, x: Float, y: Float) -> Unit,
  onAuto: () -> Unit,
  onWhole: () -> Unit,
  onNext: () -> Unit,
  onSave: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LightTable {
    Scaffold(
      modifier = modifier,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        val title =
          when (state.subject) {
            CropSubject.PAGE -> R.string.crop_title
            CropSubject.CARD_FRONT -> R.string.crop_card_front
            CropSubject.CARD_BACK -> R.string.crop_card_back
          }
        InkTopBar(stringResource(title), onBack = onBack, busy = state.finding || state.saving)
      },
      bottomBar = {
        BottomPanel {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              stringResource(if (state.notFound) R.string.crop_not_found else R.string.crop_help),
              style = MaterialTheme.typography.bodyMedium,
              color = if (state.notFound) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
              // The same height with either text, so the photo above never moves.
              minLines = 2,
              modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              val ready = state.photo != null && !state.finding && !state.saving
              TableTool(R.drawable.ic_scan, stringResource(R.string.crop_auto), onAuto, Modifier.weight(1f), enabled = ready)
              TableTool(R.drawable.ic_image, stringResource(R.string.crop_whole), onWhole, Modifier.weight(1f), enabled = ready)
            }
            MainButton(
              stringResource(if (state.more) R.string.crop_next_side else R.string.save_page),
              onClick = if (state.more) onNext else onSave,
              icon = if (state.more) R.drawable.ic_chevron_right else R.drawable.ic_check,
              enabled = state.photo != null && !state.finding,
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
          state.photo != null -> Photo(state, onMoveCorner)
        }
      }
    }
  }
}

/** The photo with the outline over it. A finger near a corner takes hold of it, without covering it. */
@Composable
private fun Photo(state: CropState, onMoveCorner: (Int, Float, Float) -> Unit) {
  val bitmap = state.photo ?: return
  val image = remember(bitmap) { bitmap.asImageBitmap() }
  val outline by rememberUpdatedState(state.outline)
  val locked by rememberUpdatedState(state.saving || state.finding)
  val move by rememberUpdatedState(onMoveCorner)
  var held by remember { mutableStateOf<Int?>(null) }

  BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val margin = with(density) { 24.dp.toPx() }
    val reach = with(density) { 64.dp.toPx() }
    val scale = min((constraints.maxWidth - margin * 2) / bitmap.width, (constraints.maxHeight - margin * 2) / bitmap.height).coerceAtLeast(0.001f)
    val photo by
      rememberUpdatedState(
        Rect(
          Offset((constraints.maxWidth - bitmap.width * scale) / 2, (constraints.maxHeight - bitmap.height * scale) / 2),
          Size(bitmap.width * scale, bitmap.height * scale),
        )
      )
    fun corner(i: Int) = Offset(photo.left + outline.x(i) * photo.width, photo.top + outline.y(i) * photo.height)
    val label = stringResource(R.string.crop_photo)

    Canvas(
      Modifier.fillMaxSize()
        .testTag("crop_photo")
        .semantics { contentDescription = label }
        .pointerInput(bitmap) {
          awaitEachGesture {
            val down = awaitFirstDown()
            val nearest = (0 until 4).minBy { (corner(it) - down.position).getDistance() }
            if (locked || (corner(nearest) - down.position).getDistance() > reach) return@awaitEachGesture
            down.consume()
            held = nearest
            // The corner moves as far as the finger does, from wherever the finger took hold.
            var at = corner(nearest)
            drag(down.id) { change ->
              at += change.position - change.previousPosition
              change.consume()
              move(nearest, (at.x - photo.left) / photo.width, (at.y - photo.top) / photo.height)
            }
            held = null
          }
        }
    ) {
      drawImage(image, dstOffset = photo.topLeft.round(), dstSize = photo.size.round())
      val sheet = outline.path(photo)
      val around =
        Path().apply {
          addRect(photo)
          addPath(sheet)
          fillType = PathFillType.EvenOdd
        }
      drawPath(around, Tint.InkDeep.copy(alpha = 0.62f))
      drawPath(sheet, Tint.Light, style = Stroke(2.5.dp.toPx()))
      for (i in 0 until 4) {
        drawCircle(Tint.InkDeep, 13.dp.toPx(), corner(i))
        drawCircle(if (held == i) Tint.Marigold else Tint.Light, 10.dp.toPx(), corner(i))
        drawCircle(Tint.InkDeep, 3.dp.toPx(), corner(i))
      }
      held?.let { loupe(image, photo, sheet, corner(it)) }
    }
    // One stop per corner for screen readers, which can't drag: actions move it a little at a time.
    for (i in 0 until 4) {
      val name = stringResource(CORNERS[i])
      val up = stringResource(R.string.corner_up)
      val down = stringResource(R.string.corner_down)
      val left = stringResource(R.string.corner_left)
      val right = stringResource(R.string.corner_right)
      Box(
        Modifier.offset { (corner(i) - Offset(24.dp.toPx(), 24.dp.toPx())).round() }
          .size(48.dp)
          .semantics {
            contentDescription = name
            fun by(label: String, dx: Float, dy: Float) =
              CustomAccessibilityAction(label) {
                if (!locked) move(i, outline.x(i) + dx, outline.y(i) + dy)
                !locked
              }
            customActions = listOf(by(up, 0f, -STEP), by(down, 0f, STEP), by(left, -STEP, 0f), by(right, STEP, 0f))
          }
          .focusable()
      )
    }
  }
}

/** What is under the corner being moved, larger, on the side of the screen the finger isn't. */
private fun DrawScope.loupe(image: ImageBitmap, photo: Rect, sheet: Path, corner: Offset) {
  val radius = 58.dp.toPx()
  val gap = 12.dp.toPx()
  val centre = Offset(if (corner.x < size.width / 2) size.width - radius - gap else radius + gap, radius + gap)
  val zoom = 2.6f
  val lens = Path().apply { addOval(Rect(centre, radius)) }
  clipPath(lens) {
    drawRect(Tint.InkDeep)
    drawContext.transform.translate(centre.x - corner.x * zoom, centre.y - corner.y * zoom)
    drawContext.transform.scale(zoom, zoom, Offset.Zero)
    drawImage(image, dstOffset = photo.topLeft.round(), dstSize = photo.size.round())
    drawPath(sheet, Tint.Light, style = Stroke(1.dp.toPx()))
  }
  drawCircle(Tint.Marigold, radius, centre, style = Stroke(3.dp.toPx()))
  drawCircle(Color.White, 3.dp.toPx(), centre, style = Stroke(1.5.dp.toPx()))
}

/** The outline as it lies on the photo, with its curved sides. */
private fun PageOutline.path(photo: Rect): Path =
  Path().apply {
    for (side in 0 until 4) {
      for (step in 0 until SIDE_STEPS) {
        val (x, y) = along(side, step / SIDE_STEPS.toFloat(), photo.width, photo.height)
        if (side == 0 && step == 0) moveTo(photo.left + x, photo.top + y) else lineTo(photo.left + x, photo.top + y)
      }
    }
    close()
  }

private fun Offset.round() = IntOffset(x.roundToInt(), y.roundToInt())

private fun Size.round() = IntSize(width.roundToInt(), height.roundToInt())

/** How far one accessibility action moves a corner, as a share of the photo. */
private const val STEP = 0.01f
private const val SIDE_STEPS = 24

@Preview(widthDp = 400, heightDp = 820, locale = "es-rMX")
@Composable
private fun CropPreview() {
  PlainScanTheme {
    CropScreen(
      state = CropState(photo = samplePage(), outline = PageOutline(floatArrayOf(0.1f, 0.08f, 0.9f, 0.05f, 0.95f, 0.93f, 0.06f, 0.96f))),
      snackbarHostState = remember { SnackbarHostState() },
      onMoveCorner = { _, _, _ -> },
      onAuto = {},
      onWhole = {},
      onNext = {},
      onSave = {},
      onBack = {},
    )
  }
}
