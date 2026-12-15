package app.plainscan.ocr

import android.content.Context
import app.plainscan.data.DocumentStore
import app.plainscan.data.Images
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
      }
    } finally {
      _working.update { it - id }
    }
  }

  private suspend fun recognize(file: File): String? {
    val bitmap = withContext(Dispatchers.IO) { Images.decodeSampled(file, MAX_SIDE) } ?: return null
    return recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text
  }

  /**
   * Makes sure Play services has the text model, asking it to download the model if needed
   * (Play services does the download, not this app). Returns false if it isn't ready in time.
   */
  private suspend fun ensureModel(): Boolean {
    if (modelReady) return true
    val client = ModuleInstall.getClient(context)
    if (client.areModulesAvailable(recognizer).await().areModulesAvailable()) {
      modelReady = true
      return true
    }
    val installed =
      withTimeoutOrNull(MODEL_WAIT_MS) {
        suspendCancellableCoroutine { cont ->
          val listener =
            object : InstallStatusListener {
              override fun onInstallStatusUpdated(update: ModuleInstallStatusUpdate) {
                val done =
                  when (update.installState) {
                    InstallState.STATE_COMPLETED -> true
                    InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> false
                    else -> return
                  }
                client.unregisterListener(this)
                if (cont.isActive) cont.resume(done)
              }
            }
          cont.invokeOnCancellation { client.unregisterListener(listener) }
          client
            .installModules(ModuleInstallRequest.newBuilder().addApi(recognizer).setListener(listener).build())
            .addOnSuccessListener { response ->
              if (response.areModulesAlreadyInstalled()) {
                client.unregisterListener(listener)
                if (cont.isActive) cont.resume(true)
              }
            }
            .addOnFailureListener {
              client.unregisterListener(listener)
              if (cont.isActive) cont.resume(false)
            }
        }
      } ?: false
    modelReady = installed
    return installed
  }

  private companion object {
    // Plenty for printed text; larger images only cost time and memory.
    const val MAX_SIDE = 2600
    const val MODEL_WAIT_MS = 3 * 60_000L
  }
}
