package app.plainscan.backup

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.FakePhoneKey
import app.plainscan.PlainScanApp
import app.plainscan.data.AppSettings
import app.plainscan.data.DocumentStore
import app.plainscan.data.ScanDocument
import app.plainscan.data.SignatureStore
import app.plainscan.data.Vault
import app.plainscan.expense.Expense
import app.plainscan.expense.ExpenseCategory
import app.plainscan.expense.ExpenseStore
import app.plainscan.fakeScanPage
import app.plainscan.statement.Day
import java.io.File
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupTest {
  private val context = ApplicationProvider.getApplicationContext<PlainScanApp>()
  private val file = File(context.cacheDir, "copy.zip")

  /** Everything the app keeps, as if it had just been opened. */
  private inner class Phone {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val store = DocumentStore(context, scope)
    val signatures = SignatureStore(context, scope)
    val expenses = ExpenseStore(context, scope)
    val settings = AppSettings(context)
    val backup = Backup(context, store, signatures, expenses, settings, scope)

    suspend fun documents(): List<ScanDocument> = store.documents.filterNotNull().first()

    suspend fun save(password: String? = null): CopyResult =
      withTimeout(20_000) { backup.save(Uri.fromFile(file), password).let { backup.results.first() } }

    suspend fun restore(password: String? = null): CopyResult =
      withTimeout(20_000) { backup.restore(Uri.fromFile(file), password).let { backup.results.first() } }

    /** What the copy says when it can't be opened yet. */
    suspend fun lockedOut(password: String?): LockedCopy =
      withTimeout(20_000) { backup.restore(Uri.fromFile(file), password).let { backup.locked.filterNotNull().first() } }
  }

  /** A phone out of the box: the same app with nothing in it. */
  private fun newPhone(): Phone {
    for (folder in listOf("docs", "signatures", "expenses")) File(context.filesDir, folder).deleteRecursively()
    AppSettings(context).update { it.copy(lastCopyAt = 0) }
    return Phone()
  }

  private fun expense(total: String, updatedAt: Long = 1) =
    Expense("e-$total", "Abarrotes", Day(2026, 12, 14), BigDecimal(total), ExpenseCategory.GROCERIES, null, 1, updatedAt)

  @Test
  fun everythingComesBackOnANewPhone() = runBlocking {
    val old = newPhone()
    val lease = old.store.create(List(3) { fakeScanPage(context, "lease$it") }, "Contrato", enhance = true)
    old.store.setPageText(lease.id, mapOf(lease.pages[0] to "Renta mensual"))
    val ine = old.store.createIdCard(fakeScanPage(context, "front"), fakeScanPage(context, "back"), "INE", a4 = false, crop = false)
    old.store.setWatermark(ine.id, "Solo para trámite")
    old.signatures.save(Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888))
    old.expenses.save(expense("186.00"))
    val before = old.documents()
    val pictures = before.associate { d -> d.id to d.dir.listFiles()!!.associate { it.name to it.readBytes().toList() } }

    assertEquals(CopyResult.Saved, old.save())
    assertTrue(old.settings.current.lastCopyAt > 0)
    assertEquals(0, Backup.withoutCopy(before, old.settings.current.lastCopyAt).size)

    val new = newPhone()
    assertEquals(emptyList<ScanDocument>(), new.documents())
    assertEquals(CopyResult.Restored(2, 1), new.restore())
    val after = new.documents()
    assertEquals(before.map { it.copy(dir = File("/")) }, after.map { it.copy(dir = File("/")) })
    assertEquals(pictures, after.associate { d -> d.id to d.dir.listFiles()!!.associate { it.name to it.readBytes().toList() } })
    assertEquals(1, new.signatures.all().size)
    assertEquals(listOf(expense("186.00")), new.expenses.all())
    // Nothing on the new phone is without a copy, and it keeps the copy's own date.
    assertEquals(0, Backup.withoutCopy(after, new.settings.current.lastCopyAt).size)
    // Untouched photos came too, so pages can still be put back.
    val again = after.first { it.id == lease.id }
    assertNotNull(new.store.restorePage(again.id, again.pages[0], null))
    // And it is all there the next time the app opens.
    assertEquals(2, Phone().documents().size)
    assertFalse(File(context.noBackupFilesDir, "restoring").exists())
  }

  @Test
  fun aCopyWithAPasswordNeedsIt() = runBlocking {
    val old = newPhone()
    old.store.create(List(12) { fakeScanPage(context, "c$it") }, "Contrato")
    old.expenses.save(expense("186.00"))
    assertEquals(CopyResult.Saved, old.save("una clave larga"))
    val bytes = file.readBytes()
    assertTrue("More than one piece", bytes.size > 70_000)
    assertEquals("EYACOPIA", String(bytes, 0, 8))
    assertFalse(String(bytes, Charsets.ISO_8859_1).contains("Contrato"))

    val new = newPhone()
    assertEquals(LockedCopy(Uri.fromFile(file), wrong = false), new.lockedOut(null))
    new.backup.leaveLocked()
    assertEquals(LockedCopy(Uri.fromFile(file), wrong = true), new.lockedOut("otra clave larga"))
    assertEquals(emptyList<ScanDocument>(), new.documents())
    assertEquals(CopyResult.Restored(1, 1), new.restore("una clave larga"))
    assertNull(new.backup.locked.value)
    assertEquals("Contrato", new.documents().single().name)

    // Cut short: what came before the cut is brought back, and it says so.
    val phone = newPhone()
    file.writeBytes(bytes.copyOf(bytes.size - 400))
    assertTrue(phone.restore("una clave larga") !is CopyResult.Restored)
  }

  @Test
  fun protectedDocumentsTravelOnlyWithAPassword() = runBlocking {
    val old = newPhone()
    val plain = old.store.create(listOf(fakeScanPage(context, "p")), "Recibo")
    val ine = old.store.createIdCard(fakeScanPage(context, "f"), fakeScanPage(context, "b"), "INE", a4 = false, crop = false)
    old.store.setPageText(ine.id, mapOf(ine.pages[0] to "Clave de elector"))
    val page = ine.pageFile(ine.pages[0]).readBytes()
    old.store.protect(ine.id)
    old.store.close(emptySet())

    assertEquals("Never in a file anyone can open", CopyResult.NotSaved, old.save())
    assertEquals(0, old.settings.current.lastCopyAt)
    assertEquals(CopyResult.Saved, old.save("una clave larga"))

    // On the new phone it is encrypted again, with that phone's own key.
    val phoneBefore = Vault.phone
    Vault.phone = FakePhoneKey(phone = 42)
    try {
      val new = newPhone()
      assertEquals(CopyResult.Restored(2, 0), new.restore("una clave larga"))
      val back = new.documents().first { it.id == ine.id }
      assertTrue(back.protected && back.locked && back.pageText.isEmpty())
      assertTrue(back.dir.listFiles()!!.filter { it.extension == "jpg" }.let { files -> files.isNotEmpty() && files.all { Vault.isSealed(it) } })
      assertTrue(new.store.open(ine.id))
      val open = new.documents().first { it.id == ine.id }
      assertEquals("Clave de elector", open.fullText)
      assertNotNull(open.idCard)
      assertEquals(page.toList(), Vault.read(open.pageFile(open.pages[0])).toList())
      assertFalse(new.documents().first { it.id == plain.id }.protected)
    } finally {
      Vault.phone = phoneBefore
    }
  }

  @Test
  fun aCopyBringsBackWhatLostItsKey() = runBlocking {
    val phone = newPhone()
    val doc = phone.store.create(listOf(fakeScanPage(context, "k")), "Pasaporte")
    phone.store.protect(doc.id)
    phone.store.close(emptySet())
    assertEquals(CopyResult.Saved, phone.save("una clave larga"))
    val phoneBefore = Vault.phone
    Vault.phone = FakePhoneKey(phone = 43)
    try {
      // Android moved the documents to a new phone, but not the key.
      Vault.forget(doc.dir)
      val new = Phone()
      assertFalse(new.store.open(doc.id))
      new.store.create(listOf(fakeScanPage(context, "n")), "Nuevo")
      assertEquals(CopyResult.Restored(1, 0), new.restore("una clave larga"))
      assertTrue(new.store.open(doc.id))
      assertEquals(2, new.documents().size)
    } finally {
      Vault.phone = phoneBefore
    }
  }

  @Test
  fun restoringNeverTakesAnythingAway() = runBlocking {
    val phone = newPhone()
    val kept = phone.store.create(listOf(fakeScanPage(context, "kept")), "Antes")
    val older = phone.store.create(listOf(fakeScanPage(context, "older")), "Se borra")
    phone.expenses.save(expense("10.00", updatedAt = 5))
    phone.save()
    Thread.sleep(5)
    phone.store.rename(kept.id, "Después")
    phone.store.delete(older.id)
    val new = phone.store.create(listOf(fakeScanPage(context, "new")), "Nuevo")
    phone.expenses.save(expense("10.00", updatedAt = 9).copy(store = "Corregido"))

    assertEquals(CopyResult.Restored(1, 0), phone.restore())
    assertEquals(setOf("Después", "Se borra", "Nuevo"), phone.documents().map { it.name }.toSet())
    assertEquals("Corregido", phone.expenses.all().single().store)
    assertEquals(setOf(kept.id, new.id), Backup.withoutCopy(phone.documents(), phone.settings.current.lastCopyAt).map { it.id }.toSet())
    // A second time there is nothing left to bring.
    assertEquals(CopyResult.Restored(0, 0), phone.restore())
  }

  @Test
  fun aNewerStateReplacesAnOlderOne() = runBlocking {
    val phone = newPhone()
    val doc = phone.store.create(listOf(fakeScanPage(context, "a")), "Uno")
    phone.save()
    val first = file.readBytes()
    Thread.sleep(5)
    phone.store.addPages(doc.id, listOf(fakeScanPage(context, "b")))
    phone.save()
    val second = file.readBytes()

    val other = newPhone()
    file.writeBytes(first)
    other.restore()
    assertEquals(1, other.documents().single().pageCount)
    file.writeBytes(second)
    assertEquals(CopyResult.Restored(1, 0), other.restore())
    assertEquals(2, other.documents().single().pageCount)
    file.writeBytes(first)
    assertEquals(CopyResult.Restored(0, 0), other.restore())
    assertEquals(2, other.documents().single().pageCount)
  }

  @Test
  fun aCopyCutShortStillGivesBackWhatItHas() = runBlocking {
    val phone = newPhone()
    repeat(3) { phone.store.create(listOf(fakeScanPage(context, "p$it")), "Doc $it") }
    phone.save()
    val whole = file.readBytes()
    file.writeBytes(whole.copyOf(whole.size / 2))
    val other = newPhone()
    val result = other.restore()
    assertTrue("$result", result is CopyResult.Incomplete && result.documents in 1..2 && result.total == 3)
    assertEquals((result as CopyResult.Incomplete).documents, other.documents().size)
    other.documents().forEach { d -> assertTrue(d.pages.all { d.pageFile(it).length() > 0 }) }
    assertEquals("an incomplete copy covers nothing", 0L, other.settings.current.lastCopyAt)
  }

  @Test
  fun otherFilesAreRefused() = runBlocking {
    val phone = newPhone()
    file.writeText("hola")
    assertEquals(CopyResult.NotACopy, phone.restore())
    zip("foto.jpg" to "x")
    assertEquals(CopyResult.NotACopy, phone.restore())
    file.delete()
    assertEquals(CopyResult.NotRestored, phone.restore())
    assertEquals(emptyList<ScanDocument>(), phone.documents())
  }

  @Test
  fun aMadeUpCopyCantReachOutsideItsFolder() = runBlocking {
    val phone = newPhone()
    File(context.filesDir, "secret.txt").writeText("secret")
    val id = "0a0a0a0a-0000-4000-8000-000000000000"
    val contents = CopyContents(1, 10, mapOf(id to 1L)).toJson()
    fun meta(page: String, of: String = id) = """{"v":1,"id":"$of","name":"Malo","createdAt":1,"updatedAt":1,"pages":["$page"]}"""

    zip(CopyFile.CONTENTS to contents, "docs/$id/meta.json" to meta("../../secret.txt"))
    assertEquals(CopyResult.Incomplete(0, 1), phone.restore())
    zip(CopyFile.CONTENTS to contents, "docs/$id/p.jpg" to "x", "docs/$id/meta.json" to meta("p.jpg", of = "../other"))
    assertEquals(CopyResult.Incomplete(0, 1), phone.restore())
    zip(CopyFile.CONTENTS to contents, "docs/$id/../../secret.txt" to "changed", "../secret.txt" to "changed", "signatures/../secret.txt" to "changed")
    phone.restore()
    assertEquals("secret", File(context.filesDir, "secret.txt").readText())
    assertEquals(emptyList<ScanDocument>(), phone.documents())
  }

  @Test
  fun theCopyOpensOnAComputer() = runBlocking {
    val phone = newPhone()
    val doc = phone.store.create(listOf(fakeScanPage(context, "a")), "Uno")
    phone.save()
    ZipFile(file).use { zip ->
      val names = zip.entries().asSequence().map { it.name }.toList()
      assertEquals(CopyFile.CONTENTS, names.first())
      assertEquals("docs/${doc.id}/meta.json", names.last())
      assertTrue("docs/${doc.id}/${doc.pages.single()}" in names)
    }
    // Written over a longer file, nothing of the old one is left at the end.
    file.appendBytes(ByteArray(50_000))
    phone.save()
    ZipFile(file).use { assertNotNull(it.getEntry(CopyFile.CONTENTS)) }
  }

  /** Whoever hears how it ended can start the next one at once: it isn't lost to one still closing. */
  @Test
  fun isFreeForTheNextOneOnceItSaysHowItEnded() = runBlocking {
    val phone = newPhone()
    phone.store.create(listOf(fakeScanPage(context, "a")), "Uno")
    // Unconfined: looks at the very moment it is told, before anything else can happen.
    val then =
      async(Dispatchers.Unconfined) {
        phone.backup.results.first()
        phone.backup.work.value
      }
    phone.backup.save(Uri.fromFile(file))
    assertNull(withTimeout(20_000) { then.await() })
  }

  @Test
  fun aFailedCopyIsNotCountedAsOne() = runBlocking {
    val phone = newPhone()
    phone.store.create(listOf(fakeScanPage(context, "a")), "Uno")
    phone.backup.save(Uri.parse("content://nobody.example/none"))
    assertEquals(CopyResult.NotSaved, withTimeout(10_000) { phone.backup.results.first() })
    assertEquals(0L, phone.settings.current.lastCopyAt)
  }

  @Test
  fun remindsOnlyWhenItMatters() {
    val day = 86_400_000L
    val now = 1_000 * day
    fun docs(vararg daysAgo: Int) = daysAgo.mapIndexed { i, d -> ScanDocument("$i", "x", now - d * day, now - d * day, listOf("p"), dir = File("/")) }
    val some = docs(10, 9, 8, 4, 1)
    assertEquals(5, Backup.remindOf(some, 0, 0, now))
    assertEquals("too few", 0, Backup.remindOf(docs(10, 9, 8, 7), 0, 0, now))
    assertEquals("too soon", 0, Backup.remindOf(docs(2, 2, 1, 1, 0, 0), 0, 0, now))
    assertEquals("most have a copy", 0, Backup.remindOf(some, now - 5 * day, 0, now))
    assertEquals("said not now", 0, Backup.remindOf(some, 0, now - 29 * day, now))
    assertEquals("a month later", 5, Backup.remindOf(some, 0, now - 31 * day, now))
  }

  private fun zip(vararg entries: Pair<String, String>) =
    ZipOutputStream(file.outputStream()).use { out ->
      for ((name, text) in entries) {
        out.putNextEntry(ZipEntry(name))
        out.write(text.toByteArray())
        out.closeEntry()
      }
    }
}
