package app.plainscan

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.ui.common.formatDateTime
import java.io.File
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface MainEvent {
  /** A new scan was saved; [pdf] is set when it should be shared right away. */
  data class Saved(val id: String, val name: String, val pdf: File?) : MainEvent

  data class Failed(val message: Int) : MainEvent
}

/** Turns finished scans into documents. Lives as long as the activity's screen. */
class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val container = application.container
  private val _saving = MutableStateFlow(false)
  val saving: StateFlow<Boolean> = _saving.asStateFlow()
  private val _events = Channel<MainEvent>(Channel.BUFFERED)
  val events = _events.receiveAsFlow()

  fun saveScan(pages: List<Uri>, share: Boolean) {
    viewModelScope.launch {
      _saving.value = true
      try {
        val app = getApplication<Application>()
        val name = app.getString(R.string.default_doc_name, formatDateTime(System.currentTimeMillis()))
        val doc = container.store.create(pages, name)
        container.indexText(doc.id)
        val pdf = if (share) container.store.exportPdf(doc, container.settings.current.paperSize) else null
        _events.send(MainEvent.Saved(doc.id, doc.name, pdf))
      } catch (e: Exception) {
        _events.send(MainEvent.Failed(R.string.error_save))
      } finally {
        _saving.value = false
      }
    }
  }
}
