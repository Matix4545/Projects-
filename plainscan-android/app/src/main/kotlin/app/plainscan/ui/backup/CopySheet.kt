package app.plainscan.ui.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.backup.CopyWork
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.formatSize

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

/** "Guardando copia… 3 de 20". */
@Composable
fun copyProgress(work: CopyWork): String =
  stringResource(if (work.restoring) R.string.copy_restoring else R.string.copy_saving, work.done, work.total)

/** What a copy is and where to put it, before Android asks where. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CopySheet(documents: Int, bytes: Long, onDismiss: () -> Unit, onChoose: () -> Unit) {
  ModalBottomSheet(onDismissRequest = onDismiss) { CopySheetContent(documents, bytes, onChoose) }
}

@Composable
fun CopySheetContent(documents: Int, bytes: Long, onChoose: () -> Unit) {
  Column(
    Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(stringResource(R.string.copy_save), style = MaterialTheme.typography.headlineSmall)
    Text(
      if (documents == 0) stringResource(R.string.copy_sheet_expenses)
      else pluralStringResource(R.plurals.copy_sheet_body, documents, documents, formatSize(bytes)),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(stringResource(R.string.copy_sheet_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    MainButton(stringResource(R.string.copy_choose_place), onChoose, Modifier.fillMaxWidth().padding(top = 4.dp), icon = R.drawable.ic_backup)
  }
}
