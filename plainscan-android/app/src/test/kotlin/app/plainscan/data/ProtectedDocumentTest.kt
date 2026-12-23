package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.FakePhoneKey
import app.plainscan.PlainScanApp
import app.plainscan.fakeScanPage
import app.plainscan.pdf.PaperSize
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtectedDocumentTest {
  private val context = ApplicationProvider.getApplicationContext<PlainScanApp>()
  private val key = FakePhoneKey()

  @Before
  fun phone() {
    Vault.phone = key
  }

  /** The store as it is when the app has just been opened. */
  private fun open(): DocumentStore = runBlocking { DocumentStore(context, CoroutineScope(SupervisorJob() + Dispatchers.IO)).also { it.documents.filterNotNull().first() } }

  private fun files(doc: ScanDocument) = doc.dir.listFiles()!!.filter { it.name != Vault.KEY && it.name != DocumentStore.META }

  private suspend fun DocumentStore.lease(): ScanDocument {
    val doc = create(List(2) { fakeScanPage(context, "lease$it") }, "Contrato", autoNamed = false, enhance = true)
    return setPageText(doc.id, mapOf(doc.pages[0] to "Renta mensual de Juan Pérez"))!!
  }

  @Test
  fun nothingOfItCanBeReadInItsFolder() = runBlocking {
    val store = open()
    val before = store.lease()
    val pages = before.pages.map { before.pageFile(it).readBytes() }
    val photos = before.originals.values.map { before.pageFile(it.photo).readBytes() }
    assertTrue(photos.isNotEmpty())
    val pdf = store.exportPdf(before, PaperSize.LETTER).file
    val doc = store.protect(before.id)!!

    assertTrue(doc.protected)
    assertFalse("Its owner is there", doc.locked)
    assertEquals(before.pages, doc.pages)
    assertEquals(before.pageText, doc.pageText)
    assertEquals(before.originals.keys, doc.originals.keys)
    assertTrue(files(doc).isNotEmpty())
    assertTrue(files(doc).all { Vault.isSealed(it) })
    val meta = File(doc.dir, DocumentStore.META).readText()
    assertFalse(meta.contains("Renta") || meta.contains("originals"))
    assertFalse("What was shared before is gone from the cache", pdf.exists())
    // And yet it is all there.
    doc.pages.forEachIndexed { i, page -> assertArrayEquals(pages[i], Vault.read(doc.pageFile(page))) }
    doc.originals.values.forEachIndexed { i, source -> assertArrayEquals(photos[i], Vault.read(doc.pageFile(source.photo))) }
    assertNotNull(Images.decodeSampled(doc.pageFile(doc.pages[0]), 400))
  }

  @Test
  fun isClosedWhenTheAppOpens() = runBlocking {
    val id = open().run { lease().id.also { protect(it) } }
    val store = open()
    val closed = store.get(id)!!
    assertTrue(closed.protected && closed.locked)
    assertEquals("Contrato", closed.name)
    assertEquals(2, closed.pageCount)
    assertTrue(closed.pageText.isEmpty() && closed.originals.isEmpty())
    assertFalse(closed.matches("Renta"))
    assertTrue(closed.matches("contrato"))

    assertTrue(store.open(id))
    val opened = store.get(id)!!
    assertFalse(opened.locked)
    assertTrue(opened.fullText.contains("Renta mensual"))
    assertFalse("Not even open does the search give it away", opened.matches("Renta"))
    assertNull(opened.snippet("Renta"))

    assertEquals(emptyList<String>(), store.close(except = setOf(id)).map { it.id })
    assertEquals(listOf(id), store.close(except = emptySet()).map { it.id })
    assertTrue(store.get(id)!!.locked)
    assertTrue(store.get(id)!!.pageText.isEmpty())
  }

  @Test
  fun everythingDoneToItStaysEncrypted() = runBlocking {
    val store = open()
    var doc = store.protect(store.lease().id)!!
    doc = store.rotatePage(doc.id, doc.pages[0])!!
    doc = store.addPages(doc.id, listOf(fakeScanPage(context, "extra")), enhance = true, crop = true)!!
    doc = store.stampSignature(doc.id, doc.pages[1], Bitmap.createBitmap(80, 30, Bitmap.Config.ARGB_8888), RectF(.1f, .1f, .4f, .2f), Color.BLACK)!!
    doc = store.markPage(doc.id, doc.pages[2], emptyList())!!
    doc = store.restorePage(doc.id, doc.pages[0], PageEnhancer.Options(PageEnhancer.Look.entries.last()))!!
    doc = store.rename(doc.id, "Otro nombre")!!
    assertEquals(3, doc.pageCount)
    assertTrue(files(doc).all { Vault.isSealed(it) })
    assertTrue(doc.pages.all { Images.decodeSampled(doc.pageFile(it), 300) != null })

    // What is sent is an ordinary file.
    val pdf = store.exportPdf(doc, PaperSize.LETTER).file.readBytes()
    assertEquals("%PDF", String(pdf, 0, 4))
    val light = store.exportPdf(doc, PaperSize.LETTER, ExportSize.CHAT).file.readBytes()
    assertEquals("%PDF", String(light, 0, 4))
    assertTrue(store.exportImages(doc).all { !Vault.isSealed(it) && it.readBytes()[0] == 0xFF.toByte() })
  }

  @Test
  fun changesMadeWhileClosedLeaveItClosed() = runBlocking {
    val store = open()
    val doc = store.protect(store.lease().id)!!
    store.close(emptySet())
    // The text of the last page is still being read when its owner leaves.
    store.setPageText(doc.id, mapOf(doc.pages[1] to "Firma del arrendatario"))
    assertTrue(store.get(doc.id)!!.locked)
    assertTrue(store.get(doc.id)!!.pageText.isEmpty())
    store.open(doc.id)
    assertEquals(2, store.get(doc.id)!!.pageText.size)
  }

  @Test
  fun protectionComesOff() = runBlocking {
    val store = open()
    val before = store.lease()
    val page = before.pageFile(before.pages[0]).readBytes()
    store.protect(before.id)
    val doc = store.unprotect(before.id)!!
    assertFalse(doc.protected || doc.locked)
    assertEquals(before.pageText, doc.pageText)
    assertFalse(Vault.hasKey(doc.dir))
    assertTrue(files(doc).none { Vault.isSealed(it) })
    assertArrayEquals(page, doc.pageFile(doc.pages[0]).readBytes())
    assertTrue("Whoever took it off isn't asked at once to put it back", doc.askedToProtect)
    assertEquals(before.pageText, open().get(before.id)!!.pageText)
  }

  @Test
  fun anIdCardKeepsItsSides() = runBlocking {
    val store = open()
    val ine = store.createIdCard(fakeScanPage(context, "front"), fakeScanPage(context, "back"), "INE", a4 = false)
    store.protect(ine.id)
    store.close(emptySet())
    assertEquals(DocKind.IDENTITY, DocKind.of(store.get(ine.id)!!))
    store.open(ine.id)
    val marked = store.setWatermark(ine.id, "Solo para trámite")!!
    assertEquals("Solo para trámite", marked.idCard!!.watermark)
    assertEquals(3, files(marked).size)
    assertTrue(files(marked).all { Vault.isSealed(it) })
  }

  @Test
  fun joinedToOthersItIsStillProtected() = runBlocking {
    val store = open()
    val secret = store.protect(store.lease().id)!!
    val plain = store.create(listOf(fakeScanPage(context, "plain")), "Recibo")
    store.close(emptySet())
    val both = store.merge(listOf(plain.id, secret.id), "Expediente")
    assertTrue(both.protected)
    assertFalse(store.get(both.id)!!.locked)
    assertEquals(3, both.pageCount)
    assertTrue(both.fullText.contains("Renta"))
    assertTrue(files(both).all { Vault.isSealed(it) })
    assertFalse(store.merge(listOf(plain.id, plain.id), "Otro").protected)
  }

  @Test
  fun aPhoneThatCantEncryptLeavesItAsItWas() = runBlocking {
    val store = open()
    val before = store.lease()
    key.broken = true
    assertTrue(runCatching { store.protect(before.id) }.isFailure)
    key.broken = false
    val doc = open().get(before.id)!!
    assertFalse(doc.protected)
    assertEquals(before.pageText, doc.pageText)
    assertTrue(files(doc).none { Vault.isSealed(it) || it.name.endsWith(Vault.PART) })
  }

  @Test
  fun cutShortHalfwayItCanStillBeRead() = runBlocking {
    val before = open().lease()
    val pages = before.pages.map { before.pageFile(it).readBytes() }
    // The battery ran out with the first page encrypted and the second one half written.
    Vault.makeKey(before.dir)
    Vault.sealInPlace(before.pageFile(before.pages[0]))
    File(before.dir, before.pages[1] + Vault.PART).writeText("half")
    val store = open()
    val doc = store.get(before.id)!!
    assertFalse(doc.protected)
    for (i in 1..100) if (Vault.hasKey(doc.dir)) Thread.sleep(20)
    assertFalse(Vault.hasKey(doc.dir))
    doc.pages.forEachIndexed { i, page -> assertArrayEquals(pages[i], doc.pageFile(page).readBytes()) }
    assertTrue(files(doc).none { it.name.endsWith(Vault.PART) })
  }

  @Test
  fun onAnotherPhoneItSaysItCantBeOpened() = runBlocking {
    val id = open().run { lease().id.also { protect(it) } }
    // Android moved the app's folder to a new phone, but the key never leaves the old one.
    Vault.forget(open().get(id)!!.dir)
    Vault.phone = FakePhoneKey(phone = 9)
    val store = open()
    assertEquals("Contrato", store.get(id)!!.name)
    assertFalse(store.open(id))
    assertTrue(store.get(id)!!.locked)
    assertFalse(store.canOpen(store.get(id)!!))
    store.delete(id)
    assertNull(store.get(id))
  }

  @Test
  fun aPageThatArrivesWhileItIsBeingUnprotectedIsNotLost() = runBlocking {
    val store = open()
    val doc = store.protect(store.create(List(6) { fakeScanPage(context, "p$it") }, "Varias").id)!!
    val pages = List(6) { fakeScanPage(context, "more$it") }
    val adding = pages.map { page -> async(Dispatchers.IO) { store.addPages(doc.id, listOf(page)) } }
    store.unprotect(doc.id)
    adding.awaitAll()
    val after = open().get(doc.id)!!
    assertEquals(12, after.pageCount)
    assertTrue(after.pages.all { Images.decodeSampled(after.pageFile(it), 200) != null })
  }
}
