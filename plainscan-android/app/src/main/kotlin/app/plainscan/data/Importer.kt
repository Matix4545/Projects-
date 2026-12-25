package app.plainscan.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The PDF is protected with a password, so its pages can't be drawn. */
class LockedPdfException : IOException("The PDF has a password")

/** Draws the pages of a PDF. The real one is Android's; tests use a fake. */
interface PdfPages : Closeable {
  val count: Int

  /** Page [index]'s width and height in points (1/72 inch). */
  fun size(index: Int): Pair<Int, Int>

  /** Draws page [index] on [target], [scale] times its size in points. */
  fun draw(index: Int, target: Bitmap, scale: Float)
}

private class AndroidPdfPages(private val renderer: PdfRenderer) : PdfPages {
  override val count: Int
    get() = renderer.pageCount

  override fun size(index: Int) = renderer.openPage(index).use { it.width to it.height }

  override fun draw(index: Int, target: Bitmap, scale: Float) =
    renderer.openPage(index).use {
      it.render(target, null, Matrix().apply { setScale(scale, scale) }, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
    }

  override fun close() = renderer.close()

  companion object {
    fun open(file: File): PdfPages {
      val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
      return try {
        // From here on the renderer closes the file.
        AndroidPdfPages(PdfRenderer(descriptor))
      } catch (e: SecurityException) {
        descriptor.close()
        throw LockedPdfException()
      } catch (e: IOException) {
        descriptor.close()
        throw e
      }
    }
  }
}

/** Pages ready to become a document. */
data class Imported(
  val pages: List<Uri>,
  /** The first file's name without its extension, when it says something ("Contrato casa"). */
  val name: String?,
  /** Some of the pages came from a PDF, so they are clean already. */
  val fromPdf: Boolean,
)

/**
 * Turns files the user picked (PDFs and pictures, in any mix) into page images. PDF pages are
 * drawn by Android itself, on the phone, at about 230 dots per inch: enough to read small
 * print on a bank statement.
 */
class Importer(private val context: Context) {
  private var openPdf: (File) -> PdfPages = AndroidPdfPages::open

  /** Replaces what draws PDFs, for tests. */
  internal fun useRenderer(open: (File) -> PdfPages) {
    openPdf = open
  }

  suspend fun read(sources: List<Uri>): Imported =
    withContext(Dispatchers.IO) {
      val dir = File(context.cacheDir, "import/${UUID.randomUUID()}").apply { mkdirs() }
      try {
        var fromPdf = false
        val pages =
          sources.flatMap { source ->
            ensureActive()
            if (isPdf(source)) {
              fromPdf = true
              pdfPages(source, dir)
            } else {
              listOf(source)
            }
          }
        if (pages.isEmpty()) throw IOException("No pages")
        Imported(pages, sources.firstOrNull()?.let(::nameOf), fromPdf)
      } catch (e: Throwable) {
        dir.deleteRecursively()
        throw e
      }
    }

  private fun open(source: Uri) = context.contentResolver.openInputStream(source) ?: throw IOException("Can't read $source")

  /** Goes by the file's first bytes: some apps hand over PDFs without saying what they are. */
  private fun isPdf(source: Uri): Boolean {
    val start = ByteArray(1024)
    val read = open(source).use { it.read(start) }
    return read > 4 && String(start, 0, read, Charsets.ISO_8859_1).contains("%PDF-")
  }

  private suspend fun pdfPages(source: Uri, dir: File): List<Uri> {
    // PdfRenderer needs to jump around in the file, which a stream from another app can't do.
    val copy = File(dir, "${UUID.randomUUID()}.pdf")
    open(source).use { input -> copy.outputStream().use { input.copyTo(it) } }
    try {
      return openPdf(copy).use { pdf ->
        List(pdf.count) { i ->
          currentCoroutineContext().ensureActive()
          draw(pdf, i, File(dir, "${copy.nameWithoutExtension}-$i.jpg"))
        }
      }
    } finally {
      copy.delete()
    }
  }

  private fun draw(pdf: PdfPages, index: Int, target: File): Uri {
    val (width, height) = pdf.size(index)
    val scale = (LONG_SIDE / max(width, height)).coerceAtMost(MAX_SCALE)
    val bitmap =
      Bitmap.createBitmap(
        (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
      )
    try {
      Canvas(bitmap).drawColor(Color.WHITE)
      pdf.draw(index, bitmap, scale)
      target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    } finally {
      bitmap.recycle()
    }
    return Uri.fromFile(target)
  }

  private fun nameOf(source: Uri): String? =
    runCatching {
        context.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
          if (c.moveToFirst()) c.getString(0) else null
        } ?: source.lastPathSegment?.substringAfterLast('/')
      }
      .getOrNull()
      ?.substringBeforeLast('.')
      ?.trim()
      ?.take(60)
      ?.takeIf(::saysSomething)

  companion object {
    private val GENERIC =
      Regex("(?i)\\b(img|image|imagen|images|pic|photo|foto|doc|document|documento|scan|escaneo|scanned|screenshot|captura|file|archivo|pdf|jpg|jpeg|png|whatsapp|wa|pxl|download|descarga|copia|copy|de|del|at|am|pm)(?=\\b|\\d)")
    private val CODE = Regex("(?i)[0-9a-f]{8,}")

    /** Whether a file name was chosen by a person: not "DOC-20261203-WA0001" or "msf_1000". */
    internal fun saysSomething(name: String): Boolean {
      val words = name.replace('_', ' ').replace(CODE, " ").replace(GENERIC, " ")
      return Regex("\\p{L}{4,}").containsMatchIn(words)
    }

    private const val LONG_SIDE = 2600f
    /** Tiny pages (a till receipt saved as PDF) are not blown up without end. */
    private const val MAX_SCALE = 6f
  }
}
