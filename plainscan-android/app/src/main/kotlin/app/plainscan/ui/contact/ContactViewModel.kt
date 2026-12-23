package app.plainscan.ui.contact

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.AppContainer
import app.plainscan.R
import app.plainscan.contact.BusinessCard
import app.plainscan.contact.ContactParser
import app.plainscan.data.AppLanguage
import app.plainscan.data.DocNames
import app.plainscan.data.Paper
import app.plainscan.ocr.TextModelNotReadyException
import app.plainscan.share.Contacts
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ContactState {
  data object Reading : ContactState

  /** [card] as it will be saved; [found] is false when nothing could be read and it is all to be typed. */
  data class Ready(val card: BusinessCard, val found: Boolean) : ContactState

  data class Failed(val message: Int) : ContactState
}

/** Reads who a scanned business card belongs to, and keeps what the person corrects. */
class ContactViewModel(private val container: AppContainer, private val id: String) : ViewModel() {
  // Held as Compose state, not a flow: typing has to show up in the fields at once.
  var state: ContactState by mutableStateOf(ContactState.Reading)
    private set

  private var job: Job? = null

  init {
    read()
  }

  fun read() {
    job?.cancel()
    state = ContactState.Reading
    job =
      viewModelScope.launch {
        state =
          try {
            val words = container.text.readWords(id)
            val card = withContext(Dispatchers.Default) { ContactParser.parse(words, AppLanguage.country) }
            if (card.title.isNotEmpty()) container.store.nameIfAuto(id, Paper.BUSINESS_CARD.fileName + "_" + DocNames.fileWord(card.title).take(60))
            ContactState.Ready(card, found = !card.isEmpty)
          } catch (e: CancellationException) {
            throw e
          } catch (e: TextModelNotReadyException) {
            ContactState.Failed(R.string.error_text_model)
          } catch (e: Exception) {
            ContactState.Failed(R.string.error_text)
          }
      }
  }

  fun change(card: BusinessCard) {
    val ready = state as? ContactState.Ready ?: return
    state = ready.copy(card = card)
  }

  /** The contact as a file any phone can open, in the cache, ready to share; null if it couldn't be written. */
  suspend fun export(): File? {
    val card = (state as? ContactState.Ready)?.card?.tidy() ?: return null
    val doc = container.store.get(id) ?: return null
    return runCatching { container.store.exportFile(doc, "vcf") { it.write(Contacts.vCard(card).toByteArray()) } }.getOrNull()
  }
}
