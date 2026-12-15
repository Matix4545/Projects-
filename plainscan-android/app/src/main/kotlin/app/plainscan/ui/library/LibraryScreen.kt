package app.plainscan.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ScanDocument
import app.plainscan.ui.common.ConfirmDeleteDialog
import app.plainscan.ui.common.PageImage
import app.plainscan.ui.common.RenameDialog
import app.plainscan.ui.common.documentSummary
import app.plainscan.ui.common.nameSuggestions
import app.plainscan.ui.theme.PlainScanTheme
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
  documents: List<ScanDocument>?,
  query: String,
  onQueryChange: (String) -> Unit,
  saving: Boolean,
  snackbarHostState: SnackbarHostState,
  onScan: () -> Unit,
  onIdCard: () -> Unit,
  onTools: () -> Unit,
  onOpen: (ScanDocument) -> Unit,
  onShare: (ScanDocument) -> Unit,
  onRename: (ScanDocument, String) -> Unit,
  onDelete: (ScanDocument) -> Unit,
  onSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var searching by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
  var renameId by rememberSaveable { mutableStateOf<String?>(null) }
  var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
  val closeSearch = {
    searching = false
    onQueryChange("")
  }
  BackHandler(enabled = searching, onBack = closeSearch)

  val visible = documents?.filter { it.matches(query) }
  val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

  Scaffold(
    modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    topBar = {
      if (searching) {
        SearchBar(query = query, onQueryChange = onQueryChange, onClose = closeSearch)
      } else {
        TopAppBar(
          title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.SemiBold) },
          actions = {
            IconButton(onClick = { searching = true }) {
              Icon(painterResource(R.drawable.ic_search), contentDescription = stringResource(R.string.search))
            }
            IconButton(onClick = onTools) {
              Icon(painterResource(R.drawable.ic_tools), contentDescription = stringResource(R.string.tools))
            }
            IconButton(onClick = onSettings) {
              Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings))
            }
          },
          scrollBehavior = scrollBehavior,
        )
      }
    },
    floatingActionButton = {
      Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Front and back of an INE on one page: the paperwork people scan most in Mexico.
        ExtendedFloatingActionButton(
          onClick = onIdCard,
          containerColor = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.testTag("id_card"),
          icon = { Icon(painterResource(R.drawable.ic_id_card), contentDescription = null) },
          text = { Text(stringResource(R.string.id_card), style = MaterialTheme.typography.titleSmall) },
        )
        ExtendedFloatingActionButton(
          onClick = onScan,
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.testTag("scan"),
          icon = { Icon(painterResource(R.drawable.ic_scan), contentDescription = null) },
          text = { Text(stringResource(R.string.scan), style = MaterialTheme.typography.titleMedium) },
        )
      }
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    Column(Modifier.padding(padding).fillMaxSize()) {
      if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
      when {
        visible == null ->
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        documents.isEmpty() -> EmptyLibrary()
        visible.isEmpty() ->
          Text(
            stringResource(R.string.no_results, query),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(32.dp),
          )
        else ->
          LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 176.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(visible, key = { it.id }) { doc ->
              DocumentRow(
                doc = doc,
                snippet = doc.snippet(query),
                onOpen = { onOpen(doc) },
                onShare = { onShare(doc) },
                onRename = { renameId = doc.id },
                onDelete = { deleteId = doc.id },
                modifier = Modifier.animateItem(),
              )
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
      body = stringResource(R.string.delete_doc_body, doc.name),
      onDismiss = { deleteId = null },
      onConfirm = { onDelete(doc) },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit, onClose: () -> Unit) {
  val focus = remember { FocusRequester() }
  TopAppBar(
    navigationIcon = {
      IconButton(onClick = onClose) {
        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.close_search))
      }
    },
    title = {
      TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.search_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        colors =
          TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
          ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
      )
    },
    actions = {
      if (query.isNotEmpty()) {
        IconButton(onClick = { onQueryChange("") }) {
          Icon(painterResource(R.drawable.ic_close), contentDescription = null)
        }
      }
    },
  )
  LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun DocumentRow(
  doc: ScanDocument,
  snippet: String?,
  onOpen: () -> Unit,
  onShare: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var menuOpen by remember { mutableStateOf(false) }
  ListItem(
    onClick = onOpen,
    onLongClick = { menuOpen = true },
    onLongClickLabel = stringResource(R.string.more),
    modifier = modifier.fillMaxWidth(),
    shapes = ListItemDefaults.shapes(shape = RoundedCornerShape(16.dp)),
    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    leadingContent = {
      PageImage(
        file = doc.firstPage,
        maxSide = 320,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        modifier =
          Modifier.size(width = 52.dp, height = 68.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(6.dp)),
      )
    },
    supportingContent = {
      Column {
        Text(documentSummary(doc))
        if (snippet != null) {
          Text(
            snippet,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontStyle = FontStyle.Italic,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    },
    trailingContent = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onShare) {
          Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.share_pdf))
        }
        Box {
          IconButton(onClick = { menuOpen = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.more))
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
    },
  ) {
    Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
  }
}

@Composable
private fun EmptyLibrary() {
  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 40.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Box(
      Modifier.size(112.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        painterResource(R.drawable.ic_scan),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(52.dp),
      )
    }
    Spacer(Modifier.height(24.dp))
    Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(12.dp))
    Text(
      stringResource(R.string.empty_body),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(20.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        painterResource(R.drawable.ic_lock),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.size(16.dp),
      )
      Spacer(Modifier.width(6.dp))
      Text(
        stringResource(R.string.tagline),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.tertiary,
        textAlign = TextAlign.Center,
      )
    }
    Spacer(Modifier.height(160.dp))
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

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun LibraryPreview() {
  PlainScanTheme {
    LibraryScreen(
      documents = sampleDocuments(),
      query = "",
      onQueryChange = {},
      saving = false,
      snackbarHostState = remember { SnackbarHostState() },
      onScan = {},
      onIdCard = {},
      onTools = {},
      onOpen = {},
      onShare = {},
      onRename = { _, _ -> },
      onDelete = {},
      onSettings = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun LibrarySearchPreview() {
  PlainScanTheme {
    LibraryScreen(
      documents = sampleDocuments(),
      query = "pagar",
      onQueryChange = {},
      saving = false,
      snackbarHostState = remember { SnackbarHostState() },
      onScan = {},
      onIdCard = {},
      onTools = {},
      onOpen = {},
      onShare = {},
      onRename = { _, _ -> },
      onDelete = {},
      onSettings = {},
    )
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun EmptyLibraryPreview() {
  PlainScanTheme(darkTheme = true) {
    LibraryScreen(
      documents = emptyList(),
      query = "",
      onQueryChange = {},
      saving = false,
      snackbarHostState = remember { SnackbarHostState() },
      onScan = {},
      onIdCard = {},
      onTools = {},
      onOpen = {},
      onShare = {},
      onRename = { _, _ -> },
      onDelete = {},
      onSettings = {},
    )
  }
}
