package app.plainscan

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.backup.CopyWork
import app.plainscan.data.ExportSize
import app.plainscan.data.ScanDocument
import app.plainscan.data.Settings
import app.plainscan.expense.Expense
import app.plainscan.expense.ExpenseCategory
import app.plainscan.expense.Month
import app.plainscan.pro.ProFeature
import app.plainscan.pro.ProPeriod
import app.plainscan.pro.ProPlans
import app.plainscan.pro.ProState
import app.plainscan.pro.RunningTrial
import app.plainscan.statement.Day
import app.plainscan.statement.Statement
import app.plainscan.ui.backup.CopySheetContent
import app.plainscan.ui.backup.copyProgress
import app.plainscan.ui.document.DocumentScreen
import app.plainscan.ui.expense.ExpenseForm
import app.plainscan.ui.expense.ExpenseNote
import app.plainscan.ui.expense.ExpenseScreen
import app.plainscan.ui.expense.ExpenseState
import app.plainscan.ui.expense.ExpensesScreen
import app.plainscan.ui.expense.sampleExpenses
import app.plainscan.ui.library.LibraryScreen
import app.plainscan.ui.pro.ProScreen
import app.plainscan.ui.protect.ProtectSheetContent
import app.plainscan.ui.protect.ProtectedScreen
import app.plainscan.ui.settings.SettingsScreen
import app.plainscan.ui.statement.StatementScreen
import app.plainscan.ui.statement.StatementState
import app.plainscan.ui.text.TextScreen
import app.plainscan.ui.theme.PlainScanTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Saves the screens between other screens, to look at them: loading, reading, nothing found and
 * something wrong, in light and dark. Skipped unless run with `-PscreenshotsDir=/some/folder`.
 */
@RunWith(AndroidJUnit4::class)
class StateScreenshots {
  @get:Rule @Suppress("DEPRECATION") val rule = createAndroidComposeRule<MainActivity>()

  @Test @Config(qualifiers = "es-rMX-w411dp-h891dp-xxhdpi") fun light() = capture("estados", dark = false)

  @Test @Config(qualifiers = "es-rMX-w411dp-h891dp-night-xxhdpi") fun dark() = capture("estados-noche", dark = true)

  private fun capture(folder: String, dark: Boolean) {
    val root = System.getProperty("screenshots.dir")
    assumeTrue(!root.isNullOrEmpty())
    val dir = File(root, folder).apply { mkdirs() }
    // The reading screens never stop moving, so the clock is moved by hand.
    rule.mainClock.autoAdvance = false
    var shown by mutableStateOf<@Composable () -> Unit>({})
    rule.runOnUiThread { rule.activity.setContent { PlainScanTheme(darkTheme = dark) { shown() } } }
    fun shoot(name: String, content: @Composable () -> Unit) {
      rule.runOnUiThread {
        shown = content
        Snapshot.sendApplyNotifications()
      }
      // Frames to put the new screen in place and draw it, and time for it to settle.
      repeat(4) {
        rule.mainClock.advanceTimeBy(250)
        shadowOf(Looper.getMainLooper()).idle()
      }
      File(dir, "$name.png").outputStream().use {
        rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
      }
    }
    val doc = ScanDocument("a", "Contrato", 0, 0, listOf("1.jpg", "2.jpg"), dir = rule.activity.cacheDir)
    shoot("cargando") { Home(null, "") }
    shoot("sin-resultados") { Home(listOf(doc), "pasaporte") }
    shoot("sin-resultados-gratis") { Home(listOf(doc), "pasaporte", pro = false) }
    shoot("leyendo-texto") { TextScreen(doc, true, SnackbarHostState(), {}, {}, {}, {}, { _, _ -> }) }
    shoot("sin-texto") { TextScreen(doc, false, SnackbarHostState(), {}, {}, {}, {}, { _, _ -> }) }
    shoot("leyendo-estado") { State(StatementState.Reading(2, 3)) }
    shoot("error") { State(StatementState.Failed(R.string.error_text_model)) }
    shoot("sin-movimientos") { State(StatementState.Ready(Statement(null, false, null, null, emptyList(), emptyList()))) }
    shoot("sin-copia") { Home(List(6) { doc.copy(id = "$it") }, "", withoutCopy = 6) }
    shoot("recuperando") { Home(listOf(doc), "", working = copyProgress(CopyWork(restoring = true, 3, 20))) }
    shoot("copia") { Surface { CopySheetContent(12, 34_200_000, needsPassword = false, withPassword = false) {} } }
    shoot("copia-contrasena") { Surface { CopySheetContent(12, 34_200_000, needsPassword = true, withPassword = false) {} } }
    shoot("vacio") { Home(emptyList(), "") }
    // Pages with the shape of a card, for the ID that isn't at real size yet.
    val sides = listOf("a", "b").map { fakeScanPage(rule.activity, it, 856, 540).path!! }.map(::File)
    val card = doc.copy(name = "Tarjeta_Ana_Lopez_Garcia", pages = listOf(sides[0].name), dir = sides[0].parentFile!!)
    val scannedId = card.copy(name = "INE_Dic2026", pages = sides.map(File::getName), askedToProtect = true)
    shoot("sugerencia-tarjeta") { Document(card, pro = true) }
    shoot("sugerencia-tarjeta-gratis") { Document(card, pro = false) }
    shoot("sugerencia-ine") { Document(scannedId, pro = true) }
    shoot("sugerencia-ine-gratis") { Document(scannedId, pro = false) }
    shoot("ajustes") { Settings(pro = true) }
    shoot("ajustes-gratis") { Settings(pro = false) }
    shoot("pro-reconoce") { Pro(FakeProStore.PLANS, ProFeature.RECOGNIZE) }
    val ine = doc.copy(name = "INE_Dic2026", pages = listOf("1.jpg"))
    shoot("proteger-pregunta") { Document(ine, pro = true) }
    shoot("proteger-pregunta-gratis") { Document(ine, pro = false) }
    shoot("protegido-abierto") { Document(ine.copy(protected = true), pro = true) }
    shoot("proteger-hoja") { Surface { ProtectSheetContent {} } }
    shoot("protegido") { ProtectedScreen("INE Dic 2026", lost = false, SnackbarHostState(), {}, {}, {}) }
    shoot("protegido-otro-celular") { ProtectedScreen("INE Dic 2026", lost = true, SnackbarHostState(), {}, {}, {}) }
    shoot("inicio-protegidos") { Home(listOf(ine.copy(protected = true, locked = true), doc.copy(id = "b"), doc.copy(id = "c", name = "Estado_Cuenta_Nov2026", protected = true, locked = true)), "") }
    shoot("pro") { Pro(FakeProStore.PLANS, null) }
    shoot("pro-primer-escaneo") { Pro(FakeProStore.PLANS, null, first = true) }
    shoot("pro-en-prueba") {
      ProScreen(ProState(active = true), null, false, SnackbarHostState(), {}, {}, {}, {}, {}, trial = RunningTrial(1_798_761_600_000, "\$99.99", ProPeriod.YEAR))
    }
    shoot("pro-funcion") { Pro(FakeProStore.PLANS, ProFeature.PROTECT) }
    shoot("pro-sin-prueba") { Pro(ProPlans.Ready(FakeProStore.PLANS.plans.map { it.copy(trialDays = 0) }), ProFeature.PROTECT) }
    shoot("pro-sin-red") { Pro(ProPlans.Unavailable, null) }
    shoot("gastos-cargando") { Expenses(null) }
    shoot("gastos-vacio") { Expenses(emptyList()) }
    shoot("gastos") { Expenses(sampleExpenses()) }
    shoot("gasto-leyendo") { Form(ExpenseState.Reading) }
    val form = ExpenseForm("186.00", "Abarrotes La Esperanza", Day(2026, 12, 14), ExpenseCategory.GROCERIES)
    shoot("gasto-duda") { Form(ExpenseState.Ready(form, ExpenseNote(R.string.expense_unsure, doubt = true))) }
    shoot("gasto-sin-red") { Form(ExpenseState.Ready(ExpenseForm(day = form.day), ExpenseNote(R.string.error_text_model, doubt = true, retry = true))) }
  }

  @Composable
  private fun Home(documents: List<ScanDocument>?, query: String, working: String? = null, withoutCopy: Int = 0, pro: Boolean = true) =
    LibraryScreen(documents, query, {}, false, pro, SnackbarHostState(), {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, working = working, withoutCopy = withoutCopy)

  @Composable
  private fun Settings(pro: Boolean) = SettingsScreen(Settings(), "1.4.8", pro, SnackbarHostState(), {}, {}, {}, {}, {}, {}, {}, onWidget = {})

  @Composable
  private fun Pro(plans: ProPlans, feature: ProFeature?, first: Boolean = false) =
    ProScreen(ProState(plans = plans), feature, false, SnackbarHostState(), {}, {}, {}, {}, {}, first = first)

  @Composable
  private fun Document(doc: ScanDocument, pro: Boolean) =
    DocumentScreen(
      doc, false, pro, ExportSize.ORIGINAL, true, SnackbarHostState(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
      askToProtect = true,
    )

  @Composable
  private fun Expenses(expenses: List<Expense>?) =
    ExpensesScreen(expenses, Month(2026, 12), false, SnackbarHostState(), {}, {}, {}, {}, {}, {}, {}, today = Day(2026, 12, 20))

  @Composable
  private fun Form(state: ExpenseState) = ExpenseScreen(null, state, saved = false, repeated = state is ExpenseState.Ready && state.form.total.isNotEmpty(), SnackbarHostState(), {}, {}, {}, {}, {}, {})

  @Composable
  private fun State(state: StatementState) = StatementScreen("Estado Cuenta Nov 2026", state, true, false, SnackbarHostState(), {}, {}, {}, {}, {}, {}, {}, {})
}
