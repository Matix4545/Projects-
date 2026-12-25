package app.plainscan.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.AppLanguage
import app.plainscan.data.ExportSize
import app.plainscan.data.Settings
import app.plainscan.pdf.PaperSize
import app.plainscan.ui.backup.CopyStatus
import app.plainscan.ui.backup.copyProgress
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.Pill
import app.plainscan.ui.common.ProTag
import app.plainscan.ui.common.SectionTitle
import app.plainscan.ui.common.formatDate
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
  onRecognizeChange: (Boolean) -> Unit,
  onGalleryChange: (Boolean) -> Unit,
  onPro: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  /** Set where the law lets people change what they answered about their ad data. */
  onAdChoices: (() -> Unit)? = null,
  copy: CopyStatus = CopyStatus(),
  onSaveCopy: () -> Unit = {},
  onRestoreCopy: () -> Unit = {},
  /** How many days Pro can be tried for free, or 0. */
  trialDays: Int = 0,
  /** The day their free trial ends, for someone who is in it. */
  trialEnds: String? = null,
  /** Puts the widget on the home screen; null on phones that can't be asked to. */
  onWidget: (() -> Unit)? = null,
) {
  Scaffold(
    modifier = modifier,
    topBar = { InkTopBar(stringResource(R.string.settings), onBack, busy = copy.work != null) },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    Column(
      Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
      ProCard(pro, trialDays, trialEnds, onPro)

      LanguageRow(settings.language) { language -> onChange { it.copy(language = language) } }

      Group(R.string.copy_group) {
        val work = copy.work
        val working = if (work == null) null else copyProgress(work) + "\n" + stringResource(R.string.copy_keep_open)
        ActionRow(
          R.drawable.ic_backup,
          stringResource(R.string.copy_save),
          working?.takeIf { work?.restoring == false } ?: copyState(copy),
          enabled = work == null && !copy.nothing,
          onClick = onSaveCopy,
        )
        ActionRow(
          R.drawable.ic_restore,
          stringResource(R.string.copy_restore),
          working?.takeIf { work?.restoring == true } ?: stringResource(R.string.copy_restore_body),
          enabled = work == null,
          onClick = onRestoreCopy,
        )
      }

      Group(R.string.settings_scanning) {
        SwitchRow(R.string.setting_auto_crop, R.string.setting_auto_crop_body, settings.autoCrop) { v -> onChange { it.copy(autoCrop = v) } }
        SwitchRow(R.string.setting_auto_enhance, R.string.setting_auto_enhance_body, settings.autoEnhance) { v ->
          onChange { it.copy(autoEnhance = v) }
        }
        SwitchRow(
          R.string.setting_recognize,
          R.string.setting_recognize_body,
          checked = pro && settings.recognizeScans && settings.recognizeText,
          pro = !pro,
          onChange = onRecognizeChange,
        )
        SwitchRow(R.string.setting_ocr, R.string.setting_ocr_body, settings.recognizeText) { v -> onChange { it.copy(recognizeText = v) } }
        SwitchRow(
          R.string.setting_gallery,
          R.string.setting_gallery_body,
          checked = pro && settings.galleryImport,
          pro = !pro,
          onChange = onGalleryChange,
        )
        SwitchRow(R.string.setting_scan_on_start, R.string.setting_scan_on_start_body, settings.scanOnStart) { v ->
          onChange { it.copy(scanOnStart = v) }
        }
        if (onWidget != null) {
          ActionRow(R.drawable.ic_scan, stringResource(R.string.widget_offer), stringResource(R.string.widget_offer_body), enabled = true, onClick = onWidget)
        }
      }

      Group(R.string.settings_security) {
        SwitchRow(R.string.setting_lock, R.string.setting_lock_body, settings.lock, pro = !pro, onChange = onLockChange)
        SwitchRow(R.string.setting_ask_protect, R.string.setting_ask_protect_body, settings.askToProtect) { v ->
          onChange { it.copy(askToProtect = v, protectDeclined = false) }
        }
      }

      Group(R.string.settings_sharing) {
        SwitchRow(R.string.setting_share_after, R.string.setting_share_after_body, settings.shareAfterScan) { v ->
          onChange { it.copy(shareAfterScan = v) }
        }
        Column(Modifier.padding(top = 12.dp)) {
          Text(stringResource(R.string.setting_export_size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
          Text(
            stringResource(R.string.setting_export_size_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp).padding(top = 1.dp, bottom = 4.dp),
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
        SectionTitle(stringResource(R.string.settings_about), Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
        Text(stringResource(R.string.about_privacy), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
        if (onAdChoices != null) {
          TextButton(onClick = onAdChoices, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) { Text(stringResource(R.string.ad_choices)) }
        }
        Text(
          stringResource(R.string.about_version, version),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 16.dp).padding(top = 14.dp),
        )
      }
    }
  }
}

@Composable
private fun ProCard(pro: Boolean, trialDays: Int, trialEnds: String?, onClick: () -> Unit) {
  Surface(onClick = onClick, color = Tint.Ink, contentColor = Tint.OnInk, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
      Icon(painterResource(R.drawable.ic_star), contentDescription = null, modifier = Modifier.size(26.dp))
      Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(stringResource(R.string.pro_name), style = MaterialTheme.typography.titleLarge)
        Text(
          if (pro && trialEnds != null) stringResource(R.string.pro_card_trial, trialEnds) else stringResource(if (pro) R.string.pro_card_active else R.string.pro_card_free),
          style = MaterialTheme.typography.bodySmall,
          color = Tint.OnInkSoft,
          modifier = Modifier.padding(top = 2.dp),
        )
        if (!pro && trialDays > 0) {
          Text(stringResource(R.string.pro_try, trialDays), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        }
      }
      Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = Tint.OnInkSoft)
    }
  }
}

/**
 * Each language goes by its own name, and the row has the globe that means languages
 * everywhere: someone who can't read the current one still has to find this.
 */
@Composable
private fun LanguageRow(chosen: AppLanguage?, onChoose: (AppLanguage?) -> Unit) {
  var choosing by rememberSaveable { mutableStateOf(false) }
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.fillMaxWidth().clickable { choosing = true }.heightIn(min = 52.dp).padding(horizontal = 16.dp),
  ) {
    Icon(painterResource(R.drawable.ic_language), contentDescription = null, modifier = Modifier.size(24.dp))
    Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
    Text(chosen?.label ?: stringResource(R.string.language_phone), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Icon(
      painterResource(R.drawable.ic_chevron_right),
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(start = 6.dp).size(20.dp),
    )
  }
  if (choosing) {
    AlertDialog(
      onDismissRequest = { choosing = false },
      icon = { Icon(painterResource(R.drawable.ic_language), contentDescription = null) },
      title = { Text(stringResource(R.string.settings_language)) },
      text = {
        Column(Modifier.selectableGroup()) {
          for (language in listOf(null) + AppLanguage.entries) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier =
                Modifier.fillMaxWidth()
                  .selectable(selected = chosen == language, role = Role.RadioButton) {
                    choosing = false
                    onChoose(language)
                  }
                  .padding(vertical = 13.dp),
            ) {
              RadioButton(selected = chosen == language, onClick = null)
              Text(
                language?.label ?: stringResource(R.string.language_phone),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 14.dp),
              )
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.cancel)) } },
    )
  }
}

@Composable
private fun Group(title: Int, content: @Composable () -> Unit) {
  Column {
    SectionTitle(stringResource(title), Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp))
    content()
  }
}

/** How safe what is in the app is, in one line. */
@Composable
private fun copyState(copy: CopyStatus): String {
  val last = formatDate(copy.lastCopyAt)
  return when {
    copy.nothing -> stringResource(R.string.copy_save_nothing)
    copy.lastCopyAt == 0L -> stringResource(R.string.copy_save_never)
    copy.pending > 0 -> pluralStringResource(R.plurals.copy_save_pending, copy.pending, copy.pending, last)
    copy.expensesPending -> stringResource(R.string.copy_save_last, last)
    else -> stringResource(R.string.copy_save_done, last)
  }
}

@Composable
private fun ActionRow(icon: Int, title: String, body: String, enabled: Boolean, onClick: () -> Unit) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
  ) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp))
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium)
      Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 1.dp))
    }
    if (enabled) {
      Icon(
        painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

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
        .padding(horizontal = 16.dp, vertical = 11.dp),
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
        modifier = Modifier.padding(top = 1.dp),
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
      onRecognizeChange = {},
      onGalleryChange = {},
      onPro = {},
      onBack = {},
    )
  }
}
