package app.plainscan.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.ProTag
import app.plainscan.ui.common.SectionTitle
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint

/** One entry on the Tools screen; [pro] when it needs a subscription this person doesn't have. */
data class Tool(val icon: Int, val title: Int, val body: Int, val pro: Boolean = false, val onClick: () -> Unit)

/** A titled group of tools. */
data class ToolSection(val title: Int, val tools: List<Tool>)

@Composable
fun ToolsScreen(sections: List<ToolSection>, onBack: () -> Unit, modifier: Modifier = Modifier) {
  Scaffold(modifier = modifier, topBar = { InkTopBar(stringResource(R.string.tools), onBack) }) { padding ->
    LazyColumn(
      contentPadding =
        PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 20.dp, bottom = padding.calculateBottomPadding() + 24.dp),
      verticalArrangement = Arrangement.spacedBy(24.dp),
      modifier = Modifier.fillMaxSize().testTag("tools_list"),
    ) {
      items(sections, key = { it.title }) { section ->
        Column {
          SectionTitle(stringResource(section.title), Modifier.padding(bottom = 10.dp))
          Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
            Column {
              section.tools.forEachIndexed { i, tool ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 70.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ToolRow(tool)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ToolRow(tool: Tool) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.fillMaxWidth().clickable(onClick = tool.onClick).padding(horizontal = 14.dp, vertical = 13.dp),
  ) {
    Box(Modifier.size(42.dp).background(Tint.Ink, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
      Icon(painterResource(tool.icon), contentDescription = null, tint = Tint.Light, modifier = Modifier.size(22.dp))
    }
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(tool.title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
        if (tool.pro) ProTag(Modifier.padding(start = 8.dp))
      }
      Text(
        stringResource(tool.body),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp),
      )
    }
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun ToolsPreview() {
  PlainScanTheme {
    ToolsScreen(
      sections =
        listOf(
          ToolSection(
            R.string.tools_documents,
            listOf(
              Tool(R.drawable.ic_id_card, R.string.id_card_tool, R.string.id_card_tool_body, pro = true) {},
              Tool(R.drawable.ic_passport, R.string.passport_tool, R.string.passport_tool_body, pro = true) {},
            ),
          ),
          ToolSection(R.string.tools_scan, listOf(Tool(R.drawable.ic_batch, R.string.batch_scan, R.string.batch_scan_body) {})),
        ),
      onBack = {},
    )
  }
}
