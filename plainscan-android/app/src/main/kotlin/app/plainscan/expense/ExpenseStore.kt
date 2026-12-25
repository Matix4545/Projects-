package app.plainscan.expense

import android.content.Context
import app.plainscan.statement.Day
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Keeps what was spent in the app's private storage, in `files/expenses/expenses.json`. */
class ExpenseStore(context: Context, scope: CoroutineScope) {
  private val file = File(File(context.filesDir, "expenses"), "expenses.json")
  private val mutex = Mutex()
  private val _expenses = MutableStateFlow<List<Expense>?>(null)

  /** All of them, latest day first; null until they have been read from storage. */
  val expenses: StateFlow<List<Expense>?> = _expenses.asStateFlow()

  init {
    scope.launch(Dispatchers.IO) { mutex.withLock { load() } }
  }

  /** All of them, once they have been read. */
  suspend fun all(): List<Expense> = withContext(Dispatchers.IO) { mutex.withLock { load() } }

  /** Adds [expense], or changes the one with its id. */
  suspend fun save(expense: Expense) = write { list -> list.filterNot { it.id == expense.id } + expense }

  suspend fun delete(id: String) = write { list -> list.filterNot { it.id == id } }

  /** Adds the ones in [others] that aren't here or are newer than the one here. Returns how many. */
  suspend fun merge(others: List<Expense>): Int {
    var taken = 0
    write { list ->
      val here = list.associateBy { it.id }
      val better = others.filter { other -> here[other.id].let { it == null || it.updatedAt < other.updatedAt } }.associateBy { it.id }
      taken = better.size
      list.filterNot { it.id in better } + better.values
    }
    return taken
  }

  /** The kind of thing the person last said they buy at [store], if they have been there before. */
  fun usualCategory(store: String): ExpenseCategory? =
    if (store.isBlank()) null else _expenses.value.orEmpty().filter { sameStore(it.store, store) }.maxByOrNull { it.updatedAt }?.category

  private suspend fun write(change: (List<Expense>) -> List<Expense>) =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val changed = sorted(change(load()))
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(toJson(changed))
        if (!tmp.renameTo(file)) throw IOException("Couldn't save the expenses")
        _expenses.value = changed
      }
    }

  private fun load(): List<Expense> =
    _expenses.value
      ?: sorted(if (file.exists()) fromJson(file.readText()) else emptyList()).also { _expenses.value = it }

  private fun sorted(list: List<Expense>) = list.sortedWith(compareByDescending<Expense> { it.day }.thenByDescending { it.createdAt })

  companion object {
    fun toJson(expenses: List<Expense>): String {
      val list = JSONArray()
      for (e in expenses) {
        list.put(
          JSONObject()
            .put("id", e.id)
            .put("store", e.store)
            .put("day", e.day.iso)
            // As text: money must come back exactly as it was.
            .put("total", e.total.toPlainString())
            .put("category", e.category.name)
            .put("document", e.documentId)
            .put("createdAt", e.createdAt)
            .put("updatedAt", e.updatedAt)
        )
      }
      return JSONObject().put("v", 1).put("expenses", list).toString()
    }

    /** The expenses in [text]; one that can't be read is left out rather than lose the rest. */
    fun fromJson(text: String): List<Expense> {
      val list = runCatching { JSONObject(text).getJSONArray("expenses") }.getOrNull() ?: return emptyList()
      return (0 until list.length()).mapNotNull { i ->
        runCatching {
            val e = list.getJSONObject(i)
            val (year, month, day) = e.getString("day").split("-").map(String::toInt)
            Expense(
              id = e.getString("id"),
              store = e.getString("store"),
              day = requireNotNull(Day.of(year, month, day)),
              total = BigDecimal(e.getString("total")),
              category = runCatching { ExpenseCategory.valueOf(e.getString("category")) }.getOrDefault(ExpenseCategory.OTHER),
              documentId = e.optString("document").takeIf(String::isNotEmpty),
              createdAt = e.getLong("createdAt"),
              updatedAt = e.getLong("updatedAt"),
            )
          }
          .getOrNull()
      }
    }
  }
}
