package app.plainscan.ui.document

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.DocKind
import app.plainscan.data.ExportSize
import app.plainscan.data.IdCard
import app.plainscan.data.Paper
import app.plainscan.data.ScanDocument
import app.plainscan.ocr.Recognizer
import app.plainscan.ui.common.BarIcon
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.ConfirmDeleteDialog
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.PageImage
import app.plainscan.ui.common.Pill
import app.plainscan.ui.common.ProTag
import app.plainscan.ui.common.RenameDialog
import app.plainscan.ui.common.SheetShape
import app.plainscan.ui.common.SideButton
import app.plainscan.ui.common.TableTool
import app.plainscan.ui.common.documentSummary
import app.plainscan.ui.common.formatSize
import app.plainscan.ui.common.imageAspect
import app.plainscan.ui.common.nameSuggestions
import app.plainscan.ui.common.pressFeedback
import app.plainscan.ui.common.sheet
import app.plainscan.ui.library.sampleDocuments
import app.plainscan.ui.theme.PlainScanTheme

@Composable
fun DocumentScreen(
  doc: ScanDocument,
  busy: Boolean,
  pro: Boolean,
  exportSize: ExportSize,
  hasWhatsApp: Boolean,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onSend: () -> Unit,
  onShare: () -> Unit,
  onExportSizeChange: (ExportSize) -> Unit,
  onShareImages: () -> Unit,
  onShareWord: () -> Unit,
  onStatement: () -> Unit,
  onContact: () -> Unit,
  onText: () -> Unit,
  onAddPages: () -> Unit,
  onSave: () -> Unit,
  onPrint: () -> Unit,
  onRename: (String) -> Unit,
  onDelete: () -> Unit,
  onOpenPage: (Int) -> Unit,
  onWatermarkChange: (String?) -> Unit,
  modifier: Modifier = Modifier,
  onExpense: () -> Unit = {},
  /** Puts the ID in this document at real size on one page, and the other way round. */
  onIdCard: () -> Unit = {},
  onUndoIdCard: () -> Unit = {},
  /** Whether this receipt has been written down as an expense. */
  inExpenses: Boolean = false,
  /** Whether to ask about protecting it, if it is the kind of paper to keep from other eyes. */
  askToProtect: Boolean = false,
  onProtect: () -> Unit = {},
  onDeclineProtection: () -> Unit = {},
  onUnprotect: () -> Unit = {},
) {
  var menuOpen by remember { mutableStateOf(false) }
  var renaming by rememberSaveable { mutableStateOf(false) }
  var deleting by rememberSaveable { mutableStateOf(false) }
  var unprotecting by rememberSaveable { mutableStateOf(false) }
  val kind = remember(doc) { DocKind.of(doc) }
  val paper = remember(doc) { Paper.named(doc.name) ?: Recognizer.paper(doc) }
  val isCard = paper == Paper.BUSINESS_CARD && doc.idCard == null && doc.pageCount <= Recognizer.PAGES
  val isId = remember(doc.pages, paper) { fitsOnOnePage(doc, paper) }

  Scaffold(
    modifier = modifier,
    topBar = {
      InkTopBar(
        title = doc.title,
        subtitle = documentSummary(doc).let { if (doc.protected) stringResource(R.string.protected_mark) + " · " + it else it },
        onBack = onBack,
        busy = busy,
        onTitleClick = { renaming = true },
      ) {
        Box {
          BarIcon(R.drawable.ic_more_vert, stringResource(R.string.more), { menuOpen = true })
          DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            MenuItem(R.string.rename, R.drawable.ic_edit) {
              menuOpen = false
              renaming = true
            }
            MenuItem(R.string.add_pages, R.drawable.ic_add_page) {
              menuOpen = false
              onAddPages()
            }
            if (doc.activeIdCard != null) {
              MenuItem(R.string.id_card_undo, R.drawable.ic_undo) {
                menuOpen = false
                onUndoIdCard()
              }
            }
            if (doc.protected) {
              MenuItem(R.string.unprotect, R.drawable.ic_protect) {
                menuOpen = false
                unprotecting = true
              }
            } else {
              MenuItem(R.string.protect, R.drawable.ic_protect, pro = !pro) {
                menuOpen = false
                onProtect()
              }
            }
            MenuItem(R.string.delete, R.drawable.ic_delete) {
              menuOpen = false
              deleting = true
            }
          }
        }
      }
    },
    bottomBar = {
      BottomPanel {
        doc.activeIdCard?.let { card -> WatermarkRow(card, onWatermarkChange) }
        SizePicker(doc, exportSize, pro, onExportSizeChange)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
          if (hasWhatsApp) SideButton(R.drawable.ic_share, stringResource(R.string.share), onShare, enabled = !busy)
          val compressing = busy && exportSize.limitBytes?.let { doc.size > it } == true
          MainButton(
            text =
              stringResource(
                when {
                  compressing -> R.string.compressing
                  hasWhatsApp -> R.string.send_whatsapp
                  else -> R.string.share_pdf
                }
              ),
            icon = if (hasWhatsApp) R.drawable.ic_send else R.drawable.ic_share,
            busy = busy,
            onClick = if (hasWhatsApp) onSend else onShare,
            modifier = Modifier.weight(1f).testTag("send"),
          )
        }
      }
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    LazyVerticalGrid(
      columns = GridCells.Adaptive(minSize = 134.dp),
      contentPadding =
        PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 14.dp, bottom = padding.calculateBottomPadding() + 16.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      item(key = "actions", span = { GridItemSpan(maxLineSpan) }) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
          FlowRow(Modifier.fillMaxWidth()) {
            val one = Modifier.weight(1f)
            Action(R.drawable.ic_download, R.string.save, onSave, one, enabled = !busy)
            Action(R.drawable.ic_text, R.string.text, onText, one, pro = !pro)
            Action(R.drawable.ic_excel, R.string.excel, onStatement, one, pro = !pro)
            Action(R.drawable.ic_word, R.string.word, onShareWord, one, pro = !pro, enabled = !busy)
            Action(R.drawable.ic_image, R.string.jpg, onShareImages, one, pro = !pro, enabled = !busy)
            Action(R.drawable.ic_print, R.string.print, onPrint, one, enabled = !busy)
          }
          if (askToProtect && kind.delicate && !doc.protected && !doc.askedToProtect) ProtectQuestion(pro, onProtect, onDeclineProtection)
          if (kind == DocKind.BANK) {
            Suggestion(R.drawable.ic_bank, R.string.statement_banner, R.string.statement_banner_body, onStatement, pro = !pro)
          } else if (isCard) {
            Suggestion(R.drawable.ic_contact, R.string.contact_banner, R.string.contact_banner_body, onContact, pro = !pro)
          } else if (isId) {
            Suggestion(R.drawable.ic_id_card, R.string.id_card_banner, R.string.id_card_banner_body, onIdCard, pro = !pro)
          } else if (inExpenses) {
            Suggestion(R.drawable.ic_receipt, R.string.expense_banner_done, null, onExpense)
          } else if (kind == DocKind.BILL) {
            Suggestion(R.drawable.ic_receipt, R.string.expense_banner, R.string.expense_banner_body, onExpense, pro = !pro)
          }
        }
      }
      itemsIndexed(doc.pages, key = { _, page -> page }) { index, page ->
        PageTile(doc, page, index + 1, onClick = { onOpenPage(index) }, modifier = Modifier.animateItem())
      }
      item(key = "add") { AddPageTile(onClick = onAddPages) }
    }
  }

  if (renaming) {
    RenameDialog(currentName = doc.name, suggestions = nameSuggestions(doc), onDismiss = { renaming = false }, onRename = onRename)
  }
  if (deleting) {
    ConfirmDeleteDialog(
      title = stringResource(R.string.delete_doc_title),
      body = stringResource(R.string.delete_doc_body, doc.title),
      onDismiss = { deleting = false },
      onConfirm = onDelete,
    )
  }
  if (unprotecting) {
    AlertDialog(
      onDismissRequest = { unprotecting = false },
      title = { Text(stringResource(R.string.unprotect_title)) },
      text = { Text(stringResource(R.string.unprotect_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            unprotecting = false
            onUnprotect()
          }
        ) {
          Text(stringResource(R.string.unprotect))
        }
      },
      dismissButton = { TextButton(onClick = { unprotecting = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

/** Asked once about each paper worth keeping from other eyes. It waits for an answer without getting in the way. */
@Composable
private fun ProtectQuestion(pro: Boolean, onProtect: () -> Unit, onDecline: () -> Unit) {
  Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
    Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 2.dp)) {
      Row {
        Icon(painterResource(R.drawable.ic_protect), contentDescription = null, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.protect_ask), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
            if (!pro) ProTag(Modifier.padding(start = 8.dp))
          }
          Text(
            stringResource(R.string.protect_ask_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 1.dp),
          )
        }
      }
      FlowRow(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = onDecline) { Text(stringResource(R.string.not_now), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        TextButton(onClick = onProtect, modifier = Modifier.testTag("protect")) { Text(stringResource(R.string.protect)) }
      }
    }
  }
}

/** One thing to do with the whole document, always in sight instead of inside a menu. */
@Composable
private fun Action(icon: Int, label: Int, onClick: () -> Unit, modifier: Modifier = Modifier, pro: Boolean = false, enabled: Boolean = true) {
  TableTool(icon, stringResource(label), onClick, modifier.widthIn(min = 52.dp), enabled = enabled, pro = pro)
}

/** Whether the pages of [doc] are the sides of an ID that could go on one sheet at real size. */
private fun fitsOnOnePage(doc: ScanDocument, paper: Paper?): Boolean {
  if (paper !in setOf(Paper.ID_CARD, Paper.LICENSE, Paper.PROFESSIONAL_ID, Paper.PASSPORT)) return false
  if (doc.idCard != null || doc.pageCount > if (paper == Paper.PASSPORT) 1 else 2) return false
  return doc.pages.all { page ->
    val aspect = imageAspect(doc.pageFile(page))
    // Upright, a sheet with the photocopy of one is nearly as square as a card.
    if (aspect < 1) 1 / aspect in 1.25f..1.78f else paper != Paper.PASSPORT && aspect in 1.45f..1.78f
  }
}

/** The one thing worth doing with this document, knowing what it is. */
@Composable
private fun Suggestion(icon: Int, title: Int, body: Int?, onClick: () -> Unit, pro: Boolean = false) {
  val touch = remember { MutableInteractionSource() }
  Surface(
    onClick = onClick,
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    interactionSource = touch,
    modifier = Modifier.pressFeedback(touch),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
      Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(26.dp))
      Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(stringResource(title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
          if (pro) ProTag(Modifier.padding(start = 8.dp))
        }
        if (body != null) Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@Composable
private fun WatermarkRow(card: IdCard, onChange: (String?) -> Unit) {
  // Laying the page out again takes a moment; show the new state straight away.
  var on by remember(card.watermark) { mutableStateOf(card.watermark != null) }
  var editing by rememberSaveable { mutableStateOf(false) }
  val usual = stringResource(R.string.watermark_default)
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      Modifier.fillMaxWidth()
        .padding(bottom = 10.dp)
        .toggleable(value = on, role = Role.Switch) {
          on = it
          onChange(if (it) usual else null)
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
      current = card.watermark ?: usual,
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

/** How heavy the PDF may be, as three choices in plain sight, with what the picked one means. */
@Composable
private fun SizePicker(doc: ScanDocument, selected: ExportSize, pro: Boolean, onChange: (ExportSize) -> Unit) {
  Column {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
      for (size in ExportSize.entries) {
        Pill(
          text =
            stringResource(
              when (size) {
                ExportSize.ORIGINAL -> R.string.size_original
                ExportSize.PORTAL -> R.string.size_portal_short
                ExportSize.CHAT -> R.string.size_chat_short
              }
            ),
          selected = size == selected,
          onClick = { onChange(size) },
          trailing = if (!pro && size != ExportSize.ORIGINAL) ({ ProTag() }) else null,
        )
      }
    }
    Text(
      when (selected) {
        ExportSize.ORIGINAL -> stringResource(R.string.size_original_body, formatSize(doc.size))
        ExportSize.PORTAL -> stringResource(R.string.size_portal_body)
        ExportSize.CHAT -> stringResource(R.string.size_chat_body)
      },
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(top = 8.dp),
    )
  }
}

@Composable
private fun MenuItem(label: Int, icon: Int, pro: Boolean = false, onClick: () -> Unit) {
  DropdownMenuItem(
    text = { Text(stringResource(label)) },
    leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
    trailingIcon = if (pro) ({ ProTag() }) else null,
    onClick = onClick,
  )
}

private const val PAGE_ASPECT = 0.77f

@Composable
private fun PageTile(doc: ScanDocument, page: String, number: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val touch = remember { MutableInteractionSource() }
  Box(
    modifier
      .pressFeedback(touch)
      .fillMaxWidth()
      .aspectRatio(PAGE_ASPECT)
      .sheet()
      // Paper stays white in the dark, also around a page of another shape.
      .background(Color.White)
      .clickable(touch, LocalIndication.current, onClick = onClick)
  ) {
    PageImage(
      file = doc.pageFile(page),
      maxSide = 720,
      contentDescription = stringResource(R.string.page_number, number),
      contentScale = ContentScale.Fit,
      modifier = Modifier.fillMaxSize(),
    )
    // One page needs no number.
    if (doc.pageCount > 1) {
      Text(
        number.toString(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.inverseOnSurface,
        modifier =
          Modifier.align(Alignment.BottomStart)
            .padding(8.dp)
            .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(7.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
      )
    }
  }
}

@Composable
private fun AddPageTile(onClick: () -> Unit) {
  val shape = SheetShape(14.dp, 24.dp)
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier =
      Modifier.fillMaxWidth()
        .aspectRatio(PAGE_ASPECT)
        .heightIn(min = 120.dp)
        .border(1.5.dp, MaterialTheme.colorScheme.outline, shape)
        .clickable(onClick = onClick),
  ) {
    Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
    Text(
      stringResource(R.string.add_pages),
      color = MaterialTheme.colorScheme.primary,
      style = MaterialTheme.typography.labelLarge,
      modifier = Modifier.padding(top = 8.dp),
    )
  }
}

@Composable
private fun PreviewScreen(doc: ScanDocument, exportSize: ExportSize, hasWhatsApp: Boolean, pro: Boolean) {
  PlainScanTheme {
    DocumentScreen(
      doc = doc,
      busy = false,
      pro = pro,
      exportSize = exportSize,
      hasWhatsApp = hasWhatsApp,
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onSend = {},
      onShare = {},
      onExportSizeChange = {},
      onShareImages = {},
      onShareWord = {},
      onStatement = {},
      onContact = {},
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
  val doc = sampleDocuments().first().copy(name = "Estado_Cuenta_Nov2026", pages = List(3) { "p$it.jpg" }, size = 3_400_000)
  PreviewScreen(doc, ExportSize.PORTAL, hasWhatsApp = true, pro = true)
}

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun IdCardDocumentPreview() {
  val doc = sampleDocuments()[2]
  PreviewScreen(
    doc.copy(pages = listOf("sheet.jpg"), idCard = IdCard("f.jpg", "b.jpg", "sheet.jpg", "SOLO PARA TRÁMITE", a4 = false), size = 420_000),
    ExportSize.ORIGINAL,
    hasWhatsApp = false,
    pro = false,
  )
}
