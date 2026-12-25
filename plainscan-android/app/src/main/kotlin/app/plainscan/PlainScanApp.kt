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
import app.plainscan.data.CardFormat
import app.plainscan.data.DocumentStore
import app.plainscan.data.ExportSize
import app.plainscan.data.Importer
import app.plainscan.data.Paper
import app.plainscan.data.ScanDocument
import app.plainscan.data.SignatureStore
import app.plainscan.expense.Expense
import app.plainscan.expense.ExpenseStore
import app.plainscan.ocr.MlKitPageReader
import app.plainscan.ocr.PageWords
import app.plainscan.ocr.Recognizer
import app.plainscan.ocr.Sighting
import app.plainscan.ocr.TextExtractor
import app.plainscan.pdf.PaperSize
import app.plainscan.pro.PlayProStore
import app.plainscan.pro.ProPlans
import app.plainscan.pro.ProStore
import app.plainscan.pro.Trial
import app.plainscan.pro.UnlockedProStore
import app.plainscan.scan.PlayModules
import app.plainscan.ui.common.PageImages
import app.plainscan.widget.ScanWidget
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

open class PlainScanApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this, ::createProStore, adSource())
    container.prefetchModels()
    container.keepWidget()
    container.trial.schedule()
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
  val trial = Trial(appContext, pro)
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

  /** Whether a scan is looked at to go on with whatever it turns out to be. */
  val recognizes: Boolean
    get() = pro.state.value.active && settings.current.recognizeScans && settings.current.recognizeText

  /**
   * What the scan just saved as [doc] turns out to be, or null when nothing more is to be done
   * with it, or telling would keep the person waiting. All of it is read in the background, as
   * with [indexText]. [onLook] is called if there is something to wait for.
   */
  suspend fun recognize(doc: ScanDocument, onLook: () -> Unit = {}): Sighting? {
    val words = CompletableDeferred<List<PageWords?>>()
    appScope.launch {
      words.complete(runCatching { text.readWords(doc.id, Recognizer.PAGES) }.getOrDefault(emptyList()))
      runCatching { text.readMissing(doc.id) }
    }
    return withTimeoutOrNull(RECOGNIZE_MS) {
      if (!text.isReady()) return@withTimeoutOrNull null
      onLook()
      val read = words.await()
      withContext(Dispatchers.Default) { Recognizer.found(read, doc.pageCount)?.let { Sighting.of(it, read) } }
    }
  }

  /** The sheet an ID is laid out on: the one picked in Settings, or the one used in the country. */
  val idOnA4: Boolean
    get() =
      when (settings.current.paperSize) {
        PaperSize.A4 -> true
        PaperSize.LETTER -> false
        PaperSize.FIT -> AppLanguage.printsOnA4
      }

  val idFormat: CardFormat
    get() = if (AppLanguage.country == "BR") CardFormat.BRAZIL else CardFormat.CARD

  /** Puts the ID scanned as document [id] at real size on one page; null if it can't be. */
  suspend fun makeIdCard(id: String): ScanDocument? {
    val doc = store.get(id) ?: return null
    return store.makeIdCard(id, idOnA4, if (Recognizer.paper(doc) == Paper.PASSPORT) CardFormat.PASSPORT else idFormat)
  }

  /** Puts it back as it was scanned. */
  suspend fun undoIdCard(id: String): ScanDocument? =
    store.undoIdCard(id, enhance = settings.current.autoEnhance, crop = settings.current.autoCrop).also { indexText(id) }

  /** Reads the text of a document in the background, if the user wants searchable text. */
  fun indexText(id: String, force: Boolean = false) {
    if (!force && !settings.current.recognizeText) return
    appScope.launch { runCatching { text.readMissing(id) } }
  }

  /**
   * Whether to show what Pro is, once, to someone who has just seen their first scan done: they
   * know what the app is for, and haven't been asked for anything. Only with prices to show.
   */
  fun offersPro(): Boolean {
    val state = pro.state.value
    if (settings.current.proOffered || state.active || state.pending || state.plans !is ProPlans.Ready || store.documents.value?.size != 1) return false
    settings.update { it.copy(proOffered = true) }
    return true
  }

  /** Has the widget on the home screen say what the app does, whenever that changes. */
  fun keepWidget() {
    appScope.launch {
      combine(expenses.expenses.filterNotNull(), settings.state, pro.state) { spent, settings, pro -> WidgetNews(spent, settings.lock, settings.language, pro.active) }
        .distinctUntilChanged()
        .collect { runCatching { ScanWidget.refresh(appContext, it.expenses) } }
    }
  }

  private data class WidgetNews(val expenses: List<Expense>, val lock: Boolean, val language: AppLanguage?, val pro: Boolean)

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

/** As long as it is worth waiting to know what a scan is; it usually takes a second or two. */
private const val RECOGNIZE_MS = 8_000L

val Context.container: AppContainer
  get() = (applicationContext as PlainScanApp).container
