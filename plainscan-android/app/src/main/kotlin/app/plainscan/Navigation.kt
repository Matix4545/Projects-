package app.plainscan

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import app.plainscan.data.safeFileName
import app.plainscan.scan.ScannerDialogs
import app.plainscan.scan.rememberDocumentScanner
import app.plainscan.share.Sharing
import app.plainscan.ui.document.DocState
import app.plainscan.ui.document.DocumentScreen
import app.plainscan.ui.document.DocumentViewModel
import app.plainscan.ui.library.LibraryScreen
import app.plainscan.ui.pages.PageViewerScreen
import app.plainscan.ui.settings.SettingsScreen
import app.plainscan.ui.text.TextScreen
import app.plainscan.ui.tools.Tool
import app.plainscan.ui.tools.ToolSection
import app.plainscan.ui.tools.ToolsScreen
import kotlinx.coroutines.launch

/** A request from a home-screen shortcut to start scanning straight away. */
data class LaunchRequest(val shareAfter: Boolean, val stamp: Long = System.nanoTime())

@Composable
fun PlainScanNavigation(launchRequest: LaunchRequest?, onLaunchHandled: () -> Unit) {
  val context = LocalContext.current
  val container = context.container
  val backStack = rememberNavBackStack(LibraryKey)
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val main: MainViewModel = viewModel { MainViewModel(container) }
  val settings by container.settings.state.collectAsStateWithLifecycle()
  val saving by main.saving.collectAsStateWithLifecycle()

  // Whether the scan in progress came from the "Scan & share" shortcut.
  var shareNext by rememberSaveable { mutableStateOf(false) }
  // Whether each page of the scan in progress becomes its own document.
  var eachPageNext by rememberSaveable { mutableStateOf(false) }
  val scanNew =
    rememberDocumentScanner(galleryImport = settings.galleryImport) { pages ->
      if (eachPageNext) main.saveEachPage(pages) else main.saveScan(pages, share = shareNext || settings.shareAfterScan)
    }
  fun startScan(share: Boolean = false, eachPage: Boolean = false, action: () -> Unit = scanNew::launch) {
    shareNext = share
    eachPageNext = eachPage
    action()
  }

  LaunchedEffect(launchRequest) {
    val request = launchRequest ?: return@LaunchedEffect
    while (backStack.size > 1) backStack.removeLastOrNull()
    startScan(share = request.shareAfter)
    onLaunchHandled()
  }

  LaunchedEffect(main) {
    main.events.collect { event ->
      when (event) {
        is MainEvent.Saved -> {
          shareNext = false
          while (backStack.size > 1) backStack.removeLastOrNull()
          backStack.add(DocumentKey(event.id))
          event.pdf?.let { Sharing.sharePdf(context, it, event.name) }
        }
        is MainEvent.SavedMany -> {
          eachPageNext = false
          while (backStack.size > 1) backStack.removeLastOrNull()
          snackbar.showSnackbar(context.resources.getQuantityString(R.plurals.saved_documents, event.count, event.count))
        }
        is MainEvent.Failed -> snackbar.showSnackbar(context.getString(event.message))
      }
    }
  }

  NavDisplay(
    backStack = backStack,
    onBack = { backStack.removeLastOrNull() },
    entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
    entryProvider =
      entryProvider {
        entry<LibraryKey> {
          var query by rememberSaveable { mutableStateOf("") }
          val documents by main.documents.collectAsStateWithLifecycle()
          LibraryScreen(
            documents = documents,
            query = query,
            onQueryChange = { query = it },
            saving = saving,
            snackbarHostState = snackbar,
            onScan = { startScan() },
            onTools = { backStack.add(ToolsKey) },
            onOpen = { backStack.add(DocumentKey(it.id)) },
            onShare = { doc ->
              scope.launch {
                runCatching { container.store.exportPdf(doc, container.settings.current.paperSize) }
                  .onSuccess { Sharing.sharePdf(context, it, doc.name) }
                  .onFailure { snackbar.showSnackbar(context.getString(R.string.error_generic)) }
              }
            },
            onRename = { doc, name -> container.appScope.launch { container.store.rename(doc.id, name) } },
            onDelete = { doc -> container.appScope.launch { container.store.delete(doc.id) } },
            onSettings = { backStack.add(SettingsKey) },
          )
        }
        entry<DocumentKey> { key ->
          DocumentRoute(
            id = key.id,
            snackbar = snackbar,
            onBack = { backStack.removeLastOrNull() },
            onClose = { backStack.remove(key) },
            onOpenPage = { backStack.add(PagesKey(key.id, it)) },
            onText = { backStack.add(TextKey(key.id)) },
          )
        }
        entry<PagesKey> { key ->
          DocumentLoader(key.id, onMissing = { backStack.remove(key) }) { vm, doc ->
            PageViewerScreen(
              doc = doc,
              initialPage = key.index,
              onBack = { backStack.removeLastOrNull() },
              onRotate = vm::rotate,
              onMove = vm::move,
              onDelete = vm::deletePage,
            )
          }
        }
        entry<TextKey> { key ->
          TextRoute(id = key.id, snackbar = snackbar, onBack = { backStack.removeLastOrNull() }, onClose = { backStack.remove(key) })
        }
        entry<ToolsKey> {
          ToolsScreen(
            sections =
              listOf(
                ToolSection(
                  R.string.tools_scan,
                  listOf(
                    Tool(R.drawable.ic_batch, R.string.batch_scan, R.string.batch_scan_body) { startScan() },
                    Tool(R.drawable.ic_split, R.string.split_scan, R.string.split_scan_body) { startScan(eachPage = true) },
                    Tool(R.drawable.ic_image, R.string.import_pictures, R.string.import_pictures_body) {
                      startScan(action = scanNew::pickPictures)
                    },
                    Tool(R.drawable.ic_camera, R.string.take_photo, R.string.take_photo_body) {
                      startScan(action = scanNew::takePhoto)
                    },
                  ),
                )
              ),
            onBack = { backStack.removeLastOrNull() },
          )
        }
        entry<SettingsKey> {
          SettingsScreen(
            settings = settings,
            version = BuildConfig.VERSION_NAME,
            onChange = container.settings::update,
            onBack = { backStack.removeLastOrNull() },
          )
        }
      },
  )
  ScannerDialogs(scanNew)
}

/** Shows [content] once document [id] is loaded; calls [onMissing] if it no longer exists. */
@Composable
private fun DocumentLoader(
  id: String,
  onMissing: () -> Unit,
  content: @Composable (DocumentViewModel, app.plainscan.data.ScanDocument) -> Unit,
) {
  val container = LocalContext.current.container
  val vm: DocumentViewModel = viewModel { DocumentViewModel(container, id) }
  val state by vm.state.collectAsStateWithLifecycle()
  when (val s = state) {
    DocState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    DocState.Missing -> LaunchedEffect(Unit) { onMissing() }
    is DocState.Ready -> content(vm, s.doc)
  }
}

@Composable
private fun DocumentRoute(
  id: String,
  snackbar: SnackbarHostState,
  onBack: () -> Unit,
  onClose: () -> Unit,
  onOpenPage: (Int) -> Unit,
  onText: () -> Unit,
) {
  val context = LocalContext.current
  val container = context.container
  val scope = rememberCoroutineScope()
  val settings by container.settings.state.collectAsStateWithLifecycle()

  DocumentLoader(id, onMissing = onClose) { vm, doc ->
    val busy by vm.busy.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }
    val addPages = rememberDocumentScanner(galleryImport = settings.galleryImport, onScanned = vm::addPages)
    ScannerDialogs(addPages)
    val saveToDevice =
      rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
          scope.launch {
            if (vm.writePdf(uri, context.contentResolver)) snackbar.showSnackbar(context.getString(R.string.saved_to_device))
          }
        }
      }

    DocumentScreen(
      doc = doc,
      busy = busy,
      snackbarHostState = snackbar,
      onBack = onBack,
      onSharePdf = { scope.launch { vm.exportPdf()?.let { Sharing.sharePdf(context, it, doc.name) } } },
      onShareImages = { scope.launch { vm.exportImages()?.let { Sharing.shareImages(context, it, doc.name) } } },
      onText = onText,
      onAddPages = addPages::launch,
      onSave = { saveToDevice.launch(safeFileName(doc.name) + ".pdf") },
      onPrint = { scope.launch { vm.exportPdf()?.let { Sharing.print(context, it, doc.name, doc.pageCount) } } },
      onRename = vm::rename,
      onDelete = {
        vm.delete()
        onClose()
      },
      onOpenPage = onOpenPage,
    )
  }
}

@Composable
private fun TextRoute(id: String, snackbar: SnackbarHostState, onBack: () -> Unit, onClose: () -> Unit) {
  val context = LocalContext.current
  DocumentLoader(id, onMissing = onClose) { vm, doc ->
    val reading by vm.readingText.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }
    // Opening this screen is a clear request for the text, whatever the background setting.
    LaunchedEffect(vm) { if (doc.pagesWithoutText.isNotEmpty()) vm.readText() }
    val scope = rememberCoroutineScope()
    TextScreen(
      doc = doc,
      working = reading,
      snackbarHostState = snackbar,
      onBack = onBack,
      onCopy = {
        Sharing.copyText(context, doc.fullText, doc.name)
        // Android 13+ shows its own confirmation when something is copied.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
          scope.launch { snackbar.showSnackbar(context.getString(R.string.copied)) }
        }
      },
      onShare = { Sharing.shareText(context, doc.fullText, doc.name) },
      onReadText = vm::readText,
    )
  }
}
