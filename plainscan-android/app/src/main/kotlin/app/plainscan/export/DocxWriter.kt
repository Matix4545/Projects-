package app.plainscan.export

import app.plainscan.data.AppLanguage
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Helpers for writing Office files, which are zipped XML. */
internal object OfficeFiles {
  /** Escapes text for XML and drops characters XML can't hold (most control characters). */
  fun xml(text: String): String {
    val sb = StringBuilder(text.length + 16)
    for (ch in text) {
      when {
        ch == '&' -> sb.append("&amp;")
        ch == '<' -> sb.append("&lt;")
        ch == '>' -> sb.append("&gt;")
        ch == '"' -> sb.append("&quot;")
        ch == '\t' || ch == '\n' || ch == '\r' -> sb.append(ch)
        ch < ' ' || ch == '￾' || ch == '￿' -> {}
        else -> sb.append(ch)
      }
    }
    return sb.toString()
  }

  fun zip(out: OutputStream, files: List<Pair<String, String>>) {
    val zip = ZipOutputStream(out)
    for ((name, content) in files) {
      zip.putNextEntry(ZipEntry(name))
      zip.write(content.toByteArray(Charsets.UTF_8))
      zip.closeEntry()
    }
    zip.finish()
    zip.flush()
  }

  const val XML_HEADER = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"

  fun coreProperties(title: String): String =
    XML_HEADER +
      "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" " +
      "xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>${xml(title)}</dc:title><dc:creator>EscaneaYA</dc:creator>" +
      "</cp:coreProperties>"
}

/**
 * Writes a Word document (.docx) holding the text read from each page: one paragraph per
 * block of text, line breaks kept, and each page of the scan starting a new page.
 */
object DocxWriter {
  enum class PageSize(val widthTwips: Int, val heightTwips: Int) {
    A4(11906, 16838),
    LETTER(12240, 15840),
  }

  /** [pages] holds each page's text; paragraphs are separated by blank lines. */
  fun write(out: OutputStream, title: String, pages: List<String>, pageSize: PageSize = PageSize.A4) {
    val body = StringBuilder()
    var firstPage = true
    for (page in pages) {
      val paragraphs = page.split(Regex("\\n[ \\t]*\\n")).map { it.trim('\n', '\r') }.filter { it.isNotBlank() }
      if (paragraphs.isEmpty()) continue
      paragraphs.forEachIndexed { i, paragraph ->
        body.append("<w:p>")
        if (i == 0 && !firstPage) body.append("<w:pPr><w:pageBreakBefore/></w:pPr>")
        body.append("<w:r>")
        paragraph.lines().forEachIndexed { j, line ->
          if (j > 0) body.append("<w:br/>")
          body.append("<w:t xml:space=\"preserve\">").append(OfficeFiles.xml(line.replace('\t', ' ').trimEnd('\r'))).append("</w:t>")
        }
        body.append("</w:r></w:p>")
      }
      firstPage = false
    }
    if (firstPage) body.append("<w:p/>")

    val document =
      OfficeFiles.XML_HEADER +
        "<w:document xmlns:w=\"$W\"><w:body>$body" +
        "<w:sectPr><w:pgSz w:w=\"${pageSize.widthTwips}\" w:h=\"${pageSize.heightTwips}\"/>" +
        "<w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/>" +
        "</w:sectPr></w:body></w:document>"

    OfficeFiles.zip(
      out,
      listOf(
        "[Content_Types].xml" to
          OfficeFiles.XML_HEADER +
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
            "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
            "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>" +
            "</Types>",
        "_rels/.rels" to
          OfficeFiles.XML_HEADER +
            "<Relationships xmlns=\"$REL\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
            "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>" +
            "</Relationships>",
        "word/_rels/document.xml.rels" to
          OfficeFiles.XML_HEADER +
            "<Relationships xmlns=\"$REL\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>" +
            "</Relationships>",
        "word/document.xml" to document,
        "word/styles.xml" to
          OfficeFiles.XML_HEADER +
            "<w:styles xmlns:w=\"$W\"><w:docDefaults><w:rPrDefault><w:rPr>" +
            "<w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:eastAsia=\"Calibri\" w:cs=\"Calibri\"/><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/><w:lang w:val=\"${AppLanguage.current.tagIn(AppLanguage.country)}\"/>" +
            "</w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"160\" w:line=\"264\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault>" +
            "</w:docDefaults><w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
            "</w:styles>",
        "docProps/core.xml" to OfficeFiles.coreProperties(title),
      ),
    )
  }

  private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
  private const val REL = "http://schemas.openxmlformats.org/package/2006/relationships"
}
