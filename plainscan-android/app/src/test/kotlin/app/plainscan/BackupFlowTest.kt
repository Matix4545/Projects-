package app.plainscan

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Saving a copy and bringing it back, without Pro: it is free. */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class BackupFlowTest {
  @get:Rule val flow = FlowRule(pro = false)

  private val rule
    get() = flow.compose

  private val file
    get() = File(flow.app.cacheDir, "copia.zip")

  /** Waits for Android's file screen to be asked for, and answers with [file]. */
  private fun answer(action: String): Intent {
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    val asked = shadow.nextStartedActivityForResult.intent
    assertEquals(action, asked.action)
    rule.runOnUiThread { shadow.receiveResult(asked, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))) }
    return asked
  }

  @Test
  fun aCopyIsSavedAndBroughtBack() {
    val id = flow.addDocument("Contrato")
    flow.waitForText("Contrato")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Copia de seguridad")
    rule.onNodeWithText("Todo en un archivo, para tu Drive o tu computadora.").assertExists()
    rule.onNodeWithText("Guardar copia").performClick()
    flow.waitForText("Elegir dónde guardarla")
    rule.onNodeWithText("Elegir dónde guardarla").performClick()
    val asked = answer(Intent.ACTION_CREATE_DOCUMENT)
    assertEquals("application/zip", asked.type)
    assertTrue(asked.getStringExtra(Intent.EXTRA_TITLE)!!.matches(Regex("Copia EscaneaYA \\d{4}-\\d{2}-\\d{2}\\.zip")))
    flow.waitForText("Copia guardada", substring = true, millis = 10_000)
    flow.waitForText("Al día. Última copia", substring = true)

    runBlocking { flow.container.store.delete(id) }
    rule.onNodeWithText("Recuperar copia").performScrollTo().performClick()
    answer(Intent.ACTION_OPEN_DOCUMENT)
    // The first message may still be on the screen.
    flow.waitForText("Volvió 1 documento", millis = 20_000)
    assertEquals(listOf(id), flow.container.store.documents.value!!.map { it.id })
    rule.onNodeWithContentDescription("Atrás").performClick()
    flow.waitForText("Contrato")
  }

  @Test
  fun aNewPhoneOffersToBringTheCopyBack() {
    flow.waitForText("Aún no hay escaneos")
    file.writeText("no es una copia")
    rule.onNodeWithText("¿Cambiaste de celular?", substring = true).performScrollTo().performClick()
    answer(Intent.ACTION_OPEN_DOCUMENT)
    flow.waitForText("Ese archivo no es una copia de EscaneaYA.")
  }

  @Test
  fun remindsOnceOfDocumentsWithoutACopy() {
    flow.waitForText("Aún no hay escaneos")
    val then = System.currentTimeMillis() - 10 * 86_400_000L
    runBlocking {
      for (i in 1..5) {
        val id = "0a0a0a0a-0000-4000-8000-00000000000$i"
        val folder = File(flow.app.noBackupFilesDir, id).apply { mkdirs() }
        File(fakeScanPage(flow.app, "viejo$i").path!!).copyTo(File(folder, "p.jpg"))
        File(folder, "meta.json").writeText("""{"v":1,"id":"$id","name":"Viejo $i","createdAt":$then,"updatedAt":$then,"pages":["p.jpg"]}""")
        assertTrue(flow.container.store.restore(folder))
      }
    }
    flow.waitForText("5 documentos sin copia")
    rule.onNodeWithText("5 documentos sin copia").performClick()
    flow.waitForText("Elegir dónde guardarla")
    rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.onNodeWithContentDescription("Ahora no").performClick()
    rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("5 documentos sin copia")).fetchSemanticsNodes().isEmpty() }
    assertTrue(flow.container.settings.current.copyDismissedAt > 0)
  }

  @Test
  fun aCopyWithAPasswordAsksForIt() {
    val id = flow.addDocument("Contrato")
    flow.waitForText("Contrato")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Copia de seguridad")
    rule.onNodeWithText("Guardar copia").performClick()
    flow.waitForText("Ponerle contraseña")
    rule.onNodeWithText("Ponerle contraseña").performClick()
    flow.waitForText("ni nosotros", substring = true)
    rule.onNodeWithText("Elegir dónde guardarla").assertIsNotEnabled()
    rule.onNodeWithText("Contraseña").performTextInput("corta")
    rule.onNodeWithText("Repite la contraseña").performTextInput("corta")
    rule.onNodeWithText("Elegir dónde guardarla").assertIsNotEnabled()
    rule.onNodeWithText("Contraseña").performTextReplacement("una clave larga")
    rule.onNodeWithText("Repite la contraseña").performTextReplacement("una clave lagra")
    flow.waitForText("Las dos contraseñas no son iguales.")
    rule.onNodeWithText("Elegir dónde guardarla").assertIsNotEnabled()
    rule.onNodeWithText("Repite la contraseña").performTextReplacement("una clave larga")
    rule.onNodeWithText("Elegir dónde guardarla").performScrollTo().performClick()
    val asked = answer(Intent.ACTION_CREATE_DOCUMENT)
    assertTrue(asked.getStringExtra(Intent.EXTRA_TITLE)!!.endsWith(".escaneaya"))
    flow.waitForText("Copia guardada", substring = true, millis = 20_000)
    assertEquals("EYACOPIA", String(file.readBytes(), 0, 8))
    assertTrue(flow.container.settings.current.copyPassword)
    assertNull(flow.main.copyPassword)

    runBlocking { flow.container.store.delete(id) }
    rule.onNodeWithText("Recuperar copia").performScrollTo().performClick()
    answer(Intent.ACTION_OPEN_DOCUMENT)
    flow.waitForText("Esta copia tiene contraseña", millis = 10_000)
    rule.onNodeWithText("Contraseña").performTextInput("no es esta")
    rule.onNodeWithText("Abrir").performClick()
    flow.waitForText("Esa contraseña no abre esta copia.", substring = true, millis = 10_000)
    rule.onNodeWithText("Contraseña").performTextInput("una clave larga")
    rule.onNodeWithText("Abrir").performClick()
    flow.waitForText("Volvió 1 documento", millis = 20_000)
    assertEquals(listOf(id), flow.container.store.documents.value!!.map { it.id })
  }

  @Test
  fun aWrongPasswordIsNotLeftInTheFieldOnASlowPhone() {
    val id = flow.addDocument("Contrato")
    flow.waitForText("Contrato")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Copia de seguridad")
    flow.container.backup.save(Uri.fromFile(file), "una clave larga")
    flow.waitForText("Copia guardada", substring = true, millis = 20_000)
    runBlocking { flow.container.store.delete(id) }
    rule.onNodeWithText("Recuperar copia").performScrollTo().performClick()
    answer(Intent.ACTION_OPEN_DOCUMENT)
    flow.waitForText("Esta copia tiene contraseña", millis = 10_000)
    rule.onNodeWithText("Contraseña").performTextInput("no es esta")
    // The screen doesn't move from the moment it is sent until the answer is in.
    rule.mainClock.autoAdvance = false
    rule.onNodeWithText("Abrir").performClick()
    val limit = System.currentTimeMillis() + 20_000
    while (flow.container.backup.locked.value?.wrong != true && System.currentTimeMillis() < limit) Thread.sleep(20)
    rule.mainClock.autoAdvance = true
    flow.waitForText("Esa contraseña no abre esta copia.", substring = true, millis = 10_000)
    rule.onNodeWithText("Contraseña").performTextInput("una clave larga")
    rule.onNodeWithText("Abrir").performClick()
    flow.waitForText("Volvió 1 documento", millis = 20_000)
  }

  @Test
  fun withoutItsPasswordInMemoryNothingIsSaved() {
    flow.addDocument("Contrato")
    flow.waitForText("Contrato")
    flow.container.settings.update { it.copy(copyPassword = true) }
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Copia de seguridad")
    rule.onNodeWithText("Guardar copia").performClick()
    flow.waitForText("Contraseña")
    rule.onNodeWithText("Contraseña").performTextInput("una clave larga")
    rule.onNodeWithText("Repite la contraseña").performTextInput("una clave larga")
    rule.onNodeWithText("Elegir dónde guardarla").performScrollTo().performClick()
    // Android cleared the app from memory while the person picked the place.
    rule.waitUntil(5_000) { flow.main.copyPassword != null }
    flow.main.copyPassword = null
    file.delete()
    answer(Intent.ACTION_CREATE_DOCUMENT)
    flow.waitForText("La contraseña se borró de la memoria.", substring = true)
    assertFalse(file.exists() && file.length() > 0)
    assertEquals(0, flow.container.settings.current.lastCopyAt)
  }
}
