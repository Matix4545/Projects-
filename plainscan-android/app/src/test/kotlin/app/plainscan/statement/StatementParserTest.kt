package app.plainscan.statement

import app.plainscan.data.AppLanguage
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

  @Test
  fun bancoDoBrasilMarksEachAmountWithCOrD() {
    val page =
      Page().apply {
        row(left(60, "BANCO DO BRASIL"), left(1500, "Extrato de conta corrente"))
        row(left(60, "Período do extrato 01/11/2026 a 30/11/2026"))
        row(
          left(60, "Dt. balancete"), left(350, "Dt. movimento"), left(650, "Ag. origem"), left(880, "Lote"), left(1050, "Histórico"),
          left(1650, "Documento"), right(2150, "Valor R$"), right(2480, "Saldo"),
        )
        row(left(60, "30/10/2026"), left(650, "0000"), left(880, "00000"), left(1050, "000 Saldo Anterior"), right(2480, "1.000,00 C"))
        row(left(60, "03/11/2026"), left(650, "0000"), left(880, "14397"), left(1050, "821 Pix - Recebido"), left(1650, "31.124.055"), right(2150, "2.500,00 C"))
        row(left(1050, "03/11 09:12 CLIENTE NORTE LTDA"))
        row(left(60, "03/11/2026"), left(650, "0000"), left(880, "13105"), left(1050, "109 Pagamento de Boleto"), left(1650, "110.301"), right(2150, "317,40 D"), right(2480, "3.182,60 C"))
        row(left(60, "10/11/2026"), left(650, "0000"), left(880, "13113"), left(1050, "435 Tarifa Pacote de Serviços"), left(1650, "883.140"), right(2150, "82,60 D"), right(2480, "3.100,00 C"))
        row(left(60, "30/11/2026"), left(650, "0000"), left(880, "00000"), left(1050, "999 S A L D O"), right(2480, "3.100,00 C"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals(AppLanguage.PORTUGUESE, s.language)
    assertEquals("Banco do Brasil", s.bank)
    assertFalse(s.creditCard)
    assertEquals(Day(2026, 11, 1), s.periodStart)
    assertEquals(Day(2026, 11, 30), s.periodEnd)
    assertEquals(3, s.movements.size)
    val (pix, boleto, fee) = s.movements
    assertEquals(Day(2026, 11, 3), pix.date)
    assertEquals(money("2500.00"), pix.credit)
    assertNull(pix.charge)
    assertTrue(pix.description, pix.description.startsWith("821 Pix - Recebido"))
    assertEquals("31.124.055", pix.reference)
    assertEquals(money("317.40"), boleto.charge)
    assertEquals(money("3182.60"), boleto.balance)
    assertEquals(money("82.60"), fee.charge)
    assertEquals(money("1000.00"), s.openingBalance)
    assertEquals(money("3100.00"), s.closingBalance)
    assertTrue(s.addsUp)
    assertEquals(0, s.toCheck)
  }

  @Test
  fun itauPutsAMinusOnMoneyOutAndABalancePerDay() {
    val page =
      Page().apply {
        row(left(60, "Itaú Uniclass"), left(1500, "extrato conta corrente"))
        row(left(60, "lançamentos do período: 01/12/2026 até 15/12/2026"))
        row(left(60, "data"), left(400, "lançamentos"), right(1900, "valor (R$)"), right(2450, "saldo (R$)"))
        row(left(60, "30/11/2026"), left(400, "SALDO ANTERIOR"), right(2450, "1.250,00"))
        row(left(60, "01/12/2026"), left(400, "PIX TRANSF MARIA 01/12"), right(1900, "-150,00"))
        row(left(60, "01/12/2026"), left(400, "SALARIO EMPRESA EXEMPLO"), right(1900, "4.300,00"))
        row(left(60, "01/12/2026"), left(400, "SALDO DO DIA"), right(2450, "5.400,00"))
        row(left(60, "05/12/2026"), left(400, "CLIENTE LOJA CENTRO"), right(1900, "600,00"))
        row(left(60, "05/12/2026"), left(400, "DA ENEL 8812"), right(1900, "- 212,35"))
        row(left(60, "05/12/2026"), left(400, "SALDO DO DIA"), right(2450, "5.787,65"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals("Itaú", s.bank)
    assertEquals(4, s.movements.size)
    assertEquals(money("150.00"), s.movements[0].charge)
    assertEquals(money("4300.00"), s.movements[1].credit)
    // Nothing in the words says it came in: that it has no minus does.
    assertEquals(money("600.00"), s.movements[2].credit)
    assertEquals(money("212.35"), s.movements[3].charge)
    assertEquals(money("5787.65"), s.closingBalance)
    assertTrue(s.addsUp)
    assertEquals(0, s.toCheck)
  }

  @Test
  fun aDayThatDoesNotReachItsBalanceIsFlagged() {
    val page =
      Page().apply {
        row(left(60, "EXTRATO DE CONTA CORRENTE"))
        row(left(60, "data"), left(400, "lançamentos"), right(1900, "valor (R$)"), right(2450, "saldo (R$)"))
        row(left(60, "SALDO ANTERIOR"), right(2450, "100,00"))
        row(left(60, "01/12/2026"), left(400, "PAGAMENTO PIX"), right(1900, "-15,00"))
        row(left(60, "01/12/2026"), left(400, "SALDO DO DIA"), right(2450, "80,00"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)
    assertTrue(s.movements.single().check)
    assertFalse(s.addsUp)
  }

  @Test
  fun nubankListsWhatCameInAndWhatWentOutEachDay() {
    val page =
      Page().apply {
        row(left(60, "Nu Pagamentos S.A."), left(1500, "01 DE NOVEMBRO DE 2026 a 30 DE NOVEMBRO DE 2026"))
        row(left(60, "Saldo inicial"), right(2450, "R$ 200,00"))
        row(left(60, "Total de entradas"), right(2450, "+R$ 1.500,00"))
        row(left(60, "Total de saídas"), right(2450, "-R$ 420,00"))
        row(left(60, "Saldo final do período"), right(2450, "R$ 1.280,00"))
        row(left(60, "Movimentações"))
        row(left(60, "03 NOV 2026"), left(500, "Total de entradas"), right(2450, "+ 1.500,00"), gap = 110)
        row(left(500, "Transferência Pix"), left(1100, "JOANA EXEMPLO"), right(2450, "1.500,00"), gap = 110)
        row(left(500, "Total de saídas"), right(2450, "- 120,00"), gap = 110)
        row(left(500, "Compra no débito"), left(1100, "MERCADO EXEMPLO"), right(2450, "120,00"), gap = 110)
        row(left(60, "09 NOV 2026"), left(500, "Total de saídas"), right(2450, "- 300,00"), gap = 110)
        row(left(500, "Pagamento de boleto efetuado"), left(1100, "ESCOLA EXEMPLO"), right(2450, "300,00"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals("Nubank", s.bank)
    assertEquals(Day(2026, 11, 1), s.periodStart)
    assertEquals(Day(2026, 11, 30), s.periodEnd)
    assertEquals(3, s.movements.size)
    assertEquals(money("1500.00"), s.movements[0].credit)
    assertEquals(Day(2026, 11, 3), s.movements[0].date)
    assertEquals("Transferência Pix JOANA EXEMPLO", s.movements[0].description)
    assertEquals(money("120.00"), s.movements[1].charge)
    assertEquals(money("300.00"), s.movements[2].charge)
    assertEquals(Day(2026, 11, 9), s.movements[2].date)
    assertTrue(s.addsUp)
  }

  @Test
  fun bradescoGivesCreditsAndDebitsAColumnEach() {
    val page =
      Page().apply {
        row(left(60, "Bradesco"), left(1500, "Extrato Mensal"))
        row(left(60, "Data"), left(330, "Histórico"), left(1100, "Docto."), right(1700, "Crédito (R$)"), right(2080, "Débito (R$)"), right(2480, "Saldo (R$)"))
        row(left(60, "01/12/2026"), left(330, "SALDO ANTERIOR"), right(2480, "500,00"))
        row(left(60, "02/12/2026"), left(330, "TED RECEBIDA CLIENTE"), left(1100, "884512"), right(1700, "1.000,00"), right(2480, "1.500,00"))
        row(left(330, "TARIFA BANCARIA"), left(1100, "151126"), right(2080, "-45,90"), right(2480, "1.454,10"))
        row(left(60, "Total"), right(1700, "1.000,00"), right(2080, "-45,90"), right(2480, "1.454,10"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)
    assertEquals("Bradesco", s.bank)
    assertEquals(2, s.movements.size)
    assertEquals("884512", s.movements[0].reference)
    assertEquals(money("1000.00"), s.movements[0].credit)
    assertEquals(money("45.90"), s.movements[1].charge)
    assertEquals(Day(2026, 12, 2), s.movements[1].date)
    assertTrue(s.addsUp)
  }

  @Test
  fun aBrazilianCardBillAddsPurchasesToWhatIsOwed() {
    val page =
      Page().apply {
        row(left(60, "FATURA DO CARTÃO"), left(1400, "Pagamento mínimo"), right(2400, "R$ 150,00"))
        row(left(60, "Saldo anterior"), right(900, "R$ 800,00"))
        row(left(60, "Data"), left(400, "Descrição"), right(2400, "Valor em R$"))
        row(left(60, "08 NOV"), left(400, "Pagamento recebido"), right(2400, "-R$ 800,00"))
        row(left(60, "12 NOV"), left(400, "SUPERMERCADO EXEMPLO"), right(2400, "R$ 210,45"))
        row(left(60, "20 NOV"), left(400, "FARMACIA EXEMPLO 1/3"), right(2400, "R$ 60,00"))
        row(left(60, "Total da fatura"), right(900, "R$ 270,45"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)
    assertTrue(s.creditCard)
    assertEquals(3, s.movements.size)
    assertEquals(money("800.00"), s.movements[0].credit)
    assertEquals(money("210.45"), s.movements[1].charge)
    assertTrue(s.addsUp)
  }

  @Test
  fun anAmericanStatementGivesDepositsAndWithdrawalsATableEach() {
    val page =
      Page().apply {
        row(left(60, "JPMorgan Chase Bank, N.A."), left(1500, "November 01, 2026 through November 30, 2026"))
        row(left(60, "CHECKING SUMMARY"))
        row(left(60, "Beginning Balance"), right(1500, "$2,450.10"))
        row(left(60, "Deposits and Additions"), right(1500, "3,200.00"))
        row(left(60, "ATM & Debit Card Withdrawals"), right(1500, "-84.35"))
        row(left(60, "Ending Balance"), right(1500, "$4,365.75"))
        row(left(60, "DEPOSITS AND ADDITIONS"))
        row(left(60, "DATE"), left(400, "DESCRIPTION"), right(2400, "AMOUNT"))
        row(left(60, "11/05"), left(400, "Acme Corp Direct Dep PPD ID: 1234567890"), right(2400, "$3,000.00"))
        row(left(60, "11/12"), left(400, "Zelle From Jordan"), right(2400, "200.00"))
        row(left(60, "Total Deposits and Additions"), right(2400, "$3,200.00"))
        row(left(60, "CHECKS PAID"))
        row(left(60, "CHECK NUMBER"), left(700, "DATE PAID"), right(2400, "AMOUNT"))
        row(left(60, "1042"), left(700, "11/07"), right(2400, "$1,200.00"))
        row(left(60, "ATM & DEBIT CARD WITHDRAWALS"))
        row(left(60, "DATE"), left(400, "DESCRIPTION"), right(2400, "AMOUNT"))
        row(left(60, "11/09"), left(400, "Card Purchase Corner Grocery"), right(2400, "$84.35"))
        row(left(60, "DAILY ENDING BALANCE"))
        row(left(60, "DATE"), right(900, "AMOUNT"))
        row(left(60, "11/05"), right(900, "$5,450.10"))
        row(left(60, "11/09"), right(900, "4,165.75"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)

    assertEquals(AppLanguage.ENGLISH, s.language)
    assertEquals("Chase", s.bank)
    assertEquals(Day(2026, 11, 1), s.periodStart)
    assertEquals(Day(2026, 11, 30), s.periodEnd)
    assertEquals(4, s.movements.size)
    // The month comes first.
    assertEquals(listOf(5, 12, 7, 9).map { Day(2026, 11, it) }, s.movements.map { it.date })
    assertEquals(money("3000.00"), s.movements[0].credit)
    assertEquals(money("200.00"), s.movements[1].credit)
    assertEquals(money("1200.00"), s.movements[2].charge)
    assertEquals("1042", s.movements[2].reference)
    assertEquals(money("84.35"), s.movements[3].charge)
    assertEquals(money("2450.10"), s.openingBalance)
    assertTrue(s.addsUp)
  }

  @Test
  fun anAmericanStatementWithAColumnForEachSide() {
    val page =
      Page().apply {
        row(left(60, "WELLS FARGO"), left(1500, "Statement period 11/01/2026 to 11/30/2026"))
        row(left(60, "Date"), left(330, "Check Number"), left(700, "Description"), right(1650, "Deposits/ Additions"), right(2080, "Withdrawals/ Subtractions"), right(2480, "Ending daily balance"))
        row(left(60, "Beginning balance on 11/1"), right(2480, "900.00"))
        row(left(60, "11/3"), left(700, "Mobile Deposit"), right(1650, "150.00"), right(2480, "1,050.00"))
        row(left(60, "11/30"), left(330, "2077"), left(700, "Check"), right(2080, "50.00"), right(2480, "1,000.00"))
        row(left(60, "Ending balance on 11/30"), right(2480, "1,000.00"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)
    assertEquals("Wells Fargo", s.bank)
    assertEquals(2, s.movements.size)
    assertEquals(money("150.00"), s.movements[0].credit)
    assertEquals(Day(2026, 11, 30), s.movements[1].date)
    assertEquals("2077", s.movements[1].reference)
    assertEquals(money("50.00"), s.movements[1].charge)
    assertTrue(s.addsUp)
  }

  @Test
  fun anEnglishStatementThatPutsTheDayFirstIsReadThatWay() {
    val page =
      Page().apply {
        row(left(60, "Your bank statement"))
        row(left(60, "Date"), left(400, "Description"), right(1700, "Withdrawals"), right(2080, "Deposits"), right(2480, "Balance"))
        row(left(60, "05/11/2026"), left(400, "CARD PAYMENT"), right(1700, "10.00"), right(2480, "90.00"))
        row(left(60, "25/11/2026"), left(400, "REFUND"), right(2080, "5.00"), right(2480, "95.00"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)
    assertEquals(listOf(Day(2026, 11, 5), Day(2026, 11, 25)), s.movements.map { it.date })
  }

  @Test
  fun theBankIsTheOneOutsideTheTable() {
    val page =
      Page().apply {
        row(left(60, "BANORTE"), left(1500, "ESTADO DE CUENTA"))
        row(left(60, "FECHA"), left(300, "CONCEPTO"), right(1800, "CARGOS"), right(2100, "ABONOS"), right(2450, "SALDO"))
        row(left(60, "02/12/2026"), left(300, "SPEI ENVIADO BBVA"), right(1800, "100.00"), right(2450, "900.00"))
      }
    assertEquals("Banorte", StatementParser.parse(listOf(page.build()), today).bank)
  }

  @Test
  fun readsBrazilianAmounts() {
    fun read(vararg words: String) =
      StatementParser.amountsOf(words.mapIndexed { i, w -> OcrWord(w, i * 160, 0, i * 160 + 150, 30) }, AppLanguage.PORTUGUESE).first.map {
        listOf(it.value.toPlainString(), if (it.negative) "-" else if (it.plus) "+" else "", it.mark?.name.orEmpty()).filter(String::isNotEmpty).joinToString(" ")
      }
    assertEquals(listOf("1234.56 CREDIT"), read("1.234,56", "C"))
    assertEquals(listOf("50.00 CHARGE"), read("50,00D"))
    assertEquals(listOf("50.00 -"), read("-", "R$", "50,00"))
    assertEquals(listOf("50.00 -"), read("-R$", "50,00"))
    assertEquals(listOf("1500.00 +"), read("+R$1.500,00"))
    assertEquals(listOf("50.00 -"), read("−50,00"))
  }

  @Test
  fun chileanAmountsHaveNoCents() {
    val page =
      Page().apply {
        row(left(60, "Banco de Chile"), left(1500, "CARTOLA CUENTA CORRIENTE"))
        row(left(60, "Cartola del 01/11/2026 al 30/11/2026"))
        row(
          left(60, "FECHA"), left(300, "DETALLE DE TRANSACCION"), left(1050, "N° DOCTO"), right(1700, "CARGOS"), right(2080, "ABONOS"),
          right(2480, "SALDO"),
        )
        row(left(60, "SALDO INICIAL"), right(2480, "1.200.000"))
        row(left(60, "03/11"), left(300, "TRASPASO DE CLIENTE NORTE"), left(1050, "4410258"), right(2080, "650.000"), right(2480, "1.850.000"))
        row(left(60, "05/11"), left(300, "PAGO CUENTA DE LUZ"), left(1050, "4410991"), right(1700, "45.900"), right(2480, "1.804.100"))
        row(left(60, "28/11"), left(300, "COMISION"), right(1700, "900"), right(2480, "1.803.200"))
        row(left(60, "SALDO FINAL"), right(2480, "1.803.200"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)
    assertEquals("Banco de Chile", s.bank)
    assertEquals(3, s.movements.size)
    assertEquals(money("650000.00"), s.movements[0].credit)
    assertEquals("4410258", s.movements[0].reference)
    assertEquals(money("45900.00"), s.movements[1].charge)
    assertEquals(money("900.00"), s.movements[2].charge)
    assertEquals(money("1200000.00"), s.openingBalance)
    assertTrue(s.addsUp)
    assertEquals(0, s.toCheck)
  }

  @Test
  fun argentineAmountsPutACommaBeforeTheCents() {
    val page =
      Page().apply {
        row(left(60, "Banco Galicia"), left(1500, "RESUMEN DE CUENTA"))
        row(left(60, "Fecha"), left(300, "Descripción"), right(1700, "Débito"), right(2080, "Crédito"), right(2480, "Saldo"))
        row(left(60, "SALDO ANTERIOR"), right(2480, "120.000,50"))
        row(left(60, "03/11/26"), left(300, "TRANSFERENCIA DE TERCEROS"), right(2080, "80.000,00"), right(2480, "200.000,50"))
        row(left(60, "05/11/26"), left(300, "PAGO DE SERVICIOS"), right(1700, "-15.200,25"), right(2480, "184.800,25"))
      }
    val s = StatementParser.parse(listOf(page.build()), today)
    assertEquals("Galicia", s.bank)
    assertEquals(money("80000.00"), s.movements[0].credit)
    assertEquals(money("15200.25"), s.movements[1].charge)
    assertEquals(money("184800.25"), s.closingBalance)
    assertTrue(s.addsUp)
  }

  @Test
  fun aMexicanReferenceWithDotsIsNoAmount() {
    val page =
      Page().apply {
        row(left(60, "ESTADO DE CUENTA"))
        row(left(60, "FECHA"), left(300, "CONCEPTO"), left(1000, "REFERENCIA"), right(1800, "CARGOS"), right(2100, "ABONOS"), right(2450, "SALDO"))
        row(left(60, "02/12/2026"), left(300, "PAGO TARJETA"), left(1000, "883.140"), right(1800, "100.00"), right(2450, "900.00"))
      }
    val movement = StatementParser.parse(listOf(page.build()), today).movements.single()
    assertEquals(money("100.00"), movement.charge)
    assertEquals("883.140", movement.reference)
  }
}
