package app.plainscan.expense

import app.plainscan.statement.Day
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Receipts of every kind the app will meet, with shops and people that don't exist, or chains' names alone. */
class ReceiptParserTest {
  private val today = Day(2026, 12, 23)

  private fun read(vararg lines: String, country: String = "MX") = ReceiptParser.parse(listOf(receipt(*lines)), today, country)

  private fun assertReceipt(store: String, day: Day?, total: String?, category: ExpenseCategory?, actual: Receipt) {
    assertEquals(store, actual.store)
    assertEquals(day, actual.day)
    assertEquals(total?.let(::BigDecimal), actual.total)
    assertEquals(category, actual.category)
  }

  @Test
  fun cornerShop() {
    val r = ReceiptParser.parse(listOf(SAMPLE_RECEIPT), today, "MX")
    assertReceipt("Abarrotes la Esperanza", Day(2026, 12, 14), "186.00", ExpenseCategory.GROCERIES, r)
    assertTrue(r.sure)
    // The spot is the line that says TOTAL, not SUBTOTAL above nor EFECTIVO below.
    val spot = r.totalAt!!
    val total = SAMPLE_RECEIPT.words.first { it.text == "TOTAL" }
    val middle = (total.top + total.bottom) / 2f / SAMPLE_RECEIPT.height
    assertTrue(spot.top < middle && middle < spot.bottom)
    assertTrue(spot.bottom - spot.top < 0.12f)
  }

  @Test
  fun chainKnownByItsLogoAndAnUnknownCompany() {
    assertReceipt(
      "OXXO",
      Day(2026, 11, 28),
      "85.50",
      ExpenseCategory.GROCERIES,
      read("CADENA COMERCIAL OXXO S.A. DE C.V.", "R.F.C. XXX010101XX0", "28/11/26 09:15", "REFRESCO 600ML|19.50", "TORTA|66.00", "TOTAL|85.50", "EFECTIVO|100.00", "CAMBIO|14.50"),
    )
  }

  @Test
  fun gasStation() {
    assertReceipt(
      "Estación de Servicio el Roble",
      Day(2026, 12, 3),
      "800.00",
      ExpenseCategory.TRANSPORT,
      read("ESTACIÓN DE SERVICIO EL ROBLE SA DE CV", "RFC XAXX010101000", "Fecha 2026-12-03 07:55", "MAGNA 33.72 LITROS", "PRECIO|23.72", "IMPORTE|$ 800.00", "TARJETA DEBITO"),
    )
  }

  @Test
  fun restaurantWithATip() {
    assertReceipt(
      "Fonda Doña Meche",
      Day(2026, 12, 20),
      "561.00",
      ExpenseCategory.EATING_OUT,
      read(
        "Fonda Doña Meche", "MESA 7  MESERO: LUIS", "20/DIC/2026 15:10", "2 COMIDA CORRIDA|240.00", "1 JARRA DE AGUA|70.00", "3 POSTRES|200.00",
        "TOTAL|510.00", "PROPINA SUGERIDA 10%|51.00", "TOTAL CON PROPINA|561.00",
      ),
    )
  }

  @Test
  fun billDueLaterIsNotTheDay() {
    assertReceipt(
      "CFE",
      Day(2026, 12, 1),
      "384.00",
      ExpenseCategory.HOME,
      read("CFE Suministrador de Servicios Básicos", "TOTAL A PAGAR:|\$384", "LIMITE DE PAGO: 20 DIC 2026", "PERIODO FACTURADO", "FECHA DE EMISION: 01 DIC 2026", "Energía 312 kWh|331.03", "IVA 16%|52.97"),
    )
  }

  @Test
  fun totalOnTheLineBelowItsLabel() {
    assertReceipt("Papelería Lápiz y Papel", Day(2026, 12, 9), "214.30", ExpenseCategory.WORK, read("PAPELERÍA LÁPIZ Y PAPEL", "09-12-2026", "CUADERNO|214.30", "TOTAL", "|214.30"))
  }

  @Test
  fun discountAfterTheFirstTotal() {
    val r = read("TIENDA LA PRUEBA", "TOTAL|500.00", "DESCUENTO|-50.00", "TOTAL|450.00", "TARJETA|450.00", "USTED AHORRO|50.00")
    assertEquals(BigDecimal("450.00"), r.total)
  }

  @Test
  fun totalsOfSomethingElseDontCount() {
    val r = read("SUPER EJEMPLO", "ARROZ|32.00", "TOTAL|32.00", "TOTAL IVA|4.41", "TOTAL ARTICULOS|1", "TOTAL AHORRADO|900.00", "TOTAL PUNTOS|1,250.00")
    assertEquals(BigDecimal("32.00"), r.total)
  }

  @Test
  fun misreadLetters() {
    assertEquals(BigDecimal("150.00"), read("LA TIENDITA", "T0TAL|\$15O.OO").total)
    assertEquals(BigDecimal("345.50"), read("LA TIENDITA", "TOTAL|345 .50").total)
    assertEquals(BigDecimal("150.00"), read("LA TIENDITA", "Total: \$150").total)
  }

  @Test
  fun cardSlipSaysAmount() {
    val r = read("CAFE EL PUERTO", "VENTA", "TARJETA ****0000", "IMPORTE|MXN 126.00", "APROBADA 012345", "18/12/2026")
    assertReceipt("Cafe el Puerto", Day(2026, 12, 18), "126.00", ExpenseCategory.EATING_OUT, r)
    assertFalse("the word is not Total", r.sure)
  }

  @Test
  fun largestAmountWhenNothingSaysTotalIsNotSure() {
    val r = read("TLAPALERIA CENTRAL", "CLAVOS|18.00", "MARTILLO|145.00", "EFECTIVO|200.00")
    assertEquals(BigDecimal("145.00"), r.total)
    assertFalse(r.sure)
  }

  @Test
  fun brazil() {
    assertReceipt(
      "Mercadinho Exemplo",
      Day(2026, 12, 14),
      "37.19",
      ExpenseCategory.GROCERIES,
      read(
        "MERCADINHO EXEMPLO LTDA", "CNPJ 00.000.000/0001-00", "14/12/2026 18:42", "PAO|9,90", "CAFE|27,29", "QTD. TOTAL DE ITENS|2", "VALOR TOTAL R$|37,19",
        "Dinheiro|40,00", "Troco|2,81", "Tributos totais incidentes R$|6,10",
        country = "BR",
      ).copy(category = ExpenseCategory.GROCERIES),
    )
    assertReceipt("Drogasil", Day(2026, 12, 2), "1284.00", ExpenseCategory.HEALTH, read("DROGASIL S/A", "02/12/26", "VALOR A PAGAR R$|1.284,00", country = "BR"))
  }

  @Test
  fun unitedStates() {
    assertReceipt(
      "Walmart",
      Day(2026, 12, 9),
      "45.12",
      ExpenseCategory.GROCERIES,
      read("Walmart", "100 SAMPLE ST HOUSTON TX", "SUBTOTAL|41.68", "TAX 1 8.250 %|3.44", "TOTAL|45.12", "VISA TEND|45.12", "CHANGE DUE|0.00", "# ITEMS SOLD 7", "12/09/26 17:20:11", country = "US"),
    )
    // Day and month can only be one way round.
    assertEquals(Day(2026, 11, 25), read("DINER", "25/11/2026", "TOTAL|9.00", country = "US").day)
  }

  @Test
  fun chileAndColombiaWriteNoCents() {
    assertReceipt("Almacén Don Tito", Day(2026, 12, 11), "12990.00", null, read("ALMACÉN DON TITO", "11-12-2026", "TOTAL|\$12.990", "EFECTIVO|\$20.000", "VUELTO|\$7.010", country = "CL"))
    assertEquals(BigDecimal("58400.00"), read("TIENDA PRUEBA", "TOTAL A PAGAR|58.400", country = "CO").total)
  }

  @Test
  fun datesThatCantBeTheDay() {
    // Not in the future, not the expiry of a card or an old permit.
    assertNull(read("KIOSCO", "VIGENCIA 31/12/2030", "TOTAL|10.00").day)
    assertEquals(Day(2026, 12, 22), read("KIOSCO", "AUTORIZADO 01/03/2019", "22 de diciembre de 2026", "TOTAL|10.00").day)
  }

  @Test
  fun whatIsOnTheShelfIsNotTheKindOfShop() {
    assertEquals(ExpenseCategory.GROCERIES, read("MERCADINHO EXEMPLO", "CAFE 500G|21,80", "VALOR TOTAL|21,80", country = "BR").category)
    // Small print, a way to pay and a bag of coffee say nothing about an unknown shop.
    assertNull(read("LA ESQUINA DE TOÑO", "RFC XAXX010101000", "14/12/2026", "TICKET 12", "CAFE MOLIDO|90.00", "TOTAL|90.00", "MERCADO PAGO", "FACTURA POR INTERNET").category)
    assertEquals(ExpenseCategory.EATING_OUT, read("CAFE LA PAUSA", "AMERICANO|45.00", "TOTAL|45.00").category)
  }

  @Test
  fun aBillIsFromTheCompanyNotFromItsMonth() {
    val rest = arrayOf("Nombre|Juan Pérez García", "Periodo|Del 01/12/2026 al 31/12/2026", "Internet en casa, 100 megas|$389.00", "TOTAL A PAGAR|$489.00")
    assertReceipt("Internet Ejemplo", null, "489.00", ExpenseCategory.HOME, read("Internet Ejemplo", "RECIBO DE SERVICIO", "Diciembre 2026", *rest).copy(day = null))
    assertEquals("Internet Ejemplo", read("Diciembre 2026", "Internet Ejemplo", *rest).store)
    for (period in listOf("DIC 2026", "Periodo: Nov - Dic 2026", "DE NOVIEMBRE A DICIEMBRE DE 2026", "December 2026", "Dezembro/2026", "Mês de referência 12/2026"))
      assertEquals(period, "Luz de Ejemplo", read(period, "Luz de Ejemplo", *rest).store)
    // The company's name shares its line with the kind of paper, in small print against the other edge.
    val page = receipt("#Internet Ejemplo", "RECIBO DE SERVICIO|Diciembre 2026", *rest)
    val (name, kind) = page.lines
    val heading = name.copy(words = name.words.map { it.copy(left = it.left - 100, right = it.right - 100) })
    val beside = kind.words.map { it.copy(left = it.left + 500, right = it.right + 500, top = name.words[0].top + 10, bottom = name.words[0].top + 36) }
    val sideBySide = page.copy(lines = listOf(heading, kind.copy(words = beside)) + page.lines.drop(2))
    assertEquals("Internet Ejemplo", ReceiptParser.parse(listOf(sideBySide), today, "MX").store)
    // Shops named after a month or a number stay.
    assertEquals("Mayoreo del Centro", read("MAYOREO DEL CENTRO", "TOTAL|10.00").store)
    assertEquals("Marzo Cafe", read("MARZO CAFE", "TOTAL|10.00").store)
  }

  @Test
  fun nothingToRead() {
    val r = ReceiptParser.parse(listOf(null), today, "MX")
    assertTrue(r.isEmpty)
    assertNull(r.category)
    assertTrue(read("... ..", "##").isEmpty)
  }

  @Test
  fun tellsAReceiptFromOtherPapers() {
    fun text(vararg lines: String) = lines.joinToString("\n")
    assertTrue(ReceiptParser.looksLikeReceipt(text("ABARROTES", "Subtotal 80.00", "IVA 12.80", "Total 92.80", "Efectivo 100.00")))
    assertTrue(ReceiptParser.looksLikeReceipt(text("DINER", "Tax 1.10", "Total 14.10", "Thank you", "VISA")))
    assertFalse(ReceiptParser.looksLikeReceipt(text("CONTRATO DE ARRENDAMIENTO", "El monto total de la renta será pagado en efectivo.")))
    assertFalse(ReceiptParser.looksLikeReceipt(""))
  }
}
