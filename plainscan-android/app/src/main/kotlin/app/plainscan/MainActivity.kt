package app.plainscan

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.plainscan.data.AppLanguage
import app.plainscan.ui.common.LockScreen
import app.plainscan.ui.theme.PlainScanTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private val launchRequest = mutableStateOf<LaunchRequest?>(null)
  /** The language this screen was opened in. */
  private lateinit var language: AppLanguage
  /** What Android gave this screen, before the app's language was put on it. */
  private lateinit var phone: Context

  override fun attachBaseContext(newBase: Context) {
    phone = newBase
    super.attachBaseContext(newBase.container.localized(newBase))
    language = AppLanguage.current
  }

  /** Printing is asked for by a screen, and the context in the app's language isn't one for Android: that closes the app. */
  override fun getSystemService(name: String): Any? = if (name == PRINT_SERVICE) phone.getSystemService(name) else super.getSystemService(name)

  /** Whether the app was away long enough for its protected documents to be closed. */
  private var wasAway = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Every screen has an ink bar on top, so the clock and battery are always white.
    enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
    if (savedInstanceState == null) {
      handleShortcut(intent)
      // For those who asked for it in Settings: the app opens with the scanner, not the home page.
      if (launchRequest.value == null && intent?.action == Intent.ACTION_MAIN && container.settings.current.scanOnStart) {
        launchRequest.value = LaunchRequest(LaunchFor.SCAN)
      }
    }
    lifecycleScope.launch {
      container.settings.state.map { it.language }.distinctUntilChanged().collect { chosen ->
        if ((chosen ?: AppLanguage.ofPhone(applicationContext)) != language) recreate()
      }
    }
    lifecycleScope.launch {
      combine(container.settings.state, container.store.opened) { settings, opened -> settings.lock || opened.isNotEmpty() }
        .distinctUntilChanged()
        .collect(::hideFromRecents)
    }
    setContent {
      PlainScanTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          val locked by container.lock.locked.collectAsStateWithLifecycle()
          Box {
            // Kept running while locked: a scan that is still open must have somewhere to land.
            Box(if (locked) Modifier.clearAndSetSemantics {} else Modifier) {
              PlainScanNavigation(
                // Scanning waits until the phone's owner has unlocked the app.
                launchRequest = launchRequest.value.takeIf { !locked },
                onLaunchHandled = { launchRequest.value = null },
              )
            }
            if (locked) Locked()
          }
        }
      }
    }
  }

  @Composable
  private fun Locked() {
    val confirm =
      rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) container.lock.unlock()
      }
    val ask = {
      val request = container.lock.request(getString(R.string.locked_title), getString(R.string.locked_body))
      // The phone no longer has a PIN or fingerprint, so there is nothing to ask for.
      if (request == null) container.lock.unlock() else confirm.launch(request)
    }
    BackHandler { moveTaskToBack(true) }
    LaunchedEffect(Unit) { ask() }
    LockScreen(onUnlock = ask)
  }

  override fun onStart() {
    super.onStart()
    wasAway = container.lock.onReturn()
    container.pro.refresh()
  }

  override fun onResume() {
    super.onResume()
    // Not in onStart: pages just scanned for one of them are handed over between the two.
    if (wasAway) container.closeProtected()
    wasAway = false
  }

  override fun onStop() {
    super.onStop()
    container.lock.onLeave()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleShortcut(intent)
  }

  /** With the lock on, or a protected document open, the list of recent apps doesn't show what was on the screen either. */
  private fun hideFromRecents(hide: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      setRecentsScreenshotEnabled(!hide)
    } else if (hide) {
      window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    } else {
      window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
  }

  private fun handleShortcut(intent: Intent?) {
    launchRequest.value =
      when (intent?.action) {
        ACTION_SCAN -> LaunchRequest(LaunchFor.SCAN)
        ACTION_SCAN_AND_SHARE -> LaunchRequest(LaunchFor.SCAN_AND_SHARE)
        ACTION_EXPENSES -> LaunchRequest(LaunchFor.EXPENSES)
        ACTION_PRO -> LaunchRequest(LaunchFor.PRO)
        else -> return
      }
  }

  companion object {
    const val ACTION_SCAN = "app.plainscan.action.SCAN"
    const val ACTION_SCAN_AND_SHARE = "app.plainscan.action.SCAN_AND_SHARE"
    const val ACTION_EXPENSES = "app.plainscan.action.EXPENSES"
    const val ACTION_PRO = "app.plainscan.action.PRO"
  }
}
