package app.plainscan.ocr

import app.plainscan.contact.BusinessCard
import app.plainscan.contact.ContactParser
import app.plainscan.data.AppLanguage
import app.plainscan.data.DocNames
import app.plainscan.expense.ReceiptParser
import app.plainscan.expense.Spot
import app.plainscan.expense.today
import java.math.BigDecimal

/**
 * What was made out on a scan: that it is [found], whose it is ([name]) and how much it says
 * ([amount]), and [marks], where on its first page the words that told are.
 */
data class Sighting(val found: Found, val name: String = "", val amount: BigDecimal? = null, val marks: List<Spot> = emptyList()) {
  companion object {
    /** [found] on the pages that say [words], put into words. */
    fun of(found: Found, words: List<PageWords?>): Sighting {
      val first = words.firstOrNull()
      return when (found) {
        Found.RECEIPT -> {
          val receipt = ReceiptParser.parse(words, today())
          val store = DocNames.plain(receipt.store).trim()
          val heading = if (store.length < 3) null else first?.lines?.firstOrNull { said(store, it) }
          Sighting(found, receipt.store, receipt.total, listOfNotNull(heading?.let { spot(it.words, first) }, receipt.totalAt?.takeIf { it.page == 0 }))
        }
        Found.BUSINESS_CARD -> {
          val card = ContactParser.parse(words, AppLanguage.country)
          Sighting(found, card.title, marks = first.linesWhere { tells(card, it) })
        }
        Found.STATEMENT -> Sighting(found, marks = first?.words.orEmpty().filter { AMOUNT.matches(it.text) }.take(MOST).mapNotNull { spot(listOf(it), first) })
        Found.ID_CARD -> Sighting(found, marks = first.linesWhere { DataFinder.find(it.text).isNotEmpty() })
        Found.PASSPORT -> Sighting(found, marks = first.linesWhere { it.text.count { c -> c == '<' } >= 3 })
      }
    }

    private const val MOST = 40
    private val AMOUNT = Regex("[-+−]?\\$?\\d{1,3}(?:[.,]?\\d{3})*[.,]\\d{2}")

    /** Whether [line] is where [name] is printed, all of it or a good part. */
    private fun said(name: String, line: OcrLine): Boolean {
      val plain = DocNames.plain(line.text).trim()
      return name in plain || (plain.count(Char::isLetter) >= 4 && plain in name)
    }

    private fun tells(card: BusinessCard, line: OcrLine): Boolean {
      if ('@' in line.text && card.emails.isNotEmpty()) return true
      if (card.website.isNotBlank() && card.website.removePrefix("www.") in line.text.lowercase().replace(" ", "")) return true
      val digits = line.text.filter(Char::isDigit)
      if (card.phones.any { it.digits.length >= 7 && it.digits.takeLast(7) in digits }) return true
      return card.title.isNotBlank() && said(DocNames.plain(card.title).trim(), line)
    }

    private fun PageWords?.linesWhere(tells: (OcrLine) -> Boolean): List<Spot> =
      this?.lines.orEmpty().filter(tells).take(MOST).mapNotNull { spot(it.words, this) }

    /** Around [words], with as much room as a marker pen leaves. */
    private fun spot(words: List<OcrWord>, page: PageWords?): Spot? {
      if (page == null || words.isEmpty() || page.width <= 0 || page.height <= 0) return null
      val room = words.maxOf { it.height } * 0.22f
      return Spot(
        page = 0,
        left = ((words.minOf { it.left } - room) / page.width).coerceIn(0f, 1f),
        top = ((words.minOf { it.top } - room) / page.height).coerceIn(0f, 1f),
        right = ((words.maxOf { it.right } + room) / page.width).coerceIn(0f, 1f),
        bottom = ((words.maxOf { it.bottom } + room) / page.height).coerceIn(0f, 1f),
      )
    }
  }
}
