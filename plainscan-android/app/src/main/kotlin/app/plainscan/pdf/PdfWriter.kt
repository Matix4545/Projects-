package app.plainscan.pdf

import java.io.OutputStream
import java.util.Locale

/**
 * Writes a PDF whose pages are JPEG images, embedding each JPEG byte-for-byte
 * (DCTDecode). Nothing is re-compressed, so pages keep the scanner's quality and the file
 * stays about as small as the images themselves.
 *
 * Usage: create, call [addJpegPage] once per page, then [finish]. Pages are streamed to
 * [out], so only one page is in memory at a time.
 */
class PdfWriter(out: OutputStream, private val paper: PaperSize = PaperSize.FIT) {
  private val out = CountingStream(out)
  private val offsets = HashMap<Int, Long>()
  private val pageObjects = ArrayList<Int>()
  private var nextObject = FIRST_FREE_OBJECT
  private var finished = false

  init {
    // The second line marks the file as binary for tools that sniff it.
    write("%PDF-1.4\n")
    this.out.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))
  }

  val pageCount: Int
    get() = pageObjects.size

  fun addJpegPage(jpeg: ByteArray, info: JpegInfo = requireNotNull(JpegInfo.parse(jpeg)) { "Not a supported JPEG" }) {
    check(!finished) { "Already finished" }
    val colorSpace =
      when (info.components) {
        1 -> "/DeviceGray"
        3 -> "/DeviceRGB"
        else -> throw IllegalArgumentException("Unsupported JPEG with ${info.components} components")
      }
    val layout = PageLayout.of(info.width, info.height, paper)

    val imageObj = nextObject++
    beginObject(imageObj)
    write(
      "<< /Type /XObject /Subtype /Image /Width ${info.width} /Height ${info.height} " +
        "/ColorSpace $colorSpace /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n"
    )
    out.write(jpeg)
    write("\nendstream\nendobj\n")

    val content =
      "q\n${num(layout.width)} 0 0 ${num(layout.height)} ${num(layout.x)} ${num(layout.y)} cm\n/Im0 Do\nQ\n"
    val contentBytes = content.toByteArray(Charsets.US_ASCII)
    val contentObj = nextObject++
    beginObject(contentObj)
    write("<< /Length ${contentBytes.size} >>\nstream\n")
    out.write(contentBytes)
    write("\nendstream\nendobj\n")

    val pageObj = nextObject++
    beginObject(pageObj)
    write(
      "<< /Type /Page /Parent $PAGES_OBJECT 0 R " +
        "/MediaBox [0 0 ${num(layout.pageWidth)} ${num(layout.pageHeight)}] " +
        "/Resources << /XObject << /Im0 $imageObj 0 R >> >> /Contents $contentObj 0 R >>\nendobj\n"
    )
    pageObjects += pageObj
  }

  /** Writes the page tree, document info and cross-reference table. Does not close the stream. */
  fun finish(title: String? = null) {
    check(!finished) { "Already finished" }
    check(pageObjects.isNotEmpty()) { "A PDF needs at least one page" }
    finished = true

    beginObject(PAGES_OBJECT)
    write("<< /Type /Pages /Kids [${pageObjects.joinToString(" ") { "$it 0 R" }}] /Count ${pageObjects.size} >>\nendobj\n")

    beginObject(CATALOG_OBJECT)
    write("<< /Type /Catalog /Pages $PAGES_OBJECT 0 R >>\nendobj\n")

    val infoObj = nextObject++
    beginObject(infoObj)
    val titleEntry = if (title.isNullOrBlank()) "" else "/Title ${textString(title)} "
    val producer = textString(APP_NAME)
    write("<< $titleEntry/Producer $producer /Creator $producer >>\nendobj\n")

    val xrefOffset = out.count
    write("xref\n0 $nextObject\n")
    write("0000000000 65535 f \n")
    for (obj in 1 until nextObject) {
      val offset = offsets[obj] ?: error("Object $obj was never written")
      write(String.format(Locale.US, "%010d 00000 n \n", offset))
    }
    write("trailer\n<< /Size $nextObject /Root $CATALOG_OBJECT 0 R /Info $infoObj 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
    out.flush()
  }

  private fun beginObject(number: Int) {
    offsets[number] = out.count
    write("$number 0 obj\n")
  }

  private fun write(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))

  private class CountingStream(private val target: OutputStream) : OutputStream() {
    var count = 0L

    override fun write(b: Int) {
      target.write(b)
      count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
      target.write(b, off, len)
      count += len
    }

    override fun flush() = target.flush()

    override fun close() = target.close()
  }

  companion object {
    private const val CATALOG_OBJECT = 1
    private const val PAGES_OBJECT = 2
    private const val FIRST_FREE_OBJECT = 3
    private const val APP_NAME = "Trámite Listo"

    /** Plain decimal with a dot, whatever the phone's language: PDF requires it. */
    internal fun num(v: Double): String {
      val s = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
      return if (s == "-0") "0" else s
    }

    /** A PDF text string in UTF-16BE with a byte order mark, so any language survives. */
    internal fun textString(s: String): String {
      val sb = StringBuilder("<FEFF")
      for (ch in s) sb.append(String.format(Locale.US, "%04X", ch.code))
      return sb.append('>').toString()
    }
  }
}
