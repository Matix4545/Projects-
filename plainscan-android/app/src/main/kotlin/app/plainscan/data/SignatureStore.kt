package app.plainscan.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps the signatures drawn on this phone, as transparent PNGs in the app's private storage,
 * so signing the next document is one tap. Only the most recent few are kept.
 */
class SignatureStore(context: Context, scope: CoroutineScope) {
  private val dir = File(context.filesDir, "signatures")
  private val _signatures = MutableStateFlow<List<File>>(emptyList())

  /** Saved signatures, newest first. */
  val signatures: StateFlow<List<File>> = _signatures.asStateFlow()

  init {
    scope.launch(Dispatchers.IO) { _signatures.value = list() }
  }

  suspend fun save(signature: Bitmap): File =
    withContext(Dispatchers.IO) {
      dir.mkdirs()
      val file = File(dir, "firma-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}.png")
      file.outputStream().use { signature.compress(Bitmap.CompressFormat.PNG, 100, it) }
      list().drop(MAX_KEPT).forEach { it.delete() }
      _signatures.value = list()
      file
    }

  suspend fun delete(file: File) =
    withContext(Dispatchers.IO) {
      if (file.parentFile?.canonicalPath == dir.canonicalPath) file.delete()
      _signatures.value = list()
    }

  suspend fun load(file: File): Bitmap? = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) }

  /** Every saved signature, read now. */
  suspend fun all(): List<File> = withContext(Dispatchers.IO) { list() }

  /** Takes in a signature called [name] from a copy, if it isn't here and there is room for it. */
  suspend fun restore(name: String, saveTo: (File) -> Unit) =
    withContext(Dispatchers.IO) {
      dir.mkdirs()
      val file = File(dir, name)
      if (!name.endsWith(".png") || file.exists() || list().size >= MAX_KEPT) return@withContext
      // Under another name until it is whole.
      val part = File(dir, "$name.part")
      try {
        saveTo(part)
        part.renameTo(file)
      } finally {
        part.delete()
      }
      _signatures.value = list()
    }

  private fun list(): List<File> =
    dir.listFiles { f -> f.isFile && f.name.endsWith(".png") }.orEmpty().sortedByDescending { it.name }

  private companion object {
    const val MAX_KEPT = 3
  }
}
