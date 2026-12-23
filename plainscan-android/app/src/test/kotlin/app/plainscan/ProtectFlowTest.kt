package app.plainscan

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.data.DocKind
import app.plainscan.data.Vault
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** Protecting a document, and opening it again only for the phone's owner. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class ProtectFlowTest {
  @get:Rule val flow = FlowRule(pro = true)

  private val rule
    get() = flow.compose

  private val store
    get() = flow.container.store

  @Before
  fun aPhoneWithAFingerprint() = phoneLock(true)

  private fun phoneLock(on: Boolean) = shadowOf(flow.app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(on)

  private fun shown(text: String) = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

  /** Answers Android's own screen, which has to have been asked for. */
  private fun owner(yes: Boolean) {
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivityForResult() != null }
    val asked = shadow.nextStartedActivityForResult.intent
    assertTrue(asked.action.orEmpty().contains("CONFIRM_DEVICE_CREDENTIAL"))
    rule.runOnUiThread { shadow.receiveResult(asked, if (yes) Activity.RESULT_OK else Activity.RESULT_CANCELED, null) }
    rule.waitForIdle()
  }

  private fun openDocument(name: String) {
    flow.waitForText(name)
    rule.onNodeWithText(name).performClick()
  }

  private fun protected(name: String): String {
    val id = flow.addDocument(name)
    runBlocking { store.protect(id) }
    rule.runOnUiThread { flow.container.closeProtected() }
    flow.waitForDescription("Protegido")
    return id
  }

  @Test
  fun asksAboutDelicatePapersAndProtectsThem() {
    val id = flow.addDocument("INE_Dic2026")
    openDocument("INE Dic 2026")
    flow.waitForText("¿Proteger este documento?")
    rule.onNodeWithTag("protect").performClick()
    // The first time it says what it means.
    flow.waitForText("Si lo mandas, llega como un PDF normal.")
    assertFalse(store.get(id)!!.protected)
    rule.onNodeWithTag("protect_now").performScrollTo().performClick()
    flow.waitForText("Documento protegido")
    val doc = store.get(id)!!
    assertTrue(doc.protected && !doc.locked)
    assertTrue(Vault.isSealed(doc.firstPage!!))
    assertFalse(shown("¿Proteger este documento?"))
    flow.waitForText("Protegido · ", substring = true)

    // Left behind, it closes: the home page shows neither what it looks like nor a way to send it.
    rule.onNodeWithContentDescription("Atrás").performClick()
    rule.waitUntil(5_000) { store.get(id)!!.locked }
    flow.waitForDescription("Protegido")
    assertTrue(rule.onAllNodes(hasContentDescription("Compartir PDF")).fetchSemanticsNodes().isEmpty())
    assertEquals(DocKind.IDENTITY, DocKind.of(store.get(id)!!))
  }

  @Test
  fun opensOnlyForItsOwner() {
    val id = protected("Contrato")
    openDocument("Contrato")
    // It asks by itself, once. Turned down, it stays closed.
    owner(yes = false)
    flow.waitForText("Ábrelo con tu huella, rostro o PIN.")
    assertFalse(shown("Compartir PDF"))
    assertTrue(store.get(id)!!.locked)
    assertNull(shadowOf(rule.activity).peekNextStartedActivityForResult())
    rule.onNodeWithText("Abrir").performClick()
    owner(yes = true)
    flow.waitForText("Compartir PDF")
    // Its pages are part of the same visit.
    rule.onNodeWithContentDescription("Página 1").performClick()
    flow.waitForText("Girar")
    assertNull(shadowOf(rule.activity).peekNextStartedActivityForResult())

    // A while away, and it has closed.
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    owner(yes = true)
    flow.waitForText("Girar")
  }

  @Test
  fun aFriendCantRenameOrDeleteItFromTheHomePage() {
    val id = protected("Contrato")
    rule.onNodeWithText("Contrato").performTouchInput { longClick() }
    flow.waitForText("Eliminar")
    rule.onNodeWithText("Eliminar").performClick()
    owner(yes = false)
    assertFalse(shown("Cancelar"))
    rule.onNodeWithText("Contrato").performTouchInput { longClick() }
    flow.waitForText("Eliminar")
    rule.onNodeWithText("Eliminar").performClick()
    owner(yes = true)
    flow.waitForText("Cancelar")
    rule.onNodeWithText("Eliminar").performClick()
    rule.waitUntil(5_000) { store.get(id) == null }
  }

  @Test
  fun protectionComesOffFromTheMenu() {
    val id = protected("Contrato")
    openDocument("Contrato")
    owner(yes = true)
    flow.waitForText("Compartir PDF")
    rule.onNodeWithContentDescription("Más opciones").performClick()
    flow.waitForText("Quitar protección")
    rule.onNodeWithText("Quitar protección").performClick()
    flow.waitForText("¿Quitar la protección?")
    rule.onNodeWithText("Quitar protección").performClick()
    flow.waitForText("Protección quitada")
    assertFalse(store.get(id)!!.protected)
    assertFalse(Vault.isSealed(store.get(id)!!.firstPage!!))
  }

  @Test
  fun notNowIsRemembered() {
    val id = flow.addDocument("Estado_Cuenta_Nov2026")
    openDocument("Estado Cuenta Nov 2026")
    flow.waitForText("¿Proteger este documento?")
    rule.onNodeWithText("Ahora no").performClick()
    rule.waitUntil(5_000) { !shown("¿Proteger este documento?") }
    assertTrue(store.get(id)!!.askedToProtect)
    // The next one is asked about, unless Settings say not to ask at all.
    flow.addDocument("Pasaporte_Dic2026")
    rule.onNodeWithContentDescription("Atrás").performClick()
    openDocument("Pasaporte Dic 2026")
    flow.waitForText("¿Proteger este documento?")
    rule.runOnUiThread { flow.container.settings.update { it.copy(askToProtect = false) } }
    rule.waitUntil(5_000) { !shown("¿Proteger este documento?") }
  }

  @Test
  fun anOrdinaryPaperIsntAskedAboutButCanBeProtected() {
    phoneLock(false)
    flow.addDocument("Contrato")
    openDocument("Contrato")
    flow.waitForText("Compartir PDF")
    assertFalse(shown("¿Proteger este documento?"))
    rule.onNodeWithContentDescription("Más opciones").performClick()
    flow.waitForText("Proteger")
    rule.onNodeWithText("Proteger").performClick()
    // Without a lock on the phone there is nobody to tell apart.
    flow.waitForText("Primero ponle PIN", substring = true)
  }

  @Test
  fun fromAnotherPhoneItSaysWhereItsKeyIs() {
    val id = protected("Contrato")
    Vault.forget(store.get(id)!!.dir)
    Vault.phone = FakePhoneKey(phone = 77)
    openDocument("Contrato")
    owner(yes = true)
    flow.waitForText("No se puede abrir en este celular")
    rule.onNodeWithText("Recuperar copia").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    assertEquals(Intent.ACTION_OPEN_DOCUMENT, shadow.nextStartedActivity.action)
    assertNotNull(store.get(id))
  }

  @Test
  fun sharesAnOrdinaryPdf() {
    val id = protected("Contrato")
    openDocument("Contrato")
    owner(yes = true)
    flow.waitForText("Compartir PDF")
    rule.onNodeWithText("Compartir PDF").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    assertEquals(Intent.ACTION_CHOOSER, shadow.nextStartedActivity.action)
    val pdf = java.io.File(flow.app.cacheDir, "share/$id").listFiles()!!.single()
    assertEquals("%PDF", String(pdf.readBytes(), 0, 4))
  }
}
