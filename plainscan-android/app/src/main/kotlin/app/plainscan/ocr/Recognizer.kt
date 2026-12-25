package app.plainscan.ocr

import app.plainscan.contact.BusinessCard
import app.plainscan.contact.ContactParser
import app.plainscan.data.AppLanguage
import app.plainscan.data.DocKind
import app.plainscan.data.DocNames
import app.plainscan.data.Paper
import app.plainscan.data.ScanDocument
import app.plainscan.expense.Receipt
import app.plainscan.expense.ReceiptParser
import app.plainscan.expense.today
import kotlin.math.max
import kotlin.math.min

/** What was scanned like any page, when there is something the app can go on to do with it by itself. */
enum class Found {
  /** Something paid or to be paid, with its total: an expense. */
  RECEIPT,
  /** Someone's card: a contact. */
  BUSINESS_CARD,
  /** A bank statement: an Excel sheet. */
  STATEMENT,
  /** One or both sides of an ID card: a page with them at real size. */
  ID_CARD,
  /** The photo page of a passport: the same. */
  PASSPORT,
}

/**
 * Tells what was scanned from what it says, so nobody has to say it first. [paper] is enough to
 * name and file a document, and [found] asks for more: it opens the next screen without being
 * asked to, so it would rather say nothing than be wrong.
 */
object Recognizer {
  /** How many pages it takes to tell: both sides of a card, or the start of a statement. */
  const val PAGES = 2

  // Asked about every document each time the list changes, and what they say rarely does.
  private val told =
    object : LinkedHashMap<List<String>, Paper?>(64, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<String>, Paper?>) = size > 600
    }

  /** The paper [doc] is, or null if it isn't clear (or hasn't been read). */
  fun paper(doc: ScanDocument): Paper? = paper(doc.pages.map { doc.pageText[it].orEmpty() })

  /** The paper that says [pages], one text a page. */
  fun paper(pages: List<String>): Paper? {
    if (pages.all(String::isBlank)) return null
    synchronized(told) { if (pages in told) return told[pages] }
    // What the first page is counts for more than what a later one mentions.
    val paper =
      weigh(pages.first(), pages.size)
        ?: (if (pages.size > 1) weigh(pages.take(PAGES).joinToString("\n\n"), pages.size) else null)
        ?: if (pages.size > PAGES) DocNames.detect(pages.joinToString("\n\n")) else null
    synchronized(told) { told[pages] = paper }
    return paper
  }

  private fun weigh(text: String, pages: Int): Paper? {
    if (text.isBlank()) return null
    val plain = DocNames.plain(text)
    val paper = Paper.of(plain)
    return when {
      ReceiptParser.looksLikeReceipt(text) ->
        when (paper) {
          null -> Paper.RECEIPT
          // Tickets say how to ask for the invoice, and card slips which statement they will be on.
          Paper.INVOICE -> if (INVOICE.containsMatchIn(plain)) paper else Paper.RECEIPT
          Paper.STATEMENT -> if (hasMovements(plain)) paper else Paper.RECEIPT
          else -> paper
        }
      // Before any other paper: a doctor's card has a licence number, and someone at the phone
      // company has its name on theirs.
      pages <= PAGES && ContactParser.looksLikeCard(text, AppLanguage.country) -> Paper.BUSINESS_CARD
      else -> paper
    }
  }

  /** What an invoice has and a ticket only talks about. */
  private val INVOICE = Regex("FOLIO FISCAL|COMPROBANTE FISCAL DIGITAL|SELLO DIGITAL|USO (?:DEL? )?CFDI|TAX INVOICE|INVOICE N|NOTA FISCAL ELETRONICA|DANFE(?! ?-? ?NFC)")
  private val BALANCE = Regex("\\b(?:SALDOS?|BALANCE)\\b")
  private val MOVEMENTS =
    Regex("\\b(?:CARGOS?|ABONOS?|DEPOSITOS?|RETIROS?|DEBITOS?|CREDITOS?|LANCAMENTOS?|MOVIMIENTOS?|DEPOSITS?|WITHDRAWALS?|DEBITS?|CREDITS?|TRANSACTIONS?|FECHA DE CORTE|PERIODO)\\b")

  private fun hasMovements(plain: String) = BALANCE.containsMatchIn(plain) && MOVEMENTS.containsMatchIn(plain)

  /**
   * What the app can do next with a document of [pageCount] pages whose first ones say [words],
   * or null when it is best left at that.
   */
  fun found(words: List<PageWords?>, pageCount: Int): Found? {
    val read = words.filterNotNull()
    if (read.isEmpty()) return null
    return when (paper(List(max(pageCount, words.size)) { words.getOrNull(it)?.text().orEmpty() })) {
      Paper.BUSINESS_CARD -> Found.BUSINESS_CARD.takeIf { pageCount <= PAGES && printedLarge(read.first()) && samePerson(read) }
      Paper.ID_CARD,
      Paper.LICENSE,
      Paper.PROFESSIONAL_ID -> Found.ID_CARD.takeIf { read.size == pageCount && pageCount <= PAGES && read.all(::isCard) && sidesOfOne(read) }
      Paper.PASSPORT -> Found.PASSPORT.takeIf { pageCount == 1 && isPassportPage(read.single()) }
      Paper.STATEMENT -> Found.STATEMENT.takeIf { hasMovements(DocNames.plain(read.joinToString("\n") { it.text() })) }
      else -> null
    } ?: Found.RECEIPT.takeIf { isExpense(words, pageCount) }
  }

  private fun isExpense(words: List<PageWords?>, pageCount: Int): Boolean {
    val read = words.filterNotNull()
    if (read.size != pageCount || pageCount > PAGES) return false
    if (paper(read.map(PageWords::text))?.kind != DocKind.BILL) return false
    val whole = ReceiptParser.parse(words, today())
    if (whole.total == null || !whole.sure) return false
    // Two receipts scanned one after the other are two expenses, and only the person can tell them apart.
    if (read.size > 1 && read.all { ReceiptParser.looksLikeReceipt(it.text()) }) {
      return read.map { ReceiptParser.parse(listOf(it), today()).total }.distinctBy { it?.stripTrailingZeros() }.size == 1
    }
    return true
  }

  /** Two cards scanned one after the other are two people, not the two sides of one card. */
  private fun samePerson(sides: List<PageWords>): Boolean =
    sides.map { ContactParser.parse(listOf(it), AppLanguage.country).name }.filter(String::isNotBlank).distinctBy { DocNames.plain(it) }.size <= 1

  /** Whether the second side is the back of the first, and not another paper. */
  private fun sidesOfOne(sides: List<PageWords>): Boolean {
    val other = sides.getOrNull(1) ?: return true
    return paper(listOf(other.text())).let { it == null || it.kind == DocKind.IDENTITY }
  }

  /** Long side ÷ short side of a card (1.586) give or take how well it was cut; the RG and the CNH are squarer. */
  private fun isCard(page: PageWords): Boolean = ratio(page) in (if (AppLanguage.country == "BR") 1.3f else 1.42f)..1.78f && printedLarge(page)

  /** The page with the photo, on its own (1.42): with the one above it, the passport is taller than wide. */
  private fun isPassportPage(page: PageWords): Boolean = page.width > page.height && ratio(page) in 1.25f..1.62f && printedLarge(page)

  private fun ratio(page: PageWords): Float = max(page.width, page.height).toFloat() / min(page.width, page.height).coerceAtLeast(1)

  /**
   * Whether the words are large for the page, as they are on something the size of a hand. On the
   * photocopy of an ID they are as small as on any other sheet.
   */
  private fun printedLarge(page: PageWords): Boolean {
    val heights = page.words.map { it.height }.filter { it > 0 }.sorted()
    if (heights.isEmpty()) return false
    return heights[heights.size / 2] >= LARGE * min(page.width, page.height)
  }

  /** Print is 2 to 3 mm high: 4% of a card that is 54 mm across, and 1% of a sheet that is 210. */
  private const val LARGE = 0.018f

  // --- Names ----------------------------------------------------------------------------------

  /** What to call a [paper] that says [words], from the day it was scanned: "Recibo_Oxxo_Dic2026", "Tarjeta_Ana_Lopez", "INE_Dic2026". */
  fun nameOf(paper: Paper, words: List<PageWords?>, scannedAt: Long): String =
    when {
      words.all { it == null } -> null
      paper == Paper.RECEIPT -> nameOf(ReceiptParser.parse(words, today()))
      paper == Paper.BUSINESS_CARD -> nameOf(ContactParser.parse(words, AppLanguage.country))
      else -> null
    } ?: DocNames.typed(paper, scannedAt)

  /** The name of a receipt by whose it is, or null if that couldn't be read. */
  fun nameOf(receipt: Receipt): String? {
    val store = DocNames.fileWord(receipt.store).take(40).ifEmpty { return null }
    val day = receipt.day ?: today()
    return listOf(Paper.RECEIPT.fileName, store, DocNames.monthYear(day.year, day.month)).joinToString("_")
  }

  /** The name of a card by whose it is, or null if that couldn't be read. */
  fun nameOf(card: BusinessCard): String? {
    val title = DocNames.fileWord(card.title).take(60).ifEmpty { return null }
    return Paper.BUSINESS_CARD.fileName + "_" + title
  }
}
