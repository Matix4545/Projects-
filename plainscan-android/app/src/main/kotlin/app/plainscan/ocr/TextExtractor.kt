package app.plainscan.ocr

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.plainscan.data.DocumentStore
import app.plainscan.data.Images
import app.plainscan.scan.PlayModules
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** The on-device text model isn't on this phone yet; Play services is fetching it. */
class TextModelNotReadyException : Exception("Text recognition model is not ready yet")

/** Reads the words on a page image. The real one is ML Kit's; tests use a fake. */
interface PageReader {
  /** Makes sure the reader can run; false if its model isn't ready in time. */
  suspend fun prepare(): Boolean

  /** Whether it can run right now, without waiting for anything. */
  suspend fun isReady(): Boolean = true

  /** The words on the image in [file], or null if it can't be read. */
  suspend fun read(file: File): PageWords?
}

/**
 * ML Kit's on-device text recognition, which runs inside Google Play services. Images never
 * leave the phone.
 */
class MlKitPageReader(private val context: Context) : PageReader {
  private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
  @Volatile private var modelReady = false

  /** The recognizer as a Play services module, so it can be fetched ahead of time. */
  val module: OptionalModuleApi
    get() = recognizer

  /**
   * Makes sure Play services has the text model, asking it to download the model if needed
   * (Play services does the download, not this app). Returns false if it isn't ready in time.
   */
  override suspend fun prepare(): Boolean {
    if (modelReady) return true
    modelReady = PlayModules.available(context, recognizer) == true ||
      PlayModules.install(context, recognizer, timeoutMs = MODEL_WAIT_MS)
    return modelReady
  }

  override suspend fun isReady(): Boolean {
    if (!modelReady) modelReady = PlayModules.available(context, recognizer) == true
    return modelReady
  }

  override suspend fun read(file: File): PageWords? {
    val bitmap = withContext(Dispatchers.IO) { Images.decodeSampled(file, MAX_SIDE) } ?: return null
    val result = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
    val lines =
      result.textBlocks.flatMapIndexed { block, textBlock ->
        textBlock.lines.map { line ->
          val words =
            line.elements.mapNotNull { element ->
              val box = element.boundingBox ?: return@mapNotNull null
              OcrWord(element.text, box.left, box.top, box.right, box.bottom)
            }
          OcrLine(line.text, block, words)
        }
      }
    return PageWords(bitmap.width, bitmap.height, lines)
  }

  private companion object {
    // Plenty for printed text, small print on bank statements included; larger images only
    // cost time and memory.
    const val MAX_SIDE = 2600
    const val MODEL_WAIT_MS = 3 * 60_000L
  }
}

/**
 * Reads the text on each page and keeps it with the document, for search, names and the
 * Text screen. Also hands out the words with their positions, for reading tables such as
 * bank statements. One document is read at a time, and each page image only once.
 */
class TextExtractor(private val store: DocumentStore, reader: PageReader) {
  @Volatile private var reader: PageReader = reader
  private val mutex = Mutex()
  private val _working = MutableStateFlow<Set<String>>(emptySet())

  // The words of recently read pages, by image file. Page files never change (an edited page
  // gets a new file), so an entry is good for as long as it is kept.
  private val recent =
    object : LinkedHashMap<String, PageWords>(16, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PageWords>) = size > RECENT_PAGES
    }

  /** Ids of documents whose text is being read right now. */
  val working: StateFlow<Set<String>> = _working.asStateFlow()

  /** The ML Kit module to fetch ahead of time, if the reader is ML Kit's. */
  val module: OptionalModuleApi?
    get() = (reader as? MlKitPageReader)?.module

  /** Whether pages can be read right now, or the phone is still getting what it takes. */
  suspend fun isReady(): Boolean = reader.isReady()

  @VisibleForTesting
  fun useReader(reader: PageReader) {
    this.reader = reader
    synchronized(recent) { recent.clear() }
  }

  /** Drops what was read of the pages in [folder]. */
  fun forget(folder: File) = synchronized(recent) { recent.keys.removeAll { it.startsWith(folder.path + "/") } }

  /** Reads every page of document [id] that has no text yet, saving after each page. */
  suspend fun readMissing(id: String) {
    busy(id) {
      val doc = store.get(id) ?: return@busy
      if (doc.locked || doc.pagesWithoutText.isEmpty()) return@busy
      for (page in doc.pagesWithoutText) {
        // The document may have changed while earlier pages were read.
        val current = store.get(id)?.takeUnless { it.locked } ?: return@busy
        if (page !in current.pages || page in current.pageText) continue
        val words = readPage(current.pageFile(page)) ?: continue
        store.setPageText(id, mapOf(page to words.text()))
      }
      name(id)
    }
  }

  /** Now that the text is known, "Escaneo_15Dic2026" can become "Recibo_Luz_Dic2026". */
  private suspend fun name(id: String) {
    val doc = store.get(id) ?: return
    val words = synchronized(recent) { doc.pages.take(Recognizer.PAGES).map { recent[doc.pageFile(it).path] } }
    store.applyDetectedName(id, words)
  }

  /**
   * The words on every page of document [id], or only its first [count], in page order (null for
   * a page that couldn't be read). Saves the text of pages that had none. [onProgress] gets pages
   * done and total.
   */
  suspend fun readWords(id: String, count: Int = Int.MAX_VALUE, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): List<PageWords?> =
    busy(id) {
      val doc = store.get(id) ?: return@busy emptyList()
      val pages = doc.pages.take(count)
      val result = ArrayList<PageWords?>(pages.size)
      onProgress(0, pages.size)
      for ((i, page) in pages.withIndex()) {
        val words = readPage(doc.pageFile(page))
        result += words
        if (words != null && page !in doc.pageText) store.setPageText(id, mapOf(page to words.text()))
        onProgress(i + 1, pages.size)
      }
      name(id)
      result
    }

  private suspend fun readPage(file: File): PageWords? {
    synchronized(recent) { recent[file.path] }?.let { return it }
    if (!reader.prepare()) throw TextModelNotReadyException()
    val words = reader.read(file) ?: return null
    synchronized(recent) { recent[file.path] = words }
    return words
  }

  private suspend fun <T> busy(id: String, block: suspend () -> T): T {
    _working.update { it + id }
    try {
      return mutex.withLock { block() }
    } finally {
      _working.update { it - id }
    }
  }

  private companion object {
    // A long statement's worth of pages; each is a few hundred words.
    const val RECENT_PAGES = 60
  }
}
