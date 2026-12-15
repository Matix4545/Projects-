package app.plainscan.ui.pages

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ScanDocument
import app.plainscan.ui.common.ConfirmDeleteDialog
import app.plainscan.ui.common.PageImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageViewerScreen(
  doc: ScanDocument,
  initialPage: Int,
  onBack: () -> Unit,
  onRotate: (String) -> Unit,
  onMove: (String, Int) -> Unit,
  onDelete: (String) -> Unit,
  onSign: (String) -> Unit,
  onEnhance: (String) -> Unit,
  snackbarHostState: SnackbarHostState? = null,
  modifier: Modifier = Modifier,
) {
  val pager = rememberPagerState(initialPage = initialPage.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))) { doc.pageCount }
  // After a page is moved, keep showing it at its new position.
  var follow by rememberSaveable { mutableStateOf<String?>(null) }
  var deleting by rememberSaveable { mutableStateOf<String?>(null) }
  LaunchedEffect(doc.pages, follow) {
    val target = follow ?: return@LaunchedEffect
    val index = doc.pages.indexOf(target)
    if (index >= 0) pager.scrollToPage(index)
    follow = null
  }
  val current = pager.currentPage.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
  val currentPage = doc.pages.getOrNull(current)

  Scaffold(
    modifier = modifier,
    snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
          }
        },
        title = { Text(stringResource(R.string.page_of, current + 1, doc.pageCount)) },
      )
    },
    bottomBar = {
      Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
          Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
          val page = currentPage
          ToolButton(R.drawable.ic_enhance, R.string.enhance, enabled = page != null) { page?.let(onEnhance) }
          ToolButton(R.drawable.ic_signature, R.string.sign, enabled = page != null) { page?.let(onSign) }
          ToolButton(R.drawable.ic_rotate, R.string.rotate, enabled = page != null) { page?.let(onRotate) }
          ToolButton(R.drawable.ic_chevron_left, R.string.move_earlier, enabled = page != null && current > 0) {
            page?.let {
              follow = it
              onMove(it, -1)
            }
          }
          ToolButton(R.drawable.ic_chevron_right, R.string.move_later, enabled = page != null && current < doc.pageCount - 1) {
            page?.let {
              follow = it
              onMove(it, 1)
            }
          }
          ToolButton(R.drawable.ic_delete, R.string.delete, enabled = page != null) { deleting = page }
        }
      }
    },
  ) { padding ->
    HorizontalPager(
      state = pager,
      key = { doc.pages.getOrNull(it) ?: it },
      beyondViewportPageCount = 1,
      modifier = Modifier.padding(padding).fillMaxSize(),
    ) { index ->
      val page = doc.pages.getOrNull(index)
      if (page != null) {
        ZoomablePage { PageImage(doc.pageFile(page), maxSide = 2400, contentDescription = stringResource(R.string.page_number, index + 1), modifier = Modifier.fillMaxSize().padding(12.dp)) }
      }
    }
  }

  deleting?.let { page ->
    ConfirmDeleteDialog(
      title = stringResource(R.string.delete_page_title),
      body = if (doc.pageCount <= 1) stringResource(R.string.delete_last_page_body) else null,
      onDismiss = { deleting = null },
      onConfirm = { onDelete(page) },
    )
  }
}

@Composable
private fun ToolButton(icon: Int, label: Int, enabled: Boolean, onClick: () -> Unit) {
  // Six tools share the bar, so they keep their padding small.
  TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(painterResource(icon), contentDescription = null)
      Text(stringResource(label), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
  }
}

/**
 * Pinch to zoom, drag to look around while zoomed, double-tap to zoom in or out. When not
 * zoomed, one-finger swipes are left to the pager so pages can be flipped.
 */
@Composable
private fun ZoomablePage(content: @Composable () -> Unit) {
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }
  var size by remember { mutableStateOf(IntSize.Zero) }

  fun clamp(o: Offset, s: Float): Offset {
    val maxX = (size.width * (s - 1)) / 2
    val maxY = (size.height * (s - 1)) / 2
    return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
  }

  val state = rememberTransformableState { _, zoom, pan, _ ->
    val next = (scale * zoom).coerceIn(1f, 5f)
    offset = clamp(offset + pan, next)
    scale = next
  }
  Box(
    Modifier.fillMaxSize()
      .onSizeChanged { size = it }
      .pointerInput(Unit) {
        detectTapGestures(
          onDoubleTap = { tap ->
            if (scale > 1f) {
              scale = 1f
              offset = Offset.Zero
            } else {
              val next = 2.5f
              val center = Offset(size.width / 2f, size.height / 2f)
              offset = clamp((center - tap) * (next - 1), next)
              scale = next
            }
          }
        )
      }
      .transformable(state, canPan = { scale > 1f })
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
        translationX = offset.x
        translationY = offset.y
      },
    contentAlignment = Alignment.Center,
  ) {
    content()
  }
}
