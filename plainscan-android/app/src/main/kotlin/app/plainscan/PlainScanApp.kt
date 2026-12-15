package app.plainscan

import android.app.Application
import android.content.Context
import app.plainscan.data.AppSettings
import app.plainscan.data.DocumentStore
import app.plainscan.ocr.TextExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PlainScanApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }
}

/** The app's long-lived objects. */
class AppContainer(context: Context) {
  /** Work that should finish even if the screen that started it goes away. */
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  val settings = AppSettings(context)
  val store = DocumentStore(context, appScope)
  val text = TextExtractor(context.applicationContext, store)

  /** Reads the text of a document in the background, if the user wants searchable text. */
  fun indexText(id: String, force: Boolean = false) {
    if (!force && !settings.current.recognizeText) return
    appScope.launch { runCatching { text.readMissing(id) } }
  }
}

val Context.container: AppContainer
  get() = (applicationContext as PlainScanApp).container
