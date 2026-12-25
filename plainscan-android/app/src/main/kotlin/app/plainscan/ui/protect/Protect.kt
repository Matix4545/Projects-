package app.plainscan.ui.protect

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.AppLock
import app.plainscan.R
import app.plainscan.container
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.theme.PlainScanTheme

/** Asks for the phone's fingerprint, face or PIN before going on. */
class OwnerCheck(private val lock: AppLock, private val title: String, private val body: String) {
  internal lateinit var launcher: ManagedActivityResultLauncher<Intent, ActivityResult>
  private var next: (() -> Unit)? = null

  /** Runs [then] once the phone's owner has shown to be there, or at once on a phone without a lock. */
  fun ask(then: () -> Unit) {
    val request = lock.request(title, body)
    if (request == null) {
      then()
    } else {
      next = then
      launcher.launch(request)
    }
  }

  internal fun answered(yes: Boolean) {
    val then = next
    next = null
    if (yes) then?.invoke()
  }
}

@Composable
fun rememberOwnerCheck(): OwnerCheck {
  val lock = LocalContext.current.container.lock
  val resources = LocalResources.current
  val check = remember(lock, resources) { OwnerCheck(lock, resources.getString(R.string.protected_title), resources.getString(R.string.protected_body)) }
  check.launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { check.answered(it.resultCode == Activity.RESULT_OK) }
  return check
}

/**
 * In the place of a protected document until its owner opens it. With [lost], this phone doesn't
 * have its key: it came along from another one.
 */
@Composable
fun ProtectedScreen(title: String, lost: Boolean, snackbarHostState: SnackbarHostState, onOpen: () -> Unit, onRestoreCopy: () -> Unit, onBack: () -> Unit) {
  Scaffold(topBar = { InkTopBar(title, onBack) }, snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
    Column(
      Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(painterResource(R.drawable.ic_protect), contentDescription = null, modifier = Modifier.size(64.dp))
      Text(
        stringResource(if (lost) R.string.protected_lost else R.string.protected_title),
        style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 20.dp).semantics { heading() },
      )
      Text(
        stringResource(if (lost) R.string.protected_lost_body else R.string.protected_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 8.dp, bottom = 28.dp),
      )
      if (lost) MainButton(stringResource(R.string.copy_restore), onRestoreCopy, Modifier.fillMaxWidth())
      else MainButton(stringResource(R.string.unlock), onOpen, Modifier.fillMaxWidth())
    }
  }
}

/** What protecting a document means, before doing it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtectSheet(onDismiss: () -> Unit, onProtect: () -> Unit) {
  ModalBottomSheet(onDismissRequest = onDismiss) { ProtectSheetContent(onProtect) }
}

@Composable
fun ProtectSheetContent(onProtect: () -> Unit) {
  Column(
    Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Text(stringResource(R.string.protect_document), style = MaterialTheme.typography.headlineSmall)
    Fact(R.drawable.ic_lock, R.string.protect_fact_here)
    Fact(R.drawable.ic_send, R.string.protect_fact_sent)
    Fact(R.drawable.ic_image, R.string.protect_fact_gallery)
    Fact(R.drawable.ic_backup, R.string.protect_fact_copy)
    MainButton(stringResource(R.string.protect), onProtect, Modifier.fillMaxWidth().padding(top = 4.dp).testTag("protect_now"), icon = R.drawable.ic_protect)
  }
}

@Composable
private fun Fact(icon: Int, text: Int) {
  Row {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.padding(top = 1.dp).size(22.dp))
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 14.dp))
  }
}

@Preview(widthDp = 380, heightDp = 700)
@Composable
private fun ProtectedPreview() = PlainScanTheme { ProtectedScreen("INE_Dic2026", lost = false, SnackbarHostState(), {}, {}, {}) }

@Preview(widthDp = 380, showBackground = true)
@Composable
private fun ProtectSheetPreview() = PlainScanTheme { ProtectSheetContent {} }
