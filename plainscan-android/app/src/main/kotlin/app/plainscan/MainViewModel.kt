package app.plainscan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.data.CardFormat
import app.plainscan.data.DocNames
import app.plainscan.data.ExportSize
import app.plainscan.data.Paper
import app.plainscan.data.LockedPdfException
import app.plainscan.data.ScanDocument
import app.plainscan.ocr.Found
import app.plainscan.ocr.Sighting
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the pages being scanned or picked are for. */
enum class ScanPurpose {
  /** One document with every page. */
  DOCUMENT,
  /** The same, handed to the share menu as soon as it is saved. */
  SHARE,
  /** A document per page, for a stack of receipts. */
  EACH_PAGE,
  /** A PDF light enough for the portals of SAT, IMSS and the like. */
  PORTAL,
  /** A bank statement, to be read into Excel. */
  STATEMENT,
  /** An old or faded paper, to be brought back by hand. */
  RESTORE,
  /** The two sides of an ID card, on one page. */
  ID_CARD,
  /** A passport's photo page, true to size on one page. */
  PASSPORT,
  /** A business card, to save whose it is as a contact. */
  CONTACT,
  /** A receipt, to write down what was spent. */
  EXPENSE,
}

sealed interface MainEvent {
  /**
   * The document [id] was saved for [purpose]; [pdf] is set when it should be shared right away,
   * and [found] when a scan like any other turned out to be something to go on with.
   */
  data class Saved(
    val id: String,
    val name: String,
    val purpose: ScanPurpose,
    val firstPage: String?,
    val pdf: File? = null,
    val found: Found? = null,
  ) : MainEvent

  /** A scan was saved as [count] separate documents, one per page. */
  data class SavedMany(val count: Int) : MainEvent

  data class Failed(val message: Int) : MainEvent
}

/**
 * A scan on its way to being a document, as it is shown meanwhile: the [photo] that came out of
 * the scanner (null if it was picked), the first [page] once it is saved, whether it is being
 * [read] to tell what it is, and what was [seen]. [done] when there is nothing more to wait for.
 */
data class Look(
  val id: Int,
  val photo: Uri? = null,
  val page: File? = null,
  val read: Boolean = false,
  val seen: Sighting? = null,
  val done: Boolean = false,
)

/** Turns finished scans into documents. Lives as long as the activity's screen. */
class MainViewModel(private val container: AppContainer) : ViewModel() {
  /** All documents, delivered on the main thread for the library screen. */
  val documents: StateFlow<List<ScanDocument>?> =
    container.store.documents.stateIn(viewModelScope, SharingStarted.Eagerly, container.store.documents.value)

  /**
   * The password for the copy being saved, while the person picks the place for it. Only here, in
   * memory: gone if Android clears the app meanwhile, and then it has to be typed again.
   */
  var copyPassword: String? = null

  private val _saving = MutableStateFlow(false)
  val saving: StateFlow<Boolean> = _saving.asStateFlow()
  private val _look = MutableStateFlow<Look?>(null)

  /** The scan to be watched while it becomes a document, or null when there is none. */
  val look: StateFlow<Look?> = _look.asStateFlow()
  private val _events = Channel<MainEvent>(Channel.BUFFERED)
  val events = _events.receiveAsFlow()

  private var looks = 0

  /** The scan isn't being watched anymore: it was over, or the person had something else to do. */
  fun lookAway() {
    _look.value = null
  }

  /** Saves what came out of the scanner (or the camera, or the picker standing in for it). */
  fun saveScan(pages: List<Uri>, purpose: ScanPurpose) {
    if (pages.isEmpty()) return
    val now = System.currentTimeMillis()
    when (purpose) {
      ScanPurpose.EACH_PAGE -> if (pages.size > 1) saveEachPage(pages) else saveScan(pages, ScanPurpose.DOCUMENT)
      ScanPurpose.ID_CARD -> save(purpose) { container.store.createIdCard(pages[0], pages.getOrNull(1), DocNames.typed(Paper.ID_CARD, now), container.idOnA4, crop, container.idFormat) }
      ScanPurpose.PASSPORT -> save(purpose) { container.store.createIdCard(pages[0], null, DocNames.typed(Paper.PASSPORT, now), container.idOnA4, crop, CardFormat.PASSPORT) }
      ScanPurpose.STATEMENT -> save(purpose) { container.store.create(pages, DocNames.typed(Paper.STATEMENT, now), enhance = enhance, crop = crop) }
      ScanPurpose.EXPENSE -> save(purpose) { container.store.create(pages, DocNames.typed(Paper.RECEIPT, now), enhance = enhance, crop = crop) }
      // A card is made of colours and small print: cleaning it like a sheet of paper could lose some.
      ScanPurpose.CONTACT -> save(purpose) { container.store.create(pages, DocNames.typed(Paper.BUSINESS_CARD, now), crop = crop) }
      // Restoring starts from the photo itself, not from a page that was cleaned up already.
      ScanPurpose.RESTORE -> save(purpose) { container.store.create(pages, DocNames.scan(now), crop = crop) }
      ScanPurpose.DOCUMENT -> save(purpose, photo = pages[0]) { container.store.create(pages, DocNames.scan(now), enhance = enhance, crop = crop) }
      ScanPurpose.PORTAL,
      ScanPurpose.SHARE -> save(purpose) { container.store.create(pages, DocNames.scan(now), enhance = enhance, crop = crop) }
    }
  }

  /** Turns PDFs and pictures picked from the phone into one document. */
  fun importFiles(files: List<Uri>, purpose: ScanPurpose) {
    if (files.isEmpty()) return
    save(purpose, failure = R.string.error_import) {
      val imported = container.importer.read(files)
      val now = System.currentTimeMillis()
      val paper =
        when (purpose) {
          ScanPurpose.STATEMENT -> Paper.STATEMENT
          ScanPurpose.CONTACT -> Paper.BUSINESS_CARD
          ScanPurpose.EXPENSE -> Paper.RECEIPT
          else -> null
        }
      container.store.create(
        imported.pages,
        paper?.let { DocNames.typed(it, now) } ?: imported.name ?: DocNames.scan(now),
        autoNamed = paper != null || imported.name == null,
        // Pages drawn from a PDF are clean and straight already.
        enhance = enhance && !imported.fromPdf && paper != Paper.BUSINESS_CARD,
        crop = crop && !imported.fromPdf,
      )
    }
  }

  /** Joins [ids], in that order, into a new document. */
  fun merge(ids: List<String>) = save(ScanPurpose.DOCUMENT, scanned = false) { container.store.merge(ids, DocNames.typed(Paper.FILE, System.currentTimeMillis())) }

  /** Saves what [create] makes; with a [photo] of it, it is there to be watched from the start. */
  private fun save(
    purpose: ScanPurpose,
    failure: Int = R.string.error_save,
    scanned: Boolean = true,
    photo: Uri? = null,
    create: suspend () -> ScanDocument,
  ) {
    val turn = ++looks
    if (photo != null) _look.value = Look(turn, photo)
    /** Changes what is seen of this scan, if it is still the one being watched. */
    fun show(change: (Look) -> Look?) = _look.update { if (it?.id == turn) change(it) else it }
    viewModelScope.launch {
      _saving.value = true
      try {
        val doc = create()
        show { it.copy(page = doc.firstPage) }
        // The document opens with the size portals take already picked.
        if (purpose == ScanPurpose.PORTAL) container.settings.update { it.copy(exportSize = ExportSize.PORTAL) }
        val found =
          when {
            purpose == ScanPurpose.DOCUMENT && scanned && container.recognizes ->
              goOn(
                doc,
                // One picked from the phone's files has nothing to be seen until now.
                onLook = { if (photo == null) _look.value = Look(turn, page = doc.firstPage, read = true) else show { it.copy(read = true) } },
                onSeen = { seen -> show { it.copy(seen = seen) } },
              )
            purpose !in READ_BY_THEIR_SCREEN -> null.also { container.indexText(doc.id) }
            else -> null
          }
        val pdf = if (purpose == ScanPurpose.SHARE) exportForSharing(doc) else null
        _events.send(MainEvent.Saved(doc.id, doc.title, purpose, doc.pages.firstOrNull(), pdf, found))
        show { it.copy(done = true) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: LockedPdfException) {
        show { null }
        _events.send(MainEvent.Failed(R.string.error_locked_pdf))
      } catch (e: Exception) {
        show { null }
        _events.send(MainEvent.Failed(failure))
      } finally {
        _saving.value = false
      }
    }
  }

  /**
   * Looks at what was scanned as [doc] and, when it is something the app has a use for, leaves it
   * as if it had been scanned for that: the screen for it only has to be opened.
   */
  private suspend fun goOn(doc: ScanDocument, onLook: () -> Unit, onSeen: (Sighting?) -> Unit): Found? {
    try {
      val seen = container.recognize(doc, onLook) ?: return null
      onSeen(seen)
      when (seen.found) {
        Found.ID_CARD,
        Found.PASSPORT -> container.makeIdCard(doc.id) ?: return null.also { onSeen(null) }
        // It was cleaned up like a sheet of paper, which can take some of the small print with it.
        Found.BUSINESS_CARD -> for ((page, source) in doc.originals) if (source.look != null) container.store.restorePage(doc.id, page, null)
        Found.RECEIPT,
        Found.STATEMENT -> Unit
      }
      return seen.found
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      // It is saved, and that is what was asked for.
      return null
    }
  }

  /** Saves every page as its own document, numbered in scan order (for a stack of receipts). */
  private fun saveEachPage(pages: List<Uri>) {
    viewModelScope.launch {
      _saving.value = true
      var saved = 0
      try {
        val base = DocNames.scan(System.currentTimeMillis())
        // Saved last page first, so the list (newest first) reads 1, 2, 3…
        for (i in pages.indices.reversed()) {
          val doc = container.store.create(listOf(pages[i]), "${base}_${i + 1}", enhance = enhance, crop = crop)
          container.indexText(doc.id)
          saved++
        }
        _events.send(MainEvent.SavedMany(saved))
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (saved > 0) _events.send(MainEvent.SavedMany(saved))
        _events.send(MainEvent.Failed(R.string.error_save))
      } finally {
        _saving.value = false
      }
    }
  }

  private val enhance: Boolean
    get() = container.settings.current.autoEnhance

  private val crop: Boolean
    get() = container.settings.current.autoCrop

  private companion object {
    /** The screen that opens next reads these straight away. */
    val READ_BY_THEIR_SCREEN = setOf(ScanPurpose.STATEMENT, ScanPurpose.CONTACT, ScanPurpose.EXPENSE)
  }

  /** The PDF to share, at the size the user last picked. */
  private suspend fun exportForSharing(doc: ScanDocument): File =
    container.store.exportPdf(doc, container.settings.current.paperSize, container.exportSize).file
}
