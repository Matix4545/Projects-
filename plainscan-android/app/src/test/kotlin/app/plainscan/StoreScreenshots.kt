package app.plainscan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import app.plainscan.statement.STORE_STATEMENT
import app.plainscan.statement.ScriptedReader
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.data.AppLanguage
import app.plainscan.data.PageMaker
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Saves the screens shown on Google Play, filled with made-up documents. Skipped unless run
 * with `-PscreenshotsDir=/some/folder`:
 *
 *     ./gradlew :app:testDebugUnitTest --tests '*StoreScreenshots*' -PscreenshotsDir=/tmp/shots
 */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class StoreScreenshots {
  private val dir: File? = System.getProperty("screenshots.dir")?.takeIf { it.isNotBlank() }?.let(::File)

  @get:Rule
  val flow =
    FlowRule(pro = true) { container ->
      container.settings.update { it.copy(autoEnhance = false) }
      // Most phones in Mexico have WhatsApp, so show its button.
      val app = ApplicationProvider.getApplicationContext<PlainScanApp>()
      val send = Intent(Intent.ACTION_SEND).setType("application/pdf").setPackage("com.whatsapp")
      val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "com.whatsapp"; name = "Send" } }
      shadowOf(app.packageManager).addResolveInfoForIntent(send, info)
    }

  private val rule
    get() = flow.compose

  private fun waitForText(text: String) =
    rule.waitUntil(10_000) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

  private fun shoot(name: String) {
    rule.waitForIdle()
    val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
    File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun back() {
    rule.waitForIdle()
    rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    rule.waitForIdle()
  }

  private fun open(title: String) {
    rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("library")).fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithTag("library").performScrollToNode(hasText(title))
    rule.onNodeWithText(title).performClick()
    waitForText("WhatsApp")
  }

  private fun TouchInjectionScope.drag(x1: Float, y1: Float, x2: Float, y2: Float) =
    swipe(Offset(width * x1, height * y1), Offset(width * x2, height * y2), 300)

  /** A made-up account statement, matching [STORE_STATEMENT]. */
  private fun statementPaper(): Bitmap {
    val bitmap = Bitmap.createBitmap(1240, 1604, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    c.drawColor(Color.WHITE)
    c.drawRect(0f, 0f, 1240f, 24f, Paint().apply { color = Color.rgb(0, 110, 90) })
    val scale = 1240f / STORE_STATEMENT.width
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 35) }
    for (line in STORE_STATEMENT.lines) {
      val first = line.words.first()
      ink.textSize = 15.5f
      ink.textScaleX = 1f
      ink.textScaleX = ((line.words.last().right - first.left) * scale / ink.measureText(line.text)).coerceAtMost(1.15f)
      c.drawText(line.text, first.left * scale, first.bottom * scale + 20f, ink)
    }
    return bitmap
  }

  @Test
  fun capture() {
    assumeTrue("set -PscreenshotsDir to save screenshots", dir != null)
    dir!!.mkdirs()
    val store = rule.activity.container.store
    runBlocking {
      val tax = store.create(listOf(save(paper("CONSTANCIA DE DATOS FISCALES", 3))), "Constancia_Fiscal_Dic2026", autoNamed = false)
      store.setPageText(
        tax.id,
        mapOf(tax.pages[0] to "Constancia de datos fiscales\nCURP: HEGG560427MVZRRL04\nRFC: GODE561231GR8\nCLABE: 032180000118359719"),
      )
      store.create(listOf(save(paper("TICKET DE COMPRA", 5, photo = true))), "Ticket_Mar2024", autoNamed = false)
      store.create(listOf(save(paper("CONTRATO DE ARRENDAMIENTO", 0))), "Contrato_Casa", autoNamed = false)
      store.create(listOf(save(paper("RECIBO DE SERVICIO", 4))), "Recibo_Luz_Dic2026", autoNamed = false)
      store.create(listOf(save(statementPaper())), "Estado_Cuenta_Nov2026", autoNamed = false)
      val card = store.createIdCard(save(idCard(front = true)), save(idCard(front = false)), "INE_Dic2026", a4 = false)
      store.setWatermark(card.id, "SOLO PARA TRÁMITE")
      store.create(listOf(save(onTable(paper("RECIBO DE SERVICIO", 4)))), "Comprobante_Domicilio", autoNamed = false, enhance = true, crop = true)
    }
    flow.container.text.useReader(ScriptedReader(listOf(STORE_STATEMENT)))

    waitForText("INE Dic 2026")
    shoot("1-inicio")

    open("Estado Cuenta Nov 2026")
    rule.onNodeWithText("Es un estado de cuenta").performClick()
    waitForText("Cuadra al centavo")
    shoot("2-excel")
    back()
    back()

    open("INE Dic 2026")
    shoot("3-ine")
    back()

    open("Constancia Fiscal Dic 2026")
    rule.onNodeWithText("SAT / IMSS").performClick()
    waitForText("Menos de 2 MB, con el texto legible")
    shoot("7-portales")
    back()

    open("Comprobante Domicilio")
    rule.onNodeWithContentDescription("Página 1").performClick()
    waitForText("Recortar")
    rule.onNodeWithText("Recortar").performClick()
    rule.waitUntil(10_000) { rule.onAllNodes(hasContentDescription("Esquina superior derecha")).fetchSemanticsNodes().isNotEmpty() }
    shoot("8-recortar")
    // With a finger on a corner, the lens shows what is under it.
    rule.onNodeWithTag("crop_photo").performTouchInput {
      down(Offset(width * 0.2f, height * 0.2f))
      moveBy(Offset(-12f, 14f))
    }
    shoot("x-recortar-lupa")
    rule.onNodeWithTag("crop_photo").performTouchInput { up() }
    back()
    back()
    back()

    open("Ticket Mar 2024")
    rule.onNodeWithContentDescription("Página 1").performClick()
    waitForText("Mejorar")
    rule.onNodeWithText("Mejorar").performClick()
    waitForText("Mantén presionado")
    rule.onNodeWithText("B/N").performClick()
    rule.onNodeWithText("Fuerte").performClick()
    Thread.sleep(3_000)
    rule.waitForIdle()
    shoot("4-rescatar")
    back()
    back()
    back()

    open("Contrato Casa")
    rule.onNodeWithContentDescription("Página 1").performClick()
    waitForText("Editar")
    Thread.sleep(1_000)
    // Not for the listing, only to look at: these screens need a real page.
    shoot("x-pagina")
    rule.onNodeWithText("Firmar").performClick()
    waitForText("Dibuja")
    shoot("x-firmar")
    back()
    waitForText("Editar")
    rule.onNodeWithText("Editar").performClick()
    waitForText("Marcador")
    Thread.sleep(1_500)
    rule.waitForIdle()
    val table = rule.onNodeWithTag("edit_page")
    table.performTouchInput { drag(0.385f, 0.635f, 0.895f, 0.635f) }
    rule.onNodeWithText("Tapar").performClick()
    table.performTouchInput { drag(0.342f, 0.25f, 0.68f, 0.275f) }
    rule.waitForIdle()
    shoot("5-editar")
    // Leaves without saving.
    back()
    waitForText("¿Salir sin guardar?")
    rule.onNodeWithText("Salir").performClick()
    back()
    back()

    open("Constancia Fiscal Dic 2026")
    rule.onNodeWithText("Texto").performClick()
    waitForText("Datos encontrados")
    shoot("6-datos")
    back()
    back()
    rule.onNodeWithTag("library").performScrollToNode(hasText("Ver todo"))
    rule.onNodeWithText("Ver todo").performClick()
    waitForText("Escaneo por lotes")
    shoot("x-herramientas")
    back()
    rule.onNodeWithContentDescription("Ajustes").performClick()
    waitForText("Candado")
    shoot("x-ajustes")
    back()
    flow.app.pro.active = false
    waitForText("INE Dic 2026")
    shoot("x-inicio-gratis")
    rule.onNodeWithText("Pro").performClick()
    waitForText("Ya soy Pro")
    shoot("x-pro")

    // The same screens in the other languages, to look at.
    flow.app.pro.active = true
    for ((language, texts) in
      listOf(
        AppLanguage.ENGLISH to listOf("What do you need to get done?", "Settings", "Page 1", "Crop"),
        AppLanguage.PORTUGUESE to listOf("O que você precisa resolver?", "Configurações", "Página 1", "Recortar"),
      )) {
      back()
      flow.container.settings.update { it.copy(language = language) }
      waitForText(texts[0])
      val name = language.name.take(2).lowercase()
      shoot("$name-inicio")
      rule.onNodeWithContentDescription(texts[1]).performClick()
      waitForText("Português")
      shoot("$name-ajustes")
      back()
      waitForText(texts[0])
      open("Comprobante Domicilio")
      shoot("$name-documento")
      rule.onNodeWithContentDescription(texts[2]).performClick()
      waitForText(texts[3])
      shoot("$name-pagina")
      rule.onNodeWithText(texts[3]).performClick()
      Thread.sleep(1_500)
      shoot("$name-recortar")
      back()
      back()
      back()
      flow.app.pro.active = false
      waitForText(texts[0])
      rule.onNodeWithText("Pro").performClick()
      rule.waitForIdle()
      shoot("$name-pro")
      flow.app.pro.active = true
    }

    // A before/after pair for the listing: a page photographed on a table, and what the app saves.
    val photo = onTable(paper("RECIBO DE SERVICIO", 4))
    val clean = PageMaker.auto(photo, "", crop = true, clean = true, maxSide = 2400)!!.first
    File(dir, "antes.png").outputStream().use { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
    File(dir, "despues.png").outputStream().use { clean.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** The page lying askew on a wooden table, as a phone photo: seen at an angle, with a shadow. */
  private fun onTable(page: Bitmap): Bitmap {
    val w = 1500f
    val h = 2000f
    val out = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawColor(Color.rgb(126, 84, 52))
    val random = java.util.Random(5)
    for (i in 0 until 420) {
      val y = random.nextFloat() * h
      val grain = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(18 + random.nextInt(26), 60, 32, 14); strokeWidth = 1f + random.nextInt(5) }
      c.drawLine(-20f, y, w + 20f, y + 30f - random.nextInt(60), grain)
    }
    for (y in listOf(640f, 1310f)) c.drawLine(0f, y, w, y - 24f, Paint().apply { color = Color.rgb(70, 42, 24); strokeWidth = 7f })
    val pw = page.width.toFloat()
    val ph = page.height.toFloat()
    val to = floatArrayOf(300f, 330f, 1195f, 375f, 1330f, 1760f, 150f, 1690f)
    val lay = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, pw, 0f, pw, ph, 0f, ph), 0, to, 0, 4) }
    val edge = android.graphics.Path().apply {
      moveTo(to[0], to[1])
      for (i in 1 until 4) lineTo(to[i * 2], to[i * 2 + 1])
      close()
    }
    c.drawPath(edge, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(26f, 10f, 16f, Color.argb(150, 20, 10, 0)) })
    c.drawBitmap(page, lay, Paint(Paint.FILTER_BITMAP_FLAG))
    c.drawRect(0f, 0f, w, h, Paint().apply { color = Color.argb(34, 255, 176, 80) })
    val shade = Paint().apply { shader = RadialGradient(w * 1.05f, h * 1.02f, h * 0.8f, Color.argb(140, 40, 30, 20), Color.argb(0, 40, 30, 20), Shader.TileMode.CLAMP) }
    c.drawRect(0f, 0f, w, h, shade)
    return out
  }

  private fun save(bitmap: Bitmap): Uri {
    val folder = File(rule.activity.cacheDir, "fake-scanner").apply { mkdirs() }
    val file = File(folder, "shot-${System.nanoTime()}.jpg")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    return Uri.fromFile(file)
  }

  /** A made-up document page: a heading, details and a table of amounts. */
  private fun paper(title: String, seed: Int, photo: Boolean = false): Bitmap {
    val w = 1240
    val h = 1754
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    if (photo) {
      // An old thermal ticket photographed under a lamp: yellowed, shadowed, faded print.
      c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.rgb(150, 140, 115), Color.rgb(232, 220, 190), Shader.TileMode.CLAMP) })
    } else {
      c.drawColor(Color.WHITE)
    }
    val ink = if (photo) Color.argb(60, 0, 0, 0) else Color.rgb(30, 30, 35)
    val accent = if (photo) ink else listOf(Color.rgb(20, 80, 160), Color.rgb(0, 110, 80), Color.rgb(120, 40, 120), Color.rgb(170, 60, 30), Color.rgb(30, 90, 150), Color.rgb(60, 60, 60))[seed % 6]
    val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; textSize = 54f; typeface = Typeface.DEFAULT_BOLD }
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 30f }
    val line = Paint().apply { color = if (photo) ink else Color.rgb(190, 190, 200); strokeWidth = 3f }
    c.drawRect(90f, 90f, 260f, 260f, Paint().apply { color = accent; alpha = if (photo) 60 else 40 })
    c.drawText(title, 300f, 160f, bold)
    c.drawText("Folio ${48210 + seed * 731}  ·  Fecha 0${seed % 9 + 1}/12/2026", 300f, 220f, text)
    var y = 360f
    val labels = listOf("Nombre", "Domicilio", "Periodo", "Referencia")
    val values = listOf("JUAN PÉREZ GARCÍA", "AV. JUÁREZ 120, COL. CENTRO", "NOVIEMBRE 2026", "0045-${seed}${seed}81-77")
    for (i in labels.indices) {
      c.drawText(labels[i], 100f, y, text)
      c.drawText(values[i], 420f, y, text)
      y += 56f
    }
    y += 40f
    c.drawLine(90f, y, w - 90f, y, line)
    y += 60f
    val items = listOf("Cargo fijo", "Consumo del periodo", "Servicio adicional", "Ajuste", "IVA 16%", "Pago anterior", "Saldo a favor")
    for ((i, item) in items.withIndex()) {
      c.drawText(item, 100f, y, text)
      val amount = "$" + String.format(java.util.Locale.US, "%,.2f", 85.5 + (i * 173.25 + seed * 61.0) % 1900)
      c.drawText(amount, w - 100f - text.measureText(amount), y, text)
      y += 58f
    }
    c.drawLine(90f, y, w - 90f, y, line)
    y += 70f
    val total = "TOTAL A PAGAR  $1,248.00"
    c.drawText(total, w - 100f - bold.measureText(total), y, bold)
    y += 140f
    for (i in 0 until 10) {
      c.drawLine(100f, y, w - 100f - (i * 47 % 300), y, Paint().apply { color = if (photo) ink else Color.rgb(215, 215, 222); strokeWidth = 14f })
      y += 46f
    }
    return bitmap
  }

  /** A made-up ID card, front or back. */
  private fun idCard(front: Boolean): Bitmap {
    val w = 1012
    val h = 638
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    c.drawColor(Color.rgb(60, 60, 66))
    val card = RectF(0f, 0f, w.toFloat(), h.toFloat())
    c.drawRoundRect(card, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.rgb(236, 226, 240), Color.rgb(214, 232, 236), Shader.TileMode.CLAMP) })
    val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 40, 50); textSize = 34f }
    val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(110, 110, 120); textSize = 24f }
    if (front) {
      c.drawText("CREDENCIAL DE IDENTIFICACIÓN", 60f, 80f, dark.apply { typeface = Typeface.DEFAULT_BOLD })
      c.drawRoundRect(RectF(60f, 130f, 300f, 450f), 18f, 18f, Paint().apply { color = Color.rgb(170, 180, 200) })
      c.drawCircle(180f, 250f, 70f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 130, 155) })
      c.drawRoundRect(RectF(90f, 330f, 270f, 450f), 60f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 130, 155) })
      val rows = listOf("NOMBRE" to "MARÍA FERNANDA LÓPEZ RUIZ", "DOMICILIO" to "C. HIDALGO 45, COL. CENTRO", "FECHA DE NACIMIENTO" to "14/03/1990", "VIGENCIA" to "2031")
      var y = 160f
      for ((label, value) in rows) {
        c.drawText(label, 340f, y, small)
        c.drawText(value, 340f, y + 40f, dark.apply { typeface = Typeface.DEFAULT; textSize = 30f })
        y += 100f
      }
    } else {
      for (i in 0 until 3) c.drawRect(60f, 380f + i * 60f, w - 60f, 410f + i * 60f, Paint().apply { color = Color.rgb(150, 150, 165) })
      c.drawRect(60f, 80f, 330f, 330f, Paint().apply { color = Color.rgb(50, 50, 60) })
      c.drawText("Firma", 420f, 200f, small)
      c.drawLine(420f, 260f, 900f, 260f, Paint().apply { color = Color.rgb(90, 90, 100); strokeWidth = 3f })
    }
    return bitmap
  }
}
