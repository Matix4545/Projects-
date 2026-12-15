package app.plainscan.data

import android.content.Context
import android.graphics.Bitmap
import android.media.ExifInterface
import android.net.Uri
import app.plainscan.pdf.JpegInfo
import app.plainscan.pdf.PaperSize
import app.plainscan.pdf.PdfWriter
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keeps every document in the app's private storage:
 * `files/docs/<id>/meta.json` plus one JPEG per page. Nothing here touches the network.
 */
class DocumentStore(private val context: Context, scope: CoroutineScope) {
  private val root = File(context.filesDir, "docs")
  private val shareRoot = File(context.cacheDir, "share")
  private val mutex = Mutex()
  private val _documents = MutableStateFlow<List<ScanDocument>?>(null)

  /** All documents, newest first; null until they have been read from storage. */
  val documents: StateFlow<List<ScanDocument>?> = _documents.asStateFlow()

  init {
    scope.launch(Dispatchers.IO) {
      mutex.withLock {
        root.mkdirs()
        val docs = root.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull(::readMeta)
        _documents.value = docs.sortedByDescending { it.createdAt }
      }
    }
  }

  fun document(id: String): Flow<ScanDocument?> = documents.map { list -> list?.find { it.id == id } }.distinctUntilChanged()

  fun get(id: String): ScanDocument? = _documents.value?.find { it.id == id }

  /** Copies freshly scanned pages into a new document. */
  suspend fun create(sources: List<Uri>, name: String): ScanDocument =
    withContext(Dispatchers.IO) {
      require(sources.isNotEmpty()) { "No pages" }
      val id = UUID.randomUUID().toString()
      val dir = File(root, id).apply { mkdirs() }
      try {
        val pages = sources.map { importPage(it, dir) }
        val now = System.currentTimeMillis()
        val doc = ScanDocument(id = id, name = name, createdAt = now, updatedAt = now, pages = pages, dir = dir)
        mutex.withLock {
          writeMeta(doc)
          publish(doc)
        }
        sources.forEach(::discardScannerCopy)
        doc
      } catch (e: Exception) {
        dir.deleteRecursively()
        throw e
      }
    }

  suspend fun addPages(id: String, sources: List<Uri>): ScanDocument? =
    withContext(Dispatchers.IO) {
      val dir = File(root, id)
      val added = sources.map { importPage(it, dir) }
      val result = edit(id) { it.copy(pages = it.pages + added) }
      if (result == null) added.forEach { File(dir, it).delete() } else sources.forEach(::discardScannerCopy)
      result
    }

  suspend fun rename(id: String, name: String): ScanDocument? {
    val clean = name.trim()
    if (clean.isEmpty()) return get(id)
    return edit(id) { it.copy(name = clean) }
  }

  suspend fun delete(id: String) =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        File(root, id).deleteRecursively()
        File(shareRoot, id).deleteRecursively()
        _documents.update { list -> list?.filterNot { it.id == id } }
      }
    }

  /** Removes one page. Removing the last page deletes the whole document; returns null then. */
  suspend fun deletePage(id: String, page: String): ScanDocument? {
    val current = get(id) ?: return null
    if (current.pages.size <= 1) {
      delete(id)
      return null
    }
    val updated = edit(id) { it.copy(pages = it.pages - page, pageText = it.pageText - page) }
    withContext(Dispatchers.IO) { File(File(root, id), page).delete() }
    return updated
  }

  suspend fun movePage(id: String, page: String, delta: Int): ScanDocument? =
    edit(id) { doc ->
      val from = doc.pages.indexOf(page)
      val to = from + delta
      if (from < 0 || to !in doc.pages.indices) return@edit null
      val pages = doc.pages.toMutableList().apply { add(to, removeAt(from)) }
      doc.copy(pages = pages)
    }

  /** Turns a page a quarter turn clockwise. The page gets a new file name, which keeps image caches honest. */
  suspend fun rotatePage(id: String, page: String): ScanDocument? =
    withContext(Dispatchers.IO) {
      val dir = File(root, id)
      val source = File(dir, page)
      val bitmap = Images.decodeSampled(source, MAX_SIDE) ?: return@withContext null
      val rotated = Images.rotate(bitmap, 90f)
      val newName = newPageName()
      File(dir, newName).outputStream().use { rotated.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
      val updated =
        edit(id) { doc ->
          val index = doc.pages.indexOf(page)
          if (index < 0) return@edit null
          val text = doc.pageText[page]
          doc.copy(
            pages = doc.pages.toMutableList().apply { set(index, newName) },
            pageText = (doc.pageText - page).let { if (text != null) it + (newName to text) else it },
          )
        }
      if (updated == null) File(dir, newName).delete() else source.delete()
      updated
    }

  /** Saves recognised text for pages that still exist. */
  suspend fun setPageText(id: String, texts: Map<String, String>): ScanDocument? =
    edit(id, touch = false) { doc -> doc.copy(pageText = doc.pageText + texts.filterKeys { it in doc.pages }) }

  /** Writes the document as a PDF into [out]. */
  suspend fun writePdf(doc: ScanDocument, paper: PaperSize, out: OutputStream) =
    withContext(Dispatchers.IO) {
      val writer = PdfWriter(out, paper)
      for (page in doc.pages) {
        val bytes = doc.pageFile(page).readBytes()
        writer.addJpegPage(bytes, JpegInfo.parse(bytes) ?: throw IOException("Page $page is not a JPEG"))
      }
      writer.finish(doc.name)
    }

  /** Builds a shareable PDF in the cache, named after the document. */
  suspend fun exportPdf(doc: ScanDocument, paper: PaperSize): File =
    withContext(Dispatchers.IO) {
      val dir = File(shareRoot, doc.id).apply {
        deleteRecursively()
        mkdirs()
      }
      val file = File(dir, safeFileName(doc.name) + ".pdf")
      file.outputStream().buffered().use { writePdf(doc, paper, it) }
      file
    }

  /** Copies the pages into the cache with readable names, ready to share as pictures. */
  suspend fun exportImages(doc: ScanDocument): List<File> =
    withContext(Dispatchers.IO) {
      val dir = File(shareRoot, doc.id).apply {
        deleteRecursively()
        mkdirs()
      }
      val base = safeFileName(doc.name)
      doc.pages.mapIndexed { i, page ->
        val target = if (doc.pages.size == 1) File(dir, "$base.jpg") else File(dir, "$base-${i + 1}.jpg")
        doc.pageFile(page).copyTo(target, overwrite = true)
      }
    }

  // --- internals -------------------------------------------------------------------------

  private suspend fun edit(id: String, touch: Boolean = true, change: (ScanDocument) -> ScanDocument?): ScanDocument? =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val current = readMeta(File(root, id)) ?: return@withLock null
        val changed = change(current) ?: return@withLock null
        val updated = if (touch) changed.copy(updatedAt = System.currentTimeMillis()) else changed
        writeMeta(updated)
        publish(updated)
        updated
      }
    }

  private fun publish(doc: ScanDocument) {
    _documents.update { list ->
      ((list ?: emptyList()).filterNot { it.id == doc.id } + doc).sortedByDescending { it.createdAt }
    }
  }

  /**
   * Copies one scanned page into [dir]. JPEGs that are already upright are kept
   * byte-for-byte; anything else is decoded, turned upright and saved as a JPEG.
   */
  private fun importPage(source: Uri, dir: File): String {
    val bytes =
      context.contentResolver.openInputStream(source)?.use { it.readBytes() }
        ?: throw IOException("Can't read $source")
    val name = newPageName()
    val target = File(dir, name)
    val info = JpegInfo.parse(bytes)
    val orientation =
      runCatching {
          ExifInterface(ByteArrayInputStream(bytes))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
        .getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val upright = orientation == ExifInterface.ORIENTATION_NORMAL || orientation == ExifInterface.ORIENTATION_UNDEFINED
    if (info != null && info.components in setOf(1, 3) && upright && max(info.width, info.height) <= MAX_SIDE) {
      target.writeBytes(bytes)
    } else {
      val decoded = Images.decodeSampled(bytes, MAX_SIDE) ?: throw IOException("Unsupported image")
      val fixed = Images.normalize(decoded, MAX_SIDE, orientation)
      target.outputStream().use { fixed.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
    }
    return name
  }

  /** The scanner leaves its own copies in our cache; drop them once imported. */
  private fun discardScannerCopy(uri: Uri) {
    if (uri.scheme != "file") return
    val path = uri.path ?: return
    val file = File(path)
    if (file.canonicalPath.startsWith(context.cacheDir.canonicalPath)) file.delete()
  }

  private fun newPageName() = "p-${UUID.randomUUID()}.jpg"

  private fun readMeta(dir: File): ScanDocument? {
    val file = File(dir, META)
    if (!file.exists()) return null
    return runCatching {
        val json = JSONObject(file.readText())
        val pages = json.getJSONArray("pages").let { arr -> List(arr.length()) { arr.getString(it) } }
        val texts = json.optJSONObject("text")
        val pageText = buildMap { if (texts != null) for (key in texts.keys()) put(key, texts.getString(key)) }
        ScanDocument(
          id = json.getString("id"),
          name = json.getString("name"),
          createdAt = json.getLong("createdAt"),
          updatedAt = json.optLong("updatedAt", json.getLong("createdAt")),
          pages = pages.filter { File(dir, it).exists() },
          pageText = pageText,
          dir = dir,
        )
      }
      .getOrNull()
      ?.takeIf { it.pages.isNotEmpty() }
  }

  private fun writeMeta(doc: ScanDocument) {
    val json =
      JSONObject()
        .put("v", 1)
        .put("id", doc.id)
        .put("name", doc.name)
        .put("createdAt", doc.createdAt)
        .put("updatedAt", doc.updatedAt)
        .put("pages", JSONArray(doc.pages))
        .put("text", JSONObject().apply { doc.pageText.forEach { (k, v) -> put(k, v) } })
    doc.dir.mkdirs()
    val tmp = File(doc.dir, "$META.tmp")
    tmp.writeText(json.toString())
    if (!tmp.renameTo(File(doc.dir, META))) throw IOException("Couldn't save ${doc.id}")
  }

  private companion object {
    const val META = "meta.json"
    const val MAX_SIDE = 4000
    const val JPEG_QUALITY = 90
  }
}
