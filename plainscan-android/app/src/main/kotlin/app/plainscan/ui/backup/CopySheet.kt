package app.plainscan.ui.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.backup.CopyWork
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.formatSize
import app.plainscan.ui.theme.accents

/** How things stand with copies of what is in the app. */
data class CopyStatus(
  val documents: Int = 0,
  val expenses: Int = 0,
  /** Documents that are new or have changed since the last copy. */
  val pending: Int = 0,
  /** Whether expenses have changed since. */
  val expensesPending: Boolean = false,
  val lastCopyAt: Long = 0,
  val work: CopyWork? = null,
) {
  val nothing: Boolean
    get() = documents == 0 && expenses == 0
}

/** "Guardando copia… 3 de 20", or "Preparando…" until it is known of how many: a password takes a moment. */
@Composable
fun copyProgress(work: CopyWork): String =
  when {
    work.total == 0 -> stringResource(R.string.copy_starting)
    work.restoring -> stringResource(R.string.copy_restoring, work.done, work.total)
    else -> stringResource(R.string.copy_saving, work.done, work.total)
  }

/** The shortest password a copy takes. */
private const val MIN_PASSWORD = 8

/**
 * What a copy is and where to put it, before Android asks where. With [needsPassword] it can't go
 * without one: there are protected documents in it. [onChoose] gets the password, or null.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CopySheet(documents: Int, bytes: Long, needsPassword: Boolean, withPassword: Boolean, onDismiss: () -> Unit, onChoose: (String?) -> Unit) {
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    CopySheetContent(documents, bytes, needsPassword, withPassword, onChoose)
  }
}

@Composable
fun CopySheetContent(documents: Int, bytes: Long, needsPassword: Boolean, withPassword: Boolean, onChoose: (String?) -> Unit) {
  var wanted by rememberSaveable { mutableStateOf(withPassword) }
  // Not saved anywhere, not even for a moment: Android writes saved state down.
  var password by remember { mutableStateOf("") }
  var again by remember { mutableStateOf("") }
  var shown by remember { mutableStateOf(false) }
  val on = needsPassword || wanted
  Column(
    Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(stringResource(R.string.copy_save), style = MaterialTheme.typography.headlineSmall)
    Text(
      if (documents == 0) stringResource(R.string.copy_sheet_expenses)
      else pluralStringResource(R.plurals.copy_sheet_body, documents, documents, formatSize(bytes)),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (needsPassword) {
      Text(stringResource(R.string.copy_password_needed), style = MaterialTheme.typography.bodyMedium)
    } else {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().toggleable(value = wanted, role = Role.Switch) { wanted = it }.padding(vertical = 4.dp),
      ) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) {
          Text(stringResource(R.string.copy_password), style = MaterialTheme.typography.titleMedium)
          Text(
            stringResource(if (wanted) R.string.copy_password_body else R.string.copy_sheet_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 1.dp),
          )
        }
        Switch(checked = wanted, onCheckedChange = null)
      }
    }
    if (on) {
      PasswordField(password, { password = it }, R.string.copy_password_field, shown, { shown = it }, hint = stringResource(R.string.copy_password_short))
      val different = again.isNotEmpty() && !password.startsWith(again)
      PasswordField(
        again,
        { again = it },
        R.string.copy_password_again,
        shown,
        { shown = it },
        hint = if (different) stringResource(R.string.copy_password_different) else null,
        wrong = different,
        last = true,
      )
      Row {
        Icon(painterResource(R.drawable.ic_alert), contentDescription = null, tint = MaterialTheme.accents.warn, modifier = Modifier.size(22.dp))
        Text(stringResource(R.string.copy_password_warning), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 10.dp))
      }
    }
    MainButton(
      stringResource(R.string.copy_choose_place),
      { onChoose(password.takeIf { on }) },
      Modifier.fillMaxWidth().padding(top = 4.dp),
      icon = R.drawable.ic_backup,
      enabled = !on || password.length >= MIN_PASSWORD && password == again,
    )
  }
}

/** Asks for the password of a copy being brought back. */
@Composable
fun LockedCopyDialog(wrong: Boolean, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
  var password by remember { mutableStateOf("") }
  var shown by remember { mutableStateOf(false) }
  val open = {
    if (password.isNotEmpty()) {
      onOpen(password)
      // On a slow phone this same dialog may be the one that says it was wrong: the next try starts empty.
      password = ""
    }
  }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.copy_locked_title)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(if (wrong) R.string.copy_locked_wrong else R.string.copy_locked_body))
        PasswordField(password, { password = it }, R.string.copy_password_field, shown, { shown = it }, wrong = wrong && password.isEmpty(), last = true, onDone = open)
      }
    },
    confirmButton = { TextButton(onClick = open, enabled = password.isNotEmpty()) { Text(stringResource(R.string.unlock)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

@Composable
private fun PasswordField(
  value: String,
  onChange: (String) -> Unit,
  label: Int,
  shown: Boolean,
  onShow: (Boolean) -> Unit,
  hint: String? = null,
  wrong: Boolean = false,
  last: Boolean = false,
  onDone: (() -> Unit)? = null,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(stringResource(label)) },
    supportingText = hint?.let { { Text(it) } },
    isError = wrong,
    singleLine = true,
    visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
    trailingIcon = {
      IconButton(onClick = { onShow(!shown) }) {
        Icon(
          painterResource(if (shown) R.drawable.ic_eye_off else R.drawable.ic_eye),
          contentDescription = stringResource(if (shown) R.string.copy_password_hide else R.string.copy_password_show),
        )
      }
    },
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = if (last) ImeAction.Done else ImeAction.Next),
    keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions(onDone = { onDone() }),
    modifier = Modifier.fillMaxWidth(),
  )
}
