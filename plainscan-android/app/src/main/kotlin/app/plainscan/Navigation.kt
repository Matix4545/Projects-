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
import app.plainscan.ui.enhance.EnhanceScreen
import app.plainscan.ui.enhance.EnhanceViewModel
import app.plainscan.ui.library.LibraryScreen
import app.plainscan.ui.pages.PageViewerScreen
import app.plainscan.ui.common.formatSize
import app.plainscan.ui.settings.SettingsScreen
import app.plainscan.ui.sign.SignScreen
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
  // INE mode: at most two pages, the front then the back.
  val scanIdCard = rememberDocumentScanner(galleryImport = settings.galleryImport, pageLimit = 2, onScanned = main::saveIdCard)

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
            onIdCard = scanIdCard::launch,
            onTools = { backStack.add(ToolsKey) },
            onOpen = { backStack.add(DocumentKey(it.id)) },
            onShare = { doc ->
              scope.launch {
                val current = container.settings.current
                runCatching { container.store.exportPdf(doc, current.paperSize, current.exportSize) }
                  .onSuccess { Sharing.sharePdf(context, it.file, doc.name) }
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
        entry<SignKey> { key ->
          DocumentLoader(key.id, onMissing = { backStack.remove(key) }) { vm, doc ->
            val signatures by container.signatures.signatures.collectAsStateWithLifecycle()
            val busy by vm.busy.collectAsStateWithLifecycle()
            if (key.page !in doc.pages) {
              LaunchedEffect(Unit) { backStack.remove(key) }
              return@DocumentLoader
            }
            SignScreen(
              doc = doc,
              page = key.page,
              signatures = signatures,
              busy = busy,
              onBack = { backStack.removeLastOrNull() },
              onNewSignature = { bitmap -> container.appScope.launch { container.signatures.save(bitmap) } },
              onDeleteSignature = { file -> container.appScope.launch { container.signatures.delete(file) } },
              onApply = { file, box, color ->
                scope.launch {
                  if (vm.sign(key.page, file, box, color)) {
                    backStack.remove(key)
                    snackbar.showSnackbar(context.getString(R.string.signed))
                  }
                }
              },
            )
          }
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
              onSign = { page -> backStack.add(SignKey(key.id, page)) },
              onEnhance = { page -> backStack.add(EnhanceKey(key.id, page)) },
              snackbarHostState = snackbar,
            )
          }
        }
        entry<EnhanceKey> { key ->
          val vm: EnhanceViewModel = viewModel { EnhanceViewModel(container, key.id, key.page) }
          val state by vm.state.collectAsStateWithLifecycle()
          EnhanceScreen(
            state = state,
            onBack = { backStack.removeLastOrNull() },
            onChoose = vm::choose,
            onStrength = vm::setStrength,
            onSave = {
              scope.launch {
                if (vm.save()) {
                  backStack.remove(key)
                  snackbar.showSnackbar(context.getString(R.string.enhanced))
                } else {
                  snackbar.showSnackbar(context.getString(R.string.error_generic))
                }
              }
            },
          )
        }
        entry<TextKey> { key ->
          TextRoute(id = key.id, snackbar = snackbar, onBack = { backStack.removeLastOrNull() }, onClose = { backStack.remove(key) })
        }
        entry<ToolsKey> {
          ToolsScreen(
            sections =
              listOf(
                ToolSection(
                  R.string.tools_documents,
                  listOf(Tool(R.drawable.ic_id_card, R.string.id_card_tool, R.string.id_card_tool_body) { scanIdCard.launch() }),
                ),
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
  ScannerDialogs(scanIdCard)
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

    val hasWhatsApp = remember { Sharing.whatsApp(context) != null }
    /** Builds the PDF at the picked size, hands it to [send], then says if it was shrunk. */
    fun sharePdf(send: (java.io.File) -> Unit) {
      scope.launch {
        val export = vm.exportPdf() ?: return@launch
        send(export.file)
        val limit = settings.exportSize.limitBytes ?: return@launch
        if (!export.fits) snackbar.showSnackbar(context.getString(R.string.too_big, formatSize(export.bytes)))
        else if (doc.size > limit) snackbar.showSnackbar(context.getString(R.string.compressed_to, formatSize(export.bytes)))
      }
    }

    DocumentScreen(
      doc = doc,
      busy = busy,
      exportSize = settings.exportSize,
      hasWhatsApp = hasWhatsApp,
      snackbarHostState = snackbar,
      onBack = onBack,
      onSend = { sharePdf { Sharing.sendToWhatsApp(context, it, doc.name) } },
      onShare = { sharePdf { Sharing.sharePdf(context, it, doc.name) } },
      onExportSizeChange = { size -> container.settings.update { it.copy(exportSize = size) } },
      onShareImages = { scope.launch { vm.exportImages()?.let { Sharing.shareImages(context, it, doc.name) } } },
      onShareWord = { scope.launch { vm.exportDocx()?.let { Sharing.shareFile(context, it, Sharing.DOCX, doc.name) } } },
      onText = onText,
      onAddPages = addPages::launch,
      onSave = { saveToDevice.launch(safeFileName(doc.name) + ".pdf") },
      onPrint = { scope.launch { vm.exportOriginalPdf()?.let { Sharing.print(context, it, doc.name, doc.pageCount) } } },
      onRename = vm::rename,
      onDelete = {
        vm.delete()
        onClose()
      },
      onOpenPage = onOpenPage,
      onWatermarkChange = vm::setWatermark,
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
      onCopyValue = { label, value ->
        Sharing.copyText(context, value, label)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
          scope.launch { snackbar.showSnackbar(context.getString(R.string.copied_value, label)) }
        }
      },
    )
  }
}
