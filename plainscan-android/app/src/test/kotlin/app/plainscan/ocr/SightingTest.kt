package app.plainscan.ocr

import app.plainscan.contact.SAMPLE_CARD
import app.plainscan.expense.SAMPLE_RECEIPT
import app.plainscan.expense.Spot
import app.plainscan.statement.SAMPLE_STATEMENT
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the light marks on a scan are the words that told what it is, and no others. */
class SightingTest {
  /** The words of [page] under each mark. */
  private fun Sighting.marked(page: PageWords): List<String> =
    marks.map { m ->
      page.words.filter { w -> inside(w, m, page) }.joinToString(" ") { it.text }
    }

  private fun inside(w: OcrWord, m: Spot, page: PageWords): Boolean {
    val x = (w.left + w.right) / 2f / page.width
    val y = (w.top + w.bottom) / 2f / page.height
    return x in m.left..m.right && y in m.top..m.bottom
  }

  @Test
  fun aReceiptIsItsShopAndItsTotal() {
    val seen = Sighting.of(Found.RECEIPT, listOf(SAMPLE_RECEIPT))
    assertEquals(BigDecimal("186.00"), seen.amount)
    assertEquals("Abarrotes la Esperanza", seen.name)
    val marked = seen.marked(SAMPLE_RECEIPT)
    assertEquals("ABARROTES LA ESPERANZA", marked.first())
    assertTrue(marked.toString(), marked.last().startsWith("TOTAL") && "186.00" in marked.last())
    assertEquals(2, marked.size)
  }

  @Test
  fun aCardIsWhoItIsOfAndHowToReachThem() {
    val seen = Sighting.of(Found.BUSINESS_CARD, listOf(SAMPLE_CARD))
    assertEquals("Ana López García", seen.name)
    val marked = seen.marked(SAMPLE_CARD).joinToString("|")
    for (told in listOf("Ana López García", "0100", "0199", "ana.lopez@")) assertTrue("$told in $marked", told in marked)
    assertTrue(marked, "Ejemplo" !in marked)
  }

  @Test
  fun aStatementIsItsAmounts() {
    val seen = Sighting.of(Found.STATEMENT, SAMPLE_STATEMENT)
    assertTrue(seen.marks.size > 3)
    assertTrue(seen.marked(SAMPLE_STATEMENT.first()).all { text -> text.any(Char::isDigit) })
  }

  @Test
  fun marksStayOnThePage() {
    val all = listOf(Sighting.of(Found.RECEIPT, listOf(SAMPLE_RECEIPT)), Sighting.of(Found.ID_CARD, SAMPLE_INE), Sighting.of(Found.PASSPORT, listOf(SAMPLE_PASSPORT)))
    for (seen in all) {
      assertTrue(seen.found.name, seen.marks.isNotEmpty())
      for (m in seen.marks) assertTrue(m.toString(), m.left in 0f..m.right && m.right <= 1f && m.top in 0f..m.bottom && m.bottom <= 1f)
    }
  }

  @Test
  fun pagesThatCouldntBeReadLeaveNothingToMark() {
    for (found in Found.entries) assertEquals(emptyList<Spot>(), Sighting.of(found, listOf(null)).marks)
    for (found in Found.entries) assertEquals(emptyList<Spot>(), Sighting.of(found, emptyList()).marks)
  }
}
