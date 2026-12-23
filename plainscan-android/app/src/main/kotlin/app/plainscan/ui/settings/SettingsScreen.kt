package app.plainscan.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.AppLanguage
import app.plainscan.data.ExportSize
import app.plainscan.data.Settings
import app.plainscan.pdf.PaperSize
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.Pill
import app.plainscan.ui.common.ProTag
import app.plainscan.ui.common.SectionTitle
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint

@Composable
fun SettingsScreen(
  settings: Settings,
  version: String,
  pro: Boolean,
  snackbarHostState: SnackbarHostState,
  onChange: ((Settings) -> Settings) -> Unit,
  onExportSizeChange: (ExportSize) -> Unit,
  onLockChange: (Boolean) -> Unit,
  onGalleryChange: (Boolean) -> Unit,
  onPro: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  /** Set where the law lets people change what they answered about their ad data. */
  onAdChoices: (() -> Unit)? = null,
) {
  Scaffold(
    modifier = modifier,
    topBar = { InkTopBar(stringResource(R.string.settings), onBack) },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    Column(
      Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
      ProCard(pro, onPro)

      LanguageGroup(settings.language) { language -> onChange { it.copy(language = language) } }

      Group(R.string.settings_scanning) {
        SwitchRow(R.string.setting_auto_crop, R.string.setting_auto_crop_body, settings.autoCrop) { v -> onChange { it.copy(autoCrop = v) } }
        Line()
        SwitchRow(R.string.setting_auto_enhance, R.string.setting_auto_enhance_body, settings.autoEnhance) { v ->
          onChange { it.copy(autoEnhance = v) }
        }
        Line()
        SwitchRow(R.string.setting_ocr, R.string.setting_ocr_body, settings.recognizeText) { v -> onChange { it.copy(recognizeText = v) } }
        Line()
        SwitchRow(
          R.string.setting_gallery,
          R.string.setting_gallery_body,
          checked = pro && settings.galleryImport,
          pro = !pro,
          onChange = onGalleryChange,
        )
        Line()
        SwitchRow(R.string.setting_scan_on_start, R.string.setting_scan_on_start_body, settings.scanOnStart) { v ->
          onChange { it.copy(scanOnStart = v) }
        }
      }

      Group(R.string.settings_security) {
        SwitchRow(R.string.setting_lock, R.string.setting_lock_body, settings.lock, pro = !pro, onChange = onLockChange)
      }

      Group(R.string.settings_sharing) {
        SwitchRow(R.string.setting_share_after, R.string.setting_share_after_body, settings.shareAfterScan) { v ->
          onChange { it.copy(shareAfterScan = v) }
        }
        Line()
        Column(Modifier.padding(top = 14.dp, bottom = 8.dp)) {
          Text(stringResource(R.string.setting_export_size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
          Text(
            stringResource(R.string.setting_export_size_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
          )
          val sizes =
            listOf(
              Triple(ExportSize.ORIGINAL, R.string.size_original, R.string.size_original_setting),
              Triple(ExportSize.PORTAL, R.string.size_portal, R.string.size_portal_body),
              Triple(ExportSize.CHAT, R.string.size_chat, R.string.size_chat_body),
            )
          val current = if (pro) settings.exportSize else ExportSize.ORIGINAL
          for ((size, title, body) in sizes) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier =
                Modifier.fillMaxWidth()
                  .selectable(selected = current == size, role = Role.RadioButton) { onExportSizeChange(size) }
                  .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
              RadioButton(selected = current == size, onClick = null)
              Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              if (!pro && size != ExportSize.ORIGINAL) ProTag()
            }
          }
        }
        Line()
        Column(Modifier.padding(16.dp)) {
          Text(stringResource(R.string.setting_paper), style = MaterialTheme.typography.titleMedium)
          Spacer(Modifier.height(10.dp))
          val options = listOf(PaperSize.FIT to R.string.paper_fit, PaperSize.LETTER to R.string.paper_letter, PaperSize.A4 to R.string.paper_a4)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((size, label) in options) {
              Pill(stringResource(label), selected = settings.paperSize == size, onClick = { onChange { it.copy(paperSize = size) } })
            }
          }
        }
      }

      Column {
        SectionTitle(stringResource(R.string.settings_about), Modifier.padding(bottom = 10.dp))
        Surface(
          color = MaterialTheme.colorScheme.tertiaryContainer,
          contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
          shape = MaterialTheme.shapes.large,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(painterResource(R.drawable.ic_lock), contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.about_privacy), style = MaterialTheme.typography.bodyMedium)
          }
        }
        if (onAdChoices != null) {
          TextButton(onClick = onAdChoices, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.ad_choices)) }
        }
        Text(
          stringResource(R.string.about_version, version),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 14.dp),
        )
      }
    }
  }
}

@Composable
private fun ProCard(pro: Boolean, onClick: () -> Unit) {
  Surface(onClick = onClick, color = Tint.Ink, contentColor = Tint.OnInk, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
      Icon(painterResource(R.drawable.ic_star), contentDescription = null, tint = Tint.Marigold, modifier = Modifier.size(30.dp))
      Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(stringResource(R.string.pro_name), style = MaterialTheme.typography.titleLarge)
        Text(
          stringResource(if (pro) R.string.pro_card_active else R.string.pro_card_free),
          style = MaterialTheme.typography.bodySmall,
          color = Tint.OnInkSoft,
          modifier = Modifier.padding(top = 2.dp),
        )
      }
      Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = Tint.Light)
    }
  }
}

/**
 * Each language goes by its own name, and the title has the globe that means languages
 * everywhere: someone who can't read the current one still has to find this.
 */
@Composable
private fun LanguageGroup(chosen: AppLanguage?, onChoose: (AppLanguage?) -> Unit) {
  Column {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
      Icon(painterResource(R.drawable.ic_language), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
      SectionTitle(stringResource(R.string.settings_language))
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
      Column(Modifier.padding(vertical = 6.dp).selectableGroup()) {
        for (language in listOf(null) + AppLanguage.entries) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
              Modifier.fillMaxWidth()
                .selectable(selected = chosen == language, role = Role.RadioButton) { onChoose(language) }
                .padding(horizontal = 16.dp, vertical = 11.dp),
          ) {
            RadioButton(selected = chosen == language, onClick = null)
            Text(
              language?.label ?: stringResource(R.string.language_phone),
              style = MaterialTheme.typography.titleSmall,
              modifier = Modifier.padding(start = 12.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun Group(title: Int, content: @Composable () -> Unit) {
  Column {
    SectionTitle(stringResource(title), Modifier.padding(bottom = 10.dp))
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) { Column { content() } }
  }
}

@Composable
private fun Line() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun SwitchRow(title: Int, body: Int, checked: Boolean, pro: Boolean = false, onChange: (Boolean) -> Unit) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      Modifier.fillMaxWidth()
        .then(
          // Without Pro a switch that is off can't be turned on, so it acts as a button.
          if (pro && !checked) Modifier.clickable { onChange(true) }
          else Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
        )
        .padding(horizontal = 16.dp, vertical = 13.dp),
  ) {
    Column(Modifier.weight(1f).padding(end = 14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
        if (pro) ProTag(Modifier.padding(start = 8.dp))
      }
      Text(
        stringResource(body),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp),
      )
    }
    Switch(checked = checked, onCheckedChange = null)
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 1300)
@Composable
private fun SettingsPreview() {
  PlainScanTheme {
    SettingsScreen(
      Settings(),
      "1.4.0",
      pro = false,
      snackbarHostState = remember { SnackbarHostState() },
      onChange = {},
      onExportSizeChange = {},
      onLockChange = {},
      onGalleryChange = {},
      onPro = {},
      onBack = {},
    )
  }
}
