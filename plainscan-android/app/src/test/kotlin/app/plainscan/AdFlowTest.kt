package app.plainscan

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The two ads on the app's own screens: where they go, and that they stay out of the way. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class AdFlowTest {
  @get:Rule val flow = FlowRule(pro = false)

  private val rule
    get() = flow.compose

  private val ads
    get() = flow.app.ads

  private fun documents(vararg names: String) {
    for (name in names) flow.addDocument(name)
    flow.waitForText(names.last())
  }

  private fun sendAndGoBack(name: String) {
    rule.onNodeWithTag("library").performScrollToNode(hasText(name))
    rule.onNodeWithText(name).performClick()
    flow.waitForText("Compartir PDF")
    rule.onNodeWithText("Compartir PDF").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    assertEquals(Intent.ACTION_CHOOSER, shadow.nextStartedActivity.action)
    rule.waitForIdle()
    assertEquals("nothing may cover the sending itself", false, "show" in ads.asked)
    rule.onNodeWithContentDescription("Atrás").performClick()
    rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("library")).fetchSemanticsNodes().isNotEmpty() }
  }

  @Test
  fun theCardGoesUnderTheSecondRowOutOfSightAtFirst() {
    ads.included = true
    ads.card.value = FakeAds.Card
    rule.waitForIdle()
    documents("Uno", "Dos", "Tres", "Cuatro", "Cinco")
    // Nothing between the documents and the scan button for a finger to hit by accident.
    rule.onNodeWithTag("ad").assertDoesNotExist()
    rule.onNodeWithTag("library").performScrollToNode(hasTestTag("ad"))
    rule.onNodeWithTag("ad").assertIsDisplayed()
    // Newest first: Cinco and Cuatro, Tres and Dos, the ad, then Uno.
    val ad = rule.onNodeWithTag("ad").getBoundsInRoot()
    assertTrue(rule.onNodeWithText("Dos").getBoundsInRoot().bottom < ad.top)
    assertTrue("whole, above the button", ad.bottom <= rule.onNodeWithTag("scan").getBoundsInRoot().top)
    rule.onNodeWithTag("library").performScrollToNode(hasText("Uno"))
    assertTrue(rule.onNodeWithText("Uno").getBoundsInRoot().top > rule.onNodeWithTag("ad").getBoundsInRoot().bottom)
    assertTrue("card" in ads.asked)
  }

  @Test
  fun aLateAdDoesNotMoveWhatIsOnTheScreen() {
    ads.included = true
    documents("Uno", "Dos", "Tres", "Cuatro", "Cinco")
    rule.onNodeWithTag("library").performScrollToNode(hasText("Uno"))
    val before = rule.onNodeWithText("Uno").getBoundsInRoot()
    ads.card.value = FakeAds.Card
    rule.waitForIdle()
    rule.onNodeWithTag("ad").assertDoesNotExist()
    assertEquals(before, rule.onNodeWithText("Uno").getBoundsInRoot())
    // It takes its place the next time the home page is opened.
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Candado")
    rule.onNodeWithContentDescription("Atrás").performClick()
    flow.waitForText("Cinco")
    rule.onNodeWithTag("library").performScrollToNode(hasTestTag("ad"))
  }

  @Test
  fun noCardWhileSearchingNorWithoutDocuments() {
    ads.included = true
    ads.card.value = FakeAds.Card
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithTag("ad").assertDoesNotExist()
    documents("Uno", "Dos", "Tres")
    rule.onNodeWithContentDescription("Buscar").performClick()
    flow.waitForText("Busca un documento")
    rule.onNodeWithTag("ad").assertDoesNotExist()
  }

  @Test
  fun payingTakesTheAdAwayAtOnce() {
    ads.included = true
    ads.card.value = FakeAds.Card
    documents("Uno", "Dos", "Tres")
    rule.onNodeWithTag("library").performScrollToNode(hasTestTag("ad"))
    flow.app.pro.active = true
    rule.waitForIdle()
    rule.onNodeWithTag("ad").assertDoesNotExist()
    assertTrue("clear" in ads.asked)
  }

  @Test
  fun theFullScreenAdComesAfterTheThirdPdfOnTheWayBack() {
    ads.included = true
    ads.loaded = true
    documents("Contrato")
    repeat(2) { sendAndGoBack("Contrato") }
    assertEquals(false, "load" in ads.asked)
    sendAndGoBack("Contrato")
    assertEquals(listOf("load", "show"), ads.asked.filter { it != "card" })
    ads.asked.clear()
    sendAndGoBack("Contrato")
    assertEquals(emptyList<String>(), ads.asked.filter { it != "card" })
  }

  @Test
  fun adChoicesAreInSettingsWhereTheLawAsksForThem() {
    ads.included = true
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Candado")
    rule.onNodeWithText("Opciones de privacidad de los anuncios").assertDoesNotExist()
    ads.privacyChoices.value = true
    flow.waitForText("Opciones de privacidad de los anuncios")
    rule.onNodeWithText("Opciones de privacidad de los anuncios").performScrollTo().performClick()
    assertTrue("privacy" in ads.asked)
  }

  @Test
  fun proSaysItTakesTheAdsAwayOnlyIfThereAreAny() {
    ads.included = false
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithTag("get_pro").performClick()
    flow.waitForText("Ya soy Pro")
    rule.onNodeWithText("Sin anuncios").assertDoesNotExist()
    rule.onNodeWithContentDescription("Cerrar").performClick()
    flow.waitForText("Aún no hay escaneos")
    ads.included = true
    rule.onNodeWithTag("get_pro").performClick()
    flow.waitForText("Ya soy Pro")
    rule.onNodeWithText("Sin anuncios").assertExists()
  }
}
