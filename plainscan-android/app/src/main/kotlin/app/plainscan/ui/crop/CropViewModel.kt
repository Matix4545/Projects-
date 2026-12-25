package app.plainscan.ui.crop

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.AppContainer
import app.plainscan.data.PageFinder
import app.plainscan.data.PageOutline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the photo being cut is. */
enum class CropSubject {
  PAGE,
  CARD_FRONT,
  CARD_BACK,
}

data class CropState(
  val subject: CropSubject = CropSubject.PAGE,
  /** Whether another photo comes after this one: the back of a card, after its front. */
  val more: Boolean = false,
  /** The untouched photo at screen size; null until it is read. */
  val photo: Bitmap? = null,
  val outline: PageOutline = PageOutline.WHOLE,
  val readable: Boolean = true,
  val finding: Boolean = false,
  /** The last "Automático" came back empty-handed. */
  val notFound: Boolean = false,
  val saving: Boolean = false,
)

/**
 * The corners being placed on a page's untouched photo or, when the page is an ID card laid
 * out on a sheet, on the photo of each of its sides in turn. Nothing changes until [save].
 */
class CropViewModel(private val container: AppContainer, private val id: String, private val page: String) : ViewModel() {
  private val _state = MutableStateFlow(CropState())
  val state: StateFlow<CropState> = _state.asStateFlow()

  private val card = container.store.get(id)?.activeIdCard?.takeIf { it.sheet == page }
  /** The front of the card, once it is done and its back is being cut. */
  private var front: PageOutline? = card?.frontOutline
  /** What the page is to be cut along; null for the whole photo as it was taken. */
  private var chosen: PageOutline? = null
  /** Whether anything was chosen at all; if not, saving leaves the page exactly as it was. */
  private var touched = false

  init {
    viewModelScope.launch {
      if (card == null) open(CropSubject.PAGE, more = false, saved = container.store.get(id)?.source(page)?.outline)
      else open(CropSubject.CARD_FRONT, more = card.back != null, saved = card.frontOutline)
    }
  }

  private suspend fun open(subject: CropSubject, more: Boolean, saved: PageOutline?) {
    chosen = saved
    _state.value = CropState(subject, more, outline = saved ?: PageOutline.WHOLE)
    val photo =
      runCatching {
          if (subject == CropSubject.PAGE) container.store.photo(id, page, PREVIEW_SIDE)
          else container.store.cardPhoto(id, back = subject == CropSubject.CARD_BACK, PREVIEW_SIDE)
        }
        .getOrNull()
    _state.update { it.copy(photo = photo, readable = photo != null) }
  }

  fun moveCorner(corner: Int, x: Float, y: Float) {
    val moved = _state.value.outline.withCorner(corner, x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
    if (moved.usable) choose(moved)
  }

  fun wholePhoto() {
    chosen = null
    touched = true
    _state.update { it.copy(outline = PageOutline.WHOLE, notFound = false) }
  }

  fun findSheet() {
    val photo = _state.value.photo ?: return
    if (_state.value.finding) return
    _state.update { it.copy(finding = true, notFound = false) }
    viewModelScope.launch {
      val found = withContext(Dispatchers.Default) { runCatching { PageFinder.find(photo) }.getOrNull() }
      if (found != null) choose(found)
      _state.update { it.copy(finding = false, notFound = found == null) }
    }
  }

  private fun choose(outline: PageOutline) {
    chosen = outline
    touched = true
    _state.update { it.copy(outline = outline, notFound = false) }
  }

  /** Goes on to the back of the card. */
  fun next() {
    if (!_state.value.more) return
    front = chosen
    viewModelScope.launch { open(CropSubject.CARD_BACK, more = false, saved = card?.backOutline) }
  }

  /** Back to the front of the card; false when that is what was being cut. */
  fun previous(): Boolean {
    if (_state.value.subject != CropSubject.CARD_BACK) return false
    viewModelScope.launch { open(CropSubject.CARD_FRONT, more = true, saved = front) }
    return true
  }

  /** Cuts the page along the corners; finishes even if the screen is closed. */
  suspend fun save(): Boolean {
    if (_state.value.saving) return false
    if (!touched) return true
    _state.update { it.copy(saving = true) }
    val outline = chosen
    val saved =
      container.appScope
        .async {
          runCatching {
              when {
                card == null -> container.store.cropPage(id, page, outline)
                card.back == null -> container.store.cropCard(id, outline, null)
                else -> container.store.cropCard(id, front, outline)
              }
            }
            .getOrNull() != null
        }
        .await()
    if (saved) container.indexText(id)
    _state.update { it.copy(saving = false) }
    return saved
  }

  private companion object {
    /** The size the sheet is looked for at when a page is scanned. */
    const val PREVIEW_SIDE = 1600
  }
}
