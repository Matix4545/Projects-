package app.plainscan

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import app.plainscan.data.AppLanguage
import app.plainscan.data.CardFormat
import app.plainscan.data.DocNames
import app.plainscan.data.Paper
import app.plainscan.data.DocumentStore
import app.plainscan.data.ExportSize
import app.plainscan.data.PageEnhancer
import app.plainscan.data.PageOutline
import app.plainscan.data.PageSource
import app.plainscan.data.ScanDocument
import app.plainscan.pdf.JpegInfo
import app.plainscan.pdf.PaperSize
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentStoreTest {
  private val context = ApplicationProvider.getApplicationContext<PlainScanApp>()

  private fun newStore(): DocumentStore {
    val store = DocumentStore(context, CoroutineScope(SupervisorJob() + Dispatchers.IO))
    val deadline = System.currentTimeMillis() + 5_000
    while (store.documents.value == null && System.currentTimeMillis() < deadline) Thread.sleep(10)
    assertNotNull("store loaded", store.documents.value)
    return store
  }

  @Test
  fun keepsDocumentsAcrossRestarts() = runBlocking {
    val store = newStore()
    val sources = listOf(fakeScanPage(context, "one"), fakeScanPage(context, "two"), fakeScanPage(context, "three", 800, 600))
    val doc = store.create(sources, "Lease")
    assertEquals(3, doc.pageCount)
    // The scanner's own copies are cleaned up once imported.
    sources.forEach { assertFalse(File(it.path!!).exists()) }
    // Pages are kept byte-for-byte as JPEGs.
    doc.pages.forEach { assertNotNull(JpegInfo.parse(doc.pageFile(it).readBytes())) }

    store.rename(doc.id, "  Lease 2026 ")
    store.movePage(doc.id, doc.pages[2], -2)
    store.setPageText(doc.id, mapOf(doc.pages[0] to "Monthly rent: 1200"))

    val reopened = newStore().get(doc.id)
    assertNotNull(reopened)
    reopened!!
    assertEquals("Lease 2026", reopened.name)
    assertEquals(listOf(doc.pages[2], doc.pages[0], doc.pages[1]), reopened.pages)
    assertTrue(reopened.matches("rent"))
    assertTrue(reopened.matches("lease"))
    assertFalse(reopened.matches("passport"))
    assertEquals("Monthly rent: 1200", reopened.snippet("rent", radius = 8))
    assertNull("no snippet when the name matches", reopened.snippet("lease"))
  }

  @Test
  fun rotatingKeepsTextAndChangesFile() = runBlocking {
    val store = newStore()
    val doc = store.create(listOf(fakeScanPage(context, "rotate", 600, 800)), "Receipt")
    val page = doc.pages.single()
    store.setPageText(doc.id, mapOf(page to "TOTAL 12.50"))

    val rotated = store.rotatePage(doc.id, page)!!
    val newPage = rotated.pages.single()
    assertNotEquals(page, newPage)
    assertFalse(doc.pageFile(page).exists())
    assertEquals("TOTAL 12.50", rotated.pageText[newPage])
    val info = JpegInfo.parse(rotated.pageFile(newPage).readBytes())!!
    assertEquals(800, info.width)
    assertEquals(600, info.height)
  }

  @Test
  fun deletingTheLastPageDeletesTheDocument() = runBlocking {
    val store = newStore()
    val doc = store.create(listOf(fakeScanPage(context, "a"), fakeScanPage(context, "b")), "Two pages")
    val afterFirst = store.deletePage(doc.id, doc.pages[0])
    assertEquals(1, afterFirst!!.pageCount)
    assertNull(store.deletePage(doc.id, afterFirst.pages[0]))
    assertNull(store.get(doc.id))
    assertFalse(doc.dir.exists())
  }

  @Test
  fun exportsAPdfNamedAfterTheDocument() = runBlocking {
    val store = newStore()
    val doc = store.create(listOf(fakeScanPage(context, "p1"), fakeScanPage(context, "p2")), "Bill: Nov/Dec")
    val pdf = store.exportPdf(doc, PaperSize.LETTER).file
    assertEquals("Bill. Nov_Dec.pdf", pdf.name)
    val text = String(pdf.readBytes(), Charsets.ISO_8859_1)
    assertTrue(text.startsWith("%PDF-1.4"))
    assertTrue(text.contains("/Count 2"))
    assertTrue(text.contains("/MediaBox [0 0 612 792]"))

    val images = store.exportImages(doc)
    assertEquals(listOf("Bill. Nov_Dec-1.jpg", "Bill. Nov_Dec-2.jpg"), images.map { it.name })
  }

  /** Keeps a copy of [file] in build/test-exports, to check it with other tools. */
  private fun keep(file: File, name: String = file.name) {
    val dir = File("build/test-exports").apply { mkdirs() }
    file.copyTo(File(dir, name), overwrite = true)
  }

  @Test
  fun shrinksAPdfToFitPortalLimits() = runBlocking {
    val store = newStore()
    // Photo-like pages that compress badly: several MB in all at full quality.
    val doc = store.create(List(3) { noisyScanPage(context, "noise-$it", 1500, 2000) }, "Comprobante")
    assertTrue("starts too big: ${doc.size}", doc.size > 2_500_000)

    val original = store.exportPdf(doc, PaperSize.FIT)
    assertTrue(original.fits)
    assertTrue("${original.bytes}", original.bytes > 2_500_000)

    val portal = store.exportPdf(doc, PaperSize.FIT, ExportSize.PORTAL)
    keep(portal.file, "portal.pdf")
    assertTrue(portal.fits)
    assertTrue("${portal.bytes}", portal.bytes <= 1_900_000)
    val text = String(portal.file.readBytes(), Charsets.ISO_8859_1)
    assertTrue(text.contains("/Count 3"))

    val chat = store.exportPdf(doc, PaperSize.FIT, ExportSize.CHAT)
    keep(chat.file, "chat.pdf")
    assertTrue(chat.fits)
    assertTrue("${chat.bytes}", chat.bytes <= 950_000)
    // The best-looking step that fits is used, not the smallest one.
    assertTrue(chat.bytes < portal.bytes)
    assertTrue("${portal.bytes}", portal.bytes > 950_000)

    // Documents already under the limit are sent untouched.
    val small = store.create(listOf(fakeScanPage(context, "small")), "Ticket")
    assertEquals(store.exportPdf(small, PaperSize.FIT).bytes, store.exportPdf(small, PaperSize.FIT, ExportSize.CHAT).bytes)
  }

  @Test
  fun idCardSidesGoOnOneTrueSizeLetterPage() = runBlocking {
    val store = newStore()
    val doc =
      store.createIdCard(fakeScanPage(context, "frente", 856, 540), fakeScanPage(context, "vuelta", 856, 540), "INE_Dic2026", a4 = false)
    assertEquals("INE_Dic2026", doc.name)
    assertEquals(1, doc.pageCount)
    val plain = doc.pageFile(doc.pages.single()).readBytes()
    val info = JpegInfo.parse(plain)!!
    assertEquals(2550, info.width)
    assertEquals(3300, info.height)
    // Whatever the paper setting, the page prints at letter size, so the card is true to size.
    val pdf = store.exportPdf(doc, PaperSize.FIT).file
    keep(pdf, "ine.pdf")
    assertTrue(String(pdf.readBytes(), Charsets.ISO_8859_1).contains("/MediaBox [0 0 612 792]"))

    val marked = store.setWatermark(doc.id, "SOLO PARA TRÁMITE")!!
    assertEquals("SOLO PARA TRÁMITE", marked.idCard!!.watermark)
    assertFalse("the old page is removed", doc.pageFile(doc.pages.single()).exists())
    keep(marked.pageFile(marked.pages.single()), "ine-marca.jpg")
    assertFalse(plain.contentEquals(marked.pageFile(marked.pages.single()).readBytes()))

    // It survives a restart, and turning it off gives back the clean page.
    val reopened = newStore().get(doc.id)!!
    assertEquals(marked.idCard, reopened.idCard)
    val clean = store.setWatermark(doc.id, null)!!
    assertNull(clean.idCard!!.watermark)
    assertTrue(plain.contentEquals(clean.pageFile(clean.pages.single()).readBytes()))
  }

  @Test
  fun anIdScannedLikeAnyPageGoesOnOnePageAndBack() = runBlocking {
    val store = newStore()
    val sides = listOf(fakeScanPage(context, "frente", 856, 540), fakeScanPage(context, "vuelta", 856, 540))
    val scanned = store.create(sides, "INE_Dic2026", enhance = true, crop = true)
    store.setPageText(scanned.id, mapOf(scanned.pages[0] to "CREDENCIAL", scanned.pages[1] to "IDMEX"))
    val photos = scanned.pages.map { scanned.source(it).photo }

    val card = store.makeIdCard(scanned.id, a4 = false, format = CardFormat.CARD)!!
    assertEquals(photos, listOf(card.idCard!!.front, card.idCard!!.back))
    assertEquals("CREDENCIAL\n\nIDMEX", card.fullText)
    val sheet = JpegInfo.parse(card.pageFile(card.pages.single()).readBytes())!!
    assertEquals(2550 to 3300, sheet.width to sheet.height)
    fun kept() = card.dir.list()!!.filter { it.endsWith(".jpg") }.toSet()
    assertEquals((card.pages + photos).toSet(), kept())
    assertNull("it is one already", store.makeIdCard(scanned.id, a4 = false, format = CardFormat.CARD))
    // It is an ID like any other, also after a restart.
    assertNotNull(store.setWatermark(scanned.id, "SOLO PARA TRÁMITE"))

    val back = store.undoIdCard(scanned.id, enhance = false, crop = false)!!
    assertEquals(photos, back.pages)
    assertNull(back.idCard)
    assertEquals(photos.toSet(), kept())
    assertEquals(back.pages, newStore().get(scanned.id)!!.pages)
    assertNull("there is nothing to undo", store.undoIdCard(scanned.id, enhance = false, crop = false))
    // Cut to a shape no card has, the whole photo is better.
    val half = PageOutline(floatArrayOf(0f, 0.5f, 1f, 0.5f, 1f, 1f, 0f, 1f))
    val halved = store.cropPage(scanned.id, back.pages[0], half)!!
    assertEquals(half.corners.toList(), halved.source(halved.pages[0]).outline!!.corners.toList())
    assertNull(store.makeIdCard(scanned.id, a4 = false, format = CardFormat.CARD)!!.idCard!!.frontOutline)
    val long = store.create(List(3) { fakeScanPage(context, "hoja$it") }, "Tres")
    assertNull("three pages aren't two sides", store.makeIdCard(long.id, a4 = false, format = CardFormat.CARD))
  }

  @Test
  fun renamesAfterWhatTheTextSays() = runBlocking {
    val store = newStore()
    val bill = "CFE Suministrador de Servicios Básicos\nConsumo 250 kWh\nTotal a pagar \$384"
    val first = store.create(listOf(fakeScanPage(context, "cfe1")), DocNames.scan(System.currentTimeMillis()))
    assertTrue(first.autoNamed)
    store.setPageText(first.id, mapOf(first.pages[0] to bill))
    val renamed = store.applyDetectedName(first.id)!!
    assertEquals(DocNames.typed(Paper.POWER_BILL, first.createdAt), renamed.name)

    // A second bill the same month gets its own name.
    val second = store.create(listOf(fakeScanPage(context, "cfe2")), DocNames.scan(System.currentTimeMillis()))
    store.setPageText(second.id, mapOf(second.pages[0] to bill))
    assertEquals(renamed.name + "_2", store.applyDetectedName(second.id)!!.name)

    // Names people choose are left alone.
    val mine = store.create(listOf(fakeScanPage(context, "cfe3")), "Luz de la casa", autoNamed = false)
    store.setPageText(mine.id, mapOf(mine.pages[0] to bill))
    assertNull(store.applyDetectedName(mine.id))
    val renamedByHand = store.rename(first.id, "Recibo casa")!!
    assertFalse(renamedByHand.autoNamed)

    val reopened = newStore()
    assertTrue(reopened.get(second.id)!!.autoNamed)
    assertFalse(reopened.get(first.id)!!.autoNamed)
  }

  @Test
  fun stampsASignatureOntoAPage() = runBlocking {
    val store = newStore()
    val doc = store.create(listOf(fakeScanPage(context, "contrato", 600, 800)), "Contrato")
    val page = doc.pages.single()
    store.setPageText(doc.id, mapOf(page to "Firma del arrendatario"))
    val ink = Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }

    val signed = store.stampSignature(doc.id, page, ink, RectF(0.5f, 0.8f, 0.9f, 0.9f), Color.BLUE)!!
    val newPage = signed.pages.single()
    assertNotEquals(page, newPage)
    assertEquals("Firma del arrendatario", signed.pageText[newPage])
    val bitmap = BitmapFactory.decodeFile(signed.pageFile(newPage).path)
    assertEquals(600, bitmap.width)
    // Blue ink inside the box (70% across, 85% down), white paper outside it.
    val inside = bitmap.getPixel(420, 680)
    assertTrue(Integer.toHexString(inside), Color.blue(inside) > 180 && Color.red(inside) < 80)
    val outside = bitmap.getPixel(100, 680)
    assertTrue(Integer.toHexString(outside), Color.red(outside) > 200 && Color.blue(outside) > 200)
  }

  @Test
  fun exportsTheTextAsAWordDocument() = runBlocking {
    val store = newStore()
    val doc = store.create(listOf(fakeScanPage(context, "a"), fakeScanPage(context, "b")), "Acta")
    store.setPageText(
      doc.id,
      mapOf(doc.pages[0] to "ACTA DE NACIMIENTO\n\nNombre: Ana & Luis <hijos>\nCURP: HEGG560427MVZRRL04", doc.pages[1] to "Página dos"),
    )
    val docx = store.exportDocx(store.get(doc.id)!!, PaperSize.FIT)
    keep(docx)
    assertEquals("Acta.docx", docx.name)
    val body = ZipFile(docx).use { zip -> zip.getInputStream(zip.getEntry("word/document.xml")).readBytes().toString(Charsets.UTF_8) }
    assertTrue(body.contains("ACTA DE NACIMIENTO"))
    assertTrue(body.contains("Ana &amp; Luis &lt;hijos&gt;"))
    assertTrue(body.contains("<w:br/>"))
    assertTrue(body.contains("<w:pageBreakBefore/>"))
    // Letter paper unless A4 is chosen: it's what Mexican offices print on.
    assertTrue(body.contains("w:w=\"12240\""))
  }

  /** A phone photo of a page: greyish paper, darker on the left, with a line of text. */
  private fun photographedPage(): android.net.Uri {
    val bitmap = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val paper =
      android.graphics.Paint().apply {
        shader = android.graphics.LinearGradient(0f, 0f, 900f, 0f, Color.rgb(150, 145, 130), Color.rgb(230, 225, 210), android.graphics.Shader.TileMode.CLAMP)
      }
    canvas.drawRect(0f, 0f, 900f, 1200f, paper)
    val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 28f; color = Color.rgb(70, 70, 70) }
    for (i in 0 until 12) canvas.drawText("Comprobante de pago 2026 — total \$480.00", 80f, 200f + i * 60f, ink)
    val dir = File(context.cacheDir, "fake-scanner").apply { mkdirs() }
    val file = File(dir, "photo-${System.nanoTime()}.jpg")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    return android.net.Uri.fromFile(file)
  }

  private fun lumAt(file: File, x: Int, y: Int): Int {
    val c = BitmapFactory.decodeFile(file.path).getPixel(x, y)
    return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
  }

  @Test
  fun cleansUpNewScansAndKeepsThePhoto() = runBlocking {
    val store = newStore()
    val doc = store.create(listOf(photographedPage(), fakeScanPage(context, "plain")), "Recibo", enhance = true)
    assertEquals(2, doc.pageCount)
    val page = doc.pages[0]
    val photo = doc.originalFile(page)
    assertNotNull("the photo is kept", photo)
    // The shadowed paper on the left comes out white; the photo is still grey there.
    assertTrue(lumAt(doc.pageFile(page), 30, 1150) > 235)
    assertTrue(lumAt(photo!!, 30, 1150) < 170)

    // Kept across restarts, and turned along with the page.
    assertEquals(doc.source(page), newStore().get(doc.id)!!.source(page))
    assertEquals(photo.name, doc.source(page).photo)
    val rotated = store.rotatePage(doc.id, page)!!
    val turned = rotated.pages[0]
    val turnedPhoto = rotated.originalFile(turned)!!
    assertFalse(photo.exists())
    assertEquals(1200, BitmapFactory.decodeFile(turnedPhoto.path).width)

    // Black and white, then back to the photo as taken.
    store.setPageText(doc.id, mapOf(turned to "Comprobante"))
    val gray = store.restorePage(doc.id, turned, PageEnhancer.Options(PageEnhancer.Look.GRAY))!!
    val grayPage = gray.pages[0]
    assertNotEquals(turned, grayPage)
    assertNull("text is read again", gray.pageText[grayPage])
    assertEquals(turnedPhoto.name, gray.source(grayPage).photo)
    val back = store.restorePage(doc.id, grayPage, null)!!
    assertEquals(turnedPhoto.name, back.pages[0])
    assertNull(back.originals[back.pages[0]])
    assertFalse(File(doc.dir, grayPage).exists())

    // A page that was never cleaned up becomes its own original when cleaned up by hand.
    val manual = store.restorePage(doc.id, back.pages[0], PageEnhancer.Options())!!
    assertEquals(back.pages[0], manual.source(manual.pages[0]).photo)

    // Deleting a page takes its photo with it.
    val deleted = store.deletePage(doc.id, manual.pages[0])!!
    assertFalse(File(doc.dir, back.pages[0]).exists())
    assertEquals(1, deleted.pageCount)
  }

  /** The picture on [page] of [doc], as width and height. */
  private fun sizeOf(doc: ScanDocument, page: String) = BitmapFactory.decodeFile(doc.pageFile(page).path).let { it.width to it.height }

  @Test
  fun cutsTheSheetOutOfNewPhotos() = runBlocking {
    val store = newStore()
    val doc = store.create(listOf(savedPhoto(context, photoOfSheet())), "Contrato", enhance = true, crop = true)
    val page = doc.pages.single()
    keep(doc.pageFile(page), "recortada.jpg")
    // Letter shape, with no table left around it: white to the corners.
    val (w, h) = sizeOf(doc, page)
    assertEquals(11 / 8.5, h.toDouble() / w, 0.02)
    for (x in listOf(6, w - 7)) for (y in listOf(6, h - 7)) assertTrue("$x $y", lumAt(doc.pageFile(page), x, y) > 225)
    val source = doc.source(page)
    assertEquals(1200 to 1600, sizeOf(doc, source.photo))
    assertEquals(source, newStore().get(doc.id)!!.source(page))

    // Other colours, same cut; turning the page turns the cut with it.
    val plain = store.restorePage(doc.id, page, null)!!
    assertEquals(source.copy(look = null), plain.source(plain.pages[0]))
    assertEquals(w to h, sizeOf(plain, plain.pages[0]))
    val turned = store.rotatePage(doc.id, plain.pages[0])!!
    assertEquals(h to w, sizeOf(turned, turned.pages[0]))
    val again = store.restorePage(doc.id, turned.pages[0], PageEnhancer.Options())!!
    assertEquals(h to w, sizeOf(again, again.pages[0]))
    assertTrue(lumAt(again.pageFile(again.pages[0]), 6, 6) > 225)

    // Another document made with it can still be cut differently.
    val merged = store.merge(listOf(doc.id), "Expediente")
    assertEquals(source.outline!!.turned(), merged.source(merged.pages[0]).outline)
    assertTrue(merged.originalFile(merged.pages[0])!!.exists())

    // Back to the whole photo, and to nothing done at all.
    store.setPageText(doc.id, mapOf(again.pages[0] to "Contrato"))
    val whole = store.cropPage(doc.id, again.pages[0], null)!!
    assertEquals(1600 to 1200, sizeOf(whole, whole.pages[0]))
    assertNull("text is read again", whole.pageText[whole.pages[0]])
    val photo = store.restorePage(doc.id, whole.pages[0], null)!!
    assertTrue(photo.originals.isEmpty())
    assertEquals(listOf("meta.json", photo.pages[0]), doc.dir.list()!!.sorted())
  }

  @Test
  fun aPageIsCutWhereItsCornersArePut() = runBlocking {
    val store = newStore()
    val doc = store.create(listOf(fakeScanPage(context, "hoja", 1000, 1200)), "Hoja", crop = true, enhance = true)
    val half = PageOutline(floatArrayOf(0f, 0f, 1f, 0f, 1f, 0.5f, 0f, 0.5f))
    val cut = store.cropPage(doc.id, doc.pages[0], half)!!
    assertEquals(1000 to 600, sizeOf(cut, cut.pages[0]))
    assertEquals(half, cut.source(cut.pages[0]).outline)
    // Nothing chosen differently, nothing done.
    assertEquals(cut.pages, store.cropPage(doc.id, cut.pages[0], half)!!.pages)
  }

  @Test
  fun openDocumentsFromVersionsBeforeCropping() = runBlocking {
    val store = newStore()
    val doc = store.create(listOf(photographedPage()), "Recibo", enhance = true)
    val page = doc.pages[0]
    val photo = doc.source(page).photo
    // Until 1.3 there was only the photo's name.
    val meta = File(doc.dir, "meta.json")
    meta.writeText(org.json.JSONObject(meta.readText()).put("originals", org.json.JSONObject().put(page, photo)).toString())
    val old = newStore()
    val source = old.get(doc.id)!!.source(page)
    assertEquals(PageSource(photo, look = PageEnhancer.Options()), source)
    // Cropping it keeps it cleaned up.
    val cut = old.cropPage(doc.id, page, PageOutline(floatArrayOf(0f, 0f, 1f, 0f, 1f, 0.5f, 0f, 0.5f)))!!
    assertEquals(PageEnhancer.Options(), cut.source(cut.pages[0]).look)
  }

  @Test
  fun aCardIsCutOutOfEachPhoto() = runBlocking {
    val store = newStore()
    // A card on a table, and a sheet, which isn't one: that photo is used whole.
    val table = Bitmap.createBitmap(1400, 1000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(70, 52, 40)) }
    val card = RectF(270f, 230f, 270f + 856f, 230f + 540f)
    android.graphics.Canvas(table).drawRect(card, android.graphics.Paint().apply { color = Color.rgb(214, 226, 218) })
    val doc = store.createIdCard(savedPhoto(context, table), savedPhoto(context, photoOfSheet()), "INE", a4 = false, crop = true)
    val made = doc.idCard!!
    assertNull(made.backOutline)
    val front = made.frontOutline!!
    assertEquals(card.left / 1400, front.x(0), 0.006f)
    assertEquals(card.bottom / 1000, front.y(2), 0.006f)
    assertEquals(made, newStore().get(doc.id)!!.idCard)
    // Laid out again with other corners, and with the mark on: the corners stay.
    val moved = store.cropCard(doc.id, front.withCorner(0, 0.2f, 0.24f), null)!!
    assertNotEquals(doc.pages, moved.pages)
    val marked = store.setWatermark(doc.id, "SOLO PARA TRÁMITE")!!
    assertEquals(moved.idCard!!.frontOutline, marked.idCard!!.frontOutline)
  }
}
