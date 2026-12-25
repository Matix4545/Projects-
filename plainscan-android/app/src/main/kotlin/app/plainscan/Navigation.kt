package app.plainscan

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import app.plainscan.backup.Backup
import app.plainscan.backup.CopyResult
import app.plainscan.data.ExportSize
import app.plainscan.data.ScanDocument
import app.plainscan.data.safeFileName
import app.plainscan.expense.Month
import app.plainscan.expense.today
import app.plainscan.expense.total
import app.plainscan.ocr.Found
import app.plainscan.pro.PlayProStore
import app.plainscan.pro.ProFeature
import app.plainscan.pro.ProOutcome
import app.plainscan.pro.ProPlans
import app.plainscan.pro.Trial
import app.plainscan.scan.ScannerDialogs
import app.plainscan.scan.rememberDocumentScanner
import app.plainscan.share.Contacts
import app.plainscan.share.Sharing
import app.plainscan.ui.backup.CopySheet
import app.plainscan.ui.backup.CopyStatus
import app.plainscan.ui.backup.LockedCopyDialog
import app.plainscan.ui.backup.copyProgress
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.SecondButton
import app.plainscan.ui.common.formatDate
import app.plainscan.ui.common.formatSize
import app.plainscan.ui.common.localMoney
import app.plainscan.ui.common.monthName
import app.plainscan.ui.contact.ContactScreen
import app.plainscan.ui.contact.ContactState
import app.plainscan.ui.contact.ContactViewModel
import app.plainscan.ui.crop.CropScreen
import app.plainscan.ui.crop.CropSubject
import app.plainscan.ui.crop.CropViewModel
import app.plainscan.ui.document.DocState
import app.plainscan.ui.document.DocumentScreen
import app.plainscan.ui.document.DocumentViewModel
import app.plainscan.ui.edit.EditScreen
import app.plainscan.ui.edit.EditViewModel
import app.plainscan.ui.enhance.EnhanceScreen
import app.plainscan.ui.enhance.EnhanceViewModel
import app.plainscan.ui.expense.ExpenseRoute
import app.plainscan.ui.expense.ExpensesRoute
import app.plainscan.ui.library.Errand
import app.plainscan.ui.library.LibraryScreen
import app.plainscan.ui.look.LookScreen
import app.plainscan.ui.merge.MergeScreen
import app.plainscan.ui.pages.PageViewerScreen
import app.plainscan.ui.pro.ProScreen
import app.plainscan.ui.protect.ProtectSheet
import app.plainscan.ui.protect.ProtectedScreen
import app.plainscan.ui.protect.rememberOwnerCheck
import app.plainscan.ui.settings.SettingsScreen
import app.plainscan.ui.sign.SignScreen
import app.plainscan.ui.statement.StatementScreen
import app.plainscan.ui.statement.StatementViewModel
import app.plainscan.ui.text.TextScreen
import app.plainscan.ui.tools.Tool
import app.plainscan.ui.tools.ToolSection
import app.plainscan.ui.tools.ToolsScreen
import app.plainscan.widget.ScanWidget
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the app was opened for, from one of its shortcuts, its widget or the notice of a trial. */
enum class LaunchFor {
  SCAN,
  SCAN_AND_SHARE,
  EXPENSES,
  PRO,
}

data class LaunchRequest(val purpose: LaunchFor, val stamp: Long = System.nanoTime())

@Composable
fun PlainScanNavigation(launchRequest: LaunchRequest?, onLaunchHandled: () -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val container = context.container
  val backStack = rememberNavBackStack(LibraryKey)
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val main: MainViewModel = viewModel { MainViewModel(container) }
  val settings by container.settings.state.collectAsStateWithLifecycle()
  val saving by main.saving.collectAsStateWithLifecycle()
  val look by main.look.collectAsStateWithLifecycle()
  val proState by container.pro.state.collectAsStateWithLifecycle()
  val pro = proState.active
  val activity = LocalActivity.current
  val ads = container.ads

  /** Runs [action] for people with Pro; for the rest, shows what [feature] is and what it costs. */
  fun withPro(feature: ProFeature, action: () -> Unit) {
    if (container.pro.state.value.active) action() else backStack.add(ProKey(feature))
  }
  val back: () -> Unit = {
    val left = backStack.removeLastOrNull()
    if (left is DocumentKey && backStack.lastOrNull() == LibraryKey) {
      if (container.offersPro()) backStack.add(ProKey(first = true)) else activity?.let(ads::documentLeft)
    }
  }

  // What the scan in progress is for. Saved, because the scanner is another app and this one
  // may be cleared from memory while it is open.
  var purpose by rememberSaveable { mutableStateOf(ScanPurpose.DOCUMENT) }
  val gallery = pro && settings.galleryImport
  /** What came of it is seen from the home page, which says what is being done; the expenses say so on theirs. */
  fun showProgress() {
    if (purpose != ScanPurpose.EXPENSE) backStack.home()
  }
  fun save(pages: List<Uri>) {
    if (pages.isNotEmpty()) showProgress()
    main.saveScan(pages, purpose)
  }
  val scanPages = rememberDocumentScanner(galleryImport = gallery) { save(it) }
  val scanCard = rememberDocumentScanner(galleryImport = gallery, pageLimit = 2) { save(it) }
  val scanOne = rememberDocumentScanner(galleryImport = gallery, pageLimit = 1) { save(it) }
  fun scan(next: ScanPurpose) {
    purpose = next
    when (next) {
      ScanPurpose.ID_CARD,
      ScanPurpose.CONTACT -> scanCard
      ScanPurpose.PASSPORT,
      ScanPurpose.EXPENSE,
      ScanPurpose.RESTORE -> scanOne
      else -> scanPages
    }.launch()
  }
  /** Opens one of Android's own screens for files; a few phones have none. */
  fun files(open: () -> Unit) {
    try {
      open()
    } catch (e: ActivityNotFoundException) {
      scope.launch { snackbar.showSnackbar(resources.getString(R.string.no_files_app)) }
    }
  }
  val pickFiles =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
      if (it.isNotEmpty()) showProgress()
      main.importFiles(it, purpose)
    }
  fun import(next: ScanPurpose) {
    purpose = next
    files { pickFiles.launch(arrayOf("application/pdf", "image/*")) }
  }
  // Copies of everything: the size of the one about to be saved, while saying what it is.
  val documents by main.documents.collectAsStateWithLifecycle()
  // Prices take a moment to come, so they are asked for before there is any use for them.
  val firstScan = !pro && !settings.proOffered && documents?.size == 1
  LaunchedEffect(firstScan) { if (firstScan) container.pro.loadPlans() }
  val expenses by container.expenses.expenses.collectAsStateWithLifecycle()
  val copying by container.backup.work.collectAsStateWithLifecycle()
  var copyBytes by rememberSaveable { mutableStateOf<Long?>(null) }
  val lockedCopy by container.backup.locked.collectAsStateWithLifecycle()
  val owner = rememberOwnerCheck()
  val saveCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(COPY_TYPES[0])) { if (it != null) container.backup.save(it) }
  val saveLockedCopy =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(LOCKED_COPY_TYPE)) { place ->
      val password = main.copyPassword
      main.copyPassword = null
      if (place != null && password != null) {
        container.backup.save(place, password)
      } else if (place != null) {
        // It would be a copy anyone can open, where one with a password was asked for.
        container.backup.discard(place)
        scope.launch { snackbar.showSnackbar(resources.getString(R.string.copy_password_gone)) }
      }
    }
  val openCopy = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) container.backup.restore(it) }
  fun explainCopy() {
    scope.launch { copyBytes = withContext(Dispatchers.IO) { documents.orEmpty().sumOf(container.store::bytes) } }
  }
  val restoreCopy = { files { openCopy.launch(COPY_TYPES) } }
  KeepScreenOn(copying != null)
  LaunchedEffect(container) { container.backup.results.collect { snackbar.showSnackbar(resources.describe(it)) } }

  // Protected documents stay open only while there is a screen about them. The wait is for the
  // one being left, which is still on its way out.
  val opened by container.store.opened.collectAsStateWithLifecycle()
  val shown = backStack.mapNotNullTo(HashSet()) { (it as? AboutDocument)?.about }
  LaunchedEffect(opened, shown) {
    if (opened.any { it !in shown }) {
      delay(LEAVING_MS)
      container.closeProtected(except = shown)
    }
  }
  /** Goes on with [then] at once, or, if any of [documents] is protected, once its owner has shown to be there. */
  fun asOwner(documents: List<ScanDocument>, then: () -> Unit) = if (documents.any { it.protected }) owner.ask(then) else then()

  // What is about to be scanned or picked from the phone's files, while asking which of the two.
  var choosing by rememberSaveable { mutableStateOf<ScanPurpose?>(null) }

  // The month of expenses being looked at, kept here so that saving one shows the month it is in.
  var expensesMonth by rememberSaveable { mutableIntStateOf(today().let { Month(it.year, it.month).index }) }

  LaunchedEffect(launchRequest) {
    val request = launchRequest ?: return@LaunchedEffect
    backStack.home()
    when (request.purpose) {
      LaunchFor.SCAN -> scan(if (settings.shareAfterScan) ScanPurpose.SHARE else ScanPurpose.DOCUMENT)
      LaunchFor.SCAN_AND_SHARE -> scan(ScanPurpose.SHARE)
      LaunchFor.EXPENSES -> withPro(ProFeature.EXPENSES) { backStack.add(ExpensesKey) }
      LaunchFor.PRO -> backStack.add(ProKey())
    }
    onLaunchHandled()
  }

  /**
   * Says what the scan [id] was taken for, and lets the person have just the document instead.
   * Only while they are where it left them: after that it has served its purpose.
   */
  fun explain(found: Found, id: String) {
    val here = backStack.last()
    scope.launch {
      main.look.first { it == null }
      val message = launch {
        val laidOut = found == Found.ID_CARD || found == Found.PASSPORT
        val answer =
          snackbar.showSnackbar(
            resources.getString(
              when (found) {
                Found.RECEIPT -> R.string.found_receipt
                Found.BUSINESS_CARD -> R.string.found_card
                Found.STATEMENT -> R.string.found_statement
                Found.ID_CARD -> R.string.found_id
                Found.PASSPORT -> R.string.found_passport
              }
            ),
            actionLabel = resources.getString(if (laidOut) R.string.undo else R.string.found_only_document),
            duration = SnackbarDuration.Long,
          )
        when {
          answer != SnackbarResult.ActionPerformed -> Unit
          laidOut -> container.appScope.launch { container.undoIdCard(id) }
          else -> backStack.remove(here)
        }
      }
      snapshotFlow { backStack.lastOrNull() }.first { it != here }
      message.cancel()
    }
  }

  LaunchedEffect(main) {
    main.events.collect { event ->
      when (event) {
        is MainEvent.Saved -> {
          backStack.home()
          // Next to the other expenses, not to the document: the next receipt is scanned from there.
          backStack.add(if (event.purpose == ScanPurpose.EXPENSE) ExpensesKey else DocumentKey(event.id))
          when (event.purpose) {
            ScanPurpose.EXPENSE -> backStack.add(ExpenseKey(document = event.id))
            ScanPurpose.STATEMENT -> backStack.add(StatementKey(event.id))
            ScanPurpose.CONTACT -> backStack.add(ContactKey(event.id))
            ScanPurpose.RESTORE -> event.firstPage?.let { backStack.add(EnhanceKey(event.id, it, restore = true)) }
            else -> Unit
          }
          // On top of the document, so going back leaves just that.
          event.found?.let { found ->
            when (found) {
              Found.RECEIPT -> backStack.add(ExpenseKey(document = event.id))
              Found.BUSINESS_CARD -> backStack.add(ContactKey(event.id))
              Found.STATEMENT -> backStack.add(StatementKey(event.id))
              Found.ID_CARD,
              Found.PASSPORT -> Unit
            }
            explain(found, event.id)
          }
          event.pdf?.let {
            Sharing.sharePdf(context, it, event.name)
            activity?.let(ads::documentSent)
          }
        }
        is MainEvent.SavedMany -> {
          backStack.home()
          snackbar.showSnackbar(resources.getQuantityString(R.plurals.saved_documents, event.count, event.count))
        }
        is MainEvent.Failed -> snackbar.showSnackbar(resources.getString(event.message))
      }
    }
  }

  /** Shows [content], about the document of [key], to the owner of it if it is protected. */
  @Composable
  fun Guarded(key: AboutDocument, content: @Composable () -> Unit) {
    val doc = documents?.find { it.id == key.about }
    if (doc?.locked == true) {
      ProtectedRoute(doc, onTop = backStack.lastOrNull() == key, snackbar, onRestoreCopy = restoreCopy, onBack = back)
    } else {
      content()
    }
  }

  // Kept running under the scan being watched, so that what comes of it is there when it is over.
  NavDisplay(
    backStack = backStack,
    onBack = back,
    modifier = if (look != null) Modifier.clearAndSetSemantics {} else Modifier,
    entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
    entryProvider =
      entryProvider {
        entry<LibraryKey> {
          var query by rememberSaveable { mutableStateOf("") }
          val ad by ads.card.collectAsStateWithLifecycle()
          val count = documents.orEmpty().size
          LifecycleResumeEffect(count, pro) {
            activity?.let { ads.homeShown(it, count) }
            onPauseOrDispose {}
          }
          LibraryScreen(
            documents = documents,
            ad = ad.takeIf { !pro },
            query = query,
            onQueryChange = { query = it },
            saving = saving,
            pro = pro,
            snackbarHostState = snackbar,
            onScan = { scan(if (settings.shareAfterScan) ScanPurpose.SHARE else ScanPurpose.DOCUMENT) },
            onErrand = { errand ->
              withPro(errand.feature) {
                when (errand) {
                  Errand.ID_CARD -> scan(ScanPurpose.ID_CARD)
                  Errand.PORTAL -> choosing = ScanPurpose.PORTAL
                  Errand.STATEMENT -> choosing = ScanPurpose.STATEMENT
                  Errand.EXPENSES -> backStack.add(ExpensesKey)
                }
              }
            },
            onTools = { backStack.add(ToolsKey) },
            onPro = { backStack.add(ProKey()) },
            onOpen = { backStack.add(DocumentKey(it.id)) },
            onShare = { doc ->
              scope.launch {
                runCatching { container.store.exportPdf(doc, container.settings.current.paperSize, container.exportSize) }
                  .onSuccess { Sharing.sharePdf(context, it.file, doc.title) }
                  .onFailure { snackbar.showSnackbar(resources.getString(R.string.error_file)) }
              }
            },
            onRename = { doc, name ->
              scope.launch {
                withContext(container.appScope.coroutineContext) { runCatching { container.store.rename(doc.id, name) } }
                  .onFailure { snackbar.showSnackbar(resources.getString(R.string.error_change)) }
              }
            },
            onDelete = { doc -> container.appScope.launch { container.store.delete(doc.id) } },
            onSettings = { backStack.add(SettingsKey) },
            working = copying?.let { copyProgress(it) },
            withoutCopy =
              if (copying != null) 0 else Backup.remindOf(documents.orEmpty(), settings.lastCopyAt, settings.copyDismissedAt, System.currentTimeMillis()),
            onSaveCopy = ::explainCopy,
            onDismissCopy = { container.settings.update { it.copy(copyDismissedAt = System.currentTimeMillis()) } },
            onRestoreCopy = restoreCopy,
            onOwner = { doc, then -> asOwner(listOf(doc), then) },
          )
        }
        entry<DocumentKey> { key ->
          Guarded(key) {
            DocumentRoute(
              id = key.id,
              snackbar = snackbar,
              onBack = back,
              onClose = { backStack.remove(key) },
              onOpenPage = { backStack.add(PagesKey(key.id, it)) },
              onOpen = { backStack.add(it) },
              onSent = { activity?.let(ads::documentSent) },
              withPro = ::withPro,
            )
          }
        }
        entry<SignKey> { key ->
          Guarded(key) {
            PageRoute(key.id, key.page, onMissing = { backStack.remove(key) }) { vm, doc ->
              val signatures by container.signatures.signatures.collectAsStateWithLifecycle()
              val busy by vm.busy.collectAsStateWithLifecycle()
              SignScreen(
                doc = doc,
                page = key.page,
                signatures = signatures,
                busy = busy,
                onBack = back,
                onNewSignature = { bitmap -> container.appScope.launch { container.signatures.save(bitmap) } },
                onDeleteSignature = { file -> container.appScope.launch { container.signatures.delete(file) } },
                onApply = { file, box, color ->
                  scope.launch {
                    if (vm.sign(key.page, file, box, color)) {
                      backStack.remove(key)
                      snackbar.showSnackbar(resources.getString(R.string.signed))
                    }
                  }
                },
              )
            }
          }
        }
        entry<PagesKey> { key ->
          Guarded(key) {
            DocumentLoader(key.id, onMissing = { backStack.remove(key) }) { vm, doc ->
              PageViewerScreen(
                doc = doc,
                initialPage = key.index,
                onBack = back,
                onRotate = vm::rotate,
                onMove = vm::move,
                onDelete = vm::deletePage,
                onCrop = { page -> backStack.add(CropKey(key.id, page)) },
                onSign = { page -> withPro(ProFeature.SIGN) { backStack.add(SignKey(key.id, page)) } },
                onEnhance = { page -> withPro(ProFeature.RESTORE) { backStack.add(EnhanceKey(key.id, page)) } },
                onEdit = { page -> withPro(ProFeature.EDIT) { backStack.add(EditKey(key.id, page)) } },
                pro = pro,
                snackbarHostState = snackbar,
              )
            }
          }
        }
        entry<EnhanceKey> { key ->
          Guarded(key) {
            val vm: EnhanceViewModel = viewModel { EnhanceViewModel(container, key.id, key.page, key.restore) }
            val state by vm.state.collectAsStateWithLifecycle()
            EnhanceScreen(
              state = state,
              onBack = back,
              onChoose = vm::choose,
              onStrength = vm::setStrength,
              onSave = {
                scope.launch {
                  if (vm.save()) {
                    backStack.remove(key)
                    snackbar.showSnackbar(resources.getString(R.string.enhanced))
                  } else {
                    snackbar.showSnackbar(resources.getString(R.string.error_change))
                  }
                }
              },
              restoring = key.restore,
            )
          }
        }
        entry<CropKey> { key ->
          Guarded(key) {
            val vm: CropViewModel = viewModel { CropViewModel(container, key.id, key.page) }
            val state by vm.state.collectAsStateWithLifecycle()
            BackHandler(enabled = state.subject == CropSubject.CARD_BACK) { vm.previous() }
            CropScreen(
              state = state,
              snackbarHostState = snackbar,
              onMoveCorner = vm::moveCorner,
              onAuto = vm::findSheet,
              onWhole = vm::wholePhoto,
              onNext = vm::next,
              onSave = {
                scope.launch {
                  if (vm.save()) {
                    backStack.remove(key)
                    snackbar.showSnackbar(resources.getString(R.string.enhanced))
                  } else {
                    snackbar.showSnackbar(resources.getString(R.string.error_change))
                  }
                }
              },
              onBack = { if (!vm.previous()) back() },
            )
          }
        }
        entry<EditKey> { key ->
          Guarded(key) {
            val vm: EditViewModel = viewModel { EditViewModel(container, key.id, key.page) }
            val state by vm.state.collectAsStateWithLifecycle()
            EditScreen(
              state = state,
              snackbarHostState = snackbar,
              onAdd = vm::add,
              onReplace = vm::replace,
              onUndo = vm::undo,
              onSave = {
                scope.launch {
                  if (vm.save()) {
                    backStack.remove(key)
                    snackbar.showSnackbar(resources.getString(R.string.enhanced))
                  } else {
                    snackbar.showSnackbar(resources.getString(R.string.error_change))
                  }
                }
              },
              onBack = back,
            )
          }
        }
        entry<TextKey> { key ->
          Guarded(key) {
            TextRoute(id = key.id, snackbar = snackbar, onBack = back, onClose = { backStack.remove(key) })
          }
        }
        entry<StatementKey> { key ->
          Guarded(key) {
            StatementRoute(
              key.id,
              snackbar,
              onBack = back,
              onClose = { backStack.remove(key) },
              onOpenPage = { backStack.add(PagesKey(key.id, it)) },
              onPick = { import(ScanPurpose.STATEMENT) },
              onScan = { scan(ScanPurpose.STATEMENT) },
            )
          }
        }
        entry<ContactKey> { key ->
          Guarded(key) {
            ContactRoute(key.id, snackbar, onBack = back, onClose = { backStack.remove(key) }, onOpenPage = { backStack.add(PagesKey(key.id, it)) })
          }
        }
        entry<ExpensesKey> {
          ExpensesRoute(
            month = Month.at(expensesMonth),
            saving = saving,
            snackbar = snackbar,
            onBack = back,
            onMonth = { expensesMonth = it.index },
            onScan = { scan(ScanPurpose.EXPENSE) },
            onPick = { import(ScanPurpose.EXPENSE) },
            onAdd = { backStack.add(ExpenseKey()) },
            onOpen = { backStack.add(ExpenseKey(expense = it.id)) },
          )
        }
        entry<ExpenseKey> { key ->
          Guarded(key) {
            ExpenseRoute(
              scan = key.document,
              expenseId = key.expense,
              snackbar = snackbar,
              onBack = back,
              onOpenPage = { document, index -> backStack.add(PagesKey(document, index)) },
              onSaved = { expense ->
                expensesMonth = expense.month.index
                backStack.remove(key)
                scope.launch {
                  val elsewhere = ExpensesKey !in backStack
                  val spent = container.expenses.all().filter { it.month == expense.month }.total()
                  val answer =
                    snackbar.showSnackbar(
                      resources.getString(R.string.expense_saved, localMoney(spent), monthName(expense.month)),
                      actionLabel = if (elsewhere) resources.getString(R.string.expense_see_all) else null,
                      duration = SnackbarDuration.Short,
                    )
                  if (answer == SnackbarResult.ActionPerformed && ExpensesKey !in backStack) backStack.add(ExpensesKey)
                }
              },
              onGone = { backStack.remove(key) },
            )
          }
        }
        entry<MergeKey> {
          MergeScreen(
            documents = documents.orEmpty(),
            busy = saving,
            onBack = back,
            onMerge = { ids -> asOwner(documents.orEmpty().filter { it.id in ids }) { main.merge(ids) } },
          )
        }
        entry<ProKey> { key -> ProRoute(key.feature, key.first, snackbar, onClose = { backStack.remove(key) }) }
        entry<ToolsKey> {
          fun tool(icon: Int, title: Int, body: Int, feature: ProFeature?, action: () -> Unit) =
            Tool(icon, title, body, pro = feature != null && !pro) { if (feature == null) action() else withPro(feature, action) }
          ToolsScreen(
            sections =
              listOf(
                ToolSection(
                  R.string.tools_scan,
                  listOf(
                    tool(R.drawable.ic_batch, R.string.batch_scan, R.string.batch_scan_body, null) { scan(ScanPurpose.DOCUMENT) },
                    tool(R.drawable.ic_camera, R.string.take_photo, R.string.take_photo_body, null) {
                      purpose = ScanPurpose.DOCUMENT
                      scanPages.takePhoto()
                    },
                    tool(R.drawable.ic_split, R.string.split_scan, R.string.split_scan_body, ProFeature.SPLIT) { scan(ScanPurpose.EACH_PAGE) },
                  ),
                ),
                ToolSection(
                  R.string.tools_documents,
                  listOf(
                    tool(R.drawable.ic_id_card, R.string.id_card_tool, R.string.id_card_tool_body, ProFeature.ID_CARD) {
                      scan(ScanPurpose.ID_CARD)
                    },
                    tool(R.drawable.ic_passport, R.string.passport_tool, R.string.passport_tool_body, ProFeature.ID_CARD) {
                      scan(ScanPurpose.PASSPORT)
                    },
                    tool(R.drawable.ic_bank, R.string.statement_tool, R.string.statement_tool_body, ProFeature.STATEMENT) {
                      choosing = ScanPurpose.STATEMENT
                    },
                    tool(R.drawable.ic_contact, R.string.contact_tool, R.string.contact_tool_body, ProFeature.CONTACT) {
                      choosing = ScanPurpose.CONTACT
                    },
                    tool(R.drawable.ic_receipt, R.string.expense_tool, R.string.expense_tool_body, ProFeature.EXPENSES) {
                      backStack.add(ExpensesKey)
                    },
                    tool(R.drawable.ic_enhance, R.string.restore_tool, R.string.restore_tool_body, ProFeature.RESTORE) {
                      scan(ScanPurpose.RESTORE)
                    },
                  ),
                ),
                ToolSection(
                  R.string.tools_files,
                  listOf(
                    tool(R.drawable.ic_import, R.string.import_tool, R.string.import_tool_body, ProFeature.IMPORT) {
                      import(ScanPurpose.DOCUMENT)
                    },
                    tool(R.drawable.ic_merge, R.string.merge_tool, R.string.merge_tool_body, ProFeature.MERGE) { backStack.add(MergeKey) },
                  ),
                ),
              ),
            onBack = back,
          )
        }
        entry<SettingsKey> {
          val adChoices by ads.privacyChoices.collectAsStateWithLifecycle()
          LaunchedEffect(pro) { if (!pro) container.pro.loadPlans() }
          SettingsScreen(
            settings = settings,
            version = BuildConfig.VERSION_NAME,
            pro = pro,
            snackbarHostState = snackbar,
            onChange = container.settings::update,
            onExportSizeChange = { size -> pickExportSize(size, container, ::withPro) },
            onLockChange = { on ->
              when {
                !on -> container.settings.update { it.copy(lock = false) }
                else ->
                  withPro(ProFeature.LOCK) {
                    if (container.lock.available) container.settings.update { it.copy(lock = true) }
                    else scope.launch { snackbar.showSnackbar(resources.getString(R.string.lock_needs_pin)) }
                  }
              }
            },
            onRecognizeChange = { on ->
              // It takes the text to know what a paper is.
              withPro(ProFeature.RECOGNIZE) { container.settings.update { it.copy(recognizeScans = on, recognizeText = it.recognizeText || on) } }
            },
            onGalleryChange = { on -> withPro(ProFeature.IMPORT) { container.settings.update { it.copy(galleryImport = on) } } },
            onPro = { backStack.add(ProKey()) },
            onWidget = if (remember { ScanWidget.canBeOffered(context) }) ({ ScanWidget.offer(context) }) else null,
            onAdChoices = if (adChoices && !pro) ({ activity?.let(ads::openPrivacyChoices) }) else null,
            copy =
              CopyStatus(
                documents = documents.orEmpty().size,
                expenses = expenses.orEmpty().size,
                pending = Backup.withoutCopy(documents.orEmpty(), settings.lastCopyAt).size,
                expensesPending = expenses.orEmpty().any { it.updatedAt > settings.lastCopyAt },
                lastCopyAt = settings.lastCopyAt,
                work = copying,
              ),
            onSaveCopy = ::explainCopy,
            onRestoreCopy = restoreCopy,
            trialEnds = container.trial.running?.takeIf { pro }?.let { formatDate(it.endsAt) },
            trialDays = (proState.plans as? ProPlans.Ready)?.trialDays ?: 0,
            onBack = back,
          )
        }
      },
  )
  look?.let { key(it.id) { LookScreen(it, onOver = main::lookAway) } }
  choosing?.let { next ->
    SourceSheet(
      purpose = next,
      onDismiss = { choosing = null },
      onScan = {
        choosing = null
        scan(next)
      },
      onPick = {
        choosing = null
        import(next)
      },
    )
  }
  copyBytes?.let { bytes ->
    CopySheet(
      documents = documents.orEmpty().size,
      bytes = bytes,
      needsPassword = documents.orEmpty().any { it.protected },
      withPassword = settings.copyPassword,
      onDismiss = { copyBytes = null },
      onChoose = { password ->
        val name = resources.getString(R.string.copy_file_name, today().iso)
        // Whoever has the copy and its password has the documents, so it takes the owner to make one.
        asOwner(documents.orEmpty()) {
          copyBytes = null
          container.settings.update { it.copy(copyPassword = password != null) }
          main.copyPassword = password
          files { if (password == null) saveCopy.launch("$name.zip") else saveLockedCopy.launch("$name.escaneaya") }
        }
      },
    )
  }
  lockedCopy?.let { copy ->
    LockedCopyDialog(copy.wrong, onDismiss = container.backup::leaveLocked, onOpen = { container.backup.restore(copy.source, it) })
  }
  ScannerDialogs(scanPages)
  ScannerDialogs(scanCard)
  ScannerDialogs(scanOne)
}

/** Longer than it takes for a screen to go away. */
private const val LEAVING_MS = 1_000L

/** Only the app can tell what is in a copy with a password. */
private const val LOCKED_COPY_TYPE = "application/octet-stream"

/** What a copy is to the phone's files; places that keep files don't all call a zip the same. */
private val COPY_TYPES =
  arrayOf("application/zip", "application/x-zip-compressed", "application/x-zip", "application/octet-stream", "application/x-compressed", "multipart/x-zip")

/** How saving a copy or bringing one back went, in words. */
private fun Resources.describe(result: CopyResult): String =
  when (result) {
    CopyResult.Saved -> getString(R.string.copy_saved)
    CopyResult.NotSaved -> getString(R.string.copy_not_saved)
    is CopyResult.Restored ->
      when {
        result.documents > 0 -> getQuantityString(R.plurals.copy_restored, result.documents, result.documents)
        result.expenses > 0 -> getString(R.string.copy_restored_expenses)
        else -> getString(R.string.copy_nothing_new)
      }
    is CopyResult.Incomplete -> getString(R.string.copy_incomplete, result.documents, result.total)
    CopyResult.NotACopy -> getString(R.string.copy_not_a_copy)
    CopyResult.NoSpace -> getString(R.string.copy_no_space)
    CopyResult.NotRestored -> getString(R.string.copy_not_restored)
  }

/** A phone that goes to sleep halfway through a long copy may never finish it. */
@Composable
private fun KeepScreenOn(on: Boolean) {
  val view = LocalView.current
  DisposableEffect(view, on) {
    view.keepScreenOn = on
    onDispose { view.keepScreenOn = false }
  }
}

/** Back to the library, whatever was open on top of it. */
private fun NavBackStack<NavKey>.home() {
  while (size > 1) removeLastOrNull()
}

/** Sending the original is free; making a PDF lighter is part of Pro. */
private fun pickExportSize(size: ExportSize, container: AppContainer, withPro: (ProFeature, () -> Unit) -> Unit) {
  val pick = { container.settings.update { it.copy(exportSize = size) } }
  if (size == ExportSize.ORIGINAL) pick() else withPro(ProFeature.LIGHT_PDF, pick)
}

/** What to ask, and what to answer, about something that can be scanned or picked. */
private class Source(val title: Int, val body: Int, val pick: Int, val scan: Int)

private val STATEMENT_SOURCE = Source(R.string.statement_source, R.string.statement_source_body, R.string.statement_pick, R.string.statement_scan)
private val PORTAL_SOURCE = Source(R.string.portal_source, R.string.portal_source_body, R.string.portal_pick, R.string.portal_scan)
private val CONTACT_SOURCE = Source(R.string.contact_tool, R.string.contact_source_body, R.string.contact_pick, R.string.contact_scan)

/** "Scan it or pick the file?" A PDF from the bank reads better than its photo; a heavy PDF only needs shrinking. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceSheet(purpose: ScanPurpose, onDismiss: () -> Unit, onScan: () -> Unit, onPick: () -> Unit) {
  val source =
    when (purpose) {
      ScanPurpose.STATEMENT -> STATEMENT_SOURCE
      ScanPurpose.CONTACT -> CONTACT_SOURCE
      else -> PORTAL_SOURCE
    }
  // The PDF from the bank and the heavy PDF are better picked; a card is usually in the hand.
  val scanFirst = purpose == ScanPurpose.CONTACT
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(stringResource(source.title), style = MaterialTheme.typography.headlineSmall)
      Text(
        stringResource(source.body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      // The best way to go is the button that stands out; the other is there if it's needed.
      if (scanFirst) {
        MainButton(stringResource(source.scan), onScan, Modifier.fillMaxWidth(), icon = R.drawable.ic_scan)
        SecondButton(stringResource(source.pick), onPick, Modifier.fillMaxWidth(), icon = R.drawable.ic_import)
      } else {
        MainButton(stringResource(source.pick), onPick, Modifier.fillMaxWidth(), icon = R.drawable.ic_import)
        SecondButton(stringResource(source.scan), onScan, Modifier.fillMaxWidth(), icon = R.drawable.ic_scan)
      }
    }
  }
}

/**
 * In the place of a screen about protected document [doc] until its owner opens it. It asks by
 * itself, once, as soon as it is what the person is looking at.
 */
@Composable
private fun ProtectedRoute(doc: ScanDocument, onTop: Boolean, snackbar: SnackbarHostState, onRestoreCopy: () -> Unit, onBack: () -> Unit) {
  val container = LocalContext.current.container
  val scope = rememberCoroutineScope()
  val appLocked by container.lock.locked.collectAsStateWithLifecycle()
  val owner = rememberOwnerCheck()
  var asked by rememberSaveable { mutableStateOf(false) }
  var lost by rememberSaveable { mutableStateOf(false) }
  fun open() {
    scope.launch { lost = !container.store.open(doc.id) }
  }
  LaunchedEffect(onTop, appLocked) {
    if (!onTop || appLocked || asked) return@LaunchedEffect
    asked = true
    if (container.lock.justUnlocked) open() else owner.ask(::open)
  }
  ProtectedScreen(doc.title, lost, snackbar, onOpen = { owner.ask(::open) }, onRestoreCopy = onRestoreCopy, onBack = onBack)
}

/** Shows [content] once document [id] is loaded; calls [onMissing] if it no longer exists. */
@Composable
private fun DocumentLoader(id: String, onMissing: () -> Unit, content: @Composable (DocumentViewModel, ScanDocument) -> Unit) {
  val container = LocalContext.current.container
  val vm: DocumentViewModel = viewModel { DocumentViewModel(container, id) }
  val state by vm.state.collectAsStateWithLifecycle()
  when (val s = state) {
    DocState.Loading -> Scaffold(topBar = { InkTopBar(title = "", onBack = onMissing, busy = true) }) { Box(Modifier.padding(it).fillMaxSize()) }
    DocState.Missing -> LaunchedEffect(Unit) { onMissing() }
    is DocState.Ready -> content(vm, s.doc)
  }
}

/** Like [DocumentLoader], for a screen about one [page] that may have been replaced or deleted. */
@Composable
private fun PageRoute(id: String, page: String, onMissing: () -> Unit, content: @Composable (DocumentViewModel, ScanDocument) -> Unit) {
  DocumentLoader(id, onMissing) { vm, doc -> if (page in doc.pages) content(vm, doc) else LaunchedEffect(Unit) { onMissing() } }
}

@Composable
private fun DocumentRoute(
  id: String,
  snackbar: SnackbarHostState,
  onBack: () -> Unit,
  onClose: () -> Unit,
  onOpenPage: (Int) -> Unit,
  onOpen: (NavKey) -> Unit,
  onSent: () -> Unit,
  withPro: (ProFeature, () -> Unit) -> Unit,
) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val container = context.container
  val scope = rememberCoroutineScope()
  val settings by container.settings.state.collectAsStateWithLifecycle()
  val proState by container.pro.state.collectAsStateWithLifecycle()
  val expenses by container.expenses.expenses.collectAsStateWithLifecycle()

  DocumentLoader(id, onMissing = onClose) { vm, doc ->
    val busy by vm.busy.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(resources.getString(it)) } }
    val addPages = rememberDocumentScanner(galleryImport = proState.active && settings.galleryImport, onScanned = vm::addPages)
    ScannerDialogs(addPages)
    val saveToDevice =
      rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Sharing.PDF)) { uri ->
        if (uri != null) {
          scope.launch {
            if (vm.writePdf(uri, context.contentResolver)) {
              onSent()
              snackbar.showSnackbar(resources.getString(R.string.saved_pdf))
            }
          }
        }
      }

    var explaining by rememberSaveable { mutableStateOf(false) }
    fun protect() {
      explaining = false
      container.settings.update { it.copy(protectExplained = true) }
      scope.launch { if (vm.protect()) snackbar.showSnackbar(resources.getString(R.string.protect_done)) }
    }
    if (explaining) ProtectSheet(onDismiss = { explaining = false }, onProtect = ::protect)

    val hasWhatsApp = remember { Sharing.whatsApp(context) != null }
    /** Builds the PDF at the picked size, hands it to [send], then says if it was shrunk. */
    fun sharePdf(send: (File) -> Unit) {
      scope.launch {
        val limit = container.exportSize.limitBytes
        val export = vm.exportPdf() ?: return@launch
        send(export.file)
        onSent()
        if (limit == null) return@launch
        if (!export.fits) snackbar.showSnackbar(resources.getString(R.string.too_big, formatSize(export.bytes)))
        else if (doc.size > limit) snackbar.showSnackbar(resources.getString(R.string.compressed_to, formatSize(export.bytes)))
      }
    }

    DocumentScreen(
      doc = doc,
      busy = busy,
      pro = proState.active,
      exportSize = if (proState.active) settings.exportSize else ExportSize.ORIGINAL,
      hasWhatsApp = hasWhatsApp,
      snackbarHostState = snackbar,
      onBack = onBack,
      onSend = { sharePdf { Sharing.sendToWhatsApp(context, it, doc.title) } },
      onShare = { sharePdf { Sharing.sharePdf(context, it, doc.title) } },
      onExportSizeChange = { size -> pickExportSize(size, container, withPro) },
      onShareImages = {
        withPro(ProFeature.CONVERT) { scope.launch { vm.exportImages()?.let { Sharing.shareImages(context, it, doc.title) } } }
      },
      onShareWord = {
        withPro(ProFeature.CONVERT) {
          scope.launch { vm.exportDocx()?.let { Sharing.shareFile(context, it, Sharing.DOCX, doc.title) } }
        }
      },
      onStatement = { withPro(ProFeature.STATEMENT) { onOpen(StatementKey(id)) } },
      onContact = { withPro(ProFeature.CONTACT) { onOpen(ContactKey(id)) } },
      onExpense = { withPro(ProFeature.EXPENSES) { onOpen(ExpenseKey(document = id)) } },
      inExpenses = expenses.orEmpty().any { it.documentId == id },
      onIdCard = { withPro(ProFeature.ID_CARD) { scope.launch { vm.makeIdCard() } } },
      onUndoIdCard = { scope.launch { vm.undoIdCard() } },
      onText = { withPro(ProFeature.TEXT) { onOpen(TextKey(id)) } },
      onAddPages = addPages::launch,
      onSave = { saveToDevice.launch(safeFileName(doc.name) + ".pdf") },
      onPrint = { scope.launch { vm.exportOriginalPdf()?.let { Sharing.print(context, it, doc.title, doc.pageCount) } } },
      onRename = vm::rename,
      onDelete = {
        vm.delete()
        onClose()
      },
      onOpenPage = onOpenPage,
      onWatermarkChange = vm::setWatermark,
      askToProtect = settings.askToProtect && (proState.active || !settings.protectDeclined),
      onProtect = {
        withPro(ProFeature.PROTECT) {
          when {
            !container.lock.available -> scope.launch { snackbar.showSnackbar(resources.getString(R.string.lock_needs_pin)) }
            settings.protectExplained -> protect()
            else -> explaining = true
          }
        }
      },
      onDeclineProtection = {
        vm.declineProtection()
        if (!proState.active) container.settings.update { it.copy(protectDeclined = true) }
      },
      onUnprotect = { scope.launch { if (vm.unprotect()) snackbar.showSnackbar(resources.getString(R.string.protect_off)) } },
    )
  }
}

@Composable
private fun StatementRoute(
  id: String,
  snackbar: SnackbarHostState,
  onBack: () -> Unit,
  onClose: () -> Unit,
  onOpenPage: (Int) -> Unit,
  onPick: () -> Unit,
  onScan: () -> Unit,
) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val container = context.container
  val scope = rememberCoroutineScope()
  DocumentLoader(id, onMissing = onClose) { _, doc ->
    val vm: StatementViewModel = viewModel { StatementViewModel(container, id) }
    val state by vm.state.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    val hasWhatsApp = remember { Sharing.whatsApp(context) != null }
    fun withWorkbook(send: (File) -> Unit) {
      scope.launch {
        busy = true
        val file = vm.export()
        busy = false
        if (file != null) send(file) else snackbar.showSnackbar(resources.getString(R.string.error_file))
      }
    }
    val saveToDevice =
      rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Sharing.XLSX)) { uri ->
        if (uri != null) {
          scope.launch {
            val saved = vm.save(uri, context.contentResolver)
            snackbar.showSnackbar(resources.getString(if (saved) R.string.saved_excel else R.string.error_file))
          }
        }
      }
    StatementScreen(
      title = doc.title,
      state = state,
      hasWhatsApp = hasWhatsApp,
      busy = busy,
      snackbarHostState = snackbar,
      onBack = onBack,
      onRetry = vm::read,
      onPick = onPick,
      onScan = onScan,
      onOpenPage = onOpenPage,
      onSend = { withWorkbook { Sharing.sendToWhatsApp(context, it, doc.title, Sharing.XLSX) } },
      onShare = { withWorkbook { Sharing.shareFile(context, it, Sharing.XLSX, doc.title) } },
      onSave = { saveToDevice.launch(safeFileName(doc.name) + ".xlsx") },
    )
  }
}

@Composable
private fun ContactRoute(id: String, snackbar: SnackbarHostState, onBack: () -> Unit, onClose: () -> Unit, onOpenPage: (Int) -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val container = context.container
  val scope = rememberCoroutineScope()
  DocumentLoader(id, onMissing = onClose) { _, doc ->
    val vm: ContactViewModel = viewModel { ContactViewModel(container, id) }
    var busy by remember { mutableStateOf(false) }
    val contacts =
      rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
          val name = (vm.state as? ContactState.Ready)?.card?.title.orEmpty().trim()
          val done = if (name.isEmpty()) resources.getString(R.string.contact_saved) else resources.getString(R.string.contact_saved_name, name)
          scope.launch { snackbar.showSnackbar(done) }
        }
      }
    ContactScreen(
      doc = doc,
      state = vm.state,
      busy = busy,
      snackbarHostState = snackbar,
      onBack = onBack,
      onRetry = vm::read,
      onChange = vm::change,
      onOpenPage = onOpenPage,
      onSave = {
        val card = (vm.state as? ContactState.Ready)?.card?.tidy()
        if (card != null) {
          try {
            contacts.launch(Contacts.insert(card))
          } catch (e: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.contact_no_app)) }
          }
        }
      },
      onShare = {
        scope.launch {
          busy = true
          val file = vm.export()
          busy = false
          if (file != null) Sharing.shareFile(context, file, Contacts.VCARD, doc.title) else snackbar.showSnackbar(resources.getString(R.string.error_file))
        }
      },
    )
  }
}

@Composable
private fun ProRoute(feature: ProFeature?, first: Boolean, snackbar: SnackbarHostState, onClose: () -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val activity = LocalActivity.current
  val store = context.container.pro
  val trial = context.container.trial
  // Asked for when there is a notice to give; saying no only means that there won't be one.
  val notices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  val scope = rememberCoroutineScope()
  val state by store.state.collectAsStateWithLifecycle()
  var busy by remember { mutableStateOf(false) }
  LaunchedEffect(store) { store.loadPlans() }
  fun work(block: suspend () -> Int?) {
    if (busy) return
    scope.launch {
      busy = true
      val message = runCatching { block() }.getOrDefault(R.string.pro_failed)
      busy = false
      if (message != null) snackbar.showSnackbar(resources.getString(message))
    }
  }
  ProScreen(
    state = state,
    feature = feature,
    first = first,
    trial = if (state.active) trial.running else null,
    removesAds = context.container.ads.included,
    busy = busy,
    snackbarHostState = snackbar,
    onBuy = { plan ->
      val host = activity ?: return@ProScreen
      work {
        when (store.buy(host, plan)) {
          ProOutcome.ACTIVE -> {
            trial.begin(plan)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && Trial.noticeAt(0, plan.trialDays) != null && !trial.canNotify) {
              notices.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            R.string.pro_active_now
          }
          ProOutcome.PENDING -> R.string.pro_pending
          ProOutcome.CANCELLED -> null
          ProOutcome.FAILED -> R.string.pro_failed
        }
      }
    },
    onRestore = { work { if (store.restore()) R.string.pro_active_now else R.string.pro_not_found } },
    onManage = {
      val page = "https://play.google.com/store/account/subscriptions?sku=${PlayProStore.PRODUCT}&package=${context.packageName}"
      try {
        context.startActivity(Intent(Intent.ACTION_VIEW, page.toUri()))
      } catch (e: ActivityNotFoundException) {
        work { R.string.pro_failed }
      }
    },
    onRetry = store::loadPlans,
    onClose = onClose,
  )
}

@Composable
private fun TextRoute(id: String, snackbar: SnackbarHostState, onBack: () -> Unit, onClose: () -> Unit) {
  val context = LocalContext.current
  val resources = LocalResources.current
  DocumentLoader(id, onMissing = onClose) { vm, doc ->
    val reading by vm.readingText.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(resources.getString(it)) } }
    // Opening this screen is a clear request for the text, whatever the background setting.
    LaunchedEffect(vm) { if (doc.pagesWithoutText.isNotEmpty()) vm.readText() }
    val scope = rememberCoroutineScope()
    TextScreen(
      doc = doc,
      working = reading,
      snackbarHostState = snackbar,
      onBack = onBack,
      onCopy = {
        Sharing.copyText(context, doc.fullText, doc.title)
        // Android 13+ shows its own confirmation when something is copied.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
          scope.launch { snackbar.showSnackbar(resources.getString(R.string.copied)) }
        }
      },
      onShare = { Sharing.shareText(context, doc.fullText, doc.title) },
      onReadText = vm::readText,
      onCopyValue = { label, value ->
        Sharing.copyText(context, value, label)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
          scope.launch { snackbar.showSnackbar(resources.getString(R.string.copied_value, label)) }
        }
      },
    )
  }
}
