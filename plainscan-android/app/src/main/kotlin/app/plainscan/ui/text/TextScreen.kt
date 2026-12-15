package app.plainscan.ui.text

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ScanDocument
import app.plainscan.ocr.DataFinder
import app.plainscan.ui.library.sampleDocuments
import app.plainscan.ui.theme.PlainScanTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextScreen(
  doc: ScanDocument,
  working: Boolean,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onCopy: () -> Unit,
  onShare: () -> Unit,
  onReadText: () -> Unit,
  onCopyValue: (label: String, value: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val hasText = doc.fullText.isNotEmpty()
  val found = remember(doc.fullText) { DataFinder.find(doc.fullText) }
  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
          }
        },
        title = { Text(stringResource(R.string.text_title)) },
        actions = {
          IconButton(onClick = onCopy, enabled = hasText) {
            Icon(painterResource(R.drawable.ic_copy), contentDescription = stringResource(R.string.copy))
          }
          IconButton(onClick = onShare, enabled = hasText) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.share))
          }
        },
      )
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    LazyColumn(
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
      modifier = Modifier.padding(padding).fillMaxSize(),
    ) {
      if (found.isNotEmpty()) item(key = "found") { FoundData(found, onCopyValue) }
      itemsIndexed(doc.pages, key = { _, page -> page }) { index, page ->
        val text = doc.pageText[page]
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = MaterialTheme.shapes.large,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(Modifier.padding(16.dp)) {
            Text(
              stringResource(R.string.page_number, index + 1),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.size(8.dp))
            when {
              text == null && working -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.reading_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              text == null -> Column {
                Text(stringResource(R.string.text_not_read), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = onReadText, modifier = Modifier.padding(top = 8.dp)) {
                  Text(stringResource(R.string.read_text))
                }
              }
              text.isBlank() ->
                Text(
                  stringResource(R.string.no_text_on_page),
                  fontStyle = FontStyle.Italic,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              else -> SelectionContainer { Text(text.trim(), style = MaterialTheme.typography.bodyLarge) }
            }
          }
        }
      }
    }
  }
}

/** CURP, RFC, CLABE… read off the pages, each copied with one tap. */
@Composable
private fun FoundData(found: List<DataFinder.Found>, onCopy: (String, String) -> Unit) {
  Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(vertical = 12.dp)) {
      Text(
        stringResource(R.string.found_data),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.padding(horizontal = 16.dp),
      )
      Text(
        stringResource(R.string.found_data_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.padding(horizontal = 16.dp),
      )
      for (item in found) {
        val label = stringResource(item.kind.label)
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth().clickable { onCopy(label, item.value) }.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
          Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
              item.value,
              style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
          Icon(
            painterResource(R.drawable.ic_copy),
            contentDescription = stringResource(R.string.copy),
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
          )
        }
      }
    }
  }
}

private val DataFinder.Kind.label: Int
  get() =
    when (this) {
      DataFinder.Kind.CURP -> R.string.data_curp
      DataFinder.Kind.RFC -> R.string.data_rfc
      DataFinder.Kind.CLABE -> R.string.data_clabe
      DataFinder.Kind.NSS -> R.string.data_nss
      DataFinder.Kind.CLAVE_ELECTOR -> R.string.data_clave_elector
    }

@Preview(showBackground = true, widthDp = 400, heightDp = 700)
@Composable
private fun TextPreview() {
  val doc =
    sampleDocuments()[1].let {
      it.copy(
        pages = it.pages + "p1.jpg",
        pageText = it.pageText + ("p0.jpg" to "CURP HEGG560427MVZRRL04\nRFC CFE370814QI0\nCLABE 032 180 000118359719"),
      )
    }
  PlainScanTheme {
    TextScreen(
      doc,
      working = true,
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onCopy = {},
      onShare = {},
      onReadText = {},
      onCopyValue = { _, _ -> },
    )
  }
}
