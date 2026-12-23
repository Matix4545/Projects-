package app.plainscan.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import app.plainscan.backup.CopyFile
import app.plainscan.export.DocxWriter
import app.plainscan.ocr.PageWords
import app.plainscan.ocr.Recognizer
import app.plainscan.pdf.JpegInfo
import app.plainscan.pdf.PaperSize
import app.plainscan.pdf.PdfWriter
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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

/** A file ready to share. [fits] is false when it couldn't be made as small as asked. */
data class Export(val file: File, val bytes: Long, val fits: Boolean)

/**
 * Keeps every document in the app's private storage:
 * `files/docs/<id>/meta.json` plus one JPEG per page. Nothing here touches the network.
 */
class DocumentStore(private val context: Context, scope: CoroutineScope) {
  private val root = File(context.filesDir, "docs")
  private val shareRoot = File(context.cacheDir, "share")
  private val mutex = Mutex()
  private val _documents = MutableStateFlow<List<ScanDocument>?>(null)

  private val _opened = MutableStateFlow<Set<String>>(emptySet())

  /** The protected documents that are open: their owner has shown to be there. */
  val opened: StateFlow<Set<String>> = _opened.asStateFlow()

  /** All documents, newest first; null until they have been read from storage. */
  val documents: StateFlow<List<ScanDocument>?> = _documents.asStateFlow()

  init {
    scope.launch(Dispatchers.IO) {
      mutex.withLock {
        root.mkdirs()
        val docs = root.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { readMeta(it, open = false) }
        _documents.value = docs.sortedByDescending { it.createdAt }
        // The app was closed halfway through protecting one, or taking that off: it is left readable.
        docs.filter { !it.protected && Vault.hasKey(it.dir) }.forEach { runCatching { unseal(it.dir) } }
        docs.filter { it.protected }.forEach { discardShared(it.id) }
      }
    }
  }

  fun document(id: String): Flow<ScanDocument?> = documents.map { list -> list?.find { it.id == id } }.distinctUntilChanged()

  fun get(id: String): ScanDocument? = _documents.value?.find { it.id == id }

  /**
   * Copies freshly scanned pages into a new document. With [autoNamed], [name] is one the app
   * chose: it gets a _2, _3… suffix if taken, and may be improved once the text is read. With
   * [crop], sheets are cut out of what is around them and laid flat; with [enhance], pages that
   * look like paper are cleaned up (see [PageMaker]). The untouched photos are kept so a page
   * can be put back as it was.
   */
  suspend fun create(
    sources: List<Uri>,
    name: String,
    autoNamed: Boolean = true,
    enhance: Boolean = false,
    crop: Boolean = false,
  ): ScanDocument =
    withContext(Dispatchers.IO) {
      require(sources.isNotEmpty()) { "No pages" }
      val id = UUID.randomUUID().toString()
      val dir = File(root, id).apply { mkdirs() }
      try {
        val originals = mutableMapOf<String, PageSource>()
        val pages = sources.map { importPage(it, dir) }.map { page -> makePage(dir, page, crop, enhance, originals) }
        val now = System.currentTimeMillis()
        val doc =
          ScanDocument(
            id = id,
            name = name,
            createdAt = now,
            updatedAt = now,
            pages = pages,
            dir = dir,
            autoNamed = autoNamed,
            originals = originals,
          )
        val saved = save(doc)
        sources.forEach(::discardScannerCopy)
        saved
      } catch (e: Exception) {
        dir.deleteRecursively()
        throw e
      }
    }

  /**
   * Makes an ID card document: [front] and [back] laid out at real size on one letter-size
   * page (A4 with [a4]), like a photocopier's ID-copy mode. With [crop], the card is cut out of
   * whatever is around it in each photo.
   */
  suspend fun createIdCard(
    front: Uri,
    back: Uri?,
    name: String,
    a4: Boolean,
    crop: Boolean = false,
    format: CardFormat = CardFormat.CARD,
  ): ScanDocument =
    withContext(Dispatchers.IO) {
      val id = UUID.randomUUID().toString()
      val dir = File(root, id).apply { mkdirs() }
      try {
        val frontPage = importPage(front, dir, prefix = "id-front")
        val backPage = back?.let { importPage(it, dir, prefix = "id-back") }
        val card =
          IdCard(
            front = frontPage,
            back = backPage,
            sheet = "",
            watermark = null,
            a4 = a4,
            frontOutline = if (crop) findCard(dir, frontPage) else null,
            backOutline = if (crop && backPage != null) findCard(dir, backPage) else null,
            format = format,
          )
        val sheet = composeSheet(dir, card)
        val now = System.currentTimeMillis()
        val doc =
          ScanDocument(
            id = id,
            name = name,
            createdAt = now,
            updatedAt = now,
            pages = listOf(sheet),
            dir = dir,
            autoNamed = true,
            idCard = card.copy(sheet = sheet),
          )
        val saved = save(doc)
        discardScannerCopy(front)
        back?.let(::discardScannerCopy)
        saved
      } catch (e: Exception) {
        dir.deleteRecursively()
        throw e
      }
    }

  /** Turns the "SOLO PARA TRÁMITE" mark on an ID card page on ([text]) or off (null). */
  suspend fun setWatermark(id: String, text: String?): ScanDocument? =
    withContext(Dispatchers.IO) {
      layOutCard(id, keepText = true) { it.copy(watermark = text?.trim()?.takeIf { mark -> mark.isNotEmpty() }) }
    }

  /** Lays an ID card out again with its sides cut along [front] and [back] (null: the whole photo). */
  suspend fun cropCard(id: String, front: PageOutline?, back: PageOutline?): ScanDocument? =
    withContext(Dispatchers.IO) { layOutCard(id, keepText = false) { it.copy(frontOutline = front, backOutline = back) } }

  /**
   * Turns document [id], whose pages are the sides of a card scanned like any page, into the same
   * as [createIdCard] makes: both at real size on one page. Null if it can't be.
   */
  suspend fun makeIdCard(id: String, a4: Boolean, format: CardFormat): ScanDocument? =
    withContext(Dispatchers.IO) {
      val doc = get(id)?.takeUnless { it.locked || it.idCard != null } ?: return@withContext null
      if (doc.pages.size !in 1..2) return@withContext null
      // From the untouched photos, cut where the pages were: a card keeps its own colours.
      val sides = doc.pages.map(doc::source)
      val outlines = sides.map { cardOutline(doc.dir, it) }
      val card = IdCard(sides[0].photo, sides.getOrNull(1)?.photo, "", null, a4, outlines[0], outlines.getOrNull(1), format)
      val laidOut = card.copy(sheet = composeSheet(doc.dir, card))
      val updated =
        edit(id) { d ->
          if (d.pages != doc.pages || d.idCard != null) return@edit null
          val text = d.pages.mapNotNull { d.pageText[it] }
          d.copy(
            pages = listOf(laidOut.sheet),
            pageText = if (text.size == d.pages.size) mapOf(laidOut.sheet to text.joinToString("\n\n")) else emptyMap(),
            originals = emptyMap(),
            idCard = laidOut,
          )
        }
      if (updated == null) File(doc.dir, laidOut.sheet).delete()
      else doc.pages.filter { page -> sides.none { it.photo == page } }.forEach { File(doc.dir, it).delete() }
      updated
    }

  /** The other way round: the sides of the ID card in document [id] as pages, made from their photos like those of any scan. */
  suspend fun undoIdCard(id: String, enhance: Boolean, crop: Boolean): ScanDocument? =
    withContext(Dispatchers.IO) {
      val doc = get(id) ?: return@withContext null
      val card = doc.activeIdCard ?: return@withContext null
      val originals = mutableMapOf<String, PageSource>()
      val sides = listOfNotNull(card.front, card.back)
      val pages = sides.map { makePage(doc.dir, it, crop, enhance, originals) }
      val updated =
        edit(id) { d ->
          val at = d.pages.indexOf(card.sheet)
          if (at < 0 || d.idCard != card) return@edit null
          d.copy(
            pages = d.pages.take(at) + pages + d.pages.drop(at + 1),
            pageText = d.pageText - card.sheet,
            originals = d.originals + originals,
            idCard = null,
          )
        }
      (if (updated == null) pages - sides.toSet() else listOf(card.sheet)).forEach { File(doc.dir, it).delete() }
      updated
    }

  private suspend fun layOutCard(id: String, keepText: Boolean, change: (IdCard) -> IdCard): ScanDocument? {
    val doc = get(id) ?: return null
    val card = doc.activeIdCard ?: return null
    val next = change(card).let { it.copy(sheet = composeSheet(doc.dir, it)) }
    val updated =
      edit(id) { d ->
        val index = d.pages.indexOf(card.sheet)
        if (index < 0) return@edit null
        val oldText = d.pageText[card.sheet].takeIf { keepText }
        d.copy(
          pages = d.pages.toMutableList().apply { set(index, next.sheet) },
          pageText = (d.pageText - card.sheet).let { if (oldText != null) it + (next.sheet to oldText) else it },
          idCard = next,
        )
      }
    File(doc.dir, if (updated == null) next.sheet else card.sheet).delete()
    return updated
  }

  /**
   * Draws a signature onto a page. [box] is where it goes, as fractions of the page's width
   * and height; [color] is the ink. The page gets a new file name and keeps its text.
   */
  suspend fun stampSignature(id: String, page: String, signature: Bitmap, box: RectF, color: Int): ScanDocument? =
    withContext(Dispatchers.IO) {
      val dir = File(root, id)
      val source = File(dir, page)
      val decoded = Images.decodeSampled(source, MAX_SIDE) ?: return@withContext null
      val bitmap = if (decoded.isMutable) decoded else decoded.copy(Bitmap.Config.ARGB_8888, true)
      val w = bitmap.width.toFloat()
      val h = bitmap.height.toFloat()
      val target = RectF(box.left * w, box.top * h, box.right * w, box.bottom * h)
      val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
          colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        }
      Canvas(bitmap).drawBitmap(signature, null, target, paint)
      replacePage(id, page) { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
    }

  /**
   * Burns [marks] into a page. What the page said is forgotten, so words that were covered up
   * can't be found or copied any more, and so is the untouched photo; the text is read again
   * from the new image.
   */
  suspend fun markPage(id: String, page: String, marks: List<PageMark>): ScanDocument? =
    withContext(Dispatchers.IO) {
      val decoded = Images.decodeSampled(File(File(root, id), page), MAX_SIDE) ?: return@withContext null
      val bitmap = if (decoded.isMutable) decoded else decoded.copy(Bitmap.Config.ARGB_8888, true)
      PageMarks.draw(Canvas(bitmap), marks, bitmap.width.toFloat(), bitmap.height.toFloat())
      val marked =
        replacePage(id, page, keepText = false) { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
      // The photos an ID page was laid out from show what may have been covered up.
      val card = marked?.idCard?.takeIf { it.sheet == page } ?: return@withContext marked
      edit(id) { it.copy(idCard = null) }
        .also { listOfNotNull(card.front, card.back).forEach { side -> File(File(root, id), side).delete() } }
    }

  /** Makes one document with every page of [ids], in that order. The ones it came from stay. */
  suspend fun merge(ids: List<String>, name: String): ScanDocument =
    withContext(Dispatchers.IO) {
      val docs = ids.mapNotNull(::get).mapNotNull { if (it.locked) readMeta(it.dir) else it }
      require(docs.isNotEmpty()) { "No documents" }
      val id = UUID.randomUUID().toString()
      val dir = File(root, id).apply { mkdirs() }
      try {
        // What was protected doesn't come out of it by being joined to something else.
        val protected = docs.any { it.protected }
        if (protected) {
          Vault.makeKey(dir)
          _opened.update { it + id }
        }
        val pages = mutableListOf<String>()
        val text = mutableMapOf<String, String>()
        val originals = mutableMapOf<String, PageSource>()
        for (doc in docs) {
          for (page in doc.pages) {
            val copy = newPageName()
            Vault.write(File(dir, copy), Vault.read(doc.pageFile(page)))
            pages += copy
            doc.pageText[page]?.let { text[copy] = it }
            doc.originals[page]?.let { source ->
              val kept = newPageName()
              Vault.write(File(dir, kept), Vault.read(doc.pageFile(source.photo)))
              originals[copy] = source.copy(photo = kept)
            }
          }
        }
        val now = System.currentTimeMillis()
        val unique = DocNames.unique(name, otherNames(id))
        save(ScanDocument(id, unique, now, now, pages, text, dir, originals = originals, protected = protected))
      } catch (e: Exception) {
        Vault.forget(dir)
        _opened.update { it - id }
        dir.deleteRecursively()
        throw e
      }
    }

  /**
   * If the document still has the name the app gave it, renames it after what its text says
   * it is: "INE_Dic2026", "Recibo_Luz_Dic2026", "Constancia_SAT_Dic2026"… With the [words] of its
   * first pages at hand, also whose it is: "Recibo_Oxxo_Dic2026", "Tarjeta_Ana_Lopez".
   */
  suspend fun applyDetectedName(id: String, words: List<PageWords?> = emptyList()): ScanDocument? {
    val doc = get(id) ?: return null
    if (!doc.autoNamed) return null
    val paper = Recognizer.paper(doc) ?: return null
    val typed = DocNames.typed(paper, doc.createdAt)
    val target = Recognizer.nameOf(paper, words, doc.createdAt)
    if (doc.name == target || doc.name.startsWith(target + "_")) return null
    // Saying only what it is would be saying less than before.
    if (target == typed && Paper.named(doc.name) == paper) return null
    return edit(id, touch = false) { d ->
      if (!d.autoNamed) return@edit null
      d.copy(name = DocNames.unique(target, otherNames(d.id)))
    }
  }

  /** Gives the document [name], unless the user has already named it; the app won't change it again. */
  suspend fun nameIfAuto(id: String, name: String): ScanDocument? =
    edit(id, touch = false) { d ->
      if (d.autoNamed) d.copy(name = DocNames.unique(name, otherNames(d.id)), autoNamed = false) else null
    }

  suspend fun addPages(id: String, sources: List<Uri>, enhance: Boolean = false, crop: Boolean = false): ScanDocument? =
    withContext(Dispatchers.IO) {
      val dir = File(root, id)
      val originals = mutableMapOf<String, PageSource>()
      val added = sources.map { importPage(it, dir) }.map { page -> makePage(dir, page, crop, enhance, originals) }
      val result = edit(id) { it.copy(pages = it.pages + added, originals = it.originals + originals) }
      if (result == null) (added + originals.values.map { it.photo }).forEach { File(dir, it).delete() } else sources.forEach(::discardScannerCopy)
      result
    }

  /**
   * Cleans [page] up again from its untouched photo with [options], or gives it back the photo's
   * own colours when [options] is null. How it was cut and straightened stays.
   */
  suspend fun restorePage(id: String, page: String, options: PageEnhancer.Options?): ScanDocument? =
    remakePage(id, page) { it.copy(look = options) }

  /** Cuts [page] out of its untouched photo again along [outline]; null brings back the whole photo. */
  suspend fun cropPage(id: String, page: String, outline: PageOutline?): ScanDocument? =
    remakePage(id, page) { it.copy(outline = outline, straighten = outline != null) }

  /**
   * Makes [page] again from its untouched photo. A page nothing had been done to becomes its own
   * "original"; one that nothing is to be done to any more is the photo again. The page's text
   * is dropped, to be read again from the new image.
   */
  private suspend fun remakePage(id: String, page: String, change: (PageSource) -> PageSource): ScanDocument? =
    withContext(Dispatchers.IO) {
      val doc = get(id) ?: return@withContext null
      if (page !in doc.pages) return@withContext null
      val dir = File(root, id)
      val old = doc.source(page)
      val source = change(old)
      if (source == old) return@withContext doc
      val name = if (source.untouched) source.photo else newPageName()
      if (!source.untouched) {
        val photo = Images.decodeSampled(File(dir, source.photo), MAX_SIDE) ?: return@withContext null
        val made = PageMaker.make(photo, source, MAX_SIDE)
        writePage(File(dir, name), made)
        made.recycle()
        photo.recycle()
      }
      val updated =
        edit(id) { d ->
          val index = d.pages.indexOf(page)
          if (index < 0 || d.source(page) != old) return@edit null
          d.copy(
            pages = d.pages.toMutableList().apply { set(index, name) },
            pageText = d.pageText - page,
            originals = (d.originals - page).let { if (source.untouched) it else it + (name to source) },
          )
        }
      when {
        updated == null -> if (!source.untouched) File(dir, name).delete()
        // What the page was is replaced; if it was the photo itself, that is now the original.
        page != source.photo -> File(dir, page).delete()
      }
      updated
    }

  /**
   * The photo behind [page] at about [maxSide] pixels. With [asSheet], what the page would be if
   * it weren't cleaned up: cut out and straight, in the photo's own colours.
   */
  suspend fun photo(id: String, page: String, maxSide: Int, asSheet: Boolean = false): Bitmap? =
    withContext(Dispatchers.IO) {
      val doc = get(id) ?: return@withContext null
      val source = doc.source(page)
      val file = doc.pageFile(source.photo)
      if (!asSheet || source.outline == null && !source.straighten) return@withContext Images.decodeSampled(file, maxSide)
      // A small sheet in a big photo needs all of the photo's detail.
      val photo = Images.decodeSampled(file, if (source.outline == null) maxSide else MAX_SIDE) ?: return@withContext null
      PageMaker.sheet(photo, source, maxSide).also { if (it !== photo) photo.recycle() }
    }

  /** The photo of one side of an ID card at about [maxSide] pixels. */
  suspend fun cardPhoto(id: String, back: Boolean, maxSide: Int): Bitmap? =
    withContext(Dispatchers.IO) {
      val doc = get(id) ?: return@withContext null
      val card = doc.activeIdCard ?: return@withContext null
      (if (back) card.back else card.front)?.let { Images.decodeSampled(doc.pageFile(it), maxSide) }
    }

  suspend fun rename(id: String, name: String): ScanDocument? {
    val clean = name.trim()
    if (clean.isEmpty()) return get(id)
    return edit(id) { it.copy(name = clean, autoNamed = false) }
  }

  suspend fun delete(id: String) =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        File(root, id).deleteRecursively()
        File(shareRoot, id).deleteRecursively()
        Vault.forget(File(root, id))
        _opened.update { it - id }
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
    val updated = edit(id) { it.copy(pages = it.pages - page, pageText = it.pageText - page, originals = it.originals - page) }
    withContext(Dispatchers.IO) {
      File(File(root, id), page).delete()
      current.originalFile(page)?.delete()
    }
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
      // The untouched photo turns with the page, so it can still be put back.
      val original =
        get(id)?.originals?.get(page)?.let { old ->
          val photo = Images.decodeSampled(File(dir, old.photo), MAX_SIDE) ?: return@let null
          val name = newPageName()
          writePage(File(dir, name), Images.rotate(photo, 90f))
          old.copy(photo = name, outline = old.outline?.turned())
        }
      replacePage(id, page, original) { out -> rotated.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
        .also { if (it == null && original != null) File(dir, original.photo).delete() }
    }

  /** Saves recognised text for pages that still exist. */
  suspend fun setPageText(id: String, texts: Map<String, String>): ScanDocument? =
    edit(id, touch = false) { doc -> doc.copy(pageText = doc.pageText + texts.filterKeys { it in doc.pages }) }

  /** Writes the document as a PDF into [out]. */
  suspend fun writePdf(doc: ScanDocument, paper: PaperSize, out: OutputStream) =
    withContext(Dispatchers.IO) { writePdfPages(doc, paper, doc.pages.map { Vault.read(doc.pageFile(it)) }.asSequence(), out) }

  /**
   * Builds a shareable PDF in the cache, named after the document. With a [size] limit the
   * pages are re-encoded, best quality first, until the whole file fits; if even the smallest
   * readable step is too big, that step is used and [Export.fits] is false.
   */
  suspend fun exportPdf(doc: ScanDocument, paper: PaperSize, size: ExportSize = ExportSize.ORIGINAL): Export =
    withContext(Dispatchers.IO) {
      val file = File(shareDir(doc.id), safeFileName(doc.name) + ".pdf")
      val limit = size.limitBytes
      if (limit == null || doc.size <= limit) {
        file.outputStream().buffered().use { writePdf(doc, paper, it) }
        val bytes = file.length()
        if (limit == null || bytes <= limit) return@withContext Export(file, bytes, fits = true)
      }
      val pages = smallestFitting(doc, limit!!)
      file.outputStream().buffered().use { writePdfPages(doc, paper, pages.asSequence(), it) }
      Export(file, file.length(), fits = file.length() <= limit)
    }

  /** Writes the text read from the pages as a Word document, one scan page per Word page. */
  suspend fun exportDocx(doc: ScanDocument, paper: PaperSize): File =
    withContext(Dispatchers.IO) {
      val file = File(shareDir(doc.id), safeFileName(doc.name) + ".docx")
      val size = if (paper == PaperSize.A4) DocxWriter.PageSize.A4 else DocxWriter.PageSize.LETTER
      file.outputStream().buffered().use { out -> DocxWriter.write(out, doc.name, doc.pages.map { doc.pageText[it].orEmpty() }, size) }
      file
    }

  /** A file made from the document (a workbook, say) in the cache, named after it, ready to share. */
  suspend fun exportFile(doc: ScanDocument, extension: String, write: (OutputStream) -> Unit): File =
    withContext(Dispatchers.IO) {
      File(shareDir(doc.id), safeFileName(doc.name) + "." + extension).also { file -> file.outputStream().buffered().use(write) }
    }

  /** Copies the pages into the cache with readable names, ready to share as pictures. */
  suspend fun exportImages(doc: ScanDocument): List<File> =
    withContext(Dispatchers.IO) {
      val dir = shareDir(doc.id)
      val base = safeFileName(doc.name)
      doc.pages.mapIndexed { i, page ->
        val target = if (doc.pages.size == 1) File(dir, "$base.jpg") else File(dir, "$base-${i + 1}.jpg")
        target.also { it.writeBytes(Vault.read(doc.pageFile(page))) }
      }
    }

  /** A file that isn't made from one document, in the cache, called [name] and ready to share. */
  suspend fun exportFile(name: String, extension: String, write: (OutputStream) -> Unit): File =
    withContext(Dispatchers.IO) {
      File(shareDir(LOOSE), safeFileName(name) + "." + extension).also { file -> file.outputStream().buffered().use(write) }
    }

  // --- copies ----------------------------------------------------------------------------

  /** How much room everything kept for [doc] takes, its untouched photos included. */
  fun bytes(doc: ScanDocument): Long =
    // One that is closed doesn't say what it is made of.
    if (doc.locked) doc.dir.listFiles().orEmpty().sumOf { it.length() } else files(doc).sumOf { File(doc.dir, it).length() }

  /** Whether this phone can read [doc]: one that was protected on another phone may have come along without its key. */
  suspend fun canOpen(doc: ScanDocument): Boolean = !doc.protected || withContext(Dispatchers.IO) { Vault.canOpen(doc.dir) }

  /**
   * Hands every file of document [id] to [take], its description last, as they are when not
   * encrypted. Nothing can change the document meanwhile. A document deleted in the meantime has
   * no files.
   */
  suspend fun eachFile(id: String, take: (name: String, bytes: ByteArray) -> Unit) =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val dir = File(root, id)
        val doc = readMeta(dir) ?: return@withLock
        for (name in files(doc)) File(dir, name).takeIf(File::exists)?.let { take(name, Vault.read(it)) }
        take(META, describe(doc).toString().toByteArray())
      }
    }

  /**
   * Takes in the document in folder [from], which has its id as its name: one that isn't here, or
   * a newer state of one that is. False if there is nothing to take in or it can't be read. One
   * that was protected is encrypted again before it takes its place, with a key of this phone.
   */
  suspend fun restore(from: File): Boolean =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val doc = readMeta(from) ?: return@withLock false
        // What it says comes from outside the app: it may only name its own files.
        if (doc.id != from.name || !files(doc).all { CopyFile.isSafeName(it) && it != Vault.KEY }) return@withLock false
        File(from, Vault.KEY).delete()
        val target = File(root, doc.id)
        val here = readMeta(target, open = false)
        if (here != null && here.updatedAt >= doc.updatedAt && Vault.canOpen(target)) return@withLock false
        root.mkdirs()
        if (doc.protected) {
          try {
            seal(doc)
          } catch (e: Exception) {
            // A phone that can't encrypt it still gets it back.
            unseal(from)
            writeMeta(doc.copy(protected = false))
          }
        }
        val old = File(from.path + ".old")
        if (target.exists() && !target.renameTo(old)) throw IOException("Couldn't replace ${doc.id}")
        if (!from.renameTo(target)) {
          old.renameTo(target)
          throw IOException("Couldn't bring back ${doc.id}")
        }
        old.deleteRecursively()
        Vault.forget(from)
        Vault.forget(target)
        readMeta(target)?.let(::publish) != null
      }
    }

  /** The names of everything [doc] is made of but its description. */
  private fun files(doc: ScanDocument): List<String> =
    (doc.pages + doc.originals.values.map { it.photo } + listOfNotNull(doc.idCard?.sheet, doc.idCard?.front, doc.idCard?.back)).distinct()

  // --- protected documents ------------------------------------------------------------------

  /**
   * Encrypts document [id] and everything kept for it. Only once all of it is does it say to be
   * protected; if anything goes wrong on the way, it stays as it was. It is left open.
   */
  suspend fun protect(id: String): ScanDocument? =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val doc = readMeta(File(root, id)) ?: return@withLock null
        if (doc.protected) return@withLock doc
        try {
          seal(doc.copy(protected = true, updatedAt = System.currentTimeMillis()))
        } catch (e: Exception) {
          runCatching { unseal(doc.dir) }
          throw e
        }
        // What was handed to other apps lay in plain sight in the cache.
        File(shareRoot, id).deleteRecursively()
        _opened.update { it + id }
        readMeta(doc.dir)?.also(::publish)
      }
    }

  /** Takes the protection off document [id]. Its owner has to have opened it. */
  suspend fun unprotect(id: String): ScanDocument? =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val doc = readMeta(File(root, id)) ?: return@withLock null
        if (!doc.protected) return@withLock doc
        // Said first: cut short after this, the rest is done when the app opens again.
        writeMeta(doc.copy(protected = false, askedToProtect = true, updatedAt = System.currentTimeMillis()))
        unseal(doc.dir)
        _opened.update { it - id }
        readMeta(doc.dir)?.also(::publish)
      }
    }

  /** Opens protected document [id] for its owner. False if this phone doesn't have its key. */
  suspend fun open(id: String): Boolean =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val doc = runCatching { readMeta(File(root, id)) }.getOrNull() ?: return@withLock false
        if (doc.protected) _opened.update { it + id }
        publish(doc)
        true
      }
    }

  /**
   * Closes every protected document but [except], and gives back those it closed. It is done at
   * once, whatever else is going on: the next thing on the screen no longer shows them.
   */
  fun close(except: Set<String>): List<ScanDocument> {
    val closing = _opened.value - except
    if (closing.isEmpty()) return emptyList()
    _opened.update { it - closing }
    _documents.update { list -> list?.map { if (it.id in closing) it.asLocked() else it } }
    return closing.mapNotNull(::get).onEach { Vault.forget(it.dir) }
  }

  /** Deletes what was handed to other apps from the protected documents, once they have had time to take it. */
  suspend fun discardShared() =
    withContext(Dispatchers.IO) { _documents.value.orEmpty().filter { it.protected }.forEach { discardShared(it.id) } }

  /** Remembers that the person doesn't want document [id] protected, not to ask again. */
  suspend fun declineProtection(id: String): ScanDocument? = edit(id, touch = false) { it.copy(askedToProtect = true) }

  /** Encrypts what is in the folder of [doc], which says to be protected. The description goes last. */
  private fun seal(doc: ScanDocument) {
    Vault.alone {
      Vault.makeKey(doc.dir)
      contentsOf(doc.dir).forEach(Vault::sealInPlace)
    }
    writeMeta(doc)
  }

  private fun unseal(dir: File) = Vault.alone {
    if (!Vault.hasKey(dir)) return@alone
    contentsOf(dir).forEach(Vault::unsealInPlace)
    File(dir, Vault.KEY).delete()
    Vault.forget(dir)
  }

  /** The pages and photos in [dir], whatever they belong to. What was being written and never was whole goes. */
  private fun contentsOf(dir: File): List<File> {
    val (parts, files) = dir.listFiles().orEmpty().filter { it.name != META && it.name != Vault.KEY }.partition { it.name.endsWith(Vault.PART) }
    parts.forEach(File::delete)
    return files
  }

  private fun discardShared(id: String) {
    val shared = File(shareRoot, id)
    if (System.currentTimeMillis() - shared.lastModified() > SHARED_FOR) shared.deleteRecursively()
  }

  // --- internals -------------------------------------------------------------------------

  /** ID card pages are always printed true to size, on the paper they were laid out for. */
  private fun paperFor(doc: ScanDocument, paper: PaperSize): PaperSize =
    doc.activeIdCard?.let { if (it.a4) PaperSize.A4 else PaperSize.LETTER } ?: paper

  private fun writePdfPages(doc: ScanDocument, paper: PaperSize, pages: Sequence<ByteArray>, out: OutputStream) {
    val writer = PdfWriter(out, paperFor(doc, paper))
    for (bytes in pages) writer.addJpegPage(bytes, JpegInfo.parse(bytes) ?: throw IOException("A page is not a JPEG"))
    writer.finish(doc.name)
  }

  /** Searches [PageCompressor.STEPS] for the best-looking step whose PDF fits in [limit]. */
  private fun smallestFitting(doc: ScanDocument, limit: Long): List<ByteArray> {
    val steps = PageCompressor.STEPS
    fun encodeAt(i: Int) = doc.pages.map { PageCompressor.encode(doc.pageFile(it), steps[i]) }
    fun fits(pages: List<ByteArray>) = PageCompressor.pdfSize(pages.sumOf { it.size.toLong() }, pages.size) <= limit
    var best: List<ByteArray>? = null
    var smallest: List<ByteArray>? = null
    var lo = 0
    var hi = steps.lastIndex
    while (lo <= hi) {
      val mid = (lo + hi) / 2
      val pages = encodeAt(mid)
      if (mid == steps.lastIndex) smallest = pages
      if (fits(pages)) {
        best = pages
        hi = mid - 1
      } else {
        lo = mid + 1
      }
    }
    return best ?: smallest ?: encodeAt(steps.lastIndex)
  }

  private fun shareDir(id: String): File =
    File(shareRoot, id).apply {
      deleteRecursively()
      mkdirs()
    }

  private fun otherNames(id: String): List<String> = _documents.value.orEmpty().filter { it.id != id }.map { it.name }

  /** Writes a new document's meta, giving an app-chosen name a suffix if it is taken. */
  private suspend fun save(doc: ScanDocument): ScanDocument =
    mutex.withLock {
      val named = if (doc.autoNamed) doc.copy(name = DocNames.unique(doc.name, otherNames(doc.id))) else doc
      writeMeta(named)
      withSize(named).also(::publish)
    }

  /**
   * Replaces [page] with a newly written image, keeping its place and (with [keepText]) its
   * text. The page's untouched photo is replaced by [original], or dropped: once a signature
   * is drawn on a page, going back to the photo would lose it.
   */
  private suspend fun replacePage(
    id: String,
    page: String,
    original: PageSource? = null,
    keepText: Boolean = true,
    write: (OutputStream) -> Unit,
  ): ScanDocument? {
    val dir = File(root, id)
    val newName = newPageName()
    Vault.write(File(dir, newName), write)
    var oldOriginal: PageSource? = null
    val updated =
      edit(id) { doc ->
        val index = doc.pages.indexOf(page)
        if (index < 0) return@edit null
        val text = doc.pageText[page].takeIf { keepText }
        oldOriginal = doc.originals[page]
        doc.copy(
          pages = doc.pages.toMutableList().apply { set(index, newName) },
          pageText = (doc.pageText - page).let { if (text != null) it + (newName to text) else it },
          originals = (doc.originals - page).let { if (original != null) it + (newName to original) else it },
        )
      }
    if (updated == null) {
      File(dir, newName).delete()
    } else {
      File(dir, page).delete()
      oldOriginal?.takeIf { it.photo != original?.photo }?.let { File(dir, it.photo).delete() }
    }
    return updated
  }

  /** Cuts out, straightens and cleans up [page] as asked, if that suits it; returns the page to keep. */
  private fun makePage(dir: File, page: String, crop: Boolean, enhance: Boolean, originals: MutableMap<String, PageSource>): String {
    if (!crop && !enhance) return page
    val photo = Images.decodeSampled(File(dir, page), MAX_SIDE) ?: return page
    val (made, source) =
      try {
        PageMaker.auto(photo, page, crop, enhance, MAX_SIDE)
      } catch (e: OutOfMemoryError) {
        // A huge photo on a small phone: keep it as it is rather than fail the scan.
        null
      } ?: return page.also { photo.recycle() }
    val name = newPageName()
    writePage(File(dir, name), made)
    made.recycle()
    photo.recycle()
    originals[name] = source
    return name
  }

  private fun writePage(file: File, page: Bitmap) {
    Vault.write(file) { out -> page.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
  }

  /** Where the card is in the photo of a page: where that was cut, unless it was cut in some other shape. */
  private fun cardOutline(dir: File, page: PageSource): PageOutline? {
    val outline = page.outline ?: return null
    val photo = Images.decodeSampled(File(dir, page.photo), ID_SIDE) ?: return null
    val fits = outline.looksLikeCard(photo.width, photo.height)
    photo.recycle()
    return if (fits) outline else findCard(dir, page.photo)
  }

  /** The outline of the card in a photo, if what is found there has the shape of one. */
  private fun findCard(dir: File, photo: String): PageOutline? {
    val bitmap = Images.decodeSampled(File(dir, photo), ID_SIDE) ?: return null
    val outline = PageFinder.find(bitmap)?.takeIf { it.looksLikeCard(bitmap.width, bitmap.height) }
    bitmap.recycle()
    return outline
  }

  /** Lays out an ID card's sides on a page image and returns the page's file name. */
  private fun composeSheet(dir: File, card: IdCard): String {
    fun side(photo: String, outline: PageOutline?): Bitmap {
      val whole = Images.decodeSampled(File(dir, photo), if (outline == null) ID_SIDE else MAX_SIDE) ?: throw IOException("Can't read the card")
      return if (outline == null) whole else PageCutter.cut(whole, outline, ID_SIDE).also { whole.recycle() }
    }
    val front = side(card.front, card.frontOutline)
    val back = card.back?.let { side(it, card.backOutline) }
    val date = SimpleDateFormat(if (AppLanguage.country == "US") "MM/dd/yyyy" else "dd/MM/yyyy", Locale.ROOT).format(Date())
    val sheet = IdCardSheet.compose(front, back, card.a4, card.watermark, date, card.format)
    val name = newPageName()
    writePage(File(dir, name), sheet)
    sheet.recycle()
    return name
  }

  /** Fills in [ScanDocument.size]: the page images plus what the PDF adds around them. */
  private fun withSize(doc: ScanDocument): ScanDocument =
    doc.copy(size = PageCompressor.pdfSize(doc.pages.sumOf { File(doc.dir, it).length() }, doc.pages.size))

  private suspend fun edit(id: String, touch: Boolean = true, change: (ScanDocument) -> ScanDocument?): ScanDocument? =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val current = readMeta(File(root, id)) ?: return@withLock null
        val changed = change(current) ?: return@withLock null
        val updated = withSize(if (touch) changed.copy(updatedAt = System.currentTimeMillis()) else changed)
        writeMeta(updated)
        publish(updated)
        updated
      }
    }

  private fun publish(doc: ScanDocument) {
    _documents.update { list ->
      // Asked in here: if it is closed meanwhile, this runs again.
      val shown = if (doc.protected && doc.id !in _opened.value) doc.asLocked() else doc
      ((list ?: emptyList()).filterNot { it.id == doc.id } + shown).sortedByDescending { it.createdAt }
    }
  }

  /**
   * Copies one scanned page into [dir]. JPEGs that are already upright are kept
   * byte-for-byte; anything else is decoded, turned upright and saved as a JPEG.
   */
  private fun importPage(source: Uri, dir: File, prefix: String = "p"): String {
    val bytes =
      context.contentResolver.openInputStream(source)?.use { it.readBytes() }
        ?: throw IOException("Can't read $source")
    val name = newPageName(prefix)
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
      Vault.write(target, bytes)
    } else {
      val decoded = Images.decodeSampled(bytes, MAX_SIDE) ?: throw IOException("Unsupported image")
      val fixed = Images.normalize(decoded, MAX_SIDE, orientation)
      Vault.write(target) { out -> fixed.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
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

  private fun newPageName(prefix: String = "p") = "$prefix-${UUID.randomUUID()}.jpg"

  /**
   * The document in [dir]. What a protected one says is itself encrypted: with [open] it is read
   * too, and it fails with [LostKeyException] if it can't be; without, the document is locked.
   */
  private fun readMeta(dir: File, open: Boolean = true): ScanDocument? {
    val file = File(dir, META)
    if (!file.exists()) return null
    val outside = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
    val sealed = outside.optString(SEALED).takeIf(String::isNotEmpty) ?: return readMeta(dir, outside)
    if (open) return readMeta(dir, JSONObject(Vault.open(dir, Base64.decode(sealed, Base64.NO_WRAP)).decodeToString()))
    return readMeta(dir, outside)?.copy(locked = true, kind = runCatching { DocKind.valueOf(outside.getString("kind")) }.getOrNull())
  }

  private fun readMeta(dir: File, json: JSONObject): ScanDocument? =
    runCatching {
        val pages = json.getJSONArray("pages").let { arr -> List(arr.length()) { arr.getString(it) } }
        val texts = json.optJSONObject("text")
        val pageText = buildMap { if (texts != null) for (key in texts.keys()) put(key, texts.getString(key)) }
        val card =
          json.optJSONObject("idCard")?.let {
            IdCard(
              front = it.getString("front"),
              back = it.optString("back").takeIf(String::isNotEmpty),
              sheet = it.getString("sheet"),
              watermark = it.optString("watermark").takeIf(String::isNotEmpty),
              a4 = it.optBoolean("a4"),
              format = runCatching { CardFormat.valueOf(it.optString("format")) }.getOrDefault(CardFormat.CARD),
              frontOutline = it.optJSONObject("frontOutline")?.let(::readOutline),
              backOutline = it.optJSONObject("backOutline")?.let(::readOutline),
            )
          }
        val kept = pages.filter { File(dir, it).exists() }
        val originals =
          json.optJSONObject("originals")?.let { o ->
            buildMap {
              for (key in o.keys()) {
                val source = readSource(o.get(key))
                if (key in kept && File(dir, source.photo).exists()) put(key, source)
              }
            }
          } ?: emptyMap()
        ScanDocument(
          id = json.getString("id"),
          name = json.getString("name"),
          createdAt = json.getLong("createdAt"),
          updatedAt = json.optLong("updatedAt", json.getLong("createdAt")),
          pages = kept,
          pageText = pageText,
          dir = dir,
          autoNamed = json.optBoolean("autoNamed"),
          idCard = card,
          originals = originals,
          protected = json.optBoolean("protected"),
          askedToProtect = json.optBoolean("askedToProtect"),
        )
      }
      .getOrNull()
      ?.takeIf { it.pages.isNotEmpty() }
      ?.let(::withSize)

  private fun writeMeta(doc: ScanDocument) {
    val all = describe(doc)
    val json =
      if (!doc.protected) all
      else
        JSONObject()
          .put("v", 2)
          .put("id", doc.id)
          .put("name", doc.name)
          .put("createdAt", doc.createdAt)
          .put("updatedAt", doc.updatedAt)
          .put("pages", JSONArray(doc.pages))
          .put("protected", true)
          .put("kind", DocKind.of(doc).name)
          .put(SEALED, Base64.encodeToString(Vault.seal(doc.dir, all.toString().toByteArray()), Base64.NO_WRAP))
    doc.dir.mkdirs()
    val tmp = File(doc.dir, META + Vault.PART)
    tmp.writeText(json.toString())
    if (!tmp.renameTo(File(doc.dir, META))) throw IOException("Couldn't save ${doc.id}")
  }

  /** Everything there is to say about [doc], for its description. */
  private fun describe(doc: ScanDocument): JSONObject {
    val json =
      JSONObject()
        .put("v", 1)
        .put("id", doc.id)
        .put("name", doc.name)
        .put("createdAt", doc.createdAt)
        .put("updatedAt", doc.updatedAt)
        .put("pages", JSONArray(doc.pages))
        .put("text", JSONObject().apply { doc.pageText.forEach { (k, v) -> put(k, v) } })
        .put("autoNamed", doc.autoNamed)
        .put("protected", doc.protected)
        .put("askedToProtect", doc.askedToProtect)
        .put("originals", JSONObject().apply { doc.originals.forEach { (k, v) -> put(k, writeSource(v)) } })
    doc.idCard?.let { card ->
      json.put(
        "idCard",
        JSONObject()
          .put("front", card.front)
          .put("back", card.back ?: "")
          .put("sheet", card.sheet)
          .put("watermark", card.watermark ?: "")
          .put("a4", card.a4)
          .put("format", card.format.name)
          .put("frontOutline", card.frontOutline?.let(::writeOutline))
          .put("backOutline", card.backOutline?.let(::writeOutline)),
      )
    }
    return json
  }

  /** Until 1.3 only the photo's name was written, and every page with one had been cleaned up. */
  private fun readSource(json: Any): PageSource {
    if (json !is JSONObject) return PageSource(json.toString(), look = PageEnhancer.Options())
    val look =
      json.optString("look").takeIf(String::isNotEmpty)?.let {
        PageEnhancer.Options(PageEnhancer.Look.valueOf(it), PageEnhancer.Strength.valueOf(json.getString("strength")))
      }
    return PageSource(json.getString("photo"), json.optJSONObject("outline")?.let(::readOutline), json.optBoolean("straighten"), look)
  }

  private fun writeSource(source: PageSource) =
    JSONObject()
      .put("photo", source.photo)
      .put("outline", source.outline?.let(::writeOutline))
      .put("straighten", source.straighten)
      .put("look", source.look?.look?.name)
      .put("strength", source.look?.strength?.name)

  private fun readOutline(json: JSONObject): PageOutline {
    fun numbers(key: String) = json.getJSONArray(key).let { a -> FloatArray(a.length()) { a.getDouble(it).toFloat() } }
    return PageOutline(numbers("corners"), numbers("bends"))
  }

  private fun writeOutline(outline: PageOutline): JSONObject {
    fun numbers(of: FloatArray) = JSONArray().apply { of.forEach { put(it.toDouble()) } }
    return JSONObject().put("corners", numbers(outline.corners)).put("bends", numbers(outline.bends))
  }

  companion object {
    /** The description of a document, in its folder. */
    internal const val META = "meta.json"
    /** Where the description of a protected document keeps the rest of it, encrypted. */
    private const val SEALED = "sealed"
    /** How long what is shared from a protected document stays in the cache. */
    const val SHARED_FOR = 60 * 60_000L
    /** Where files that belong to no document are left to be shared. */
    private const val LOOSE = "other"
    private const val MAX_SIDE = 4000
    private const val JPEG_QUALITY = 90
    /** Plenty for a card printed at 300 dpi (about 1000 px across). */
    private const val ID_SIDE = 2000
  }
}
