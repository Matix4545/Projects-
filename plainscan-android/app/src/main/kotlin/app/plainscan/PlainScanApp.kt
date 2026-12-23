package app.plainscan

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import app.plainscan.ads.AdSource
import app.plainscan.ads.Ads
import app.plainscan.ads.createAdSource
import app.plainscan.backup.Backup
import app.plainscan.data.AppLanguage
import app.plainscan.data.AppSettings
import app.plainscan.data.DocumentStore
import app.plainscan.data.ExportSize
import app.plainscan.data.Importer
import app.plainscan.data.SignatureStore
import app.plainscan.expense.ExpenseStore
import app.plainscan.ocr.MlKitPageReader
import app.plainscan.ocr.TextExtractor
import app.plainscan.pro.PlayProStore
import app.plainscan.pro.ProStore
import app.plainscan.pro.UnlockedProStore
import app.plainscan.scan.PlayModules
import app.plainscan.ui.common.PageImages
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

open class PlainScanApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this, ::createProStore, adSource())
    container.prefetchModels()
  }

  /** Who has EscaneaYA Pro: Google Play knows. */
  protected open fun createProStore(scope: CoroutineScope): ProStore =
    if (BuildConfig.PRO_UNLOCKED) UnlockedProStore() else PlayProStore(this, scope)

  /** Who brings the ads of the free version, if this copy has them. */
  protected open fun adSource(): AdSource = createAdSource(this)
}

/** The app's long-lived objects. */
class AppContainer(context: Context, createProStore: (CoroutineScope) -> ProStore, adSource: AdSource) {
  private val appContext = context.applicationContext
  /** Work that should finish even if the screen that started it goes away. */
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  val settings = AppSettings(context)
  val store = DocumentStore(context, appScope)
  val text = TextExtractor(store, MlKitPageReader(appContext))
  val signatures = SignatureStore(appContext, appScope)
  val expenses = ExpenseStore(appContext, appScope)
  val importer = Importer(appContext)
  val backup = Backup(appContext, store, signatures, expenses, settings, appScope)
  val lock = AppLock(appContext, settings)
  val pro = createProStore(appScope)
  val ads = Ads(appContext, adSource, pro)

  /** How heavy a shared PDF may be: shrinking it is part of Pro. */
  val exportSize: ExportSize
    get() = if (pro.state.value.active) settings.current.exportSize else ExportSize.ORIGINAL

  init {
    localized(appContext)
  }

  /** Closes the protected documents but those [except], and lets go of everything in memory about them. */
  fun closeProtected(except: Set<String> = emptySet()) {
    val closed = store.close(except)
    if (closed.isEmpty()) return
    for (doc in closed) {
      PageImages.forget(doc.dir)
      text.forget(doc.dir)
    }
    appScope.launch {
      delay(DocumentStore.SHARED_FOR + 1_000)
      store.discardShared()
    }
  }

  fun getString(id: Int, vararg args: Any): String = localized(appContext).getString(id, *args)

  /** [base] with its texts, dates and Material's built-in labels in the app's language. */
  fun localized(base: Context): Context {
    val config = Configuration(base.resources.configuration)
    config.setLocale(AppLanguage.use(settings.current.language ?: AppLanguage.ofPhone(base), base))
    return base.createConfigurationContext(config)
  }

  /** Reads the text of a document in the background, if the user wants searchable text. */
  fun indexText(id: String, force: Boolean = false) {
    if (!force && !settings.current.recognizeText) return
    appScope.launch { runCatching { text.readMissing(id) } }
  }

  /**
   * Asks Play services to fetch the scanner (and the text model) now if this phone doesn't
   * have them yet, so the first tap on Scan doesn't have to wait for the download.
   */
  fun prefetchModels() {
    appScope.launch {
      runCatching {
        if (PlayModules.playServicesStatus(appContext) != ConnectionResult.SUCCESS) return@runCatching
        val scanner = GmsDocumentScanning.getClient(GmsDocumentScannerOptions.Builder().build())
        val textModule = text.module.takeIf { settings.current.recognizeText }
        val modules = listOfNotNull<OptionalModuleApi>(scanner, textModule).toTypedArray()
        PlayModules.prefetch(appContext, *modules)
      }
    }
  }
}

val Context.container: AppContainer
  get() = (applicationContext as PlainScanApp).container
