package app.plainscan.ui.document

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ScanDocument
import app.plainscan.ui.common.ConfirmDeleteDialog
import app.plainscan.ui.common.PageImage
import app.plainscan.ui.common.RenameDialog
import app.plainscan.ui.common.documentSummary
import app.plainscan.ui.library.sampleDocuments
import app.plainscan.ui.theme.PlainScanTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(
  doc: ScanDocument,
  busy: Boolean,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onSharePdf: () -> Unit,
  onShareImages: () -> Unit,
  onText: () -> Unit,
  onAddPages: () -> Unit,
  onSave: () -> Unit,
  onPrint: () -> Unit,
  onRename: (String) -> Unit,
  onDelete: () -> Unit,
  onOpenPage: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  var menuOpen by remember { mutableStateOf(false) }
  var renaming by rememberSaveable { mutableStateOf(false) }
  var deleting by rememberSaveable { mutableStateOf(false) }

  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
          }
        },
        title = {
          Column(Modifier.clickable { renaming = true }) {
            Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
              documentSummary(doc),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        actions = {
          IconButton(onClick = { renaming = true }) {
            Icon(painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.rename))
          }
          Box {
            IconButton(onClick = { menuOpen = true }) {
              Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.more))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
              MenuItem(R.string.add_pages, R.drawable.ic_add_page) {
                menuOpen = false
                onAddPages()
              }
              MenuItem(R.string.share_images, R.drawable.ic_image) {
                menuOpen = false
                onShareImages()
              }
              MenuItem(R.string.save_to_device, R.drawable.ic_download) {
                menuOpen = false
                onSave()
              }
              MenuItem(R.string.print, R.drawable.ic_print) {
                menuOpen = false
                onPrint()
              }
              HorizontalDivider()
              MenuItem(R.string.delete, R.drawable.ic_delete) {
                menuOpen = false
                deleting = true
              }
            }
          }
        },
      )
    },
    bottomBar = {
      Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
          modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          FilledTonalButton(onClick = onText, modifier = Modifier.height(56.dp)) {
            Icon(painterResource(R.drawable.ic_text), contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.text))
          }
          Button(
            onClick = onSharePdf,
            enabled = !busy,
            modifier = Modifier.weight(1f).height(56.dp),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
          ) {
            if (busy) {
              CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            } else {
              Icon(painterResource(R.drawable.ic_share), contentDescription = null)
            }
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.share_pdf), style = MaterialTheme.typography.titleMedium)
          }
        }
      }
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    LazyVerticalGrid(
      columns = GridCells.Adaptive(minSize = 150.dp),
      contentPadding = PaddingValues(16.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      modifier = Modifier.padding(padding).fillMaxSize(),
    ) {
      itemsIndexed(doc.pages, key = { _, page -> page }) { index, page ->
        PageTile(doc = doc, page = page, number = index + 1, onClick = { onOpenPage(index) }, modifier = Modifier.animateItem())
      }
      item(key = "add") { AddPageTile(onClick = onAddPages) }
    }
  }

  if (renaming) RenameDialog(currentName = doc.name, onDismiss = { renaming = false }, onRename = onRename)
  if (deleting) {
    ConfirmDeleteDialog(
      title = stringResource(R.string.delete_doc_title),
      body = stringResource(R.string.delete_doc_body, doc.name),
      onDismiss = { deleting = false },
      onConfirm = onDelete,
    )
  }
}

@Composable
private fun MenuItem(label: Int, icon: Int, onClick: () -> Unit) {
  DropdownMenuItem(
    text = { Text(stringResource(label)) },
    leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
    onClick = onClick,
  )
}

private val TileShape = RoundedCornerShape(12.dp)

@Composable
private fun PageTile(doc: ScanDocument, page: String, number: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Surface(
      shape = TileShape,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth().aspectRatio(0.75f).clip(TileShape).clickable(onClick = onClick),
    ) {
      PageImage(
        file = doc.pageFile(page),
        maxSide = 600,
        contentDescription = stringResource(R.string.page_number, number),
        modifier = Modifier.fillMaxSize().padding(6.dp),
      )
    }
    Text(
      number.toString(),
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(top = 6.dp),
    )
  }
}

@Composable
private fun AddPageTile(onClick: () -> Unit) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .aspectRatio(0.75f)
          .clip(TileShape)
          .border(BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline), TileShape)
          .clickable(onClick = onClick),
      contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
          painterResource(R.drawable.ic_add),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(36.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.add_pages), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
      }
    }
    Text(" ", style = MaterialTheme.typography.labelLarge, color = Color.Transparent, modifier = Modifier.padding(top = 6.dp))
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun DocumentPreview() {
  PlainScanTheme {
    DocumentScreen(
      doc = sampleDocuments().first().copy(pages = List(3) { "p$it.jpg" }),
      busy = false,
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onSharePdf = {},
      onShareImages = {},
      onText = {},
      onAddPages = {},
      onSave = {},
      onPrint = {},
      onRename = {},
      onDelete = {},
      onOpenPage = {},
    )
  }
}
