package app.plainscan.ui.document

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.AppContainer
import app.plainscan.R
import app.plainscan.data.ScanDocument
import app.plainscan.ocr.TextModelNotReadyException
import java.io.File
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

  suspend fun exportPdf(): File? = work { store.exportPdf(it, container.settings.current.paperSize) }

  suspend fun exportImages(): List<File>? = work { store.exportImages(it) }

  suspend fun writePdf(target: Uri, resolver: ContentResolver): Boolean =
    work { d ->
      resolver.openOutputStream(target)?.buffered()?.use { store.writePdf(d, container.settings.current.paperSize, it) } != null
    } == true

  fun rename(name: String) = mutate { store.rename(id, name) }

  fun delete() = mutate { store.delete(id) }

  fun addPages(pages: List<Uri>) = mutate {
    store.addPages(id, pages)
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

  private suspend fun <T> work(block: suspend (ScanDocument) -> T): T? {
    val d = doc ?: return null
    _busy.value = true
    return try {
      block(d)
    } catch (e: Exception) {
      _messages.send(R.string.error_generic)
      null
    } finally {
      _busy.value = false
    }
  }

  private fun mutate(block: suspend () -> Unit) {
    container.appScope.launch { runCatching { block() }.onFailure { tell(R.string.error_generic) } }
  }
}
