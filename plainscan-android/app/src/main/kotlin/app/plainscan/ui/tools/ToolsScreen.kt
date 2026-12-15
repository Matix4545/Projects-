package app.plainscan.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.ui.theme.PlainScanTheme

/** One entry on the Tools screen. */
data class Tool(val icon: Int, val title: Int, val body: Int, val onClick: () -> Unit)

/** A titled group of tools. */
data class ToolSection(val title: Int, val tools: List<Tool>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(sections: List<ToolSection>, onBack: () -> Unit, modifier: Modifier = Modifier) {
  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
          }
        },
        title = { Text(stringResource(R.string.tools)) },
      )
    },
  ) { padding ->
    LazyColumn(
      contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(padding).fillMaxSize(),
    ) {
      for (section in sections) {
        item(key = "title-${section.title}") {
          Text(
            stringResource(section.title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 4.dp),
          )
        }
        for (tool in section.tools) {
          item(key = "tool-${tool.title}") { ToolRow(tool) }
        }
      }
    }
  }
}

@Composable
private fun ToolRow(tool: Tool) {
  ListItem(
    onClick = tool.onClick,
    modifier = Modifier.fillMaxWidth(),
    shapes = ListItemDefaults.shapes(shape = RoundedCornerShape(16.dp)),
    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    leadingContent = {
      Box(
        Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        Icon(painterResource(tool.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
      }
    },
    supportingContent = { Text(stringResource(tool.body)) },
  ) {
    Text(stringResource(tool.title), fontWeight = FontWeight.Medium)
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun ToolsPreview() {
  PlainScanTheme {
    ToolsScreen(
      sections =
        listOf(
          ToolSection(R.string.tools_documents, listOf(Tool(R.drawable.ic_id_card, R.string.id_card_tool, R.string.id_card_tool_body) {})),
          ToolSection(
            R.string.tools_scan,
            listOf(
              Tool(R.drawable.ic_batch, R.string.batch_scan, R.string.batch_scan_body) {},
              Tool(R.drawable.ic_split, R.string.split_scan, R.string.split_scan_body) {},
              Tool(R.drawable.ic_image, R.string.import_pictures, R.string.import_pictures_body) {},
              Tool(R.drawable.ic_camera, R.string.take_photo, R.string.take_photo_body) {},
            ),
          ),
        ),
      onBack = {},
    )
  }
}
