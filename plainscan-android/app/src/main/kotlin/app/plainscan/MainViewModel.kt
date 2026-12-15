package app.plainscan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.data.DocNames
import app.plainscan.data.ScanDocument
import app.plainscan.pdf.PaperSize
import java.io.File
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface MainEvent {
  /** A new scan was saved; [pdf] is set when it should be shared right away. */
  data class Saved(val id: String, val name: String, val pdf: File?) : MainEvent

  /** A scan was saved as [count] separate documents, one per page. */
  data class SavedMany(val count: Int) : MainEvent

  data class Failed(val message: Int) : MainEvent
}

/** Turns finished scans into documents. Lives as long as the activity's screen. */
class MainViewModel(private val container: AppContainer) : ViewModel() {
  /** All documents, delivered on the main thread for the library screen. */
  val documents: StateFlow<List<ScanDocument>?> =
    container.store.documents.stateIn(viewModelScope, SharingStarted.Eagerly, container.store.documents.value)

  private val _saving = MutableStateFlow(false)
  val saving: StateFlow<Boolean> = _saving.asStateFlow()
  private val _events = Channel<MainEvent>(Channel.BUFFERED)
  val events = _events.receiveAsFlow()

  fun saveScan(pages: List<Uri>, share: Boolean) {
    viewModelScope.launch {
      _saving.value = true
      try {
        val doc = container.store.create(pages, DocNames.scan(System.currentTimeMillis()), enhance = enhance)
        container.indexText(doc.id)
        val pdf = if (share) exportForSharing(doc) else null
        _events.send(MainEvent.Saved(doc.id, doc.name, pdf))
      } catch (e: Exception) {
        _events.send(MainEvent.Failed(R.string.error_save))
      } finally {
        _saving.value = false
      }
    }
  }

  /** Saves every page as its own document, numbered in scan order (for a stack of receipts). */
  fun saveEachPage(pages: List<Uri>) {
    if (pages.size == 1) return saveScan(pages, share = false)
    viewModelScope.launch {
      _saving.value = true
      var saved = 0
      try {
        val base = DocNames.scan(System.currentTimeMillis())
        // Saved last page first, so the list (newest first) reads 1, 2, 3…
        for (i in pages.indices.reversed()) {
          val doc = container.store.create(listOf(pages[i]), "${base}_${i + 1}", enhance = enhance)
          container.indexText(doc.id)
          saved++
        }
        _events.send(MainEvent.SavedMany(saved))
      } catch (e: Exception) {
        if (saved > 0) _events.send(MainEvent.SavedMany(saved))
        _events.send(MainEvent.Failed(R.string.error_save))
      } finally {
        _saving.value = false
      }
    }
  }

  /**
   * Saves an ID card scan: the first page is the front, the second (if any) the back, laid
   * out together on one page. Named "INE_Dic2026" until its text says otherwise.
   */
  fun saveIdCard(pages: List<Uri>) {
    if (pages.isEmpty()) return
    viewModelScope.launch {
      _saving.value = true
      try {
        val a4 = container.settings.current.paperSize == PaperSize.A4
        val doc =
          container.store.createIdCard(pages[0], pages.getOrNull(1), DocNames.typed("INE", System.currentTimeMillis()), a4)
        container.indexText(doc.id)
        _events.send(MainEvent.Saved(doc.id, doc.name, pdf = null))
      } catch (e: Exception) {
        _events.send(MainEvent.Failed(R.string.error_save))
      } finally {
        _saving.value = false
      }
    }
  }

  private val enhance: Boolean
    get() = container.settings.current.autoEnhance

  /** The PDF to share, at the size the user last picked. */
  private suspend fun exportForSharing(doc: ScanDocument): File {
    val settings = container.settings.current
    return container.store.exportPdf(doc, settings.paperSize, settings.exportSize).file
  }
}
