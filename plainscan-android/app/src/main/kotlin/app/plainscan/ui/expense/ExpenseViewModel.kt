package app.plainscan.ui.expense

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.plainscan.AppContainer
import app.plainscan.R
import app.plainscan.data.Paper
import app.plainscan.expense.Expense
import app.plainscan.expense.ExpenseCategory
import app.plainscan.expense.Receipt
import app.plainscan.expense.ReceiptParser
import app.plainscan.expense.Shops
import app.plainscan.expense.Spot
import app.plainscan.expense.sameStore
import app.plainscan.expense.today
import app.plainscan.ocr.Recognizer
import app.plainscan.ocr.TextModelNotReadyException
import app.plainscan.statement.Day
import app.plainscan.ui.common.amountToEdit
import app.plainscan.ui.common.typedAmount
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An expense as it is being filled in: the [total] is whatever has been typed so far. */
data class ExpenseForm(val total: String = "", val store: String = "", val day: Day, val category: ExpenseCategory? = null) {
  /** The total as money, or null while it isn't an amount. */
  val amount: BigDecimal?
    get() = typedAmount(total)
}

/** Something to say about what is in the form; a [doubt] is something to look at before saving. */
data class ExpenseNote(val text: Int, val doubt: Boolean, val retry: Boolean = false)

sealed interface ExpenseState {
  data object Reading : ExpenseState

  data class Ready(val form: ExpenseForm, val note: ExpenseNote? = null, val totalAt: Spot? = null) : ExpenseState

  /** The expense was deleted, so there is nothing to show. */
  data object Gone : ExpenseState
}

/**
 * One expense: read from the receipt scanned as [scan], or the one already saved with id
 * [expenseId], or neither when it is typed in.
 */
class ExpenseViewModel(private val container: AppContainer, private val scan: String?, private val expenseId: String?) : ViewModel() {
  // Held as Compose state, not a flow: typing has to show up in the fields at once.
  var state: ExpenseState by mutableStateOf(ExpenseState.Reading)
    private set

  /** The expense as it was saved before, if it was. */
  var saved: Expense? by mutableStateOf(null)
    private set

  /** Its receipt among the documents. */
  val documentId: String?
    get() = scan ?: saved?.documentId

  /** Whether the person has said what it is for; until then the app may change its mind. */
  private var categoryPicked = false
  private var job: Job? = null

  init {
    viewModelScope.launch {
      val all = container.expenses.all()
      val known = all.firstOrNull { if (expenseId != null) it.id == expenseId else scan != null && it.documentId == scan }
      when {
        known != null -> {
          saved = known
          categoryPicked = true
          state = ExpenseState.Ready(ExpenseForm(amountToEdit(known.total), known.store, known.day, known.category))
        }
        expenseId != null -> state = ExpenseState.Gone
        scan != null -> read()
        else -> state = ExpenseState.Ready(ExpenseForm(day = today()))
      }
    }
  }

  fun read() {
    val id = scan ?: return
    job?.cancel()
    state = ExpenseState.Reading
    job =
      viewModelScope.launch {
        state =
          try {
            val words = container.text.readWords(id)
            val receipt = withContext(Dispatchers.Default) { ReceiptParser.parse(words, today()) }
            nameDocument(id, receipt)
            ready(receipt)
          } catch (e: CancellationException) {
            throw e
          } catch (e: TextModelNotReadyException) {
            blank(R.string.error_text_model)
          } catch (e: Exception) {
            blank(R.string.error_text)
          }
      }
  }

  private fun ready(receipt: Receipt): ExpenseState {
    val note =
      when {
        receipt.isEmpty -> ExpenseNote(R.string.expense_empty, doubt = true)
        receipt.total == null -> ExpenseNote(R.string.expense_no_total, doubt = true)
        !receipt.sure -> ExpenseNote(R.string.expense_unsure, doubt = true)
        else -> ExpenseNote(R.string.expense_check, doubt = false)
      }
    val form =
      ExpenseForm(
        total = receipt.total?.let { amountToEdit(it) }.orEmpty(),
        store = receipt.store,
        day = receipt.day ?: today(),
        category = container.expenses.usualCategory(receipt.store) ?: receipt.category,
      )
    return ExpenseState.Ready(form, note, receipt.totalAt)
  }

  /** The receipt couldn't be read, which is no reason not to write it down. */
  private fun blank(problem: Int) = ExpenseState.Ready(ExpenseForm(day = today()), ExpenseNote(problem, doubt = true, retry = true))

  private suspend fun nameDocument(id: String, receipt: Receipt) {
    // "Recibo_Luz_Dic2026" already says it better than the name of the company would.
    val paper = container.store.get(id)?.let(Recognizer::paper)
    if (paper != null && paper != Paper.RECEIPT) return
    Recognizer.nameOf(receipt)?.let { container.store.nameIfAuto(id, it) }
  }

  fun change(form: ExpenseForm) {
    val ready = state as? ExpenseState.Ready ?: return
    if (form.category != ready.form.category) categoryPicked = true
    val category = if (categoryPicked || form.store == ready.form.store) form.category else guess(form.store) ?: ready.form.category
    // Once the total has been typed there is nothing left to doubt about it.
    val note = ready.note?.takeUnless { it.doubt && form.total != ready.form.total && form.amount != null }
    state = ready.copy(form = form.copy(category = category), note = note)
  }

  private fun guess(store: String) = container.expenses.usualCategory(store) ?: Shops.categoryOf(store, emptyList())

  /** Whether an expense like the one in the form was saved before: the same receipt scanned twice. */
  fun isRepeated(expenses: List<Expense>): Boolean {
    val form = (state as? ExpenseState.Ready)?.form ?: return false
    val amount = form.amount ?: return false
    return form.store.isNotBlank() && expenses.any { it.id != saved?.id && it.day == form.day && it.total.compareTo(amount) == 0 && sameStore(it.store, form.store) }
  }

  /** The expense, saved; null if there is no total to save or it couldn't be. */
  suspend fun save(): Expense? {
    val form = (state as? ExpenseState.Ready)?.form ?: return null
    val now = System.currentTimeMillis()
    val expense =
      Expense(
        id = saved?.id ?: Expense.newId(),
        store = form.store.trim(),
        day = form.day,
        total = form.amount ?: return null,
        category = form.category ?: ExpenseCategory.OTHER,
        documentId = documentId,
        createdAt = saved?.createdAt ?: now,
        updatedAt = now,
      )
    return runCatching { container.expenses.save(expense) }.map { expense }.getOrNull()
  }
}
