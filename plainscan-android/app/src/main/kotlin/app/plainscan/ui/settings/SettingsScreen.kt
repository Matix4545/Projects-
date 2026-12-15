package app.plainscan.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.ExportSize
import app.plainscan.data.Settings
import app.plainscan.pdf.PaperSize
import app.plainscan.ui.theme.PlainScanTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  settings: Settings,
  version: String,
  onChange: ((Settings) -> Settings) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
          }
        },
        title = { Text(stringResource(R.string.settings)) },
      )
    },
  ) { padding ->
    Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
      SectionTitle(R.string.settings_scanning)
      SwitchRow(R.string.setting_scan_on_start, R.string.setting_scan_on_start_body, settings.scanOnStart) { v ->
        onChange { it.copy(scanOnStart = v) }
      }
      SwitchRow(R.string.setting_gallery, R.string.setting_gallery_body, settings.galleryImport) { v ->
        onChange { it.copy(galleryImport = v) }
      }
      SwitchRow(R.string.setting_share_after, R.string.setting_share_after_body, settings.shareAfterScan) { v ->
        onChange { it.copy(shareAfterScan = v) }
      }
      SwitchRow(R.string.setting_auto_enhance, R.string.setting_auto_enhance_body, settings.autoEnhance) { v ->
        onChange { it.copy(autoEnhance = v) }
      }
      SwitchRow(R.string.setting_ocr, R.string.setting_ocr_body, settings.recognizeText) { v ->
        onChange { it.copy(recognizeText = v) }
      }

      SectionTitle(R.string.settings_sharing)
      Text(
        stringResource(R.string.setting_export_size),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
      )
      Text(
        stringResource(R.string.setting_export_size_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
      )
      val sizes =
        listOf(
          Triple(ExportSize.ORIGINAL, R.string.size_original, stringResource(R.string.size_original_setting)),
          Triple(ExportSize.PORTAL, R.string.size_portal, stringResource(R.string.size_portal_body)),
          Triple(ExportSize.CHAT, R.string.size_chat, stringResource(R.string.size_chat_body)),
        )
      for ((size, title, body) in sizes) {
        ListItem(
          modifier =
            Modifier.selectable(selected = settings.exportSize == size, role = Role.RadioButton) {
              onChange { it.copy(exportSize = size) }
            },
          leadingContent = { RadioButton(selected = settings.exportSize == size, onClick = null) },
          supportingContent = { Text(body) },
        ) {
          Text(stringResource(title))
        }
      }

      SectionTitle(R.string.settings_pdf)
      Text(
        stringResource(R.string.setting_paper),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      )
      val options = listOf(PaperSize.FIT to R.string.paper_fit, PaperSize.A4 to R.string.paper_a4, PaperSize.LETTER to R.string.paper_letter)
      SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        options.forEachIndexed { i, (size, label) ->
          SegmentedButton(
            selected = settings.paperSize == size,
            onClick = { onChange { it.copy(paperSize = size) } },
            shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
          ) {
            Text(stringResource(label), maxLines = 1)
          }
        }
      }

      SectionTitle(R.string.settings_about)
      Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
      ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
          Icon(
            painterResource(R.drawable.ic_lock),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(20.dp),
          )
          Spacer(Modifier.width(12.dp))
          Text(
            stringResource(R.string.about_privacy),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
          )
        }
      }
      Text(
        stringResource(R.string.about_version, version),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(16.dp),
      )
    }
  }
}

@Composable
private fun SectionTitle(title: Int) {
  Text(
    stringResource(title),
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
  )
}

@Composable
private fun SwitchRow(title: Int, body: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
  ListItem(
    modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    supportingContent = { Text(stringResource(body)) },
    trailingContent = { Switch(checked = checked, onCheckedChange = null) },
  ) {
    Text(stringResource(title))
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun SettingsPreview() {
  PlainScanTheme { SettingsScreen(Settings(), "1.2.0", onChange = {}, onBack = {}) }
}
