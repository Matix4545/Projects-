package app.plainscan

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.plainscan.expense.Expense
import app.plainscan.expense.ExpenseCategory
import app.plainscan.expense.SAMPLE_RECEIPT
import app.plainscan.expense.receipt
import app.plainscan.expense.today
import app.plainscan.statement.Day
import app.plainscan.statement.ScriptedReader
import app.plainscan.ui.common.formatDay
import app.plainscan.ui.common.monthName
import app.plainscan.ui.expense.dayOf
import app.plainscan.ui.expense.millisOf
import java.io.File
import java.math.BigDecimal
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** From a ticket in the hand to knowing where the month's money went. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class ExpenseFlowTest {
  @get:Rule val flow = FlowRule(pro = true)

  private val rule
    get() = flow.compose

  private val expenses: List<Expense>
    get() = flow.container.expenses.expenses.value!!

  /** From the home page, where it is one tap away. */
  private fun openExpenses() {
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithTag("expense_control").performClick()
    flow.waitForText("Mis gastos")
  }

  @Test
  fun theWidgetOpensThemFromAnywhere() {
    flow.waitForDescription("Ajustes")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Idioma")
    val fromWidget = Intent(rule.activity, MainActivity::class.java).setAction(MainActivity.ACTION_EXPENSES)
    rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, fromWidget) }
    flow.waitForText("Mis gastos")
    // Back to the home page, not to where the app happened to be.
    rule.onNodeWithContentDescription("Atrás").performClick()
    flow.waitForText("Aún no hay escaneos")
  }

  @Test
  fun isAlsoWithTheRestOfTheTools() {
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithText("Ver todo").performClick()
    rule.onNodeWithTag("tools_list").performScrollToNode(hasText("Control de gastos"))
    rule.onNodeWithText("Control de gastos").performClick()
    flow.waitForText("Mis gastos")
  }

  /** The scanner is another app; this hands over what it would. */
  private fun scanReceipt() {
    val pages = listOf(fakeScanPage(flow.app, "ticket"))
    rule.runOnUiThread { flow.main.saveScan(pages, ScanPurpose.EXPENSE) }
    flow.waitForText("Guardar gasto", millis = 20_000)
  }

  private fun save() {
    val before = expenses.size
    rule.onNodeWithText("Guardar gasto").performClick()
    rule.waitUntil(10_000) { expenses.size > before }
    flow.waitForText("Guardado. Llevas ", substring = true)
  }

  @Test
  fun aReceiptBecomesAnExpense() {
    flow.container.text.useReader(ScriptedReader(listOf(SAMPLE_RECEIPT)))
    openExpenses()
    flow.waitForText("Sin gastos en ${monthName(today().run { app.plainscan.expense.Month(year, month) })}")
    scanReceipt()

    rule.onNode(hasSetTextAction() and hasText("186.00")).assertExists()
    rule.onNode(hasText(formatDay(Day(2026, 12, 14)))).assertExists()
    rule.onNodeWithText("Súper").performScrollTo().assertIsSelected()
    rule.onNodeWithContentDescription("El total en el recibo. Toca para verlo completo.").assertExists()
    val doc = flow.container.store.documents.value!!.single()
    assertEquals("Recibo_Abarrotes_la_Esperanza_Dic2026", doc.name)

    // What was read wrong is corrected before saving.
    rule.onNodeWithTag("expense_store").performScrollTo().performTextReplacement("Abarrotes Esperanza ")
    save()
    val saved = expenses.single()
    assertEquals("Abarrotes Esperanza", saved.store)
    assertEquals(BigDecimal("186.00"), saved.total)
    assertEquals(Day(2026, 12, 14), saved.day)
    assertEquals(ExpenseCategory.GROCERIES, saved.category)
    assertEquals(doc.id, saved.documentId)

    // Among the month's, whichever month was open before.
    flow.waitForText("Diciembre 2026")
    rule.onNode(hasText("Abarrotes Esperanza")).performClick()
    flow.waitForText("Guardar gasto")
    rule.onNodeWithContentDescription("Eliminar").performClick()
    flow.waitForText("¿Eliminar este gasto?")
    rule.onNodeWithText("Eliminar").performClick()
    flow.waitForText("Sin gastos en diciembre")
    rule.waitUntil(5_000) { expenses.isEmpty() }
    assertEquals("the scan stays", 1, flow.container.store.documents.value!!.size)
  }

  @Test
  fun theSameTicketTwiceIsNoticedAndTheCategoryRemembered() {
    flow.container.text.useReader(ScriptedReader(listOf(SAMPLE_RECEIPT)))
    openExpenses()
    scanReceipt()
    rule.onNodeWithText("Casa y servicios").performScrollTo().performClick()
    save()
    scanReceipt()
    rule.onNodeWithText("Casa y servicios").performScrollTo().assertIsSelected()
    flow.waitForText("Este ya lo tienes", substring = true)
    rule.onNodeWithTag("expense_total").performScrollTo().performTextReplacement("187")
    rule.waitForIdle()
    rule.onNodeWithText("Este ya lo tienes", substring = true).assertDoesNotExist()
  }

  @Test
  fun anExpenseWithoutAReceipt() {
    openExpenses()
    rule.onNodeWithContentDescription("Anotar sin recibo").performClick()
    flow.waitForText("Guardar gasto")
    rule.onNodeWithText("Guardar gasto").assertIsNotEnabled()
    rule.onNodeWithTag("expense_total").performTextReplacement("1.234,5")
    rule.onNodeWithTag("expense_store").performTextReplacement("Taxi al aeropuerto")
    rule.waitForIdle()
    rule.onNodeWithText("Gasolina y transporte").performScrollTo().assertIsSelected()
    save()
    assertEquals(BigDecimal("1234.50"), expenses.single().total)
    assertNull(expenses.single().documentId)
    rule.onNodeWithTag("month_total").assertExists()
    rule.onNodeWithTag("expenses").performScrollToNode(hasText("Taxi al aeropuerto"))
  }

  @Test
  fun aReceiptThatCantBeReadIsTyped() {
    flow.container.text.useReader(ScriptedReader(listOf(receipt("..."))))
    openExpenses()
    scanReceipt()
    rule.onNodeWithText("No pude leer este recibo", substring = true).assertExists()
    rule.onNodeWithTag("expense_total").performTextReplacement("85")
    rule.waitForIdle()
    rule.onNodeWithText("No pude leer este recibo", substring = true).assertDoesNotExist()
    save()
    // Without a name, or a kind, it still counts.
    assertEquals(ExpenseCategory.OTHER, expenses.single().category)
    flow.waitForText("Sin nombre")
  }

  @Test
  fun theMonthGoesToTheAccountantAsExcel() {
    flow.container.text.useReader(ScriptedReader(listOf(SAMPLE_RECEIPT)))
    openExpenses()
    scanReceipt()
    save()
    rule.onNodeWithTag("category_GROCERIES").performClick()
    rule.onNodeWithContentDescription("Enviar Excel").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(10_000) { shadow.peekNextStartedActivity() != null }
    @Suppress("DEPRECATION") val send = shadow.nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
    assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", send.type)
    @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
    assertTrue(uri.toString(), uri.path!!.endsWith("/Gastos_Dic2026.xlsx"))
    val file = File(flow.app.cacheDir, "check.xlsx")
    rule.activity.contentResolver.openInputStream(uri)!!.use { from -> file.outputStream().use { from.copyTo(it) } }
    ZipFile(file).use { zip ->
      val strings = zip.getInputStream(zip.getEntry("xl/sharedStrings.xml")).readBytes().decodeToString()
      for (text in listOf("Dónde", "Abarrotes la Esperanza", "Súper", "Cuántos")) assertTrue(text, text in strings)
    }
  }

  @Test
  fun aReceiptScannedLikeAnyDocumentOffersToBeAdded() {
    flow.container.text.useReader(ScriptedReader(listOf(SAMPLE_RECEIPT)))
    flow.waitForText("Aún no hay escaneos")
    flow.container.settings.update { it.copy(recognizeText = true, recognizeScans = false) }
    val pages = listOf(fakeScanPage(flow.app, "hoja"))
    rule.runOnUiThread { flow.main.saveScan(pages, ScanPurpose.DOCUMENT) }
    flow.waitForText("Es un recibo", millis = 20_000)
    rule.onNodeWithText("Es un recibo").performClick()
    flow.waitForText("Guardar gasto", millis = 20_000)
    save()
    flow.waitForText("Ya está en tus gastos")
    rule.onNodeWithText("Ver gastos").performClick()
    flow.waitForText("Mis gastos")
    rule.onNode(hasScrollAction() and hasText("Mis gastos")).assertDoesNotExist()
  }

  @Test
  fun theCalendarCountsInTheSameDays() {
    for (day in listOf(Day(2026, 12, 31), Day(2024, 2, 29), Day(2026, 1, 1))) assertEquals(day, dayOf(millisOf(day)))
  }
}
