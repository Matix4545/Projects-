package app.plainscan.data

import java.io.File

/** What was scanned as an ID card, which tells how big it is in real life. */
enum class CardFormat {
  /** A card the size of a bank card (INE, licences) or, if squarer, a passport. */
  CARD,
  PASSPORT,
  /** The Brazilian ones come in several sizes: RG, CNH open or folded, and cards. */
  BRAZIL,
}

/**
 * The photos of the two sides of an ID card, kept next to the page they were laid out on
 * ([sheet]) so the page can be laid out again, for example to add or remove the [watermark]
 * (null when off) or to cut the card out differently ([frontOutline], [backOutline]).
 */
data class IdCard(
  val front: String,
  val back: String?,
  val sheet: String,
  val watermark: String?,
  val a4: Boolean,
  val frontOutline: PageOutline? = null,
  val backOutline: PageOutline? = null,
  val format: CardFormat = CardFormat.CARD,
)

/**
 * A scanned document: an ordered list of JPEG pages kept in [dir], plus any text read
 * from them. [pageText] is keyed by page file name, so a page that is rotated or
 * replaced simply has no text until it is read again.
 *
 * [originals] maps a page that was cut out, straightened or cleaned up to how it was made and
 * from which untouched photo, kept in [dir] so the page can be made differently or put back.
 *
 * [autoNamed] is true while the name is one the app chose, so it may be replaced by a better
 * one (such as "Recibo_Luz_Dic2026") once the text has been read. [size] is roughly how big
 * the PDF is at full quality, in bytes.
 *
 * A [protected] document is encrypted (see [Vault]) and opens only for the phone's owner. While
 * it is [locked], what can be known about it is what the list of documents shows: its name, its
 * dates, how many pages and of what [kind].
 */
data class ScanDocument(
  val id: String,
  val name: String,
  val createdAt: Long,
  val updatedAt: Long,
  val pages: List<String>,
  val pageText: Map<String, String> = emptyMap(),
  val dir: File,
  val autoNamed: Boolean = false,
  val idCard: IdCard? = null,
  val size: Long = 0,
  val originals: Map<String, PageSource> = emptyMap(),
  val protected: Boolean = false,
  val locked: Boolean = false,
  /** Only while [locked]: otherwise [DocKind.of] tells. */
  val kind: DocKind? = null,
  /** Whether the person has been asked about protecting it, and said not now. */
  val askedToProtect: Boolean = false,
) {
  val pageCount: Int
    get() = pages.size

  /** The name as shown on screen, without underscores. */
  val title: String
    get() = DocNames.pretty(name)

  /** The ID card layout, while its page is still in the document unchanged. */
  val activeIdCard: IdCard?
    get() = idCard?.takeIf { it.sheet in pages }

  fun pageFile(page: String): File = File(dir, page)

  /** The photo [page] was made from, if the photo is still kept. */
  fun originalFile(page: String): File? = originals[page]?.let { pageFile(it.photo) }

  /** How [page] was made; a page nothing was done to is its own photo. */
  fun source(page: String): PageSource = originals[page] ?: PageSource(page)

  val firstPage: File?
    get() = pages.firstOrNull()?.let(::pageFile)

  /** Pages whose text has not been read yet. */
  val pagesWithoutText: List<String>
    get() = pages.filter { it !in pageText }

  /** All recognised text, page by page. */
  val fullText: String
    get() = pages.mapNotNull { pageText[it]?.trim()?.takeIf(String::isNotEmpty) }.joinToString("\n\n")

  /** This document as it is while closed, with nothing of what it says. */
  fun asLocked(): ScanDocument =
    if (locked) this else copy(pageText = emptyMap(), idCard = null, originals = emptyMap(), locked = true, kind = DocKind.of(this))

  /** Whether the name (or, with [inText], the text on the pages) contains [query]. What a protected one says isn't searched. */
  fun matches(query: String, inText: Boolean = true): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    return nameMatches(q) || (inText && !protected && pageText.values.any { it.contains(q, ignoreCase = true) })
  }

  private fun nameMatches(q: String) = name.contains(q, ignoreCase = true) || title.contains(q, ignoreCase = true)

  /** A short piece of the page text around [query], or null when only the name matches. */
  fun snippet(query: String, radius: Int = 40): String? {
    val q = query.trim()
    if (q.isEmpty() || protected || nameMatches(q)) return null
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
fun safeFileName(name: String, fallback: String = "Escaneo"): String {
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
