package app.plainscan.ocr

import app.plainscan.contact.SAMPLE_CARD
import app.plainscan.contact.big
import app.plainscan.contact.card
import app.plainscan.contact.small
import app.plainscan.contact.storeCard
import app.plainscan.data.AppLanguage
import app.plainscan.data.DocKind
import app.plainscan.data.Paper
import app.plainscan.data.ScanDocument
import app.plainscan.expense.SAMPLE_RECEIPT
import app.plainscan.expense.receipt
import app.plainscan.expense.storeReceipt
import app.plainscan.statement.SAMPLE_STATEMENT
import app.plainscan.statement.statementPage
import app.plainscan.statement.storeStatement
import java.io.File
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Telling what was scanned, with papers of people and places that don't exist. */
class RecognizerTest {
  private fun found(vararg pages: PageWords?) = Recognizer.found(pages.toList(), pages.size)

  private fun paper(page: PageWords) = Recognizer.paper(listOf(page.text()))

  @Test
  fun `cards with and without an e-mail`() {
    assertEquals(Found.BUSINESS_CARD, found(SAMPLE_CARD))
    for (language in AppLanguage.entries) assertEquals(language.name, Found.BUSINESS_CARD, found(storeCard(language)))
    // What many people hand out: a name, a trade and a number.
    assertEquals(Found.BUSINESS_CARD, found(idCard("JUAN PÉREZ MUESTRA\nPlomero y electricista\n\nCel. 664 555 0100")))
    assertEquals(Found.BUSINESS_CARD, found(idCard("Ing. Rosa Ejemplo Díaz\n\nTel. 81 5555 0123\nCol. Centro, Monterrey, N.L.")))
    assertEquals(Found.BUSINESS_CARD, found(idCard("Carlos Muestra\nInstagram: @carlosmuestra\nwww.carlosmuestra.mx\n\n33 5555 0100")))
    // And a shop that names nobody.
    assertEquals(
      Found.BUSINESS_CARD,
      found(card(listOf(big("Ferretería El Ejemplo")), listOf(small("Calle Muestra 45, Puebla, Pue."), small("Ventas: 222 555 0100"), small("facebook.com/ferreteriaelejemplo")))),
    )
  }

  @Test
  fun `cards that mention what other papers are known by`() {
    assertEquals(Found.BUSINESS_CARD, found(idCard("Dra. Laura Muestra Ruiz\nPediatra\nCédula Profesional 0000000\n\nConsultorio 4, Torre Médica\nCitas: 55 5555 0100")))
    assertEquals(Found.BUSINESS_CARD, found(idCard("TELMEX\n\nMario Ejemplo Soto\nEjecutivo de Ventas\n\n55 5555 0100\nmario@ejemplo.mx")))
    assertEquals(Found.BUSINESS_CARD, found(idCard("INSTITUTO NACIONAL ELECTORAL\n\nLic. Elena Muestra\nCoordinadora de Área\n\nTel. 55 5555 0100\nelena@ejemplo.org.mx")))
  }

  @Test
  fun `both sides of a card, or two cards`() {
    val logo = idCard("Grupo Ejemplo\n\nwww.grupoejemplo.mx")
    val person = idCard("Lic. Daniela Ortiz\nRecursos Humanos\n\ndaniela@grupoejemplo.mx\n+52 55 5555 0188")
    assertEquals(Found.BUSINESS_CARD, found(logo, person))
    assertEquals(Found.BUSINESS_CARD, found(person, logo))
    assertNull(found(person, SAMPLE_CARD))
    assertNull(found(person, person, person))
  }

  @Test
  fun `papers with a name and a phone that aren't cards`() {
    assertNull(found(idCard("DESTINATARIO\nJuan Pérez Muestra\nCalle Muestra 45, Col. Centro\nC.P. 72000 Puebla\nTel. 222 555 0100")))
    assertNull(found(idCard("Juan Pérez Muestra\nCalle Muestra 45, Col. Centro\nTel. 222 555 0100")))
    assertNull(found(sheet("Dr. Luis Ejemplo\nMédico General\nTel. 55 5555 0100\n\nPaciente: Ana Muestra  Edad: 30\n\nParacetamol 500 mg cada 8 horas")))
    assertNull(found(sheet("Estimada Sra. Ruiz:\n\nLe escribo por la renta del local.\n\nAtentamente\nLic. Ana Muestra\nAbogada\n55 5555 0100\nana@ejemplo.mx")))
    assertNull(found(sheet("Lista del súper\nleche, huevo, tortillas\nllamar a mamá 55 5555 0100")))
    // A letterhead: as short as a card, and printed as small as on any sheet.
    assertNull(found(sheet("Constructora Ejemplo S.A. de C.V.\nArq. Ana Muestra\nDirectora\n55 5555 0100 ana@ejemplo.mx")))
  }

  @Test
  fun `receipts of all sorts`() {
    assertEquals(Found.RECEIPT, found(SAMPLE_RECEIPT))
    for (language in AppLanguage.entries) assertEquals(language.name, Found.RECEIPT, found(storeReceipt(language)))
    val slip = receipt("BANCO EJEMPLO", "FONDA MUESTRA", "AFILIACION: 0000000", "TERMINAL: 000", "VENTA", "VISA ****0000", "APROBADA", "AUTORIZACION: 000000", "IMPORTE|\$350.00")
    assertEquals(Paper.RECEIPT, paper(slip))
    val office = receipt("#MUNICIPIO DE EJEMPLO", "TESORERIA MUNICIPAL", "RECIBO DE PAGO", "FOLIO: 000123", "FECHA: 14/12/2026", "CONTRIBUYENTE: ANA MUESTRA", "PREDIAL 2026|1,250.00", "TOTAL|\$1,250.00")
    assertEquals(Found.RECEIPT, found(office))
    // The bill for the electricity is an expense too, and keeps the name it is known by.
    val power = receipt("#CFE", "SUMINISTRADOR DE SERVICIOS BASICOS", "NO. DE SERVICIO: 000 000 000 000", "CONSUMO|250 kWh", "TOTAL A PAGAR|\$486.00", "FECHA LIMITE: 20 DIC 2026")
    assertEquals(Paper.POWER_BILL, paper(power))
    assertEquals(Found.RECEIPT, found(power))
  }

  @Test
  fun `tickets that mention invoices and statements`() {
    val shop = receipt("#TIENDA EJEMPLO", "LECHE|28.50", "SUBTOTAL|24.57", "IVA|3.93", "TOTAL|\$28.50", "EFECTIVO|30.00", "CAMBIO|1.50", "OBTENGA SU CFDI EN FACTURAS.EJEMPLO.MX")
    assertEquals(Paper.RECEIPT, paper(shop))
    assertEquals(Found.RECEIPT, found(shop))
    val card = receipt("#CAFE MUESTRA", "TOTAL|\$85.00", "TARJETA VISA 0000", "PROPINA|0.00", "ESTE CARGO APARECERA EN SU ESTADO DE CUENTA")
    assertEquals(Paper.RECEIPT, paper(card))
    assertEquals(Paper.INVOICE, paper(sheet("FACTURA\nFolio fiscal: 0000\nUso CFDI: G03\nSubtotal 100.00\nIVA 16.00\nTotal 116.00")))
  }

  @Test
  fun `what has a total but hasn't been paid, or has none`() {
    assertNull(found(sheet("COTIZACIÓN\nServicio de pintura\nSubtotal 1,000.00\nIVA 160.00\nTotal 1,160.00")))
    assertNull(found(sheet("Presupuesto de obra\nMateriales 1,000.00\nIVA 160.00\nSubtotal 1,000.00\nTotal 1,160.00")))
    assertNull(paper(sheet("Reporte de ventas\nEl total de visitas subió en diciembre.")))
    val unread = receipt("#TIENDA EJEMPLO", "SUBTOTAL", "IVA", "TOTAL", "EFECTIVO", "CAMBIO")
    // It is a receipt, but with nothing to write down.
    assertEquals(Paper.RECEIPT, paper(unread))
    assertNull(found(unread))
  }

  @Test
  fun `two receipts in one scan are left to the person`() {
    assertNull(found(SAMPLE_RECEIPT, storeReceipt(AppLanguage.ENGLISH)))
    assertNull(found(SAMPLE_RECEIPT, SAMPLE_RECEIPT, SAMPLE_RECEIPT))
  }

  @Test
  fun `statements`() {
    assertEquals(Found.STATEMENT, found(*SAMPLE_STATEMENT.toTypedArray()))
    // Only the first pages are looked at, however many there are.
    assertEquals(Found.STATEMENT, Recognizer.found(SAMPLE_STATEMENT, 14))
    assertEquals(Found.STATEMENT, found(storeStatement(AppLanguage.SPANISH)))
    assertNull(found(sheet("Para el trámite traiga su INE, un recibo de luz y su último estado de cuenta.")))
  }

  @Test
  fun `the ID, by one side or both`() {
    assertEquals(Found.ID_CARD, found(idCard(INE_FRONT)))
    assertEquals(Found.ID_CARD, found(*SAMPLE_INE.toTypedArray()))
    assertEquals(Found.ID_CARD, found(*SAMPLE_INE.reversed().toTypedArray()))
    // Whatever the back says, as long as it isn't another paper.
    assertEquals(Found.ID_CARD, found(idCard(INE_FRONT), idCard("0000000000000")))
    assertNull(found(idCard(INE_FRONT), SAMPLE_RECEIPT))
    assertNull(found(idCard(INE_FRONT), SAMPLE_CARD))
    assertNull(found(*SAMPLE_INE.toTypedArray(), idCard("Hoja")))
    assertEquals(Found.ID_CARD, found(idCard("ESTADO DE EJEMPLO\nLICENCIA DE CONDUCIR\nAUTOMOVILISTA\n\nAna Muestra\nVigencia 2028")))
  }

  @Test
  fun `the photocopy of an ID stays a sheet`() {
    assertEquals(Paper.ID_CARD, paper(sheet(INE_FRONT)))
    assertNull(found(sheet(INE_FRONT)))
    // Even on A4, or on half a sheet, which are shaped nearly like a card.
    assertNull(found(paperOf(INE_FRONT, 3508, 2480, 30)))
    assertNull(found(paperOf(INE_FRONT, 2550, 1650, 26)))
  }

  @Test
  fun `the passport, on its own`() {
    assertEquals(Found.PASSPORT, found(SAMPLE_PASSPORT))
    // Open, with the page above: that is no longer the size of the page with the photo.
    val open = paperOf(PASSPORT_PAGE, 1750, 2464, 44)
    assertEquals(Paper.PASSPORT, paper(open))
    assertNull(found(open))
    // Any country's, by the two lines at the foot.
    assertEquals(Paper.PASSPORT, paper(sheet("REPÚBLICA DE EJEMPLO\nP<UTOMUESTRA<<ANA<<<<<<<<<<<\nL000000000UTO9001017F3401019<<<<<<<00")))
  }

  @Test
  fun `papers that only talk about an ID`() {
    val contract =
      "CONTRATO DE ARRENDAMIENTO\n" + "Comparece Ana Muestra, quien se identifica con credencial para votar del Instituto Nacional Electoral y con pasaporte de México. ".repeat(9) + "\nCLÁUSULA PRIMERA"
    assertEquals(Paper.CONTRACT, paper(sheet(contract)))
    assertNull(found(sheet(contract)))
  }

  @Test
  fun `nothing to go by`() {
    assertNull(found(null))
    assertNull(Recognizer.found(emptyList(), 3))
    assertNull(found(statementPage()))
    assertNull(Recognizer.paper(listOf("", "")))
  }

  @Test
  fun `names say whose it is`() {
    val day = Calendar.getInstance().apply { set(2026, 11, 15, 12, 0, 0) }.timeInMillis
    assertEquals("Tarjeta_Ana_Lopez_Garcia", Recognizer.nameOf(Paper.BUSINESS_CARD, listOf(SAMPLE_CARD), day))
    assertEquals("Recibo_Abarrotes_la_Esperanza_Dic2026", Recognizer.nameOf(Paper.RECEIPT, listOf(SAMPLE_RECEIPT), day))
    assertEquals("INE_Dic2026", Recognizer.nameOf(Paper.ID_CARD, SAMPLE_INE, day))
    // With no words at hand, what it is and when.
    assertEquals("Recibo_Dic2026", Recognizer.nameOf(Paper.RECEIPT, listOf(null), day))
    assertEquals("Tarjeta_Dic2026", Recognizer.nameOf(Paper.BUSINESS_CARD, emptyList(), day))
  }

  @Test
  fun `each in its place`() {
    fun kind(name: String, text: String = "") =
      DocKind.of(ScanDocument("1", name, 0, 0, listOf("p.jpg"), if (text.isEmpty()) emptyMap() else mapOf("p.jpg" to text), File("/none")))
    assertEquals(DocKind.CONTACT, kind("Tarjeta_Ana_Lopez"))
    assertEquals(DocKind.CONTACT, kind("Business_Card_Ana_Lopez"))
    // Whatever the person calls it.
    assertEquals(DocKind.CONTACT, kind("El del taller", SAMPLE_CARD.text()))
    assertEquals(DocKind.BILL, kind("Cena con Luis", SAMPLE_RECEIPT.text()))
    assertEquals(DocKind.OTHER, kind("Tarjeta_Circulacion_Dic2026"))
    assertEquals(DocKind.OTHER, kind("Tarjeta de circulación"))
    assertEquals(DocKind.BANK, kind("Tarjeta de crédito"))
  }
}
