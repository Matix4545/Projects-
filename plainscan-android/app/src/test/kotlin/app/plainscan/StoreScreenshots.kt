package app.plainscan

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.content.res.Configuration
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.contact.storeCard
import app.plainscan.data.AppLanguage
import app.plainscan.data.CardFormat
import app.plainscan.data.DocNames
import app.plainscan.data.PageMaker
import app.plainscan.data.Paper
import app.plainscan.expense.storeExpenses
import app.plainscan.expense.storeReceipt
import app.plainscan.ocr.PageWords
import app.plainscan.ocr.SAMPLE_INE
import app.plainscan.pro.ProPeriod
import app.plainscan.pro.ProPlan
import app.plainscan.pro.ProPlans
import app.plainscan.statement.ScriptedReader
import app.plainscan.statement.storeStatement
import app.plainscan.ui.common.formatMoney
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
 *
 * Each place gets a folder (es for Mexico, latam, pt, en), with its own paperwork.
 */
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class StoreScreenshots {
  private val root: File? = System.getProperty("screenshots.dir")?.takeIf { it.isNotBlank() }?.let(::File)
  private var dir: File? = null
  private lateinit var sample: Sample

  /** What the made-up papers of a place say. */
  private class Sample(
    /** File names: tax form, old ticket, contract, bill, statement, ID, proof of address. */
    val names: List<String>,
    /** The headings of the first four and of the ID. */
    val titles: List<String>,
    val folio: String,
    val labels: List<String>,
    val values: List<String>,
    val items: List<String>,
    val total: String,
    val card: List<Pair<String, String>>,
    val signature: String,
    val text: String,
    /** An RG is not as long as a bank card. */
    val cardHeight: Int,
  )

  /** For the Spanish-speaking countries that aren't Mexico: no INE, CURP or RFC. */
  private val latinAmerica =
    Sample(
      names =
        listOf(
          "Impuestos_2026", "Ticket_Mar2024", "Contrato_Casa", "Recibo_Luz_Dic2026", "Estado_Cuenta_Nov2026", "Identificacion_Dic2026",
          "Comprobante_Domicilio",
        ),
      titles = listOf("DATOS TRIBUTARIOS", "TICKET DE COMPRA", "CONTRATO DE ARRENDAMIENTO", "RECIBO DE SERVICIO", "DOCUMENTO DE IDENTIDAD"),
      folio = "N.º %1\$d  ·  Fecha %2\$02d/12/2026",
      labels = listOf("Nombre", "Dirección", "Periodo", "Referencia"),
      values = listOf("JUAN PÉREZ GARCÍA", "CALLE 10 N.º 20-30, CENTRO", "NOVIEMBRE 2026"),
      items = listOf("Cargo fijo", "Consumo del periodo", "Servicio adicional", "Ajuste", "Impuestos", "Pago anterior", "Saldo a favor"),
      total = "TOTAL A PAGAR  $1.248,00",
      card =
        listOf(
          "NOMBRE" to "MARÍA FERNANDA LÓPEZ RUIZ", "NACIONALIDAD" to "EJEMPLO", "FECHA DE NACIMIENTO" to "14/03/1990", "VENCE" to "2031",
        ),
      signature = "Firma",
      text = "Datos tributarios\nNIT 890.903.938-8\nRUT 60.803.000-K\nRUC 20131312955",
      cardHeight = 638,
    )

  private val samples =
    mapOf(
      AppLanguage.SPANISH to
        Sample(
          names =
            listOf(
              "Constancia_Fiscal_Dic2026", "Ticket_Mar2024", "Contrato_Casa", "Recibo_Luz_Dic2026", "Estado_Cuenta_Nov2026", "INE_Dic2026",
              "Comprobante_Domicilio",
            ),
          titles =
            listOf(
              "CONSTANCIA DE DATOS FISCALES", "TICKET DE COMPRA", "CONTRATO DE ARRENDAMIENTO", "RECIBO DE SERVICIO", "CREDENCIAL DE IDENTIFICACIÓN",
            ),
          folio = "Folio %1\$d  ·  Fecha %2\$02d/12/2026",
          labels = listOf("Nombre", "Domicilio", "Periodo", "Referencia"),
          values = listOf("JUAN PÉREZ GARCÍA", "AV. JUÁREZ 120, COL. CENTRO", "NOVIEMBRE 2026"),
          items = listOf("Cargo fijo", "Consumo del periodo", "Servicio adicional", "Ajuste", "IVA 16%", "Pago anterior", "Saldo a favor"),
          total = "TOTAL A PAGAR  $1,248.00",
          card =
            listOf(
              "NOMBRE" to "MARÍA FERNANDA LÓPEZ RUIZ", "DOMICILIO" to "C. HIDALGO 45, COL. CENTRO", "FECHA DE NACIMIENTO" to "14/03/1990",
              "VIGENCIA" to "2031",
            ),
          signature = "Firma",
          text = "Constancia de datos fiscales\nCURP: HEGG560427MVZRRL04\nRFC: GODE561231GR8\nCLABE: 032180000118359719",
          cardHeight = 638,
        ),
      AppLanguage.PORTUGUESE to
        Sample(
          names =
            listOf(
              "Imposto_Renda_2026", "Cupom_Fiscal_Mar2024", "Contrato_Aluguel", "Conta_Luz_Dez2026", "Extrato_Bancario_Nov2026", "RG_Dez2026",
              "Comprovante_Residencia",
            ),
          titles = listOf("DADOS PARA CADASTRO", "CUPOM DE COMPRA", "CONTRATO DE ALUGUEL", "CONTA DE SERVIÇO", "DOCUMENTO DE IDENTIFICAÇÃO"),
          folio = "Nº %1\$d  ·  Data %2\$02d/12/2026",
          labels = listOf("Nome", "Endereço", "Período", "Referência"),
          values = listOf("JOÃO PEREIRA SILVA", "RUA DAS FLORES 120, CENTRO", "NOVEMBRO 2026"),
          items = listOf("Tarifa mínima", "Consumo do período", "Serviço adicional", "Ajuste", "Impostos", "Pagamento anterior", "Crédito"),
          total = "TOTAL A PAGAR  R$ 1.248,00",
          card = listOf("NOME" to "MARIA FERNANDA SOUZA LIMA", "FILIAÇÃO" to "ANA SOUZA E CARLOS LIMA", "NASCIMENTO" to "14/03/1990", "NATURALIDADE" to "SÃO PAULO"),
          signature = "Assinatura",
          text = "Dados para cadastro\nCPF: 529.982.247-25\nCNPJ: 11.222.333/0001-81\n00190.50095 40144.816069 06809.350314 3 37370000000100",
          cardHeight = 675,
        ),
      AppLanguage.ENGLISH to
        Sample(
          names =
            listOf(
              "Tax_Return_2026", "Receipt_Mar2024", "Lease_Apartment", "Electric_Bill_Dec2026", "Bank_Statement_Nov2026", "Driver_License_Dec2026",
              "Proof_of_Address",
            ),
          titles = listOf("TAX DETAILS", "STORE RECEIPT", "LEASE AGREEMENT", "SERVICE BILL", "SAMPLE LICENSE"),
          folio = "No. %1\$d  ·  Date 12/%2\$02d/2026",
          labels = listOf("Name", "Address", "Period", "Reference"),
          values = listOf("JORDAN SAMPLE", "120 MAIN ST, APT 4", "NOVEMBER 2026"),
          items = listOf("Base charge", "Usage this period", "Additional service", "Adjustment", "Tax", "Previous payment", "Credit"),
          total = "AMOUNT DUE  $1,248.00",
          card = listOf("NAME" to "TAYLOR EXAMPLE", "ADDRESS" to "45 OAK AVE, SPRINGFIELD", "DATE OF BIRTH" to "03/14/1990", "EXPIRES" to "2031"),
          signature = "Signature",
          text = "Tax details\nEmployer identification number (EIN): 12-3456789\nRouting number: 123456780",
          cardHeight = 638,
        ),
    )

  private fun str(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

  @get:Rule
  val flow =
    FlowRule(pro = true) { container ->
      // The question about protecting has a picture of its own, at the end.
      container.settings.update { it.copy(autoEnhance = false, askToProtect = false) }
    }

  private fun installWhatsApp() {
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
    waitForText(str(R.string.size_portal_short))
  }

  private fun TouchInjectionScope.drag(x1: Float, y1: Float, x2: Float, y2: Float) =
    swipe(Offset(width * x1, height * y1), Offset(width * x2, height * y2), 300)

  /** A made-up account statement, showing what [storeStatement] says. */
  private fun statementPaper(page: PageWords): Bitmap {
    val bitmap = Bitmap.createBitmap(1240, 1604, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    c.drawColor(Color.WHITE)
    c.drawRect(0f, 0f, 1240f, 24f, Paint().apply { color = Color.rgb(0, 110, 90) })
    val scale = 1240f / page.width
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 35) }
    for (line in page.lines) {
      val first = line.words.first()
      ink.textSize = 15.5f
      ink.textScaleX = 1f
      ink.textScaleX = ((line.words.last().right - first.left) * scale / ink.measureText(line.text)).coerceAtMost(1.15f)
      c.drawText(line.text, first.left * scale, first.bottom * scale + 20f, ink)
    }
    return bitmap
  }

  @Test fun spanish() = capture(AppLanguage.SPANISH)

  @Test
  @Config(qualifiers = "es-rCO-w411dp-h891dp-xxhdpi")
  fun latinAmerica() = capture(AppLanguage.SPANISH)

  /** Not for the listing, only to look at. */
  @Test
  @Config(qualifiers = "es-rMX-w411dp-h891dp-night-xxhdpi")
  fun dark() = capture(AppLanguage.SPANISH)

  @Test fun portuguese() = capture(AppLanguage.PORTUGUESE)

  @Test fun english() = capture(AppLanguage.ENGLISH)

  /** What opens by itself after the usual button to scan. */
  @Test
  fun recognized() {
    assumeTrue("set -PscreenshotsDir to save screenshots", root != null)
    dir = File(root, "reconoce").apply { mkdirs() }
    sample = samples.getValue(AppLanguage.SPANISH)
    flow.container.settings.update { it.copy(recognizeText = true) }
    installWhatsApp()
    fun scan(words: List<PageWords>, pictures: List<Bitmap>, found: Int, name: String) {
      waitForText(str(R.string.scan))
      flow.container.text.useReader(ScriptedReader(words))
      val photos = pictures.map(::save)
      rule.runOnUiThread { flow.main.saveScan(photos, ScanPurpose.DOCUMENT) }
      waitForText(str(found))
      Thread.sleep(1_000)
      shoot(name)
      while (rule.onAllNodes(hasTestTag("library")).fetchSemanticsNodes().isEmpty()) back()
    }
    val card = storeCard(AppLanguage.SPANISH)
    scan(listOf(card), listOf(businessCard(card)), R.string.found_card, "tarjeta")
    val ticket = storeReceipt(AppLanguage.SPANISH)
    scan(listOf(ticket), listOf(receiptPaper(ticket)), R.string.found_receipt, "recibo")
    scan(SAMPLE_INE, listOf(idCard(front = true), idCard(front = false)), R.string.found_id, "ine")
    shoot("inicio")
  }

  /**
   * The light going over a paper until what comes of it is there, frame by frame (30 a second), in
   * a folder each: `ffmpeg -framerate 30 -i luz-recibo/%03d.png luz.mp4`.
   */
  @Test
  @Config(qualifiers = "es-rMX-w411dp-h891dp-xxhdpi")
  fun light() {
    assumeTrue("set -PscreenshotsDir to save screenshots", root != null)
    sample = samples.getValue(AppLanguage.SPANISH)
    flow.container.settings.update { it.copy(recognizeText = true) }
    installWhatsApp()
    val ticket = storeReceipt(AppLanguage.SPANISH)
    val card = storeCard(AppLanguage.SPANISH)
    for ((name, words, pictures) in
      listOf(
        Triple("recibo", listOf(ticket), listOf(receiptPaper(ticket))),
        Triple("tarjeta", listOf(card), listOf(businessCard(card))),
        Triple("ine", SAMPLE_INE, listOf(idCard(front = true), idCard(front = false))),
      )) {
      rule.mainClock.autoAdvance = true
      waitForText(str(R.string.scan))
      val folder = File(root, "luz-$name").apply { mkdirs() }
      // As long as a phone takes to read a page.
      flow.container.text.useReader(ScriptedReader(words, delayMillis = 3_000 / words.size.toLong()))
      val photos = pictures.map(::save)
      rule.mainClock.autoAdvance = false
      rule.runOnUiThread { flow.main.saveScan(photos, ScanPurpose.DOCUMENT) }
      var over = 0
      var frame = 0
      while (over < 20 && frame < 400) {
        rule.mainClock.advanceTimeBy(33)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(folder, "%03d.png".format(frame++)).outputStream().use {
          Bitmap.createScaledBitmap(bitmap, bitmap.width / 2, bitmap.height / 2, true).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        if (flow.main.look.value == null) over++
      }
      rule.mainClock.autoAdvance = true
      while (rule.onAllNodes(hasTestTag("library")).fetchSemanticsNodes().isEmpty()) back()
    }
  }

  private fun capture(language: AppLanguage) {
    assumeTrue("set -PscreenshotsDir to save screenshots", root != null)
    val mexico = AppLanguage.country == "MX"
    val night = rule.activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val folder =
      File(root, when (language) { AppLanguage.SPANISH -> if (mexico) (if (night) "noche" else "es") else "latam"; AppLanguage.PORTUGUESE -> "pt"; AppLanguage.ENGLISH -> "en" })
    folder.mkdirs()
    dir = folder
    sample = if (language == AppLanguage.SPANISH && !mexico) latinAmerica else samples.getValue(language)
    flow.container.settings.update { it.copy(language = language) }
    // Most phones in Latin America have WhatsApp, so its button shows. In the United States fewer do.
    if (language != AppLanguage.ENGLISH) installWhatsApp()
    waitForText(str(R.string.empty_title))
    shoot("x-vacio")
    val statement = storeStatement(language, mexico)
    val store = rule.activity.container.store
    val (tax, ticket, contract, bill, account) = sample.names
    val id = sample.names[5]
    val address = sample.names[6]
    runBlocking {
      val form = store.create(listOf(save(paper(sample.titles[0], 3))), tax, autoNamed = false)
      store.setPageText(form.id, mapOf(form.pages[0] to sample.text))
      store.create(listOf(save(paper(sample.titles[1], 5, photo = true))), ticket, autoNamed = false)
      store.create(listOf(save(paper(sample.titles[2], 0))), contract, autoNamed = false)
      store.create(listOf(save(paper(sample.titles[3], 4))), bill, autoNamed = false)
      store.create(listOf(save(statementPaper(statement))), account, autoNamed = false)
      val brazil = language == AppLanguage.PORTUGUESE
      val card =
        store.createIdCard(
          save(idCard(front = true)), save(idCard(front = false)), id, a4 = brazil, format = if (brazil) CardFormat.BRAZIL else CardFormat.CARD,
        )
      store.setWatermark(card.id, str(R.string.watermark_default))
      store.create(listOf(save(onTable(paper(sample.titles[3], 4)))), address, autoNamed = false, enhance = true, crop = true)
    }
    flow.container.text.useReader(ScriptedReader(listOf(statement)))
    fun title(name: String) = DocNames.pretty(name)

    waitForText(title(id))
    shoot("1-inicio")

    open(title(account))
    rule.onNodeWithText(str(R.string.statement_banner)).performClick()
    waitForText(str(R.string.balance_ok))
    shoot("2-excel")
    back()
    back()

    open(title(id))
    shoot("3-ine")
    back()

    open(title(tax))
    rule.onNodeWithText(str(R.string.size_portal_short)).performClick()
    waitForText(str(R.string.size_portal_body))
    shoot("7-portales")
    back()

    open(title(address))
    rule.onNodeWithContentDescription(str(R.string.page_number, 1)).performClick()
    waitForText(str(R.string.crop))
    rule.onNodeWithText(str(R.string.crop)).performClick()
    rule.waitUntil(10_000) { rule.onAllNodes(hasContentDescription(str(R.string.corner_top_right))).fetchSemanticsNodes().isNotEmpty() }
    shoot("8-recortar")
    back()
    back()
    back()

    open(title(ticket))
    rule.onNodeWithContentDescription(str(R.string.page_number, 1)).performClick()
    waitForText(str(R.string.enhance))
    rule.onNodeWithText(str(R.string.enhance)).performClick()
    waitForText(str(R.string.enhance_hold_hint))
    rule.onNodeWithText(str(R.string.enhance_gray)).performClick()
    rule.onNodeWithText(str(R.string.strength_strong)).performClick()
    // The page can only be saved once the new look is on screen.
    rule.waitForIdle()
    rule.waitUntil(60_000) { rule.onAllNodes(hasText(str(R.string.save_page)) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    shoot("4-rescatar")
    back()
    back()
    back()

    open(title(contract))
    rule.onNodeWithContentDescription(str(R.string.page_number, 1)).performClick()
    waitForText(str(R.string.edit))
    Thread.sleep(1_000)
    // Not for the listing, only to look at: these screens need a real page.
    shoot("x-pagina")
    rule.onNodeWithText(str(R.string.sign)).performClick()
    waitForText(str(R.string.signature_pad_title))
    shoot("x-firmar")
    rule.onNodeWithTag("signature_pad").performTouchInput {
      fun at(x: Float, y: Float) = Offset(width * x, height * y)
      fun stroke(points: List<Offset>) {
        down(points[0])
        for (p in points.drop(1)) moveTo(p, 30)
        up()
      }
      stroke(listOf(at(.14f, .7f), at(.2f, .35f), at(.26f, .2f), at(.3f, .32f), at(.24f, .6f), at(.28f, .72f), at(.36f, .5f), at(.4f, .46f), at(.4f, .64f), at(.47f, .5f), at(.5f, .62f), at(.58f, .44f), at(.6f, .62f), at(.7f, .5f), at(.88f, .42f)))
      stroke(listOf(at(.12f, .82f), at(.4f, .77f), at(.8f, .74f), at(.62f, .82f)))
    }
    rule.onNodeWithText(str(R.string.done)).performClick()
    rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("signature_placed")).fetchSemanticsNodes().isNotEmpty() }
    shoot("x-firma-tamano")
    back()
    waitForText(str(R.string.edit))
    rule.onNodeWithText(str(R.string.edit)).performClick()
    waitForText(str(R.string.tool_marker))
    Thread.sleep(1_500)
    rule.waitForIdle()
    val table = rule.onNodeWithTag("edit_page")
    table.performTouchInput { drag(0.385f, 0.635f, 0.895f, 0.635f) }
    rule.onNodeWithText(str(R.string.tool_cover)).performClick()
    table.performTouchInput { drag(0.342f, 0.25f, 0.68f, 0.275f) }
    rule.waitForIdle()
    shoot("5-editar")
    // Leaves without saving.
    back()
    waitForText(str(R.string.discard_title))
    rule.onNodeWithText(str(R.string.discard)).performClick()
    back()
    back()

    open(title(tax))
    rule.onNodeWithText(str(R.string.text)).performClick()
    waitForText(str(R.string.found_data))
    shoot("6-datos")
    back()
    back()
    rule.onNodeWithTag("library").performScrollToNode(hasText(str(R.string.see_all_tools)))
    rule.onNodeWithTag("portal").performClick()
    waitForText(str(R.string.portal_source))
    shoot("x-portal")
    // The panel is a window of its own, which the activity's back doesn't reach.
    rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
    rule.waitUntil(5_000) { rule.onAllNodes(hasText(str(R.string.portal_source))).fetchSemanticsNodes().isEmpty() }
    rule.onNodeWithText(str(R.string.see_all_tools)).performClick()
    waitForText(str(R.string.batch_scan))
    shoot("x-herramientas")
    back()
    rule.onNodeWithContentDescription(str(R.string.settings)).performClick()
    waitForText(str(R.string.settings_language))
    shoot("x-ajustes")
    back()
    val card = storeCard(language)
    flow.container.text.useReader(ScriptedReader(listOf(card)))
    val picture = save(businessCard(card))
    rule.runOnUiThread { flow.main.saveScan(listOf(picture), ScanPurpose.CONTACT) }
    waitForText(str(R.string.contact_save))
    Thread.sleep(1_000)
    rule.waitForIdle()
    shoot("x-tarjeta")
    back()
    waitForText(str(R.string.contact_banner))
    shoot("x-tarjeta-documento")
    runBlocking { store.delete(store.documents.value!!.first { it.name.startsWith(Paper.BUSINESS_CARD.fileName + "_") }.id) }

    val spent = storeExpenses(language)
    runBlocking { spent.forEach { flow.container.expenses.save(it) } }
    val ticketWords = storeReceipt(language)
    flow.container.text.useReader(ScriptedReader(listOf(ticketWords)))
    val ticketPicture = save(receiptPaper(ticketWords))
    rule.runOnUiThread { flow.main.saveScan(listOf(ticketPicture), ScanPurpose.EXPENSE) }
    waitForText(str(R.string.expense_save))
    Thread.sleep(1_000)
    shoot("9-recibo")
    rule.onNodeWithText(str(R.string.expense_save)).performClick()
    waitForText(str(R.string.expenses_title))
    waitForText(spent[0].store)
    // The message that it was saved covers the last expenses for a moment.
    rule.waitUntil(20_000) { rule.onAllNodes(hasText(str(R.string.expense_saved, "%", "%").substringBefore("%"), substring = true)).fetchSemanticsNodes().isEmpty() }
    shoot("9-gastos")
    back()
    runBlocking { store.delete(store.documents.value!!.first { it.name.startsWith(Paper.RECEIPT.fileName + "_") && it.name != sample.names[3] }.id) }

    flow.container.settings.update { it.copy(askToProtect = true) }
    open(title(id))
    waitForText(str(R.string.protect_ask))
    shoot("9-proteger")
    back()
    runBlocking {
      for (name in listOf(id, account)) store.protect(store.documents.value!!.first { it.name == name }.id)
    }
    rule.runOnUiThread { flow.container.closeProtected() }
    rule.waitUntil(10_000) { store.documents.value!!.count { it.locked } == 2 }
    waitForText(title(id))
    shoot("9-protegidos")

    flow.app.pro.active = false
    flow.app.pro.plans =
      ProPlans.Ready(
        listOf(
          ProPlan(ProPeriod.YEAR, "$99.99", 99_990_000, "MXN", trialDays = 7),
          ProPlan(ProPeriod.MONTH, "$9.99", 9_990_000, "MXN", trialDays = 7),
          ProPlan(ProPeriod.WEEK, "$5.00", 5_000_000, "MXN", trialDays = 7),
        )
      )
    waitForText(title(id))
    shoot("x-inicio-gratis")
    rule.onNodeWithTag("get_pro").performClick()
    waitForText(str(R.string.pro_stay_free))
    shoot("x-pro")

    // A before/after pair for the listing: a page photographed on a table, and what the app saves.
    val photo = onTable(paper(sample.titles[3], 4))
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

  /** The card [words] were read from, twice as large. */
  private fun businessCard(words: PageWords): Bitmap {
    val bitmap = Bitmap.createBitmap(words.width * 2, words.height * 2, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    c.drawColor(Color.rgb(252, 250, 245))
    c.drawRect(0f, 0f, 44f, bitmap.height.toFloat(), Paint().apply { color = Color.rgb(196, 92, 40) })
    val tallest = words.words.maxOf { it.height }
    for (line in words.lines) {
      val first = line.words.first()
      val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = if (first.height == tallest) Color.rgb(196, 92, 40) else Color.rgb(40, 38, 48)
          textSize = first.height * 1.9f
          typeface = if (first.height > 30) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
      c.drawText(line.text, first.left * 2f + 40f, first.bottom * 2f, paint)
    }
    return bitmap
  }

  /** The till's ticket [words] were read from, twice as large. */
  private fun receiptPaper(words: PageWords): Bitmap {
    val bitmap = Bitmap.createBitmap(words.width * 2, words.height * 2, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    c.drawColor(Color.rgb(250, 249, 246))
    for (line in words.lines) {
      val first = line.words.first()
      val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(45, 43, 50); typeface = Typeface.MONOSPACE; textSize = first.height * 1.7f }
      ink.textScaleX = (line.words.last().right - first.left) * 2f / ink.measureText(line.text)
      c.drawText(line.text, first.left * 2f, first.bottom * 2f - 8f, ink)
    }
    return bitmap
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
    c.drawText(sample.folio.format(48210 + seed * 731, seed % 9 + 1), 300f, 220f, text)
    var y = 360f
    val labels = sample.labels
    val values = sample.values + "0045-${seed}${seed}81-77"
    for (i in labels.indices) {
      c.drawText(labels[i], 100f, y, text)
      c.drawText(values[i], 420f, y, text)
      y += 56f
    }
    y += 40f
    c.drawLine(90f, y, w - 90f, y, line)
    y += 60f
    for ((i, item) in sample.items.withIndex()) {
      c.drawText(item, 100f, y, text)
      val amount = formatMoney((85.5 + (i * 173.25 + seed * 61.0) % 1900).toBigDecimal(), AppLanguage.current)
      c.drawText(amount, w - 100f - text.measureText(amount), y, text)
      y += 58f
    }
    c.drawLine(90f, y, w - 90f, y, line)
    y += 70f
    val total = sample.total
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
    val h = sample.cardHeight
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    c.drawColor(Color.rgb(60, 60, 66))
    val card = RectF(0f, 0f, w.toFloat(), h.toFloat())
    c.drawRoundRect(card, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.rgb(236, 226, 240), Color.rgb(214, 232, 236), Shader.TileMode.CLAMP) })
    val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 40, 50); textSize = 34f }
    val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(110, 110, 120); textSize = 24f }
    if (front) {
      c.drawText(sample.titles[4], 60f, 80f, dark.apply { typeface = Typeface.DEFAULT_BOLD })
      c.drawRoundRect(RectF(60f, 130f, 300f, 450f), 18f, 18f, Paint().apply { color = Color.rgb(170, 180, 200) })
      c.drawCircle(180f, 250f, 70f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 130, 155) })
      c.drawRoundRect(RectF(90f, 330f, 270f, 450f), 60f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 130, 155) })
      var y = 160f
      for ((label, value) in sample.card) {
        c.drawText(label, 340f, y, small)
        c.drawText(value, 340f, y + 40f, dark.apply { typeface = Typeface.DEFAULT; textSize = 30f })
        y += 100f
      }
    } else {
      for (i in 0 until 3) c.drawRect(60f, 380f + i * 60f, w - 60f, 410f + i * 60f, Paint().apply { color = Color.rgb(150, 150, 165) })
      c.drawRect(60f, 80f, 330f, 330f, Paint().apply { color = Color.rgb(50, 50, 60) })
      c.drawText(sample.signature, 420f, 200f, small)
      c.drawLine(420f, 260f, 900f, 260f, Paint().apply { color = Color.rgb(90, 90, 100); strokeWidth = 3f })
    }
    return bitmap
  }
}
