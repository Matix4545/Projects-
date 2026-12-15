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
}
