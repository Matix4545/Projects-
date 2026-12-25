package app.plainscan.ui.sign

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.plainscan.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A white pad to sign on with a finger. [onDone] gets the signature, cropped, on a transparent background. */
@Composable
fun SignaturePadDialog(onDismiss: () -> Unit, onDone: (Bitmap) -> Unit) {
  val strokes = remember { mutableStateListOf<List<Offset>>() }
  val current = remember { mutableStateListOf<Offset>() }
  var size by remember { mutableStateOf(IntSize.Zero) }
  val strokePx = with(LocalDensity.current) { 3.dp.toPx() }
  val ink = Color(0xFF1A1A1A)

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
      Column(Modifier.padding(20.dp)) {
        Text(stringResource(R.string.signature_pad_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        Box(
          Modifier.fillMaxWidth()
            .height(220.dp)
            .background(Color.White, RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .onSizeChanged { size = it }
            .testTag("signature_pad")
            .pointerInput(Unit) {
              detectDragGestures(
                onDragStart = {
                  current.clear()
                  current.add(it)
                },
                onDrag = { change, _ -> current.add(change.position) },
                onDragEnd = {
                  strokes.add(current.toList())
                  current.clear()
                },
                onDragCancel = { current.clear() },
              )
            }
            .pointerInput(Unit) { detectTapGestures { strokes.add(listOf(it, it + Offset(0.5f, 0.5f))) } }
        ) {
          if (strokes.isEmpty() && current.isEmpty()) {
            Text(
              stringResource(R.string.signature_pad_hint),
              color = Color(0xFF9E9E9E),
              modifier = Modifier.align(Alignment.Center),
            )
          }
          Canvas(Modifier.matchParentSize()) {
            // The line to sign on.
            val y = this.size.height * 0.75f
            drawLine(Color(0xFFBDBDBD), Offset(24f, y), Offset(this.size.width - 24f, y), strokeWidth = 2f)
            val style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            for (stroke in strokes + listOf(current.toList())) {
              if (stroke.isEmpty()) continue
              drawPath(smoothPath(stroke), ink, style = style)
            }
          }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          TextButton(onClick = { strokes.clear() }, enabled = strokes.isNotEmpty()) { Text(stringResource(R.string.clear)) }
          Spacer(Modifier.weight(1f))
          TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
          Button(
            onClick = { renderSignature(strokes, size, strokePx)?.let(onDone) },
            enabled = strokes.isNotEmpty(),
          ) {
            Text(stringResource(R.string.done))
          }
        }
      }
    }
  }
}

/** Joins the touch points with gentle curves, so the line looks like ink rather than a polygon. */
private fun smoothPath(points: List<Offset>): Path {
  val path = Path()
  path.moveTo(points[0].x, points[0].y)
  if (points.size == 1) {
    path.lineTo(points[0].x + 0.5f, points[0].y + 0.5f)
    return path
  }
  for (i in 1 until points.size) {
    val prev = points[i - 1]
    val mid = Offset((prev.x + points[i].x) / 2, (prev.y + points[i].y) / 2)
    path.quadraticTo(prev.x, prev.y, mid.x, mid.y)
  }
  path.lineTo(points.last().x, points.last().y)
  return path
}

/**
 * Draws [strokes] into a bitmap at twice the pad's resolution (so it stays sharp on a printed
 * page), then crops it to the ink plus a small margin. Returns null when there is no ink.
 */
internal fun renderSignature(strokes: List<List<Offset>>, size: IntSize, strokePx: Float): Bitmap? {
  val points = strokes.flatten()
  if (points.isEmpty() || size.width <= 0 || size.height <= 0) return null
  val scale = 2f
  val margin = strokePx * 2
  val left = max(0f, points.minOf { it.x } - margin)
  val top = max(0f, points.minOf { it.y } - margin)
  val right = min(size.width.toFloat(), points.maxOf { it.x } + margin)
  val bottom = min(size.height.toFloat(), points.maxOf { it.y } + margin)
  val width = ((right - left) * scale).roundToInt().coerceAtLeast(1)
  val height = ((bottom - top) * scale).roundToInt().coerceAtLeast(1)
  val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  val canvas = android.graphics.Canvas(bitmap)
  canvas.scale(scale, scale)
  canvas.translate(-left, -top)
  val paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = strokePx
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
      color = android.graphics.Color.BLACK
    }
  for (stroke in strokes) {
    if (stroke.isEmpty()) continue
    canvas.drawPath(smoothPath(stroke).asAndroidPath(), paint)
  }
  return bitmap
}
