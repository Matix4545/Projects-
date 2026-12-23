package app.plainscan.data

import app.plainscan.ui.common.formatMoney
import java.math.BigDecimal
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What changes with the country, and not only with the language. */
class CountryTest {
  @After
  fun backToMexico() = expect(AppLanguage.SPANISH, "MX")

  private fun expect(language: AppLanguage, country: String) {
    AppLanguage.current = language
    AppLanguage.country = country
  }

  @Test
  fun spanishIsMexicanUnlessThePhoneIsFromElsewhere() {
    val spanish = AppLanguage.SPANISH
    assertEquals("MX", spanish.countryFor("MX"))
    assertEquals("CO", spanish.countryFor("CO"))
    // Phones set to "Español (Estados Unidos)" or "(Latinoamérica)".
    assertEquals("MX", spanish.countryFor("US"))
    assertEquals("MX", spanish.countryFor("419"))
    assertEquals("MX", spanish.countryFor(""))
    assertEquals("BR", AppLanguage.PORTUGUESE.countryFor("PT"))
    assertEquals("US", AppLanguage.ENGLISH.countryFor(""))
    assertEquals("es-CO", spanish.tagIn("CO"))
  }

  @Test
  fun idsGoOnTheSheetEachCountryPrintsOn() {
    for ((country, a4) in listOf("MX" to false, "US" to false, "CO" to false, "BR" to true, "AR" to true, "GB" to true)) {
      AppLanguage.country = country
      assertEquals(country, a4, AppLanguage.printsOnA4)
    }
  }

  @Test
  fun onlyInMexicoIsAnIdCardAnIne() {
    assertEquals("INE", Paper.ID_CARD.fileName)
    assertTrue(Paper.TAX_STATUS in Paper.suggestions(AppLanguage.SPANISH))
    expect(AppLanguage.SPANISH, "AR")
    assertEquals("Identificacion", Paper.ID_CARD.fileName)
    assertFalse(Paper.TAX_STATUS in Paper.suggestions(AppLanguage.SPANISH))
    expect(AppLanguage.PORTUGUESE, "BR")
    assertEquals("RG", Paper.ID_CARD.fileName)
  }

  @Test
  fun brazilianIdsAreDrawnAtTheirOwnSizes() {
    fun longSide(w: Int, h: Int, format: CardFormat) = IdCardSheet.realSize(w, h, format).let { maxOf(it.first, it.second) }
    val mm = IdCardSheet::mmToPx
    assertEquals(mm(102f), longSide(1020, 680, CardFormat.BRAZIL), 1f) // RG
    assertEquals(mm(85.6f), longSide(856, 540, CardFormat.BRAZIL), 1f) // CIN, a card
    assertEquals(mm(120f), longSide(850, 1200, CardFormat.BRAZIL), 1f) // CNH, open
    assertEquals(mm(85f), longSide(850, 600, CardFormat.BRAZIL), 1f) // CNH, folded
    assertEquals(mm(85.6f), longSide(856, 540, CardFormat.CARD), 1f)
    assertEquals(mm(125f), longSide(1250, 880, CardFormat.PASSPORT), 1f)
  }

  @Test
  fun recognizesThePapersOfEachCountry() {
    fun detect(text: String) = DocNames.detect(text)
    assertEquals(Paper.ID_CARD, detect("REPÚBLICA FEDERATIVA DO BRASIL Registro Geral 12.345.678-9 Nome"))
    assertEquals(Paper.LICENSE, detect("Carteira Nacional de Habilitação"))
    assertEquals(Paper.BOLETO, detect("Beneficiário Escola Exemplo Nosso número 123 Vencimento 10/12/2026"))
    assertEquals(Paper.INSS, detect("INSS Extrato Previdenciário CNIS"))
    assertEquals(Paper.COMPANY_ID, detect("COMPROVANTE DE INSCRIÇÃO E DE SITUAÇÃO CADASTRAL"))
    assertEquals(Paper.POWER_BILL, detect("Enel Distribuição São Paulo consumo 210 kWh"))
    assertEquals(Paper.W2, detect("Form W-2 Wage and Tax Statement 2026"))
    assertEquals(Paper.TAX_RETURN, detect("Form 1040 U.S. Individual Income Tax Return"))
    assertEquals(Paper.CONTRACT, detect("RESIDENTIAL LEASE AGREEMENT"))
    assertEquals(Paper.ID_CARD, detect("REPÚBLICA DE COLOMBIA Cédula de Ciudadanía"))
  }

  @Test
  fun writesReaisTheBrazilianWay() {
    assertEquals("R$\u00A01.284,00", formatMoney(BigDecimal("1284"), AppLanguage.PORTUGUESE))
  }

  @Test
  fun writesPesosAsEachCountryDoes() {
    val amount = BigDecimal("-1284.50")
    assertEquals("−$1,284.50", formatMoney(amount))
    assertEquals("−$1,284.50", formatMoney(amount, AppLanguage.ENGLISH, "CO"))
    assertEquals("−$1.284,50", formatMoney(amount, AppLanguage.SPANISH, "CO"))
    assertEquals("$45.900", formatMoney(BigDecimal("45900.00"), AppLanguage.SPANISH, "CL"))
    // Soles or dollars: not for the app to guess.
    assertEquals("−1,284.50", formatMoney(amount, AppLanguage.SPANISH, "PE"))
  }
}
