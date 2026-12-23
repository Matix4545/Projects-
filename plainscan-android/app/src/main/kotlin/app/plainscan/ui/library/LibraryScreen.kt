package app.plainscan.ui.library

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import app.plainscan.R
import app.plainscan.ads.AdCard
import app.plainscan.data.DocKind
import app.plainscan.data.ScanDocument
import app.plainscan.pro.ProFeature
import app.plainscan.ui.common.BarIcon
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.ConfirmDeleteDialog
import app.plainscan.ui.common.InkSurface
import app.plainscan.ui.common.PageImage
import app.plainscan.ui.common.PaperArt
import app.plainscan.ui.common.Pill
import app.plainscan.ui.common.ProTag
import app.plainscan.ui.common.ProtectedPicture
import app.plainscan.ui.common.RenameDialog
import app.plainscan.ui.common.ScanButton
import app.plainscan.ui.common.ScanLine
import app.plainscan.ui.common.SectionTitle
import app.plainscan.ui.common.formatDate
import app.plainscan.ui.common.nameSuggestions
import app.plainscan.ui.common.pagesLabel
import app.plainscan.ui.common.pressFeedback
import app.plainscan.ui.common.sheet
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint
import java.io.File
import kotlinx.coroutines.flow.first

/** The errands people open the app for, one tap away on the home screen. */
enum class Errand(@param:DrawableRes val art: Int, @param:StringRes val title: Int, val feature: ProFeature, val tag: String) {
  ID_CARD(R.drawable.art_ine, R.string.errand_id_card, ProFeature.ID_CARD, "id_card"),
  PORTAL(R.drawable.art_portal, R.string.errand_portal, ProFeature.LIGHT_PDF, "portal"),
  STATEMENT(R.drawable.art_bank, R.string.errand_statement, ProFeature.STATEMENT, "statement"),
  EXPENSES(R.drawable.art_expenses, R.string.expense_tool, ProFeature.EXPENSES, "expense_control"),
}

@Composable
fun LibraryScreen(
  documents: List<ScanDocument>?,
  query: String,
  onQueryChange: (String) -> Unit,
  saving: Boolean,
  pro: Boolean,
  snackbarHostState: SnackbarHostState,
  onScan: () -> Unit,
  onErrand: (Errand) -> Unit,
  onTools: () -> Unit,
  onPro: () -> Unit,
  onOpen: (ScanDocument) -> Unit,
  onShare: (ScanDocument) -> Unit,
  onRename: (ScanDocument, String) -> Unit,
  onDelete: (ScanDocument) -> Unit,
  onSettings: () -> Unit,
  modifier: Modifier = Modifier,
  ad: AdCard? = null,
  /** What the app is busy with besides [saving] a scan, in words. */
  working: String? = null,
  /** How many documents to remind of that they have no copy, or 0. */
  withoutCopy: Int = 0,
  onSaveCopy: () -> Unit = {},
  onDismissCopy: () -> Unit = {},
  onRestoreCopy: () -> Unit = {},
  /** Goes on with something only the owner of a protected document may do, once they have shown to be there. */
  onOwner: (ScanDocument, () -> Unit) -> Unit = { _, then -> then() },
) {
  val busy = saving || working != null
  var searching by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
  var filter by rememberSaveable { mutableStateOf<DocKind?>(null) }
  var renameId by rememberSaveable { mutableStateOf<String?>(null) }
  var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
  val closeSearch = {
    searching = false
    onQueryChange("")
  }
  BackHandler(enabled = searching, onBack = closeSearch)

  val kinds = remember(documents) { documents.orEmpty().associate { it.id to DocKind.of(it) } }
  val present = remember(kinds) { DocKind.entries.filter { it in kinds.values } }
  // A filter whose last document is gone no longer applies.
  val active = filter?.takeIf { it in present && !searching }
  val visible = documents?.filter { (active == null || kinds[it.id] == active) && it.matches(query, inText = pro) }

  // The ad goes under the second row of documents: when the page opens it is out of sight, not
  // against the scan button, where it would be tapped by accident. And only in the plain list.
  val grid = rememberLazyGridState()
  val first = visible.orEmpty().take(2 * columns(LocalWindowInfo.current.containerDpSize.width))
  val placed = settled(ad, grid, below = visible.orEmpty().getOrNull(first.size)?.id)?.takeIf { !searching && active == null }

  Scaffold(
    modifier = modifier,
    topBar = {
      if (searching) {
        SearchBar(query, onQueryChange, closeSearch, busy = busy)
      } else {
        HomeBar(pro = pro, onSearch = { searching = true }, onSettings = onSettings, onPro = onPro)
      }
    },
    bottomBar = { if (!searching) ScanDock(if (saving) stringResource(R.string.saving_scan) else working, onScan) },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    LazyVerticalGrid(
      columns = GridCells.Adaptive(minSize = CARD_WIDTH),
      state = grid,
      contentPadding =
        PaddingValues(start = SIDE, end = SIDE, top = padding.calculateTopPadding() + (if (searching) 14.dp else 0.dp), bottom = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(GAP),
      verticalArrangement = Arrangement.spacedBy(GAP),
      // The list ends where the scan button's panel begins, so nothing, least of all the ad, sits
      // unseen behind it.
      modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()).testTag("library"),
    ) {
      val full: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
      if (!searching) {
        item(key = "errands", span = full) { Errands(pro = pro, busy = busy, onErrand = onErrand, onTools = onTools, modifier = Modifier.bleed(SIDE)) }
      }
      when {
        visible == null ->
          items(4, contentType = { "loading" }) { LoadingCard() }
        documents.isEmpty() -> item(key = "empty", span = full) { EmptyLibrary(onRestoreCopy.takeIf { !busy }) }
        else -> {
          if (!searching && withoutCopy > 0) {
            item(key = "copy", span = full) { CopyReminder(withoutCopy, onSaveCopy, onDismissCopy, Modifier.bleed(SIDE).animateItem()) }
          }
          if (!searching) {
            item(key = "heading", span = full) {
              Column {
                SectionTitle(stringResource(R.string.your_documents), Modifier.padding(top = 8.dp))
                if (present.size > 1 && documents.size > FILTERS_FROM) KindFilters(present, active, onChange = { filter = it }, modifier = Modifier.bleed(SIDE).padding(top = 12.dp))
              }
            }
          }
          if (visible.isEmpty()) {
            item(key = "none", span = full) { NoResults(query, pro = pro, onPro = onPro) }
          } else {
            fun cards(documents: List<ScanDocument>) =
              items(documents, key = { it.id }, contentType = { "document" }) { doc ->
                DocumentCard(
                  doc = doc,
                  snippet = if (pro) doc.snippet(query) else null,
                  onOpen = { onOpen(doc) },
                  onShare = { onShare(doc) },
                  onRename = { onOwner(doc) { renameId = doc.id } },
                  onDelete = { onOwner(doc) { deleteId = doc.id } },
                  modifier = Modifier.animateItem(),
                )
              }
            if (placed == null) {
              cards(visible)
            } else {
              cards(first)
              item(key = "ad", span = full, contentType = "ad") { placed.Content(Modifier.padding(vertical = 4.dp)) }
              cards(visible.drop(first.size))
            }
          }
        }
      }
    }
  }

  documents?.find { it.id == renameId }?.let { doc ->
    RenameDialog(
      currentName = doc.name,
      suggestions = nameSuggestions(doc),
      onDismiss = { renameId = null },
      onRename = { onRename(doc, it) },
    )
  }
  documents?.find { it.id == deleteId }?.let { doc ->
    ConfirmDeleteDialog(
      title = stringResource(R.string.delete_doc_title),
      body = stringResource(R.string.delete_doc_body, doc.title),
      onDismiss = { deleteId = null },
      onConfirm = { onDelete(doc) },
    )
  }
}

private val SIDE = 16.dp
private val GAP = 12.dp
private val CARD_WIDTH = 134.dp

/** Up to this many documents fit on one screen, and need no filters. */
private const val FILTERS_FROM = 4

/** How many documents fit side by side, by the same sum as [GridCells.Adaptive]. */
private fun columns(width: Dp): Int = ((width - SIDE * 2 + GAP) / (CARD_WIDTH + GAP)).toInt().coerceAtLeast(1)

/**
 * [ad], once it can take its place without moving anything: one that arrives late waits while the
 * document [below] its place is on the screen, so that nobody who reaches for a document taps it.
 */
@Composable
private fun settled(ad: AdCard?, grid: LazyGridState, below: String?): AdCard? {
  var placed by remember { mutableStateOf(ad) }
  val next by rememberUpdatedState(below)
  LaunchedEffect(ad) {
    if (ad != null && placed == null) snapshotFlow { grid.layoutInfo.visibleItemsInfo.none { it.key == next } }.first { it }
    placed = ad
  }
  return placed.takeIf { ad != null }
}

/** Lets an item reach the screen's edges, past the list's own [side] margins. */
private fun Modifier.bleed(side: Dp): Modifier = layout { measurable, constraints ->
  val extra = side.roundToPx()
  val placeable = measurable.measure(constraints.offset(horizontal = extra * 2))
  layout(placeable.width - extra * 2, placeable.height) { placeable.place(-extra, 0) }
}

@Composable
private fun HomeBar(pro: Boolean, onSearch: () -> Unit, onSettings: () -> Unit, onPro: () -> Unit) {
  InkSurface {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.statusBarsPadding().heightIn(min = 64.dp).padding(start = SIDE, end = 4.dp),
    ) {
      Text(
        buildAnnotatedString {
          append("Escanea")
          withStyle(SpanStyle(color = Tint.Light)) { append("YA") }
        },
        style = MaterialTheme.typography.headlineMedium,
        maxLines = 1,
        modifier = Modifier.semantics { heading() },
      )
      Spacer(Modifier.weight(1f))
      if (!pro) {
        Surface(onClick = onPro, color = Color.Transparent, contentColor = Tint.OnInk, shape = RoundedCornerShape(10.dp), modifier = Modifier.testTag("get_pro")) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 44.dp).padding(horizontal = 10.dp)) {
            Icon(painterResource(R.drawable.ic_star), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text(stringResource(R.string.get_pro), style = MaterialTheme.typography.labelLarge)
          }
        }
      }
      BarIcon(R.drawable.ic_search, stringResource(R.string.search), onSearch)
      BarIcon(R.drawable.ic_settings, stringResource(R.string.settings), onSettings)
    }
  }
}

@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit, onClose: () -> Unit, busy: Boolean) {
  val focus = remember { FocusRequester() }
  InkSurface {
    Column(Modifier.statusBarsPadding()) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 64.dp).padding(horizontal = 4.dp)) {
        BarIcon(R.drawable.ic_arrow_back, stringResource(R.string.close_search), onClose)
        BasicTextField(
          value = query,
          onValueChange = onQueryChange,
          singleLine = true,
          textStyle = MaterialTheme.typography.titleMedium.copy(color = Tint.OnInk),
          cursorBrush = SolidColor(Tint.Light),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          modifier = Modifier.weight(1f).padding(horizontal = 8.dp).focusRequester(focus),
          decorationBox = { field ->
            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
              if (query.isEmpty()) {
                Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.titleMedium, color = Tint.OnInkSoft, maxLines = 1)
              }
              field()
            }
          },
        )
        if (query.isNotEmpty()) BarIcon(R.drawable.ic_close, stringResource(R.string.clear), { onQueryChange("") })
      }
      ScanLine(busy = busy)
    }
  }
  LaunchedEffect(Unit) { focus.requestFocus() }
}

/** "What do you need to get done?": the errands that take more than a plain scan. */
@Composable
private fun Errands(pro: Boolean, busy: Boolean, onErrand: (Errand) -> Unit, onTools: () -> Unit, modifier: Modifier = Modifier) {
  InkSurface(modifier) {
    Column {
      Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = SIDE, end = 6.dp, top = 6.dp)) {
        Text(
          stringResource(R.string.home_question),
          style = MaterialTheme.typography.displaySmall,
          modifier = Modifier.weight(1f).padding(bottom = 10.dp).semantics { heading() },
        )
        TextButton(onClick = onTools, colors = ButtonDefaults.textButtonColors(contentColor = Tint.OnInk)) {
          Text(stringResource(R.string.see_all_tools))
        }
      }
      // The drawings have a margin of their own: this lines them up with the question.
      Column(Modifier.padding(start = SIDE - 11.dp, end = SIDE - 8.dp, top = 2.dp, bottom = 14.dp)) {
        for (pair in Errand.entries.chunked(2)) {
          Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            for (errand in pair) {
              ErrandTile(errand, showPro = !pro, onClick = { onErrand(errand) }, modifier = Modifier.weight(1f).fillMaxHeight())
            }
          }
        }
      }
      ScanLine(busy = busy)
    }
  }
}

@Composable
private fun ErrandTile(errand: Errand, showPro: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val touch = remember { MutableInteractionSource() }
  Surface(
    onClick = onClick,
    color = Color.Transparent,
    contentColor = Tint.OnInk,
    shape = RoundedCornerShape(16.dp),
    interactionSource = touch,
    modifier = modifier.pressFeedback(touch).testTag(errand.tag),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 76.dp).padding(horizontal = 8.dp)) {
      Image(painterResource(errand.art), contentDescription = null, modifier = Modifier.size(48.dp))
      Spacer(Modifier.width(12.dp))
      Column(Modifier.padding(vertical = 10.dp)) {
        Text(stringResource(errand.title), style = MaterialTheme.typography.titleSmall)
        if (showPro) ProTag(Modifier.padding(top = 2.dp))
      }
    }
  }
}

@Composable
private fun KindFilters(kinds: List<DocKind>, selected: DocKind?, onChange: (DocKind?) -> Unit, modifier: Modifier = Modifier) {
  Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = SIDE), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Pill(stringResource(R.string.kind_all), selected = selected == null, onClick = { onChange(null) })
    for (kind in kinds) {
      Pill(stringResource(kind.label), selected = kind == selected, onClick = { onChange(kind) })
    }
  }
}

@Composable
private fun DocumentCard(
  doc: ScanDocument,
  snippet: String?,
  onOpen: () -> Unit,
  onShare: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var menuOpen by remember { mutableStateOf(false) }
  val touch = remember { MutableInteractionSource() }
  Box(modifier.pressFeedback(touch)) {
    Column(
      Modifier.sheet()
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
        .combinedClickable(touch, LocalIndication.current, onClick = onOpen, onLongClick = { menuOpen = true }, onLongClickLabel = stringResource(R.string.more))
    ) {
      val picture = Modifier.fillMaxWidth().aspectRatio(1.22f)
      if (doc.protected) {
        ProtectedPicture(iconSize = 40.dp, picture)
      } else {
        PageImage(
          file = doc.firstPage,
          maxSide = 480,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          alignment = Alignment.TopCenter,
          modifier = picture,
        )
      }
      Column(Modifier.padding(start = 12.dp, top = 10.dp)) {
        Text(
          doc.title,
          style = MaterialTheme.typography.titleSmall,
          minLines = if (snippet == null) 2 else 1,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(end = 12.dp),
        )
        if (snippet != null) {
          Text(
            snippet,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            fontStyle = FontStyle.Italic,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp, end = 12.dp),
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
          Text(
            stringResource(R.string.card_summary, pagesLabel(doc.pageCount), formatDate(doc.createdAt)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            modifier = Modifier.weight(1f),
          )
          if (!doc.protected) {
            IconButton(onClick = onShare) {
              Icon(
                painterResource(R.drawable.ic_share),
                contentDescription = stringResource(R.string.share_pdf),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
      DropdownMenuItem(
        text = { Text(stringResource(R.string.rename)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
        onClick = {
          menuOpen = false
          onRename()
        },
      )
      DropdownMenuItem(
        text = { Text(stringResource(R.string.delete)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
        onClick = {
          menuOpen = false
          onDelete()
        },
      )
    }
  }
}

/** What a [DocumentCard] looks like until the documents are read. */
@Composable
private fun LoadingCard() {
  val grey = MaterialTheme.colorScheme.surfaceContainerHighest
  Column(Modifier.sheet().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
    Spacer(Modifier.fillMaxWidth().aspectRatio(1.22f))
    Column(Modifier.padding(horizontal = 12.dp).padding(top = 14.dp, bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Box(Modifier.fillMaxWidth(0.8f).height(12.dp).background(grey, RoundedCornerShape(6.dp)))
      Box(Modifier.fillMaxWidth(0.5f).height(10.dp).background(grey, RoundedCornerShape(5.dp)))
    }
  }
}

/** One line that says what would be lost with the phone, and goes away when it is told to. */
@Composable
private fun CopyReminder(count: Int, onSave: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
  Row(modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onSave).padding(start = SIDE, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(painterResource(R.drawable.ic_backup), contentDescription = null, modifier = Modifier.size(24.dp))
    Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 10.dp)) {
      Text(pluralStringResource(R.plurals.copy_reminder, count, count), style = MaterialTheme.typography.titleSmall)
      Text(
        stringResource(R.string.copy_reminder_body),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Text(stringResource(R.string.copy_save), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    IconButton(onClick = onDismiss) {
      Icon(
        painterResource(R.drawable.ic_close),
        contentDescription = stringResource(R.string.not_now),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
private fun ScanDock(working: String?, onScan: () -> Unit) {
  BottomPanel {
    if (working != null) {
      Text(
        working,
        style = MaterialTheme.typography.labelLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
      )
    }
    ScanButton(onClick = onScan, modifier = Modifier.fillMaxWidth().testTag("scan"))
  }
}

@Composable
private fun NoResults(query: String, pro: Boolean, onPro: () -> Unit) {
  Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(stringResource(R.string.no_results, query), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    if (!pro) {
      Text(
        stringResource(R.string.search_inside_pro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 8.dp),
      )
      TextButton(onClick = onPro) { Text(stringResource(R.string.see_pro)) }
    }
  }
}

@Composable
private fun EmptyLibrary(onRestoreCopy: (() -> Unit)?) {
  Column(modifier = Modifier.fillMaxWidth().padding(top = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    PaperArt()
    Spacer(Modifier.height(22.dp))
    SectionTitle(stringResource(R.string.empty_title), style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(8.dp))
    Text(
      stringResource(R.string.empty_body),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(horizontal = 20.dp),
    )
    Text(
      stringResource(R.string.tagline),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
    )
    if (onRestoreCopy != null) TextButton(onClick = onRestoreCopy) { Text(stringResource(R.string.copy_offer)) }
  }
}

// --- previews -----------------------------------------------------------------------------

internal fun sampleDocuments(): List<ScanDocument> {
  val day = 86_400_000L
  val now = 1_797_340_000_000L
  fun doc(id: String, name: String, pages: Int, age: Int, text: Map<String, String> = emptyMap()) =
    ScanDocument(
      id,
      name,
      now - age * day,
      now - age * day,
      List(pages) { "p$it.jpg" },
      text,
      File("/nonexistent/$id"),
      size = pages * 640_000L + 2_000,
    )
  return listOf(
    doc("1", "Contrato_Arrendamiento_Dic2026", 6, 0),
    doc("2", "Recibo_Luz_Dic2026", 1, 3, mapOf("p0.jpg" to "CFE Suministrador de Servicios Básicos TOTAL A PAGAR $384 Fecha límite de pago 20 DIC 2026")),
    doc("3", "INE_Nov2026", 1, 12),
    doc("4", "Constancia_SAT_Nov2026", 1, 30),
  )
}

@Composable
private fun PreviewLibrary(documents: List<ScanDocument>, query: String = "", pro: Boolean = false, dark: Boolean = false) {
  PlainScanTheme(darkTheme = dark) {
    LibraryScreen(
      documents = documents,
      query = query,
      onQueryChange = {},
      saving = false,
      pro = pro,
      snackbarHostState = remember { SnackbarHostState() },
      onScan = {},
      onErrand = {},
      onTools = {},
      onPro = {},
      onOpen = {},
      onShare = {},
      onRename = { _, _ -> },
      onDelete = {},
      onSettings = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 860)
@Composable
private fun LibraryPreview() = PreviewLibrary(sampleDocuments())

@Preview(showBackground = true, widthDp = 400, heightDp = 860)
@Composable
private fun LibrarySearchPreview() = PreviewLibrary(sampleDocuments(), query = "pagar", pro = true)

@Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun EmptyLibraryPreview() = PreviewLibrary(emptyList(), dark = true)
