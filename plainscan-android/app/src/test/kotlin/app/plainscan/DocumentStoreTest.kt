package app.plainscan

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.data.DocumentStore
import app.plainscan.pdf.JpegInfo
import app.plainscan.pdf.PaperSize
import java.io.File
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
    val pdf = store.exportPdf(doc, PaperSize.LETTER)
    assertEquals("Bill. Nov_Dec.pdf", pdf.name)
    val text = String(pdf.readBytes(), Charsets.ISO_8859_1)
    assertTrue(text.startsWith("%PDF-1.4"))
    assertTrue(text.contains("/Count 2"))
    assertTrue(text.contains("/MediaBox [0 0 612 792]"))

    val images = store.exportImages(doc)
    assertEquals(listOf("Bill. Nov_Dec-1.jpg", "Bill. Nov_Dec-2.jpg"), images.map { it.name })
  }
}
