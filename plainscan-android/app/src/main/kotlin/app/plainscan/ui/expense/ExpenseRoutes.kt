package app.plainscan.ui.expense

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.plainscan.R
import app.plainscan.container
import app.plainscan.data.DocNames
import app.plainscan.expense.Expense
import app.plainscan.expense.ExpenseWorkbook
import app.plainscan.expense.Month
import app.plainscan.share.Sharing
import app.plainscan.ui.common.monthTitle
import kotlinx.coroutines.launch

@Composable
fun ExpensesRoute(
  month: Month,
  saving: Boolean,
  snackbar: SnackbarHostState,
  onBack: () -> Unit,
  onMonth: (Month) -> Unit,
  onScan: () -> Unit,
  onPick: () -> Unit,
  onAdd: () -> Unit,
  onOpen: (Expense) -> Unit,
) {
  val context = LocalContext.current
  val resources = LocalResources.current
  val container = context.container
  val scope = rememberCoroutineScope()
  val expenses by container.expenses.expenses.collectAsStateWithLifecycle()
  var writing by remember { mutableStateOf(false) }
  ExpensesScreen(
    expenses = expenses,
    month = month,
    busy = saving || writing,
    snackbarHostState = snackbar,
    onBack = onBack,
    onMonth = onMonth,
    onScan = onScan,
    onPick = onPick,
    onAdd = onAdd,
    onOpen = onOpen,
    onExcel = { shown ->
      scope.launch {
        writing = true
        val title = ExpenseWorkbook.name() + " " + monthTitle(month)
        val documents = container.store.documents.value.orEmpty().associate { it.id to it.title }
        runCatching {
            container.store.exportFile(ExpenseWorkbook.name() + "_" + DocNames.monthYear(month.year, month.month), "xlsx") { out ->
              ExpenseWorkbook.write(out, shown, title, label = { resources.getString(it.label) }, document = { documents[it.documentId] })
            }
          }
          .onSuccess { Sharing.shareFile(context, it, Sharing.XLSX, title) }
          .onFailure { snackbar.showSnackbar(resources.getString(R.string.error_generic)) }
        writing = false
      }
    },
  )
}

/** The expense for the receipt scanned as [scan], or the saved one with id [expenseId], or a new one to be typed. */
@Composable
fun ExpenseRoute(
  scan: String?,
  expenseId: String?,
  snackbar: SnackbarHostState,
  onBack: () -> Unit,
  onOpenPage: (document: String, index: Int) -> Unit,
  onSaved: (Expense) -> Unit,
  onGone: () -> Unit,
) {
  val container = LocalContext.current.container
  val resources = LocalResources.current
  val scope = rememberCoroutineScope()
  val vm: ExpenseViewModel = viewModel { ExpenseViewModel(container, scan, expenseId) }
  val expenses by container.expenses.expenses.collectAsStateWithLifecycle()
  val documents by container.store.documents.collectAsStateWithLifecycle()
  val doc = documents?.find { it.id == vm.documentId }
  if (vm.state is ExpenseState.Gone) {
    LaunchedEffect(Unit) { onGone() }
    return
  }
  ExpenseScreen(
    doc = doc,
    state = vm.state,
    saved = vm.saved != null,
    repeated = vm.isRepeated(expenses.orEmpty()),
    snackbarHostState = snackbar,
    onBack = onBack,
    onRetry = vm::read,
    onChange = vm::change,
    onOpenPage = { index -> doc?.let { onOpenPage(it.id, index) } },
    onSave = {
      scope.launch {
        val expense = vm.save()
        if (expense != null) onSaved(expense) else snackbar.showSnackbar(resources.getString(R.string.error_generic))
      }
    },
    onDelete = {
      vm.saved?.let { expense -> container.appScope.launch { container.expenses.delete(expense.id) } }
      onGone()
    },
  )
}
