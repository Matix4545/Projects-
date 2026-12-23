package app.plainscan.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.plainscan.data.AppSettings
import app.plainscan.data.DocumentStore
import app.plainscan.data.ScanDocument
import app.plainscan.data.SignatureStore
import app.plainscan.expense.ExpenseStore
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A copy being saved or brought back: [done] documents of [total]. */
data class CopyWork(val restoring: Boolean, val done: Int, val total: Int)

/** The copy at [source] has a password, still to be asked for; or the one given wasn't it ([wrong]). */
data class LockedCopy(val source: Uri, val wrong: Boolean)

/** How saving a copy or bringing it back ended. */
sealed interface CopyResult {
  data object Saved : CopyResult

  data object NotSaved : CopyResult

  /** [documents] and [expenses] came back; when those are none, everything in the copy was here already. */
  data class Restored(val documents: Int, val expenses: Int) : CopyResult

  /** The file ends too early or is damaged: of the [total] documents in it, [documents] are on the phone now. */
  data class Incomplete(val documents: Int, val total: Int) : CopyResult

  data object NotACopy : CopyResult

  data object NoSpace : CopyResult

  data object NotRestored : CopyResult
}

/**
 * Saves everything in the app as one file wherever the person says (their Drive, a computer, a
 * memory card), and brings it back, on this phone or a new one. The app has no server and takes
 * no part in where the file goes: Android's own file picker does.
 *
 * Bringing a copy back only adds: documents that aren't here, and those changed since the ones
 * here were. Nothing on the phone is deleted or taken back to an older state.
 */
class Backup(
  private val context: Context,
  private val store: DocumentStore,
  private val signatures: SignatureStore,
  private val expenses: ExpenseStore,
  private val settings: AppSettings,
  private val scope: CoroutineScope,
) {
  private val _work = MutableStateFlow<CopyWork?>(null)

  /** What is being done right now, or null. */
  val work: StateFlow<CopyWork?> = _work.asStateFlow()

  private val _results = Channel<CopyResult>(Channel.BUFFERED)
  val results: Flow<CopyResult> = _results.receiveAsFlow()

  private val _locked = MutableStateFlow<LockedCopy?>(null)

  /** The copy being brought back, while it waits for its password. */
  val locked: StateFlow<LockedCopy?> = _locked.asStateFlow()

  /** The person doesn't have the password, or thought better of it. */
  fun leaveLocked() {
    _locked.value = null
  }

  /** Deletes the empty file the person just created for a copy that won't be. */
  fun discard(target: Uri) {
    scope.launch(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) } }
  }

  /**
   * Saves a copy in the empty file the person just created, for whoever has [password], or for
   * anyone who gets hold of the file if it is null. What is protected on the phone is never put
   * in a file anyone can open.
   */
  fun save(target: Uri, password: String? = null) =
    work(restoring = false) {
      var started = false
      try {
        val out = open(target) ?: throw FileNotFoundException()
        started = true
        val startedAt = System.currentTimeMillis()
        write(out, startedAt, password)
        settings.update { it.copy(lastCopyAt = startedAt) }
        CopyResult.Saved
      } catch (e: Exception) {
        // Half a copy looks like a whole one in a list of files. But one that couldn't even be
        // opened may be an older copy the person chose to write over: that one stays.
        if (started) runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
        CopyResult.NotSaved
      }
    }

  /** "wt": a file that is written over must not keep the end of the old one. Not every place knows it. */
  private fun open(target: Uri): OutputStream? =
    runCatching { context.contentResolver.openOutputStream(target, "wt") }.getOrNull() ?: context.contentResolver.openOutputStream(target)

  /** Brings back the copy at [source]. If it has a password and it isn't [password], it is [locked] until the right one is given. */
  fun restore(source: Uri, password: String? = null) {
    _locked.value = null
    var ask: LockedCopy? = null
    work(restoring = true, after = { _locked.value = ask }) {
      try {
        val input = (context.contentResolver.openInputStream(source) ?: throw FileNotFoundException()).buffered()
        input.use {
          if (!CopyLock.isLocked(input)) return@work read(CopyFile.Reader(input))
          if (password == null) {
            ask = LockedCopy(source, wrong = false)
            return@work null
          }
          read(CopyFile.Reader(CopyLock.unlock(input, password)))
        }
      } catch (e: WrongPasswordException) {
        ask = LockedCopy(source, wrong = true)
        null
      } catch (e: Exception) {
        CopyResult.NotRestored
      }
    }
  }

  private fun work(restoring: Boolean, after: () -> Unit = {}, block: suspend () -> CopyResult?) {
    if (!_work.compareAndSet(null, CopyWork(restoring, 0, 0))) return
    scope.launch(Dispatchers.IO) {
      val result =
        try {
          block()
        } finally {
          _work.value = null
        }
      // Said last: whoever hears it may ask for another at once, and that one must find this one done.
      after()
      if (result != null) _results.send(result)
    }
  }

  private suspend fun write(out: OutputStream, now: Long, password: String?) {
    // Whatever this phone can't read itself has nothing to give to a copy.
    val documents = store.documents.filterNotNull().first().filter { store.canOpen(it) }
    if (password == null && documents.any { it.protected }) out.use { throw IOException("Protected documents need a password") }
    CopyFile.Writer(if (password == null) out else CopyLock.lock(out, password)).use { copy ->
      copy.contents(CopyContents(now, documents.sumOf { store.bytes(it) }, documents.associate { it.id to it.updatedAt }))
      copy.expenses(expenses.all())
      for (file in signatures.all()) copy.signature(file)
      documents.forEachIndexed { i, doc ->
        _work.value = CopyWork(restoring = false, i, documents.size)
        store.eachFile(doc.id) { name, bytes -> copy.document(doc.id, name, bytes) }
      }
    }
  }

  private suspend fun read(copy: CopyFile.Reader): CopyResult {
    val contents = copy.contents() ?: return CopyResult.NotACopy
    val total = contents.documents.size
    val staging = File(context.noBackupFilesDir, "restoring")
    withContext(Dispatchers.IO) { staging.deleteRecursively() }
    if (staging.parentFile!!.usableSpace < contents.bytes + SPARE_SPACE) return CopyResult.NoSpace
    val here = store.documents.filterNotNull().first()
    // One that came from another phone without its key is no better than one that isn't here.
    val current =
      here.filter { doc -> contents.documents[doc.id].let { it != null && it <= doc.updatedAt } && store.canOpen(doc) }.mapTo(HashSet()) { it.id }
    var seen = 0
    var added = 0
    var damaged = 0
    var spent = 0
    fun progress(done: Int) {
      _work.value = CopyWork(restoring = true, done, total)
    }
    progress(0)
    try {
      while (true) {
        val part = copy.next() ?: break
        when (part) {
          is CopyFile.Part.Expenses -> spent = expenses.merge(ExpenseStore.fromJson(copy.text()))
          is CopyFile.Part.Signature -> signatures.restore(part.name) { copy.saveTo(it) }
          is CopyFile.Part.Page -> {
            // A document's own description closes it: once it is here, so is the rest.
            val last = part.name == DocumentStore.META
            if (part.document !in current) {
              val folder = File(staging, part.document).apply { mkdirs() }
              copy.saveTo(File(folder, part.name))
              if (last) {
                if (store.restore(folder)) added++ else damaged++
                folder.deleteRecursively()
              }
            }
            if (last) progress(++seen)
          }
        }
      }
    } catch (e: IOException) {
      if (staging.parentFile!!.usableSpace < SPARE_SPACE / 4) return CopyResult.NoSpace
      return if (seen == damaged) CopyResult.NotRestored else CopyResult.Incomplete(seen - damaged, total)
    } finally {
      staging.deleteRecursively()
    }
    if (seen - damaged < total) return CopyResult.Incomplete(seen - damaged, total)
    // What the copy has is safe already; anything else on the phone still isn't.
    if (here.all { it.id in contents.documents || it.updatedAt > contents.createdAt }) {
      settings.update { it.copy(lastCopyAt = maxOf(it.lastCopyAt, contents.createdAt)) }
    }
    return CopyResult.Restored(added, spent)
  }

  companion object {
    /** Left free for the phone itself. */
    private const val SPARE_SPACE = 50_000_000L

    /** Those [documents] changed after the last copy, saved at [lastCopyAt]. */
    fun withoutCopy(documents: List<ScanDocument>, lastCopyAt: Long): List<ScanDocument> = documents.filter { it.updatedAt > lastCopyAt }

    /**
     * How many documents to say have no copy, or 0 to say nothing: only once there are a few and
     * some days have gone by, and not again for a month to someone who said not now.
     */
    fun remindOf(documents: List<ScanDocument>, lastCopyAt: Long, dismissedAt: Long, now: Long): Int {
      val pending = withoutCopy(documents, lastCopyAt)
      return when {
        pending.size < REMIND_FROM -> 0
        now - pending.minOf { it.updatedAt } < REMIND_AFTER -> 0
        now - dismissedAt < REMIND_AGAIN -> 0
        else -> pending.size
      }
    }

    private const val DAY = 86_400_000L
    private const val REMIND_FROM = 5
    private const val REMIND_AFTER = 3 * DAY
    private const val REMIND_AGAIN = 30 * DAY
  }
}
