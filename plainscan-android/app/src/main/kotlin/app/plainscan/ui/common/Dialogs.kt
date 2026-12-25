package app.plainscan.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.AppLanguage
import app.plainscan.data.DocNames
import app.plainscan.data.Paper
import app.plainscan.data.ScanDocument
import app.plainscan.ocr.Recognizer

/** Asks for a new name. [suggestions] are one-tap names, as (label, name) pairs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RenameDialog(
  currentName: String,
  onDismiss: () -> Unit,
  onRename: (String) -> Unit,
  suggestions: List<Pair<String, String>> = emptyList(),
) {
  var value by
    rememberSaveable(stateSaver = TextFieldValue.Saver) {
      mutableStateOf(TextFieldValue(currentName, selection = TextRange(0, currentName.length)))
    }
  val focus = remember { FocusRequester() }
  val submit = {
    if (value.text.isNotBlank()) onRename(value.text.trim())
    onDismiss()
  }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.rename)) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        OutlinedTextField(
          value = value,
          onValueChange = { value = it },
          label = { Text(stringResource(R.string.name)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions(onDone = { submit() }),
          modifier = Modifier.focusRequester(focus),
        )
        if (suggestions.isNotEmpty()) {
          Text(
            stringResource(R.string.name_suggestions),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, name) in suggestions) {
              SuggestionChip(
                onClick = { value = TextFieldValue(name, selection = TextRange(name.length)) },
                label = { Text(label) },
              )
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = submit, enabled = value.text.isNotBlank()) { Text(stringResource(R.string.save)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
  LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
fun ConfirmDeleteDialog(title: String, body: String?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = body?.let { { Text(it) } },
    confirmButton = {
      TextButton(
        onClick = {
          onConfirm()
          onDismiss()
        }
      ) {
        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}

/**
 * One-tap names: what the text says the document is, then the usual paperwork. Each is a
 * label ("Recibo Luz") and the name it gives ("Recibo_Luz_Dic2026").
 */
fun nameSuggestions(doc: ScanDocument): List<Pair<String, String>> {
  val detected = Recognizer.paper(doc)
  return (listOfNotNull(detected) + Paper.suggestions(AppLanguage.current))
    .distinct()
    .map { it.fileName.replace('_', ' ') to DocNames.typed(it, doc.createdAt) }
    .filter { it.second != doc.name }
}
