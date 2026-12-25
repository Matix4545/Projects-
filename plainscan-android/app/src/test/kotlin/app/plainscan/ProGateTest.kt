package app.plainscan

import android.content.Intent
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.data.ExportSize
import app.plainscan.pro.ProOutcome
import app.plainscan.pro.ProPeriod
import app.plainscan.pro.ProPlans
import app.plainscan.ui.common.formatDate
import app.plainscan.ui.common.formatDateShort
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What is free, what isn't, and that paying opens what was asked for. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class ProGateTest {
  @get:Rule val flow = FlowRule(pro = false) { c -> c.settings.update { it.copy(exportSize = ExportSize.CHAT) } }

  private val rule
    get() = flow.compose

  private fun open(name: String) {
    flow.addDocument(name)
    flow.waitForText(name)
    rule.onNodeWithText(name).performClick()
    flow.waitForText("Compartir PDF")
  }

  private fun assertAsksForPro(title: String) {
    flow.waitForText("Ya soy Pro")
    rule.onNodeWithText(title).assertExists()
  }

  @Test
  fun scanningAndSendingThePdfIsFree() {
    open("Contrato")
    // A lighter PDF was picked while subscribed; without Pro the original goes out.
    rule.onNodeWithText("Calidad completa", substring = true).assertExists()
    rule.onNodeWithText("Compartir PDF").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    assertEquals(Intent.ACTION_CHOOSER, shadow.nextStartedActivity.action)
    assertEquals(ExportSize.ORIGINAL, flow.container.exportSize)
  }

  @Test
  fun everythingElseExplainsPro() {
    open("Contrato")
    for ((button, title) in
      listOf(
        "Texto" to "Texto y datos",
        "Excel" to "Estados de cuenta a Excel",
        "Word" to "Word y JPG",
        "SAT / IMSS" to "PDF ligero para portales",
      )) {
      rule.onNodeWithText(button).performClick()
      assertAsksForPro(title)
      rule.onNodeWithContentDescription("Cerrar").performClick()
      flow.waitForText("Compartir PDF")
    }
    assertEquals(ExportSize.CHAT, flow.container.settings.current.exportSize)
    rule.onNodeWithContentDescription("Página 1").performClick()
    for ((button, title) in listOf("Editar" to "Editar páginas", "Firmar" to "Firmar", "Mejorar" to "Rescatar papeles viejos")) {
      flow.waitForText("Girar")
      rule.onNodeWithText(button).performClick()
      assertAsksForPro(title)
      rule.onNodeWithContentDescription("Cerrar").performClick()
    }
  }

  @Test
  fun homeErrandsAndTheLockAskForPro() {
    flow.waitForText("Aún no hay escaneos")
    for (tag in listOf("id_card", "portal", "statement", "expense_control")) {
      rule.onNodeWithTag(tag).performClick()
      flow.waitForText("Ya soy Pro")
      rule.onNodeWithContentDescription("Cerrar").performClick()
      flow.waitForText("Aún no hay escaneos")
    }
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Candado")
    rule.onNodeWithText("Candado").performScrollTo().performClick()
    assertAsksForPro("Candado")
    assertFalse(flow.container.settings.current.lock)
  }

  @Test
  fun expensesAreProButTheirReceiptsArent() {
    open("Ticket")
    rule.onNodeWithText("Es un recibo").performClick()
    assertAsksForPro("Control de gastos")
    rule.onNodeWithContentDescription("Cerrar").performClick()
    flow.waitForText("Compartir PDF")
  }

  @Test
  fun searchLooksAtNamesOnly() {
    val id = flow.addDocument("Escaneo")
    runBlocking {
      val doc = flow.container.store.get(id)!!
      flow.container.store.setPageText(id, mapOf(doc.pages[0] to "factura 4471"))
    }
    flow.waitForText("Escaneo")
    rule.onNodeWithContentDescription("Buscar").performClick()
    rule.onNodeWithText("Busca un documento").performTextInput("factura")
    flow.waitForText("Con EscaneaYA Pro también buscas", substring = true)
  }

  @Test
  fun subscribingOpensWhatWasAskedFor() {
    val id = flow.addDocument("Contrato")
    flow.waitForText("Contrato")
    rule.onNodeWithTag("get_pro").performClick()
    flow.waitForText("Probar 7 días gratis")
    // Prices and savings come from the store: 90 a year against 10 a month is a quarter less.
    rule.onNodeWithText("\$90.00 al año").assertExists()
    rule.onNodeWithText("\$10.00 al mes").assertExists()
    rule.onNodeWithText("\$5.00 a la semana").assertExists()
    rule.onNodeWithText("7 días gratis · Ahorras 25%").assertExists()
    // When the first charge is, and how much, right under the button.
    val charge = formatDate(System.currentTimeMillis() + 7 * 86_400_000L)
    rule.onNodeWithText("Hoy no pagas nada. El $charge se cobran \$90.00 al año", substring = true).assertExists()
    rule.onNodeWithText("Plan gratis").assertExists()

    flow.app.pro.outcome = ProOutcome.CANCELLED
    rule.onNodeWithTag("plan_month").performClick()
    flow.waitForText("Suscribirme")
    rule.onNodeWithText("Suscribirme").performClick()
    rule.waitForIdle()
    assertEquals(listOf(ProPeriod.MONTH), flow.app.pro.bought.map { it.period })
    assertFalse(flow.app.pro.active)

    flow.app.pro.outcome = ProOutcome.ACTIVE
    rule.onNodeWithText("Suscribirme").performClick()
    flow.waitForText("Ya tienes todo")
    rule.onNodeWithContentDescription("Cerrar").performClick()
    flow.waitForText("Contrato")
    rule.onNodeWithText("Contrato").performClick()
    flow.waitForText("Texto")
    runBlocking {
      val doc = flow.container.store.get(id)!!
      flow.container.store.setPageText(id, mapOf(doc.pages[0] to "RFC: CFE370814QI0"))
    }
    rule.onNodeWithText("Texto").performClick()
    flow.waitForText("CFE370814QI0")
    assertTrue(rule.onAllNodes(hasText("Ya soy Pro")).fetchSemanticsNodes().isEmpty())
  }

  /** What happens until the first charge, day by day. */
  @Test
  fun theTrialIsLaidOutInDays() {
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithTag("get_pro").performClick()
    flow.waitForText("Probar 7 días gratis")
    val now = System.currentTimeMillis()
    rule.onNode(hasText("Todo EscaneaYA Pro, sin pagar")).assert(hasText("Hoy"))
    rule.onNode(hasText("Te aviso que tu prueba está por terminar")).assert(hasText(formatDateShort(now + 5 * 86_400_000L)))
    rule.onNode(hasText("Se cobran \$90.00 al año, si no cancelaste antes")).assert(hasText(formatDateShort(now + 7 * 86_400_000L)))
    // The month has no trial here: nothing to lay out.
    rule.onNodeWithTag("plan_month").performClick()
    rule.onNodeWithText("Hoy").assertDoesNotExist()

    rule.onNodeWithTag("plan_year").performClick()
    rule.onNodeWithTag("subscribe").performClick()
    flow.waitForText("Ya tienes todo")
    flow.waitForText("Tu prueba gratis termina el ${formatDate(now + 7 * 86_400_000L)}. Ese día se cobran \$90.00 al año", substring = true)
  }

  @Test
  fun proIsShownOnceAfterTheFirstScan() {
    flow.container.settings.update { it.copy(proOffered = false) }
    open("Contrato")
    rule.waitUntil(5_000) { flow.app.pro.state.value.plans is ProPlans.Ready }
    rule.onNodeWithContentDescription("Atrás").performClick()
    flow.waitForText("Tu primer escaneo ya está guardado")
    rule.onNodeWithText("Seguir con el plan gratis").performClick()
    flow.waitForText("Contrato")
    // Never again.
    rule.onNodeWithText("Contrato").performClick()
    flow.waitForText("Compartir PDF")
    rule.onNodeWithContentDescription("Atrás").performClick()
    flow.waitForDescription("Ajustes")
    rule.onNodeWithText("Tu primer escaneo ya está guardado").assertDoesNotExist()
    assertTrue(flow.container.settings.current.proOffered)
  }

  @Test
  fun whoeverAlreadyHasDocumentsIsntOfferedAnything() {
    flow.container.settings.update { it.copy(proOffered = false) }
    flow.addDocument("Recibo")
    open("Contrato")
    rule.onNodeWithContentDescription("Atrás").performClick()
    flow.waitForDescription("Ajustes")
    rule.waitForIdle()
    rule.onNodeWithText("Tu primer escaneo ya está guardado").assertDoesNotExist()
  }

  @Test
  fun theFreePlanIsAlwaysAnAnswer() {
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithTag("statement").performClick()
    flow.waitForText("Seguir con el plan gratis")
    rule.onNodeWithText("Seguir con el plan gratis").performClick()
    flow.waitForText("Aún no hay escaneos")
    assertFalse(flow.app.pro.active)
  }

  @Test
  fun aWeekCanBeTriedToo() {
    rule.onNodeWithContentDescription("Ajustes").performClick()
    // Settings say that there is something to try.
    flow.waitForText("Probar 7 días gratis")
    rule.onNodeWithText("Probar 7 días gratis").performClick()
    flow.waitForText("Semanal")
    rule.onNodeWithTag("plan_week").performScrollTo().performClick()
    flow.waitForText("se cobran \$5.00 a la semana", substring = true)
    rule.onNodeWithTag("subscribe").performClick()
    flow.waitForText("Ya tienes todo")
    assertEquals(listOf(ProPeriod.WEEK), flow.app.pro.bought.map { it.period })
  }
}
