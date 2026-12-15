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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ExportSize
import app.plainscan.data.IdCard
import app.plainscan.data.IdCardSheet
import app.plainscan.data.ScanDocument
import app.plainscan.ui.common.ConfirmDeleteDialog
import app.plainscan.ui.common.PageImage
import app.plainscan.ui.common.RenameDialog
import app.plainscan.ui.common.documentSummary
import app.plainscan.ui.common.nameSuggestions
import app.plainscan.ui.common.formatSize
import app.plainscan.ui.library.sampleDocuments
import app.plainscan.ui.theme.PlainScanTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(
  doc: ScanDocument,
  busy: Boolean,
  exportSize: ExportSize,
  hasWhatsApp: Boolean,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onSend: () -> Unit,
  onShare: () -> Unit,
  onExportSizeChange: (ExportSize) -> Unit,
  onShareImages: () -> Unit,
  onShareWord: () -> Unit,
  onText: () -> Unit,
  onAddPages: () -> Unit,
  onSave: () -> Unit,
  onPrint: () -> Unit,
  onRename: (String) -> Unit,
  onDelete: () -> Unit,
  onOpenPage: (Int) -> Unit,
  onWatermarkChange: (String?) -> Unit,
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
          IconButton(onClick = onText) {
            Icon(painterResource(R.drawable.ic_text), contentDescription = stringResource(R.string.text))
          }
          Box {
            IconButton(onClick = { menuOpen = true }) {
              Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.more))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
              MenuItem(R.string.rename, R.drawable.ic_edit) {
                menuOpen = false
                renaming = true
              }
              MenuItem(R.string.add_pages, R.drawable.ic_add_page) {
                menuOpen = false
                onAddPages()
              }
              HorizontalDivider()
              MenuItem(R.string.share_word, R.drawable.ic_word) {
                menuOpen = false
                onShareWord()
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
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
          doc.activeIdCard?.let { card -> WatermarkRow(card, onWatermarkChange) }
          SizePicker(doc, exportSize, onExportSizeChange)
          Spacer(Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (hasWhatsApp) {
              FilledTonalIconButton(onClick = onShare, enabled = !busy, modifier = Modifier.size(56.dp)) {
                Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.share))
              }
            }
            Button(
              onClick = if (hasWhatsApp) onSend else onShare,
              enabled = !busy,
              modifier = Modifier.weight(1f).height(56.dp).testTag("send"),
              contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            ) {
              val compressing = busy && exportSize.limitBytes?.let { doc.size > it } == true
              if (busy) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
              } else {
                Icon(painterResource(if (hasWhatsApp) R.drawable.ic_send else R.drawable.ic_share), contentDescription = null)
              }
              Spacer(Modifier.width(10.dp))
              Text(
                stringResource(
                  when {
                    compressing -> R.string.compressing
                    hasWhatsApp -> R.string.send_whatsapp
                    else -> R.string.share_pdf
                  }
                ),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
              )
            }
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

  if (renaming) {
    RenameDialog(
      currentName = doc.name,
      suggestions = nameSuggestions(doc),
      onDismiss = { renaming = false },
      onRename = onRename,
    )
  }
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
private fun WatermarkRow(card: IdCard, onChange: (String?) -> Unit) {
  // Laying the page out again takes a moment; show the new state straight away.
  var on by remember(card.watermark) { mutableStateOf(card.watermark != null) }
  var editing by rememberSaveable { mutableStateOf(false) }
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      Modifier.fillMaxWidth()
        .padding(bottom = 6.dp)
        .toggleable(value = on, role = Role.Switch) {
          on = it
          onChange(if (it) IdCardSheet.DEFAULT_WATERMARK else null)
        },
  ) {
    Icon(painterResource(R.drawable.ic_watermark), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.width(12.dp))
    Text(stringResource(R.string.watermark), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
    if (on && card.watermark != null) {
      IconButton(onClick = { editing = true }) {
        Icon(painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.watermark_edit))
      }
    }
    Switch(checked = on, onCheckedChange = null)
  }
  if (editing) {
    WatermarkTextDialog(
      current = card.watermark ?: IdCardSheet.DEFAULT_WATERMARK,
      onDismiss = { editing = false },
      onSave = {
        editing = false
        onChange(it)
      },
    )
  }
}

@Composable
private fun WatermarkTextDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
  var text by rememberSaveable { mutableStateOf(current) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.watermark_text)) },
    text = {
      OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(60) },
        singleLine = true,
        supportingText = { Text(stringResource(R.string.watermark_text_hint)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
      )
    },
    confirmButton = { TextButton(onClick = { onSave(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

@Composable
private fun SizePicker(doc: ScanDocument, selected: ExportSize, onChange: (ExportSize) -> Unit) {
  var open by remember { mutableStateOf(false) }
  Box {
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 8.dp)) {
      Text(
        when (selected) {
          ExportSize.ORIGINAL -> stringResource(R.string.size_button_original, formatSize(doc.size))
          ExportSize.PORTAL -> stringResource(R.string.size_button_portal)
          ExportSize.CHAT -> stringResource(R.string.size_button_chat)
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Icon(painterResource(R.drawable.ic_arrow_drop_down), contentDescription = stringResource(R.string.pdf_size))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
      for (size in ExportSize.entries) {
        DropdownMenuItem(
          text = {
            Column(Modifier.padding(vertical = 4.dp)) {
              Text(
                stringResource(
                  when (size) {
                    ExportSize.ORIGINAL -> R.string.size_original
                    ExportSize.PORTAL -> R.string.size_portal
                    ExportSize.CHAT -> R.string.size_chat
                  }
                ),
                style = MaterialTheme.typography.bodyLarge,
              )
              Text(
                when (size) {
                  ExportSize.ORIGINAL -> stringResource(R.string.size_original_body, formatSize(doc.size))
                  ExportSize.PORTAL -> stringResource(R.string.size_portal_body)
                  ExportSize.CHAT -> stringResource(R.string.size_chat_body)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          },
          trailingIcon = {
            if (size == selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          },
          onClick = {
            open = false
            onChange(size)
          },
        )
      }
    }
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

@Composable
private fun PreviewScreen(doc: ScanDocument, exportSize: ExportSize, hasWhatsApp: Boolean) {
  PlainScanTheme {
    DocumentScreen(
      doc = doc,
      busy = false,
      exportSize = exportSize,
      hasWhatsApp = hasWhatsApp,
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onSend = {},
      onShare = {},
      onExportSizeChange = {},
      onShareImages = {},
      onShareWord = {},
      onText = {},
      onAddPages = {},
      onSave = {},
      onPrint = {},
      onRename = {},
      onDelete = {},
      onOpenPage = {},
      onWatermarkChange = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun DocumentPreview() {
  PreviewScreen(sampleDocuments().first().copy(pages = List(3) { "p$it.jpg" }, size = 3_400_000), ExportSize.PORTAL, hasWhatsApp = true)
}

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun IdCardDocumentPreview() {
  val doc = sampleDocuments()[2]
  PreviewScreen(
    doc.copy(pages = listOf("sheet.jpg"), idCard = IdCard("f.jpg", "b.jpg", "sheet.jpg", IdCardSheet.DEFAULT_WATERMARK, a4 = false), size = 420_000),
    ExportSize.ORIGINAL,
    hasWhatsApp = false,
  )
}
