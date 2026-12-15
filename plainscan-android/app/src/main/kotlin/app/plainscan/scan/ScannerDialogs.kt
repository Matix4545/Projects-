package app.plainscan.scan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.plainscan.R

/** Shows the scanner's download progress, or why it couldn't start and what to do instead. */
@Composable
fun ScannerDialogs(launcher: DocumentScannerLauncher) {
  val preparing = launcher.preparing
  val problem = launcher.problem
  when {
    preparing != null -> PreparingDialog(progress = preparing.takeIf { it >= 0f }, onCancel = launcher::cancel)
    problem != null ->
      ProblemDialog(
        problem = problem,
        onRetry = {
          launcher.dismissProblem()
          launcher.launch()
        },
        onTakePhoto = launcher::takePhoto,
        onPickPictures = launcher::pickPictures,
        onDismiss = launcher::dismissProblem,
      )
  }
}

@Composable
private fun PreparingDialog(progress: Float?, onCancel: () -> Unit) {
  AlertDialog(
    onDismissRequest = {},
    title = { Text(stringResource(R.string.scanner_preparing_title)) },
    text = {
      Column {
        Text(stringResource(R.string.scanner_preparing_body))
        Spacer(Modifier.height(20.dp))
        if (progress == null) {
          LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
          LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
  )
}

@Composable
private fun ProblemDialog(
  problem: ScannerProblem,
  onRetry: () -> Unit,
  onTakePhoto: () -> Unit,
  onPickPictures: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.scanner_problem_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          stringResource(if (problem.playServicesMissing) R.string.scanner_missing_body else R.string.scanner_problem_body)
        )
        Text(
          stringResource(R.string.scanner_problem_detail, problem.detail),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilledTonalButton(onClick = onTakePhoto, modifier = Modifier.fillMaxWidth()) {
          Icon(painterResource(R.drawable.ic_camera), contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.take_photo))
        }
        OutlinedButton(onClick = onPickPictures, modifier = Modifier.fillMaxWidth()) {
          Icon(painterResource(R.drawable.ic_image), contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.pick_pictures))
        }
      }
    },
    confirmButton = {
      if (!problem.playServicesMissing) TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
  )
}
