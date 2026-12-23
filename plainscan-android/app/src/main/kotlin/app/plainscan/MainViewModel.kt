package app.plainscan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.data.AppLanguage
import app.plainscan.data.CardFormat
import app.plainscan.data.DocNames
import app.plainscan.data.ExportSize
import app.plainscan.data.Paper
import app.plainscan.data.LockedPdfException
import app.plainscan.data.ScanDocument
import app.plainscan.pdf.PaperSize
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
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
  /** The document [id] was saved for [purpose]; [pdf] is set when it should be shared right away. */
  data class Saved(val id: String, val name: String, val purpose: ScanPurpose, val firstPage: String?, val pdf: File? = null) : MainEvent

  /** A scan was saved as [count] separate documents, one per page. */
  data class SavedMany(val count: Int) : MainEvent

  data class Failed(val message: Int) : MainEvent
}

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
  private val _events = Channel<MainEvent>(Channel.BUFFERED)
  val events = _events.receiveAsFlow()

  /** Saves what came out of the scanner (or the camera, or the picker standing in for it). */
  fun saveScan(pages: List<Uri>, purpose: ScanPurpose) {
    if (pages.isEmpty()) return
    val now = System.currentTimeMillis()
    when (purpose) {
      ScanPurpose.EACH_PAGE -> if (pages.size > 1) saveEachPage(pages) else saveScan(pages, ScanPurpose.DOCUMENT)
      ScanPurpose.ID_CARD -> save(purpose) { container.store.createIdCard(pages[0], pages.getOrNull(1), DocNames.typed(Paper.ID_CARD, now), a4, crop, idFormat) }
      ScanPurpose.PASSPORT -> save(purpose) { container.store.createIdCard(pages[0], null, DocNames.typed(Paper.PASSPORT, now), a4, crop, CardFormat.PASSPORT) }
      ScanPurpose.STATEMENT -> save(purpose) { container.store.create(pages, DocNames.typed(Paper.STATEMENT, now), enhance = enhance, crop = crop) }
      ScanPurpose.EXPENSE -> save(purpose) { container.store.create(pages, DocNames.typed(Paper.RECEIPT, now), enhance = enhance, crop = crop) }
      // A card is made of colours and small print: cleaning it like a sheet of paper could lose some.
      ScanPurpose.CONTACT -> save(purpose) { container.store.create(pages, DocNames.typed(Paper.BUSINESS_CARD, now), crop = crop) }
      // Restoring starts from the photo itself, not from a page that was cleaned up already.
      ScanPurpose.RESTORE -> save(purpose) { container.store.create(pages, DocNames.scan(now), crop = crop) }
      ScanPurpose.DOCUMENT,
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
  fun merge(ids: List<String>) = save(ScanPurpose.DOCUMENT) { container.store.merge(ids, DocNames.typed(Paper.FILE, System.currentTimeMillis())) }

  private fun save(purpose: ScanPurpose, failure: Int = R.string.error_save, create: suspend () -> ScanDocument) {
    viewModelScope.launch {
      _saving.value = true
      try {
        val doc = create()
        // The document opens with the size portals take already picked.
        if (purpose == ScanPurpose.PORTAL) container.settings.update { it.copy(exportSize = ExportSize.PORTAL) }
        if (purpose !in READ_BY_THEIR_SCREEN) container.indexText(doc.id)
        val pdf = if (purpose == ScanPurpose.SHARE) exportForSharing(doc) else null
        _events.send(MainEvent.Saved(doc.id, doc.title, purpose, doc.pages.firstOrNull(), pdf))
      } catch (e: CancellationException) {
        throw e
      } catch (e: LockedPdfException) {
        _events.send(MainEvent.Failed(R.string.error_locked_pdf))
      } catch (e: Exception) {
        _events.send(MainEvent.Failed(failure))
      } finally {
        _saving.value = false
      }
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

  /** The sheet an ID is laid out on: the one picked in Settings, or the one used in the country. */
  private val a4: Boolean
    get() =
      when (container.settings.current.paperSize) {
        PaperSize.A4 -> true
        PaperSize.LETTER -> false
        PaperSize.FIT -> AppLanguage.printsOnA4
      }

  private val idFormat: CardFormat
    get() = if (AppLanguage.country == "BR") CardFormat.BRAZIL else CardFormat.CARD

  private companion object {
    /** The screen that opens next reads these straight away. */
    val READ_BY_THEIR_SCREEN = setOf(ScanPurpose.STATEMENT, ScanPurpose.CONTACT, ScanPurpose.EXPENSE)
  }

  /** The PDF to share, at the size the user last picked. */
  private suspend fun exportForSharing(doc: ScanDocument): File =
    container.store.exportPdf(doc, container.settings.current.paperSize, container.exportSize).file
}
