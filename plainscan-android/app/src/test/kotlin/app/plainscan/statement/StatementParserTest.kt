package app.plainscan.statement

import app.plainscan.ocr.OcrLine
import app.plainscan.ocr.OcrWord
import app.plainscan.ocr.PageWords
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Statements laid out the way Mexican banks print them, as the text recognizer would report
 * them: words with their boxes, one recognized line per table cell.
 */
class StatementParserTest {
  private val today = Day(2026, 12, 15)

  /** Builds a page: [left] places text from its left edge, [right] from its right edge (amounts). */
  private class Page(val width: Int = 2550, val tilt: Float = 0f) {
    val lines = mutableListOf<OcrLine>()
    var y = 120
    private var block = 0

    fun row(vararg cells: Cell, gap: Int = 46) {
      for (cell in cells) {
        val words = mutableListOf<OcrWord>()
        val widths = cell.text.split(" ").map { it to it.length * CHAR }
        val total = widths.sumOf { it.second } + SPACE * (widths.size - 1)
        var x = if (cell.alignRight) cell.x - total else cell.x
        for ((word, w) in widths) {
          val dy = (tilt * x).toInt()
          words += OcrWord(word, x, y + dy, x + w, y + dy + HEIGHT)
          x += w + SPACE
        }
        lines += OcrLine(cell.text, block++, words)
      }
      y += gap
    }

    fun build() = PageWords(width, 3300, lines)
  }

  private class Cell(val x: Int, val text: String, val alignRight: Boolean)

  private companion object {
    // About 10-point print on a page photographed at 300 dpi.
    const val CHAR = 18
    const val SPACE = 12
    const val HEIGHT = 30
  }

  private fun left(x: Int, text: String) = Cell(x, text, false)

  private fun right(x: Int, text: String) = Cell(x, text, true)

  private fun money(s: String) = BigDecimal(s)

  @Test
  fun bbvaStyleAccountWithTwoLineHeadingAndReferenceColumn() {
    val page =
      Page().apply {
        row(left(60, "BBVA MEXICO"), left(1500, "ESTADO DE CUENTA"))
        row(left(60, "PERIODO DEL 01/11/2026 AL 30/11/2026"))
        row(left(60, "Saldo Anterior"), right(900, "10,000.00"))
        row(left(60, "Saldo Final"), right(900, "13,250.50"))
        row(left(60, "FECHA"), left(2200, "SALDO"), gap = 40)
        row(
          left(60, "OPER"), left(200, "LIQ"), left(400, "DESCRIPCIÓN"), left(1150, "REFERENCIA"),
          right(1650, "CARGOS"), right(1900, "ABONOS"), right(2200, "OPERACIÓN"), right(2480, "LIQUIDACIÓN"),
        )
        row(
          left(60, "01/NOV"), left(200, "01/NOV"), left(400, "SPEI ENVIADO BANORTE"), left(1150, "0012345"),
          right(1650, "1,500.00"), right(2200, "8,500.00"), right(2480, "8,500.00"),
        )
        row(left(60, "03/NOV"), left(200, "03/NOV"), left(400, "DEPOSITO NOMINA"), left(1150, "99881"), right(1900, "5,000.00"))
        row(left(400, "EMPRESA SA DE CV"))
        row(
          left(60, "15/NOV"), left(200, "15/NOV"), left(400, "PAGO OXXO REFRESCOS"),
          right(1650, "249.50"), right(2200, "13,250.50"), right(2480, "13,250.50"),
        )
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals("BBVA", s.bank)
    assertFalse(s.creditCard)
    assertEquals(Day(2026, 11, 1), s.periodStart)
    assertEquals(Day(2026, 11, 30), s.periodEnd)
    assertEquals(3, s.movements.size)
    val (spei, nomina, oxxo) = s.movements
    assertEquals(Day(2026, 11, 1), spei.date)
    assertEquals("SPEI ENVIADO BANORTE", spei.description)
    assertEquals("0012345", spei.reference)
    assertEquals(money("1500.00"), spei.charge)
    assertNull(spei.credit)
    assertEquals(money("8500.00"), spei.balance)
    assertEquals("DEPOSITO NOMINA EMPRESA SA DE CV", nomina.description)
    assertEquals(money("5000.00"), nomina.credit)
    assertNull(nomina.balance)
    assertEquals(money("249.50"), oxxo.charge)
    assertTrue(s.movements.none { it.check })
    // 10,000.00 − 1,749.50 + 5,000.00 = 13,250.50
    assertEquals(money("1749.50"), s.totalCharges)
    assertEquals(money("5000.00"), s.totalCredits)
    assertTrue(s.addsUp)
    assertEquals(money("10000.00"), s.openingBalance)
    assertEquals(money("13250.50"), s.closingBalance)
  }

  @Test
  fun banorteStyleDepositColumnBeforeWithdrawals() {
    val page =
      Page().apply {
        row(left(60, "BANORTE"))
        row(left(60, "FECHA"), left(300, "DESCRIPCIÓN / ESTABLECIMIENTO"), right(1500, "MONTO DEL DEPOSITO"), right(1950, "MONTO DEL RETIRO"), right(2450, "SALDO"))
        row(left(60, "01-DIC-26"), left(300, "SALDO ANTERIOR"), right(2450, "2,000.00"))
        row(left(60, "02-DIC-26"), left(300, "COMPRA OXXO SUC 123"), right(1950, "150.00"), right(2450, "1,850.00"))
        row(left(60, "05-DIC-26"), left(300, "SPEI RECIBIDO CLIENTE"), right(1500, "1,000.00"), right(2450, "2,850.00"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals("Banorte", s.bank)
    assertEquals(2, s.movements.size)
    assertEquals(Day(2026, 12, 2), s.movements[0].date)
    assertEquals(money("150.00"), s.movements[0].charge)
    assertEquals(money("1000.00"), s.movements[1].credit)
    assertEquals(money("2000.00"), s.openingBalance)
    assertEquals(money("2850.00"), s.closingBalance)
    assertTrue(s.addsUp)
  }

  @Test
  fun creditCardPaymentsAreCreditsAndChargesAddToWhatIsOwed() {
    val page =
      Page().apply {
        row(left(60, "TARJETA DE CRÉDITO"), left(1400, "PAGO MÍNIMO"), right(2400, "$500.00"))
        row(left(60, "SALDO ANTERIOR"), right(900, "$10,000.00"))
        row(left(60, "FECHA DE OPERACIÓN"), left(500, "FECHA DE CARGO"), left(900, "DESCRIPCIÓN"), right(2400, "MONTO"))
        row(left(60, "15-nov-2026"), left(500, "16-nov-2026"), left(900, "AMAZON MX MARKETPLACE"), right(2400, "$1,234.56"))
        row(left(60, "20-nov-2026"), left(500, "20-nov-2026"), left(900, "SU PAGO GRACIAS"), right(2400, "- $5,000.00"))
        row(left(60, "22-nov-2026"), left(500, "23-nov-2026"), left(900, "NETFLIX COM"), right(2400, "$219.00"))
        row(left(60, "NUEVO SALDO"), right(900, "$6,453.56"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertTrue(s.creditCard)
    assertEquals(3, s.movements.size)
    assertEquals(Day(2026, 11, 15), s.movements[0].date)
    assertEquals("AMAZON MX MARKETPLACE", s.movements[0].description)
    assertEquals(money("1234.56"), s.movements[0].charge)
    assertEquals(money("5000.00"), s.movements[1].credit)
    assertEquals(money("219.00"), s.movements[2].charge)
    // What is owed: 10,000.00 + 1,453.56 − 5,000.00 = 6,453.56
    assertTrue(s.addsUp)
  }

  @Test
  fun withoutHeadingsTheBalanceTellsChargesFromCredits() {
    val page =
      Page().apply {
        row(left(60, "SALDO ANTERIOR"), right(2400, "5,000.00"))
        row(left(60, "15/12"), left(300, "OXXO REFRESCOS"), right(2000, "123.45"), right(2400, "4,876.55"))
        row(left(60, "16/12"), left(300, "TRANSFERENCIA"), right(2000, "1,000.00"), right(2400, "5,876.55"))
        row(left(60, "17/12"), left(300, "FARMACIA DEL AHORRO"), right(2000, "76.55"), right(2400, "5,800.00"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals(3, s.movements.size)
    assertEquals(money("123.45"), s.movements[0].charge)
    assertEquals(money("1000.00"), s.movements[1].credit)
    assertEquals(money("76.55"), s.movements[2].charge)
    assertEquals(Day(2026, 12, 15), s.movements[0].date)
    assertTrue(s.addsUp)
  }

  @Test
  fun aDecemberMovementOnAJanuaryStatementIsLastYear() {
    val page =
      Page().apply {
        row(left(60, "PERIODO DEL 15/12/2026 AL 14/01/2027"))
        row(left(60, "FECHA"), left(300, "CONCEPTO"), right(1800, "CARGOS"), right(2100, "ABONOS"), right(2450, "SALDO"))
        row(left(60, "20/DIC"), left(300, "SUPERMERCADO"), right(1800, "800.00"))
        row(left(60, "05/ENE"), left(300, "INTERESES GANADOS"), right(2100, "12.30"))
      }
    val s = StatementParser.parse(listOf(page.build()), Day(2027, 1, 20))

    assertEquals(Day(2026, 12, 20), s.movements[0].date)
    assertEquals(Day(2027, 1, 5), s.movements[1].date)
    assertEquals(money("12.30"), s.movements[1].credit)
  }

  @Test
  fun latinAmericanNumberFormatAndSeparateCurrencySign() {
    val page =
      Page().apply {
        row(left(60, "FECHA"), left(300, "DESCRIPCIÓN"), right(1800, "DÉBITOS"), right(2100, "CRÉDITOS"), right(2450, "SALDO"))
        row(left(60, "03/12/2026"), left(300, "PAGO SERVICIOS"), right(1800, "$ 1.234,56"), right(2450, "8.765,44"))
        row(left(60, "04/12/2026"), left(300, "TRANSFERENCIA RECIBIDA"), right(2100, "2.000,00"), right(2450, "10.765,44"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals(money("1234.56"), s.movements[0].charge)
    assertEquals(money("8765.44"), s.movements[0].balance)
    assertEquals(money("2000.00"), s.movements[1].credit)
    assertEquals(Day(2026, 12, 3), s.movements[0].date)
  }

  @Test
  fun aBalanceThatDoesNotFollowFlagsTheLine() {
    val page =
      Page().apply {
        row(left(60, "FECHA"), left(300, "CONCEPTO"), right(1800, "CARGOS"), right(2100, "ABONOS"), right(2450, "SALDO"))
        row(left(60, "SALDO ANTERIOR"), right(2450, "1,000.00"))
        row(left(60, "02/12/2026"), left(300, "COMPRA"), right(1800, "100.00"), right(2450, "900.00"))
        // Misread: 50.00 out of 900.00 can't leave 805.00.
        row(left(60, "03/12/2026"), left(300, "COMPRA"), right(1800, "50.00"), right(2450, "805.00"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertFalse(s.movements[0].check)
    assertTrue(s.movements[1].check)
    assertFalse(s.addsUp)
    assertEquals(money("-45.00"), s.difference)
  }

  @Test
  fun aTiltedPhotoStillLinesUp() {
    val page =
      Page(tilt = 0.03f).apply {
        row(left(60, "FECHA"), left(300, "DESCRIPCIÓN DEL MOVIMIENTO"), right(1800, "RETIROS"), right(2100, "DEPÓSITOS"), right(2450, "SALDO"))
        row(left(60, "01/12/2026"), left(300, "PAGO DE SERVICIO DE LUZ CFE"), right(1800, "432.00"), right(2450, "1,568.00"), gap = 60)
        row(left(60, "02/12/2026"), left(300, "DEPOSITO EN EFECTIVO SUCURSAL"), right(2100, "500.00"), right(2450, "2,068.00"), gap = 60)
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals(2, s.movements.size)
    assertEquals("PAGO DE SERVICIO DE LUZ CFE", s.movements[0].description)
    assertEquals(money("432.00"), s.movements[0].charge)
    assertEquals(money("500.00"), s.movements[1].credit)
    assertEquals(money("2068.00"), s.movements[1].balance)
  }

  @Test
  fun theDatePrintedOncePerDayCarriesOver() {
    val page =
      Page().apply {
        row(left(60, "FECHA"), left(300, "CONCEPTO"), right(1800, "CARGOS"), right(2100, "ABONOS"), right(2450, "SALDO"))
        row(left(60, "05 DIC"), left(300, "OXXO"), right(1800, "100.00"), right(2450, "900.00"))
        row(left(300, "SEVEN ELEVEN"), right(1800, "50.00"), right(2450, "850.00"))
        row(left(60, "Página 1 de 3"), right(2450, "850.00"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals(2, s.movements.size)
    assertEquals(Day(2026, 12, 5), s.movements[1].date)
    assertEquals("SEVEN ELEVEN", s.movements[1].description)
  }

  @Test
  fun readsPrintedDatesAndFixesMisreadDigits() {
    assertEquals(StatementParser.PrintedDate(1, 12, null), StatementParser.printedDate("O1/DIC"))
    assertEquals(StatementParser.PrintedDate(1, 10, null), StatementParser.printedDate("01/OCT"))
    assertEquals(StatementParser.PrintedDate(15, 11, 2026), StatementParser.printedDate("15-NOV-2026"))
    assertEquals(StatementParser.PrintedDate(5, 12, 2026), StatementParser.printedDate("2026-12-05"))
    assertEquals(StatementParser.PrintedDate(5, 12, null), StatementParser.printedDate("DIC 05"))
    assertNull(StatementParser.printedDate("31/02"))
    assertNull(StatementParser.printedDate("12 MESES"))
  }

  @Test
  fun readsSignedAndBracketedAmounts() {
    fun read(vararg words: String) =
      StatementParser.amountsOf(words.mapIndexed { i, w -> OcrWord(w, i * 200, 0, i * 200 + 150, 30) }).first.map {
        (if (it.negative) "-" else "") + it.value.toPlainString()
      }
    assertEquals(listOf("-500.00"), read("500.00-"))
    assertEquals(listOf("-1234.56"), read("(1,234.56)"))
    assertEquals(listOf("-1234.56"), read("1,234.56", "CR"))
    assertEquals(listOf("2000.00"), read("$", "2,000.00"))
    assertEquals(listOf("1500.00"), read("$1,500"))
    assertEquals(emptyList<String>(), read("16.00%", "12345", "2026"))
  }

  @Test
  fun excelDatesCountFromDecember1899() {
    assertEquals(46371L, Day(2026, 12, 15).excelSerial)
    assertEquals(1L, Day(1899, 12, 31).excelSerial)
  }
}
