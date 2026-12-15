package app.plainscan.ocr

import android.content.Context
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

/**
 * Reads the text on each page with ML Kit's on-device text recognition, which runs inside
 * Google Play services. Images never leave the phone. One document is processed at a time.
 */
class TextExtractor(private val context: Context, private val store: DocumentStore) {
  private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
  private val mutex = Mutex()
  private val _working = MutableStateFlow<Set<String>>(emptySet())
  @Volatile private var modelReady = false

  /** Ids of documents whose text is being read right now. */
  val working: StateFlow<Set<String>> = _working.asStateFlow()

  /** Reads every page of document [id] that has no text yet, saving after each page. */
  suspend fun readMissing(id: String) {
    _working.update { it + id }
    try {
      mutex.withLock {
        val doc = store.get(id) ?: return
        if (doc.pagesWithoutText.isEmpty()) return
        if (!ensureModel()) throw TextModelNotReadyException()
        for (page in doc.pagesWithoutText) {
          // The document may have changed while earlier pages were read.
          val current = store.get(id) ?: return
          if (page !in current.pages || page in current.pageText) continue
          val text = recognize(current.pageFile(page)) ?: continue
          store.setPageText(id, mapOf(page to text))
        }
        // Now that the text is known, "Escaneo_15Dic2026" can become "Recibo_Luz_Dic2026".
        store.applyDetectedName(id)
      }
    } finally {
      _working.update { it - id }
    }
  }

  private suspend fun recognize(file: File): String? {
    val bitmap = withContext(Dispatchers.IO) { Images.decodeSampled(file, MAX_SIDE) } ?: return null
    val result = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
    // Keep paragraphs apart with a blank line; lines within a paragraph stay as they are.
    return result.textBlocks.joinToString("\n\n") { block -> block.lines.joinToString("\n") { it.text } }
  }

  /**
   * Makes sure Play services has the text model, asking it to download the model if needed
   * (Play services does the download, not this app). Returns false if it isn't ready in time.
   */
  private suspend fun ensureModel(): Boolean {
    if (modelReady) return true
    modelReady = PlayModules.available(context, recognizer) == true ||
      PlayModules.install(context, recognizer, timeoutMs = MODEL_WAIT_MS)
    return modelReady
  }

  /** The recognizer as a Play services module, so it can be fetched ahead of time. */
  val module: OptionalModuleApi
    get() = recognizer

  private companion object {
    // Plenty for printed text; larger images only cost time and memory.
    const val MAX_SIDE = 2600
    const val MODEL_WAIT_MS = 3 * 60_000L
  }
}
