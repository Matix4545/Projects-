package app.plainscan.ui.merge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ScanDocument
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.PageImage
import app.plainscan.ui.common.ProtectedPicture
import app.plainscan.ui.common.documentSummary
import app.plainscan.ui.common.sheet
import app.plainscan.ui.library.sampleDocuments
import app.plainscan.ui.theme.PlainScanTheme

/** Picks the documents to join into one, in the order they are tapped. */
@Composable
fun MergeScreen(documents: List<ScanDocument>, busy: Boolean, onBack: () -> Unit, onMerge: (List<String>) -> Unit, modifier: Modifier = Modifier) {
  var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
  val chosen = picked.filter { id -> documents.any { it.id == id } }
  val pages = documents.filter { it.id in chosen }.sumOf { it.pageCount }
  Scaffold(
    modifier = modifier,
    topBar = { InkTopBar(stringResource(R.string.merge_title), onBack, subtitle = stringResource(R.string.merge_help), busy = busy) },
    bottomBar = {
      BottomPanel {
        MainButton(
          text = if (chosen.size < 2) stringResource(R.string.merge_pick) else pluralStringResource(R.plurals.merge_action, pages, chosen.size, pages),
          icon = R.drawable.ic_merge,
          onClick = { onMerge(chosen) },
          enabled = chosen.size >= 2,
          busy = busy,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
  ) { padding ->
    LazyColumn(
      contentPadding =
        PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 14.dp, bottom = padding.calculateBottomPadding() + 14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      items(documents, key = { it.id }) { doc ->
        val position = chosen.indexOf(doc.id) + 1
        val on = position > 0
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.fillMaxWidth()
              .clip(MaterialTheme.shapes.large)
              .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
              .toggleable(value = on, role = Role.Checkbox) { picked = if (on) chosen - doc.id else chosen + doc.id }
              .padding(10.dp),
        ) {
          val picture = Modifier.size(width = 50.dp, height = 62.dp).sheet(corner = 7.dp, fold = 13.dp)
          if (doc.protected) {
            ProtectedPicture(iconSize = 26.dp, picture)
          } else {
            PageImage(
              doc.firstPage,
              maxSide = 320,
              contentDescription = null,
              contentScale = ContentScale.Crop,
              alignment = Alignment.TopCenter,
              modifier = picture,
            )
          }
          Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(doc.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(documentSummary(doc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier.size(32.dp)
                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(10.dp)),
          ) {
            if (on) Text(position.toString(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimary)
          }
        }
      }
    }
  }
}

@Preview(widthDp = 400, heightDp = 760)
@Composable
private fun MergePreview() = PlainScanTheme { MergeScreen(sampleDocuments(), busy = false, onBack = {}, onMerge = {}) }
