package app.plainscan

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.Intents.Insert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.contact.SAMPLE_CARD
import app.plainscan.statement.ScriptedReader
import app.plainscan.statement.statementPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** From a card on the table to a contact on the phone. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class ContactFlowTest {
  @get:Rule val flow = FlowRule(pro = true)

  private val rule
    get() = flow.compose

  private fun scanCard() {
    val pages = listOf(fakeScanPage(flow.app, "tarjeta"))
    rule.runOnUiThread { flow.main.saveScan(pages, ScanPurpose.CONTACT) }
    flow.waitForText("Guardar en Contactos", millis = 20_000)
  }

  @Test
  fun aCardBecomesAContact() {
    flow.container.text.useReader(ScriptedReader(listOf(SAMPLE_CARD)))
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithText("Ver todo").performClick()
    rule.onNodeWithTag("tools_list").performScrollToNode(hasText("Tarjeta de presentación"))
    rule.onNodeWithText("Tarjeta de presentación").performClick()
    flow.waitForText("Escanear la tarjeta")
    // The scanner is another app; hand over what it would.
    scanCard()

    rule.onNode(hasSetTextAction() and hasText("Constructora del Valle")).assertExists()
    rule.onNode(hasSetTextAction() and hasText("55 5555 0199")).assertExists()
    assertEquals("Tarjeta_Ana_Lopez_Garcia", flow.container.store.documents.value!!.single().name)

    // What was read wrong is corrected before saving.
    rule.onNode(hasSetTextAction() and hasText("Ana López García")).performTextReplacement("Ana Lucía López ")
    rule.onNodeWithText("Guardar en Contactos").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(10_000) { shadow.peekNextStartedActivity() != null }
    val started = shadow.nextStartedActivityForResult
    val insert = started.intent
    assertEquals(Intent.ACTION_INSERT, insert.action)
    assertEquals(ContactsContract.RawContacts.CONTENT_TYPE, insert.type)
    assertEquals("Ana Lucía López", insert.getStringExtra(Insert.NAME))
    assertEquals("Constructora del Valle", insert.getStringExtra(Insert.COMPANY))
    assertEquals("Directora de Proyectos", insert.getStringExtra(Insert.JOB_TITLE))
    assertEquals("55 5555 0100,12", insert.getStringExtra(Insert.PHONE))
    assertEquals(ContactsContract.CommonDataKinds.Phone.TYPE_WORK, insert.getIntExtra(Insert.PHONE_TYPE, -1))
    assertEquals("55 5555 0199", insert.getStringExtra(Insert.SECONDARY_PHONE))
    assertEquals(ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, insert.getIntExtra(Insert.SECONDARY_PHONE_TYPE, -1))
    assertEquals("ana.lopez@delvalle.example.com", insert.getStringExtra(Insert.EMAIL))
    assertTrue(insert.getStringExtra(Insert.POSTAL)!!.startsWith("Av. Ejemplo 123"))
    @Suppress("DEPRECATION") val rows = insert.getParcelableArrayListExtra<ContentValues>(Insert.DATA)!!
    assertEquals("www.delvalle.example.com", rows.single().getAsString(ContactsContract.CommonDataKinds.Website.URL))

    // Back from Contacts, once it is saved.
    rule.runOnUiThread { shadow.receiveResult(insert, Activity.RESULT_OK, Intent()) }
    flow.waitForText("Ana Lucía López ya está en tus contactos")
  }

  @Test
  fun aContactCanBeSentToSomeoneElse() {
    flow.container.text.useReader(ScriptedReader(listOf(SAMPLE_CARD)))
    flow.waitForText("Aún no hay escaneos")
    scanCard()
    // The office phone goes, and the other one is a fax after all.
    rule.onNodeWithContentDescription("Quitar 55 5555 0100,12").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onAllNodesWithTag("phone_kind").onFirst().performScrollTo().performClick()
    rule.onNodeWithText("Fax").performClick()
    rule.onNodeWithContentDescription("Compartir contacto").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(10_000) { shadow.peekNextStartedActivity() != null }
    @Suppress("DEPRECATION") val send = shadow.nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
    assertEquals("text/x-vcard", send.type)
    @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
    assertTrue(uri.toString(), uri.path!!.endsWith("/Tarjeta_Ana_Lopez_Garcia.vcf"))
    val lines = rule.activity.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }.split("\r\n")
    assertEquals(
      listOf(
        "BEGIN:VCARD",
        "VERSION:3.0",
        "N:;Ana López García;;;",
        "FN:Ana López García",
        "ORG:Constructora del Valle",
        "TITLE:Directora de Proyectos",
        "TEL;TYPE=WORK,FAX:55 5555 0199",
        "EMAIL;TYPE=INTERNET,WORK:ana.lopez@delvalle.example.com",
        "URL:www.delvalle.example.com",
        "ADR;TYPE=WORK:;;Av. Ejemplo 123\\, Piso 4\\, Col. Centro\\, 06000 Ciudad de México;;;;",
        "END:VCARD",
        "",
      ),
      lines,
    )
  }

  @Test
  fun anUnreadableCardCanBeTyped() {
    flow.container.text.useReader(ScriptedReader(listOf(statementPage())))
    flow.waitForText("Aún no hay escaneos")
    scanCard()
    rule.onNodeWithText("No pude leer nada", substring = true).assertExists()
    rule.onNode(hasSetTextAction() and hasText("Nombre")).performTextReplacement("Rosa Ejemplo")
    rule.onNodeWithText("Otro teléfono").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNode(hasSetTextAction() and hasText("Teléfono")).performTextReplacement("222 555 0100")
    rule.onNodeWithText("Guardar en Contactos").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(10_000) { shadow.peekNextStartedActivity() != null }
    val insert = shadow.nextStartedActivityForResult.intent
    assertEquals("Rosa Ejemplo", insert.getStringExtra(Insert.NAME))
    assertEquals("222 555 0100", insert.getStringExtra(Insert.PHONE))
    assertFalse(insert.hasExtra(Insert.COMPANY))
  }

  @Test
  fun aCardScannedLikeAnyDocumentOffersToSaveTheContact() {
    flow.container.text.useReader(ScriptedReader(listOf(SAMPLE_CARD)))
    flow.waitForText("Aún no hay escaneos")
    flow.container.settings.update { it.copy(recognizeText = true, recognizeScans = false) }
    val pages = listOf(fakeScanPage(flow.app, "hoja"))
    rule.runOnUiThread { flow.main.saveScan(pages, ScanPurpose.DOCUMENT) }
    flow.waitForText("Es una tarjeta de presentación", millis = 20_000)
    rule.onNodeWithText("Es una tarjeta de presentación").performClick()
    flow.waitForText("Guardar en Contactos", millis = 20_000)
  }
}
