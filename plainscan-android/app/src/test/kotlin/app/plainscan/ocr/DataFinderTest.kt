package app.plainscan.ocr

import app.plainscan.ocr.DataFinder.Found
import app.plainscan.ocr.DataFinder.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataFinderTest {
  // HEGG560427MVZRRL04 is the example in RENAPO's CURP instructions; CFE370814QI0 and
  // TME840315KT6 are the RFCs printed on every CFE and Telmex bill.

  @Test
  fun findsAValidCurp() {
    assertEquals(listOf(Found(Kind.CURP, "HEGG560427MVZRRL04")), DataFinder.find("CURP: HEGG560427MVZRRL04"))
  }

  @Test
  fun fixesLookAlikeCharacters() {
    // OCR read a zero as the letter O.
    assertEquals(listOf(Found(Kind.CURP, "HEGG560427MVZRRL04")), DataFinder.find("CURP HEGG56O427MVZRRL04"))
  }

  @Test
  fun readsPastAGluedLabel() {
    assertTrue(DataFinder.find("CURPHEGG560427MVZRRL04").contains(Found(Kind.CURP, "HEGG560427MVZRRL04")))
  }

  @Test
  fun rejectsAWrongCheckDigit() {
    assertTrue(DataFinder.find("CURP HEGG560427MVZRRL05").isEmpty())
    assertTrue(DataFinder.find("RFC CFE370814QI1").isEmpty())
  }

  @Test
  fun findsRfcsOfCompaniesAndPeople() {
    val found = DataFinder.find("Emisor RFC: CFE370814QI0 · Receptor: GODE561231GR8 · Telmex TME840315KT6")
    assertEquals(
      listOf(Found(Kind.RFC, "CFE370814QI0"), Found(Kind.RFC, "GODE561231GR8"), Found(Kind.RFC, "TME840315KT6")),
      found,
    )
    assertEquals(listOf(Found(Kind.RFC, "XAXX010101000")), DataFinder.find("RFC genérico XAXX010101000"))
  }

  @Test
  fun aCurpIsNotAlsoReportedAsAnRfc() {
    assertFalse(DataFinder.find("HEGG560427MVZRRL04").any { it.kind == Kind.RFC })
  }

  @Test
  fun findsAClabeEvenWithSpaces() {
    assertEquals(listOf(Found(Kind.CLABE, "032180000118359719")), DataFinder.find("CLABE 032 180 000118359719"))
    assertEquals(listOf(Found(Kind.CLABE, "002010077777777771")), DataFinder.find("Cuenta CLABE: 0020 1007 7777 7777 71"))
    assertTrue(DataFinder.find("Folio 123456789012345678").isEmpty())
  }

  @Test
  fun findsAnNssOnlyWhenTheTextIsAboutIt() {
    // 11 digits passing the Luhn check, as IMSS numbers do.
    assertEquals(listOf(Found(Kind.NSS, "12345678903")), DataFinder.find("Número de Seguridad Social (NSS): 1234567890-3"))
    assertTrue(DataFinder.find("Teléfono 12345678903").isEmpty())
  }

  @Test
  fun findsTheClaveDeElector() {
    assertEquals(listOf(Found(Kind.CLAVE_ELECTOR, "GMVLMR80070501M100")), DataFinder.find("CLAVE DE ELECTOR GMVLMR80070501M100"))
  }

  // Numbers of public bodies, or the examples in the official instructions.

  @Test
  fun findsBrazilianTaxNumbers() {
    assertEquals(listOf(Found(Kind.CPF, "529.982.247-25")), DataFinder.find("CPF 529.982.247-25"))
    assertEquals(listOf(Found(Kind.CPF, "529.982.247-25")), DataFinder.find("CPF: 52998224725"))
    assertTrue(DataFinder.find("Protocolo 52998224725").isEmpty())
    assertTrue(DataFinder.find("CPF 529.982.247-26 e 111.111.111-11").isEmpty())
    // Banco do Brasil.
    assertEquals(listOf(Found(Kind.CNPJ, "00.000.000/0001-91")), DataFinder.find("CNPJ 00.000.000/0001-91"))
    // The example with letters that the Receita Federal gives.
    assertEquals(listOf(Found(Kind.CNPJ, "12.ABC.345/01DE-35")), DataFinder.find("CNPJ: 12.ABC.345/01DE-35"))
    assertTrue(DataFinder.find("CNPJ: 12.ABC.345/01DE-36").isEmpty())
    assertEquals(listOf(Found(Kind.PIS, "23795126955")), DataFinder.find("PIS/PASEP 237.95126.95-5"))
    assertEquals(listOf(Found(Kind.PIS, "26827649960")), DataFinder.find("NIS: 268.27649.96-0"))
    assertTrue(DataFinder.find("PIS 237.95126.95-4").isEmpty())
  }

  @Test
  fun findsTheDigitsThatPayABoletoOrABill() {
    assertEquals(
      listOf(Found(Kind.BOLETO, "00190500954014481606906809350314337370000000100")),
      DataFinder.find("Banco do Brasil 001-9\n00190.50095 40144.816069 06809.350314 3 37370000000100"),
    )
    assertTrue(DataFinder.find("00190.50095 40144.816069 06809.350314 4 37370000000100").isEmpty())
    assertEquals(
      listOf(Found(Kind.BOLETO, "846700000017435900240209024050002435842210108119")),
      DataFinder.find("84670000001-7 43590024020-9 02405000243-5 84221010811-9"),
    )
  }

  @Test
  fun findsSouthAmericanTaxNumbers() {
    assertEquals(listOf(Found(Kind.CUIT, "33-69345023-9")), DataFinder.find("AFIP CUIT 33-69345023-9"))
    assertEquals(listOf(Found(Kind.RUT, "60.803.000-K")), DataFinder.find("Servicio de Impuestos Internos RUT 60.803.000-K"))
    assertEquals(listOf(Found(Kind.RUC, "20131312955")), DataFinder.find("SUNAT RUC 20131312955"))
    assertEquals(listOf(Found(Kind.NIT, "890903938-8")), DataFinder.find("Bancolombia NIT 890.903.938-8"))
    assertTrue(DataFinder.find("CUIT 33-69345023-8 RUT 60.803.000-1 RUC 20131312954 NIT 890.903.938-7").isEmpty())
  }

  @Test
  fun findsAmericanNumbersOnlyNextToTheirName() {
    // The Federal Reserve Bank of Boston's own routing number.
    assertEquals(listOf(Found(Kind.ROUTING, "011000015")), DataFinder.find("Routing number 011000015"))
    assertTrue(DataFinder.find("Order 011000015").isEmpty())
    assertTrue(DataFinder.find("Routing number 011000016").isEmpty())
    assertEquals(listOf(Found(Kind.EIN, "12-3456789")), DataFinder.find("Employer identification number (EIN) 12-3456789"))
    assertEquals(listOf(Found(Kind.SSN, "123-45-6789")), DataFinder.find("Social security number 123-45-6789"))
    assertTrue(DataFinder.find("Social security number 000-45-6789, 923-45-6789").isEmpty())
  }
}
