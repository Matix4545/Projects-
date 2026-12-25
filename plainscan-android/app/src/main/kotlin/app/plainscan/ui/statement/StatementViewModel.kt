package app.plainscan.ui.statement

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.data.AppLanguage
import app.plainscan.AppContainer
import app.plainscan.R
import app.plainscan.data.DocNames
import app.plainscan.data.Paper
import app.plainscan.ocr.TextModelNotReadyException
import app.plainscan.statement.Day
import app.plainscan.statement.Statement
import app.plainscan.statement.StatementParser
import app.plainscan.statement.StatementWorkbook
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface StatementState {
  /** Reading page [page] of [pages] (0 of 0 until it starts). */
  data class Reading(val page: Int, val pages: Int) : StatementState

  data class Ready(val statement: Statement) : StatementState

  data class Failed(val message: Int) : StatementState
}

/** Reads the movements off a scanned or imported bank statement and hands them over as Excel. */
class StatementViewModel(private val container: AppContainer, private val id: String) : ViewModel() {
  private val _state = MutableStateFlow<StatementState>(StatementState.Reading(0, 0))
  val state: StateFlow<StatementState> = _state.asStateFlow()
  private var job: Job? = null

  init {
    read()
  }

  fun read() {
    job?.cancel()
    _state.value = StatementState.Reading(0, 0)
    job =
      viewModelScope.launch {
        _state.value =
          try {
            val words =
              container.text.readWords(id) { done, total -> _state.value = StatementState.Reading((done + 1).coerceAtMost(total), total) }
            val statement = withContext(Dispatchers.Default) { StatementParser.parse(words, today(), AppLanguage.current) }
            if (statement.movements.isNotEmpty()) name(statement)
            StatementState.Ready(statement)
          } catch (e: CancellationException) {
            throw e
          } catch (e: TextModelNotReadyException) {
            StatementState.Failed(R.string.error_text_model)
          } catch (e: Exception) {
            StatementState.Failed(R.string.error_text)
          }
      }
  }

  /** "Estado_Cuenta_BBVA_Nov2026", so an accountant with many of them can tell them apart. */
  private suspend fun name(statement: Statement) {
    val end = statement.periodEnd ?: statement.movements.mapNotNull { it.date }.maxOrNull()
    val bank = statement.bank?.let { DocNames.fileWord(it) }
    val month = end?.let { DocNames.monthYear(it.year, it.month) }
    if (bank == null && month == null) return
    container.store.nameIfAuto(id, listOfNotNull(Paper.STATEMENT.fileName, bank, month).joinToString("_"))
  }

  /** The workbook, in the cache, ready to share; null if it couldn't be written. */
  suspend fun export(): File? {
    val statement = (_state.value as? StatementState.Ready)?.statement ?: return null
    val doc = container.store.get(id) ?: return null
    return runCatching { container.store.exportFile(doc, "xlsx") { StatementWorkbook.write(it, statement, doc.name) } }.getOrNull()
  }

  suspend fun save(target: Uri, resolver: ContentResolver): Boolean {
    val file = export() ?: return false
    return withContext(Dispatchers.IO) {
      runCatching { resolver.openOutputStream(target)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null }.getOrDefault(false)
    }
  }

  private fun today(): Day {
    val c = Calendar.getInstance()
    return Day(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
  }
}
