package app.plainscan.ui.document

import android.content.ContentResolver
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.AppContainer
import app.plainscan.R
import app.plainscan.data.Export
import app.plainscan.data.ScanDocument
import app.plainscan.ocr.TextModelNotReadyException
import java.io.File
import java.io.IOException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DocState {
  data object Loading : DocState

  data object Missing : DocState

  data class Ready(val doc: ScanDocument) : DocState
}

/**
 * One document's screen state and actions. Changes to the document run in the app's
 * scope so they finish even if the screen is closed straight after.
 */
class DocumentViewModel(private val container: AppContainer, private val id: String) : ViewModel() {
  private val store = container.store

  private fun stateOf(list: List<ScanDocument>?): DocState =
    when {
      list == null -> DocState.Loading
      else -> list.find { it.id == id }?.let { DocState.Ready(it) } ?: DocState.Missing
    }

  val state: StateFlow<DocState> =
    store.documents.map(::stateOf).stateIn(viewModelScope, SharingStarted.Eagerly, stateOf(store.documents.value))

  val readingText: StateFlow<Boolean> =
    container.text.working.map { id in it }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

  private val _busy = MutableStateFlow(false)
  val busy: StateFlow<Boolean> = _busy.asStateFlow()

  private val _messages = Channel<Int>(Channel.BUFFERED)
  val messages = _messages.receiveAsFlow()

  private val doc: ScanDocument?
    get() = (state.value as? DocState.Ready)?.doc

  /** The PDF to share, at the size picked on the document screen. */
  suspend fun exportPdf(): Export? =
    work { store.exportPdf(it, container.settings.current.paperSize, container.exportSize) }

  /** The PDF at full quality, for printing. */
  suspend fun exportOriginalPdf(): File? = work { store.exportPdf(it, container.settings.current.paperSize).file }

  /** The text as a Word document, reading any pages whose text isn't known yet first. */
  suspend fun exportDocx(): File? =
    work {
      if (it.pagesWithoutText.isNotEmpty()) container.text.readMissing(id)
      store.exportDocx(store.get(id) ?: it, container.settings.current.paperSize)
    }

  fun setWatermark(text: String?) = mutate { store.setWatermark(id, text) }

  /** Burns a saved signature into [page]; true when done. */
  suspend fun sign(page: String, signature: File, box: RectF, color: Int): Boolean =
    work(R.string.error_change) {
      val bitmap = container.signatures.load(signature) ?: throw IOException("Can't read the signature")
      store.stampSignature(id, page, bitmap, box, color) != null
    } == true

  suspend fun exportImages(): List<File>? = work { store.exportImages(it) }

  suspend fun writePdf(target: Uri, resolver: ContentResolver): Boolean =
    work { d ->
      resolver.openOutputStream(target)?.buffered()?.use { store.writePdf(d, container.settings.current.paperSize, it) } != null
    } == true

  /** Encrypts the document, for its owner's eyes only. */
  suspend fun protect(): Boolean = work(R.string.protect_failed) { store.protect(id) } != null

  /** Puts an ID scanned like any page at real size on one page. */
  suspend fun makeIdCard(): Boolean = work(R.string.error_change) { container.makeIdCard(id) } != null

  /** The sides of the ID as pages again. */
  suspend fun undoIdCard(): Boolean = work(R.string.error_change) { container.undoIdCard(id) } != null

  suspend fun unprotect(): Boolean = work(R.string.error_change) { store.unprotect(id) } != null

  fun declineProtection() = mutate { store.declineProtection(id) }

  fun rename(name: String) = mutate { store.rename(id, name) }

  fun delete() = mutate { store.delete(id) }

  fun addPages(pages: List<Uri>) = mutate {
    store.addPages(id, pages, enhance = container.settings.current.autoEnhance, crop = container.settings.current.autoCrop)
    container.indexText(id)
  }

  fun rotate(page: String) = mutate {
    store.rotatePage(id, page)
    container.indexText(id)
  }

  fun move(page: String, delta: Int) = mutate { store.movePage(id, page, delta) }

  fun deletePage(page: String) = mutate { store.deletePage(id, page) }

  fun readText() {
    container.appScope.launch {
      runCatching { container.text.readMissing(id) }
        .onFailure { e -> tell(if (e is TextModelNotReadyException) R.string.error_text_model else R.string.error_text) }
    }
  }

  /** Messages go out on the main thread, where the screen listens. */
  private fun tell(message: Int) {
    viewModelScope.launch { _messages.send(message) }
  }

  private suspend fun <T> work(failure: Int = R.string.error_file, block: suspend (ScanDocument) -> T): T? {
    val d = doc ?: return null
    _busy.value = true
    return try {
      block(d)
    } catch (e: TextModelNotReadyException) {
      _messages.send(R.string.error_text_model)
      null
    } catch (e: Exception) {
      _messages.send(failure)
      null
    } finally {
      _busy.value = false
    }
  }

  private fun mutate(block: suspend () -> Unit) {
    container.appScope.launch { runCatching { block() }.onFailure { tell(R.string.error_change) } }
  }
}
