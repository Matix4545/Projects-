package app.plainscan.ui.edit

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.AppContainer
import app.plainscan.data.Images
import app.plainscan.data.PageMark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EditState(
  /** The page as it is now, at screen size; null until it is read. */
  val page: Bitmap? = null,
  val readable: Boolean = true,
  val marks: List<PageMark> = emptyList(),
  val canUndo: Boolean = false,
  val saving: Boolean = false,
)

/** The marks being made on one page. Nothing touches the page until [save]. */
class EditViewModel(private val container: AppContainer, private val id: String, private val page: String) : ViewModel() {
  private val _state = MutableStateFlow(EditState())
  val state: StateFlow<EditState> = _state.asStateFlow()
  private val past = ArrayDeque<List<PageMark>>()

  init {
    viewModelScope.launch {
      val bitmap =
        withContext(Dispatchers.IO) {
          runCatching { container.store.get(id)?.let { Images.decodeSampled(it.pageFile(page), PREVIEW_SIDE) } }.getOrNull()
        }
      _state.update { it.copy(page = bitmap, readable = bitmap != null) }
    }
  }

  fun add(mark: PageMark) = change { it + mark }

  /** Swaps the mark at [index] for [mark], or takes it away when null. */
  fun replace(index: Int, mark: PageMark?) = change { marks ->
    marks.toMutableList().apply { if (mark == null) removeAt(index) else set(index, mark) }
  }

  fun undo() {
    val before = past.removeLastOrNull() ?: return
    _state.update { it.copy(marks = before, canUndo = past.isNotEmpty()) }
  }

  private fun change(next: (List<PageMark>) -> List<PageMark>) {
    val now = _state.value.marks
    past.addLast(now)
    _state.update { it.copy(marks = next(now), canUndo = true) }
  }

  /** Burns the marks into the page; finishes even if the screen is closed. */
  suspend fun save(): Boolean {
    val marks = _state.value.marks
    if (marks.isEmpty() || _state.value.saving) return false
    _state.update { it.copy(saving = true) }
    val saved =
      container.appScope.async { runCatching { container.store.markPage(id, page, marks) }.getOrNull() != null }.await()
    if (saved) container.indexText(id)
    _state.update { it.copy(saving = false) }
    return saved
  }

  private companion object {
    const val PREVIEW_SIDE = 2000
  }
}
