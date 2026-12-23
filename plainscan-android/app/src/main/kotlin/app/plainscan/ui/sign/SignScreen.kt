package app.plainscan.ui.sign

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ScanDocument
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.LightTable
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.PageImage
import app.plainscan.ui.common.imageAspect
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ink colours offered for signing. Mexican offices often ask for blue. */
private val INKS = listOf(0xFF1A1A1A.toInt(), 0xFF1A3DA8.toInt())

/** How much the smaller and larger buttons move the size slider. */
private const val SIZE_STEP = 0.05f

/**
 * Places a signature on one page: pick or draw a signature, drag it into place, size it with the
 * slider, its corner or two fingers, then burn it into the page.
 */
@Composable
fun SignScreen(
  doc: ScanDocument,
  page: String,
  signatures: List<File>,
  busy: Boolean,
  onBack: () -> Unit,
  onNewSignature: (Bitmap) -> Unit,
  onDeleteSignature: (File) -> Unit,
  onApply: (signature: File, box: RectF, color: Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedPath by rememberSaveable { mutableStateOf<String?>(null) }
  val selected = signatures.find { it.path == selectedPath } ?: signatures.firstOrNull()
  var drawing by rememberSaveable { mutableStateOf(false) }
  var ink by rememberSaveable { mutableIntStateOf(0) }
  var place by rememberSaveable(stateSaver = SignPlacement.Saver) { mutableStateOf(SignPlacement()) }
  // New signatures are saved first in the list: select the newest when one is added.
  var known by remember { mutableIntStateOf(signatures.size) }
  LaunchedEffect(signatures) {
    if (signatures.size > known) selectedPath = signatures.firstOrNull()?.path
    known = signatures.size
  }
  LaunchedEffect(Unit) { if (signatures.isEmpty()) drawing = true }

  val pageFile = doc.pageFile(page)
  val pageAspect = remember(pageFile) { imageAspect(pageFile) }
  val signature by
    produceState<Bitmap?>(null, selected) { value = selected?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(it.path) } } }
  val frame = signature?.let { SignFrame(it.height.toFloat() / it.width, pageAspect) }

  LightTable {
    Scaffold(
      modifier = modifier,
      topBar = {
        InkTopBar(
          title = stringResource(R.string.sign_title, doc.pages.indexOf(page) + 1),
          subtitle = stringResource(R.string.sign_help),
          onBack = onBack,
          busy = busy,
        )
      },
      bottomBar = {
        BottomPanel {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            items(signatures, key = { it.path }) { file ->
              SignatureThumb(
                file = file,
                number = signatures.indexOf(file) + 1,
                selected = file == selected,
                onClick = { selectedPath = file.path },
                onDelete = { onDeleteSignature(file) },
              )
            }
            item(key = "new") {
              OutlinedButton(onClick = { drawing = true }, shape = MaterialTheme.shapes.medium, modifier = Modifier.height(56.dp)) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.new_signature))
              }
            }
          }
          Spacer(Modifier.height(4.dp))
          SizeControl(
            value = frame?.sliderOf(place) ?: 0f,
            onChange = { value -> frame?.let { place = it.resize(place, value) } },
            enabled = frame != null && !busy,
          )
          Spacer(Modifier.height(4.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            INKS.forEachIndexed { i, color ->
              InkButton(
                color = Color(color),
                selected = ink == i,
                label = stringResource(if (i == 0) R.string.ink_black else R.string.ink_blue),
                onClick = { ink = i },
              )
              Spacer(Modifier.width(8.dp))
            }
            MainButton(
              text = stringResource(R.string.apply_signature),
              icon = R.drawable.ic_check,
              onClick = {
                val file = selected ?: return@MainButton
                val fitted = frame ?: return@MainButton
                onApply(file, fitted.box(fitted.fit(place)), INKS[ink])
              },
              enabled = signature != null,
              busy = busy,
              modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
          }
        }
      },
    ) { padding ->
      BoxWithConstraints(Modifier.padding(padding).fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        // The page, fitted to the space, with the signature drawn over it.
        val boxW = maxWidth.value
        val boxH = maxHeight.value
        val pageW = if (boxW * pageAspect <= boxH) boxW else boxH / pageAspect
        val pageH = pageW * pageAspect
        val density = LocalDensity.current
        val pageWpx = with(density) { pageW.dp.toPx() }
        val pageHpx = with(density) { pageH.dp.toPx() }
        Box(
          Modifier.size(pageW.dp, pageH.dp)
            .background(Color.White)
            .pointerInput(frame, pageWpx, pageHpx) {
              if (frame == null) return@pointerInput
              detectTransformGestures { _, pan, zoom, _ ->
                val from = frame.fit(place)
                place = frame.fit(SignPlacement(from.centerX + pan.x / pageWpx, from.centerY + pan.y / pageHpx, from.width * zoom))
              }
            }
        ) {
          PageImage(pageFile, maxSide = 2000, contentDescription = null, modifier = Modifier.fillMaxSize())
          val sig = signature
          if (sig != null && frame != null) {
            val box = frame.box(frame.fit(place))
            Image(
              bitmap = remember(sig) { sig.asImageBitmap() },
              contentDescription = stringResource(R.string.signature_n, signatures.indexOf(selected) + 1),
              contentScale = ContentScale.FillBounds,
              colorFilter = ColorFilter.tint(Color(INKS[ink]), BlendMode.SrcIn),
              modifier =
                Modifier.offset((pageW * box.left).dp, (pageH * box.top).dp)
                  .size((pageW * box.width()).dp, (pageH * box.height()).dp)
                  .border(1.dp, HANDLE.copy(alpha = 0.7f))
                  .testTag("signature_placed"),
            )
            // A little outside the corner, so that it doesn't hide a small signature.
            SizeHandle(
              Modifier.offset((pageW * box.right - 18).coerceAtMost(pageW - 14).dp, (pageH * box.bottom - 18).coerceAtMost(pageH - 14).dp)
                .pointerInput(frame, pageWpx, pageHpx) {
                  awaitEachGesture {
                    val down = awaitFirstDown()
                    // Consumed, so that the page doesn't take it for a move.
                    down.consume()
                    val from = place
                    var pulled = Offset.Zero
                    drag(down.id) { change ->
                      pulled += change.positionChange()
                      change.consume()
                      place = frame.pull(from, pulled.x / pageWpx, pulled.y / pageHpx)
                    }
                  }
                }
            )
          }
        }
      }
    }
  }

  if (drawing) {
    SignaturePadDialog(
      onDismiss = { drawing = false },
      onDone = {
        drawing = false
        onNewSignature(it)
      },
    )
  }
}

/** The colour of what can be grabbed over the paper, which is white whatever the theme. */
private val HANDLE = Color(0xFF33209A)

/** The corner to pull with one finger. */
@Composable
private fun SizeHandle(modifier: Modifier = Modifier) {
  Box(modifier.size(48.dp).testTag("signature_handle"), contentAlignment = Alignment.Center) {
    Surface(shape = CircleShape, color = HANDLE, contentColor = Color.White, border = BorderStroke(2.dp, Color.White), shadowElevation = 3.dp, modifier = Modifier.size(28.dp)) {
      Icon(painterResource(R.drawable.ic_resize), contentDescription = null, modifier = Modifier.padding(5.dp))
    }
  }
}

/** Smaller, a slider, larger. */
@Composable
private fun SizeControl(value: Float, onChange: (Float) -> Unit, enabled: Boolean) {
  val label = stringResource(R.string.signature_size)
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    IconButton(onClick = { onChange(value - SIZE_STEP) }, enabled = enabled && value > 0f) {
      Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.signature_smaller))
    }
    Slider(value = value, onValueChange = onChange, enabled = enabled, modifier = Modifier.weight(1f).testTag("signature_size").semantics { contentDescription = label })
    IconButton(onClick = { onChange(value + SIZE_STEP) }, enabled = enabled && value < 1f) {
      Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.signature_larger))
    }
  }
}

@Composable
private fun SignatureThumb(file: File, number: Int, selected: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
  val bitmap by produceState<Bitmap?>(null, file) { value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) } }
  val description = stringResource(R.string.signature_n, number)
  Row(verticalAlignment = Alignment.CenterVertically) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = Color.White,
      border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
      modifier =
        Modifier.size(width = 104.dp, height = 56.dp).clickable(onClick = onClick).semantics {
          contentDescription = description
        },
    ) {
      bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.padding(6.dp)) }
    }
    if (selected) {
      IconButton(onClick = onDelete) {
        Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.delete_signature))
      }
    }
  }
}

@Composable
private fun InkButton(color: Color, selected: Boolean, label: String, onClick: () -> Unit) {
  Box(
    Modifier.size(44.dp)
      .clickable(onClick = onClick)
      .semantics { contentDescription = label }
      .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
      .padding(6.dp)
      .background(color, CircleShape)
  )
}
