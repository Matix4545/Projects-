package app.plainscan.ui.text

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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ScanDocument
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
  modifier: Modifier = Modifier,
) {
  val hasText = doc.fullText.isNotEmpty()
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

@Preview(showBackground = true, widthDp = 400, heightDp = 700)
@Composable
private fun TextPreview() {
  val doc = sampleDocuments()[1].let { it.copy(pages = it.pages + "p1.jpg") }
  PlainScanTheme {
    TextScreen(doc, working = true, remember { SnackbarHostState() }, onBack = {}, onCopy = {}, onShare = {}, onReadText = {})
  }
}
