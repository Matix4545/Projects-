package app.plainscan

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import app.plainscan.ui.theme.PlainScanTheme

class MainActivity : ComponentActivity() {
  private val launchRequest = mutableStateOf<LaunchRequest?>(null)

  override fun attachBaseContext(newBase: Context) {
    super.attachBaseContext(inAppLocale(newBase))
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    if (savedInstanceState == null) {
      handleShortcut(intent)
      // Open, scan, send: starting from the home screen goes straight to the scanner.
      if (launchRequest.value == null && intent?.action == Intent.ACTION_MAIN && container.settings.current.scanOnStart) {
        launchRequest.value = LaunchRequest(shareAfter = false)
      }
    }
    setContent {
      PlainScanTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          PlainScanNavigation(launchRequest = launchRequest.value, onLaunchHandled = { launchRequest.value = null })
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleShortcut(intent)
  }

  private fun handleShortcut(intent: Intent?) {
    launchRequest.value =
      when (intent?.action) {
        ACTION_SCAN -> LaunchRequest(shareAfter = false)
        ACTION_SCAN_AND_SHARE -> LaunchRequest(shareAfter = true)
        else -> return
      }
  }

  companion object {
    const val ACTION_SCAN = "app.plainscan.action.SCAN"
    const val ACTION_SCAN_AND_SHARE = "app.plainscan.action.SCAN_AND_SHARE"
  }
}
