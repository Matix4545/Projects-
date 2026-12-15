package app.plainscan.data

import java.io.File

/**
 * A scanned document: an ordered list of JPEG pages kept in [dir], plus any text read
 * from them. [pageText] is keyed by page file name, so a page that is rotated or
 * replaced simply has no text until it is read again.
 */
data class ScanDocument(
  val id: String,
  val name: String,
  val createdAt: Long,
  val updatedAt: Long,
  val pages: List<String>,
  val pageText: Map<String, String> = emptyMap(),
  val dir: File,
) {
  val pageCount: Int
    get() = pages.size

  fun pageFile(page: String): File = File(dir, page)

  val firstPage: File?
    get() = pages.firstOrNull()?.let(::pageFile)

  /** Pages whose text has not been read yet. */
  val pagesWithoutText: List<String>
    get() = pages.filter { it !in pageText }

  /** All recognised text, page by page. */
  val fullText: String
    get() = pages.mapNotNull { pageText[it]?.trim()?.takeIf(String::isNotEmpty) }.joinToString("\n\n")

  fun matches(query: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    return name.contains(q, ignoreCase = true) || pageText.values.any { it.contains(q, ignoreCase = true) }
  }

  /** A short piece of the page text around [query], or null when only the name matches. */
  fun snippet(query: String, radius: Int = 40): String? {
    val q = query.trim()
    if (q.isEmpty() || name.contains(q, ignoreCase = true)) return null
    for (page in pages) {
      val text = pageText[page] ?: continue
      val at = text.indexOf(q, ignoreCase = true)
      if (at < 0) continue
      val start = (at - radius).coerceAtLeast(0)
      val end = (at + q.length + radius).coerceAtMost(text.length)
      val body = text.substring(start, end).replace(Regex("\\s+"), " ").trim()
      return (if (start > 0) "…" else "") + body + (if (end < text.length) "…" else "")
    }
    return null
  }
}

/** Turns a document name into something every file system and chat app accepts. */
fun safeFileName(name: String, fallback: String = "Scan"): String {
  val cleaned =
    name
      .replace(':', '.')
      .replace(Regex("[\\\\/*?\"<>|\\p{Cntrl}]"), "_")
      .trim()
      .trim('.')
      .take(80)
      .trim()
  return cleaned.ifEmpty { fallback }
}
