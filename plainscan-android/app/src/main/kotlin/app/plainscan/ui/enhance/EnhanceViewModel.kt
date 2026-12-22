package app.plainscan.ui.enhance

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.AppContainer
import app.plainscan.data.Images
import app.plainscan.data.PageEnhancer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How a page should look: the photo as taken, or cleaned up in colour or in black and white. */
enum class EnhanceChoice {
  ORIGINAL,
  COLOR,
  GRAY,
}

data class EnhanceState(
  val choice: EnhanceChoice = EnhanceChoice.COLOR,
  val strength: PageEnhancer.Strength = PageEnhancer.Strength.NORMAL,
  /** The untouched photo, sized for the screen; null while loading. */
  val before: Bitmap? = null,
  /** What the page will look like with [choice] and [strength]. */
  val after: Bitmap? = null,
  val working: Boolean = true,
  val saving: Boolean = false,
  /** False when the photo couldn't be read. */
  val readable: Boolean = true,
)

/**
 * Previews a page cleaned up in different ways, always starting from the untouched photo
 * (so trying one look after another never piles one clean-up on another), and saves the pick.
 */
class EnhanceViewModel(
  private val container: AppContainer,
  private val id: String,
  private val page: String,
  /** Start with the strongest clean-up, for an old or faded page. */
  restore: Boolean = false,
) : ViewModel() {
  private val _state =
    MutableStateFlow(
      if (restore) EnhanceState(choice = EnhanceChoice.GRAY, strength = PageEnhancer.Strength.STRONG) else EnhanceState()
    )
  val state: StateFlow<EnhanceState> = _state.asStateFlow()

  init {
    viewModelScope.launch {
      val doc = container.store.get(id)
      val source = doc?.originalFile(page) ?: doc?.pageFile(page)
      val photo = source?.let { withContext(Dispatchers.IO) { runCatching { Images.decodeSampled(it, PREVIEW_SIDE) }.getOrNull() } }
      if (photo == null) {
        _state.update { it.copy(working = false, readable = false) }
        return@launch
      }
      _state.update { it.copy(before = photo) }
      _state.map { it.choice to it.strength }.distinctUntilChanged().collectLatest { (choice, strength) ->
        _state.update { it.copy(working = true) }
        val preview =
          when (choice) {
            EnhanceChoice.ORIGINAL -> photo
            else ->
              withContext(Dispatchers.Default) {
                runCatching { PageEnhancer.enhance(photo, options(choice, strength)) }.getOrNull()
              } ?: photo
          }
        _state.update { it.copy(after = preview, working = false) }
      }
    }
  }

  fun choose(choice: EnhanceChoice) = _state.update { it.copy(choice = choice) }

  fun setStrength(strength: PageEnhancer.Strength) = _state.update { it.copy(strength = strength) }

  /** Applies the pick to the full-size page; true when the page was saved. */
  suspend fun save(): Boolean {
    val s = _state.value
    _state.update { it.copy(saving = true) }
    return try {
      val options = if (s.choice == EnhanceChoice.ORIGINAL) null else options(s.choice, s.strength)
      val saved = container.store.restorePage(id, page, options) != null
      if (saved) container.indexText(id)
      saved
    } catch (e: Exception) {
      false
    } finally {
      _state.update { it.copy(saving = false) }
    }
  }

  private fun options(choice: EnhanceChoice, strength: PageEnhancer.Strength) =
    PageEnhancer.Options(if (choice == EnhanceChoice.GRAY) PageEnhancer.Look.GRAY else PageEnhancer.Look.COLOR, strength)

  private companion object {
    /** Sharp enough to judge small print on a phone, quick enough to redo on every tap. */
    const val PREVIEW_SIDE = 1600
  }
}
