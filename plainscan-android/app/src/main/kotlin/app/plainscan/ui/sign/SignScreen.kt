package app.plainscan.ui.sign

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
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
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ink colours offered for signing. Mexican offices often ask for blue. */
private val INKS = listOf(0xFF1A1A1A.toInt(), 0xFF1A3DA8.toInt())

/**
 * Places a signature on one page: pick or draw a signature, drag it into place, pinch to size
 * it, then burn it into the page.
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
  // Where the signature sits: its centre and width as fractions of the page.
  var centerX by rememberSaveable { mutableFloatStateOf(0.5f) }
  var centerY by rememberSaveable { mutableFloatStateOf(0.82f) }
  var widthFraction by rememberSaveable { mutableFloatStateOf(0.36f) }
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
          Spacer(Modifier.height(12.dp))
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
                val sig = signature ?: return@MainButton
                val file = selected ?: return@MainButton
                // The page is pageAspect times taller than wide, so a height fraction is smaller.
                val heightFraction = widthFraction * sig.height / sig.width / pageAspect
                onApply(
                  file,
                  RectF(centerX - widthFraction / 2, centerY - heightFraction / 2, centerX + widthFraction / 2, centerY + heightFraction / 2),
                  INKS[ink],
                )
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
            .pointerInput(pageWpx, pageHpx) {
              detectTransformGestures { _, pan, zoom, _ ->
                widthFraction = (widthFraction * zoom).coerceIn(0.08f, 0.95f)
                centerX = (centerX + pan.x / pageWpx).coerceIn(0f, 1f)
                centerY = (centerY + pan.y / pageHpx).coerceIn(0f, 1f)
              }
            }
        ) {
          PageImage(pageFile, maxSide = 2000, contentDescription = null, modifier = Modifier.fillMaxSize())
          signature?.let { sig ->
            val w = pageW * widthFraction
            val h = w * sig.height / sig.width
            val x = pageW * centerX - w / 2
            val y = pageH * centerY - h / 2
            Image(
              bitmap = remember(sig) { sig.asImageBitmap() },
              contentDescription = null,
              colorFilter = ColorFilter.tint(Color(INKS[ink]), BlendMode.SrcIn),
              modifier =
                Modifier.offset { with(density) { IntOffset(x.dp.roundToPx(), y.dp.roundToPx()) } }
                  .size(w.dp, h.dp)
                  .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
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
