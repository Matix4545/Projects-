package app.plainscan.contact

import app.plainscan.contact.CardPhone.Kind.FAX
import app.plainscan.contact.CardPhone.Kind.MOBILE
import app.plainscan.contact.CardPhone.Kind.WORK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up cards laid out in the usual ways. No name, number or address belongs to anyone. */
class ContactParserTest {
  private fun parse(vararg blocks: List<Printed>, country: String = "MX") = ContactParser.parse(listOf(card(*blocks)), country)

  private fun CardPhone.said() = number to kind

  @Test
  fun `an ordinary card from Mexico`() {
    val card = ContactParser.parse(listOf(SAMPLE_CARD), "MX")
    assertEquals("Ana López García", card.name)
    assertEquals("Constructora del Valle", card.company)
    assertEquals("Directora de Proyectos", card.jobTitle)
    assertEquals(listOf("55 5555 0100,12" to WORK, "55 5555 0199" to MOBILE), card.phones.map { it.said() })
    assertEquals(listOf("ana.lopez@delvalle.example.com"), card.emails)
    assertEquals("www.delvalle.example.com", card.website)
    assertEquals("Av. Ejemplo 123, Piso 4, Col. Centro, 06000 Ciudad de México", card.address)
  }

  @Test
  fun `a name in capitals over two lines, larger than the company`() {
    val card =
      parse(
        listOf(big("JOSÉ LUIS"), big("DE LA CRUZ PÉREZ")),
        listOf(small("GERENTE DE VENTAS"), small("ZONA NORTE")),
        listOf(small("Aceros Ejemplo, S.A. de C.V.")),
        listOf(small("T. 81 5555 0101"), small("M. 81 5555 0102"), small("jdelacruz@acerosejemplo.com.mx")),
      )
    assertEquals("José Luis de la Cruz Pérez", card.name)
    assertEquals("GERENTE DE VENTAS", card.jobTitle)
    assertEquals("Aceros Ejemplo, S.A. de C.V.", card.company)
    assertEquals(listOf(WORK, MOBILE), card.phones.map { it.kind })
    assertEquals("", card.website)
  }

  @Test
  fun `a doctor's licence numbers are not phones or an address`() {
    val card =
      parse(
        listOf(Printed("Dra. Laura Méndez Ruiz", 40), small("Cardióloga"), small("Céd. Prof. 12345678  Céd. Esp. 87654321")),
        listOf(small("Citas: (55) 5555-0133"), small("WhatsApp 55 5555 0134")),
        listOf(small("Hospital Ejemplo, Torre B, Consultorio 402")),
      )
    assertEquals("Laura Méndez Ruiz", card.name)
    assertEquals("Cardióloga", card.jobTitle)
    assertEquals(listOf("(55) 5555-0133" to WORK, "55 5555 0134" to MOBILE), card.phones.map { it.said() })
    assertEquals("Hospital Ejemplo, Torre B, Consultorio 402", card.address)
  }

  @Test
  fun `labels in a column of their own`() {
    val card =
      parse(
        listOf(big("Pedro Ramírez Soto"), small("Contador Público")),
        listOf(
          small("Tel."), Printed("33 5555 0141", 26, x = 200, sameRow = true),
          small("Cel."), Printed("33 5555 0142", 26, x = 200, sameRow = true),
          small("Fax"), Printed("33 5555 0143", 26, x = 200, sameRow = true),
        ),
      )
    assertEquals(listOf("33 5555 0141" to WORK, "33 5555 0142" to MOBILE, "33 5555 0143" to FAX), card.phones.map { it.said() })
    assertEquals("Pedro Ramírez Soto", card.name)
    assertEquals("Contador Público", card.jobTitle)
  }

  @Test
  fun `the ways phones are written`() {
    fun phones(text: String, country: String = "MX") = parse(listOf(small(text)), country = country).phones.map { it.said() }
    assertEquals(listOf("+52 55 5555 0100" to WORK), phones("Tel: (+52) 55 5555 0100"))
    assertEquals(listOf("+52 (55) 5555-0100" to WORK), phones("+52 (55) 5555-0100"))
    // Prefixes Mexico no longer dials.
    assertEquals(listOf("(55) 5555 0100" to WORK), phones("Tel. 01 (55) 5555 0100"))
    assertEquals(listOf("55 5555 0100" to MOBILE), phones("Cel. 044 55 5555 0100"))
    assertEquals(listOf("800 555 0100" to WORK), phones("01 800 555 0100"))
    assertEquals(listOf("55 5555 0100" to MOBILE, "55 5555 0101" to MOBILE), phones("Cel. 55 5555 0100 / 55 5555 0101"))
    assertEquals(listOf("55 5555 0100" to WORK, "55 5555 0101" to WORK), phones("Tels. 55 5555 0100 - 55 5555 0101"))
    assertEquals(listOf("55 5555 0100" to WORK, "55 5555 0109" to FAX), phones("Tel. 55 5555 0100 Fax 55 5555 0109"))
    assertEquals(listOf("55 5555 0100" to WORK), phones("C.P. 06000 Tel. 55 5555 0100"))
    assertEquals(listOf("(11) 95555-0100" to MOBILE), phones("CEP 01000-000 (11) 95555-0100", "BR"))
    assertEquals(listOf("(713) 555-0100" to WORK), phones("Houston, TX 77002 (713) 555-0100", "US"))
    assertEquals(emptyList<Any>(), phones("CNPJ 12.345.678/0001-90", "BR"))
    assertEquals(emptyList<Any>(), phones("RFC: XAXX010101000"))
  }

  @Test
  fun `mistakes of the reader in the mail and the page`() {
    val card = parse(listOf(big("Rosa Núñez")), listOf(small("E-mail: Rosa.Nunez @ ejemplo,com .mx"), small("www. ejemplo.com.mx")))
    assertEquals(listOf("rosa.nunez@ejemplo.com.mx"), card.emails)
    assertEquals("www.ejemplo.com.mx", card.website)
    // The logo couldn't be read, but the page says whose card it is.
    assertEquals("Ejemplo", card.company)
  }

  @Test
  fun `a card from Brazil`() {
    val card =
      parse(
        listOf(big("Advocacia Exemplo")),
        listOf(Printed("João Pereira dos Santos", 40), small("Advogado - OAB/SP 123456")),
        listOf(small("(11) 3555-0100"), small("(11) 95555-0100"), small("joao@advexemplo.com.br")),
        listOf(small("Rua Exemplo, 123 - Sala 45"), small("Centro - São Paulo - SP"), small("CEP 01000-000")),
        country = "BR",
      )
    assertEquals("João Pereira dos Santos", card.name)
    assertEquals("Advocacia Exemplo", card.company)
    assertEquals("Advogado", card.jobTitle)
    assertEquals(listOf("(11) 3555-0100" to WORK, "(11) 95555-0100" to MOBILE), card.phones.map { it.said() })
    assertEquals("Rua Exemplo, 123 - Sala 45, Centro - São Paulo - SP, CEP 01000-000", card.address)
  }

  @Test
  fun `a card from the United States`() {
    val card =
      parse(
        listOf(big("Sample Realty Group LLC")),
        listOf(Printed("Emily Carter, MBA", 40), small("Senior Real Estate Agent")),
        listOf(small("O: (713) 555-0100 x204"), small("C: 713.555.0101"), small("emily@samplerealty.com"), small("samplerealty.com")),
        listOf(small("100 Sample Street, Suite 200"), small("Houston, TX 77002")),
        country = "US",
      )
    assertEquals("Emily Carter", card.name)
    assertEquals("Sample Realty Group LLC", card.company)
    assertEquals("Senior Real Estate Agent", card.jobTitle)
    assertEquals(listOf("(713) 555-0100,204" to WORK, "713.555.0101" to MOBILE), card.phones.map { it.said() })
    assertEquals("samplerealty.com", card.website)
    assertEquals("100 Sample Street, Suite 200, Houston, TX 77002", card.address)
  }

  @Test
  fun `a shop's card names nobody`() {
    val card =
      parse(
        listOf(big("Ferretería El Ejemplo")),
        listOf(small("Pinturas, plomería y material eléctrico")),
        listOf(small("Calle Muestra 45, Puebla, Pue."), small("Ventas: 222 555 0100"), small("facebook.com/ferreteriaelejemplo")),
      )
    assertEquals("", card.name)
    assertEquals("Ferretería El Ejemplo", card.company)
    assertEquals("Ferretería El Ejemplo", card.title)
    assertEquals("", card.jobTitle)
    assertEquals("Calle Muestra 45, Puebla, Pue.", card.address)
    assertEquals("facebook.com/ferreteriaelejemplo", card.website)
  }

  @Test
  fun `name and job on one line, and a slogan`() {
    val card =
      parse(
        listOf(big("Veterinaria San Ejemplo"), small("Cuidamos A Quien Te Cuida")),
        listOf(small("Miguel Ángel Torres | Director General")),
        listOf(small("vet@sanejemplo.mx"), small("55 5555 0177")),
      )
    assertEquals("Miguel Ángel Torres", card.name)
    assertEquals("Director General", card.jobTitle)
    assertEquals("Veterinaria San Ejemplo", card.company)
  }

  @Test
  fun `both sides of a card are one contact`() {
    val front = card(listOf(big("Grupo Ejemplo")), listOf(small("www.grupoejemplo.mx")))
    val back = card(listOf(Printed("Lic. Daniela Ortiz", 40), small("Recursos Humanos")), listOf(small("daniela@grupoejemplo.mx"), small("+52 55 5555 0188")))
    val card = ContactParser.parse(listOf(front, null, back), "MX")
    assertEquals("Daniela Ortiz", card.name)
    assertEquals("Grupo Ejemplo", card.company)
    assertEquals("www.grupoejemplo.mx", card.website)
    assertEquals(1, card.phones.size)
  }

  @Test
  fun `nothing to read`() {
    assertTrue(ContactParser.parse(listOf(null), "MX").isEmpty)
    assertTrue(ContactParser.parse(emptyList(), "MX").isEmpty)
  }

  @Test
  fun `only cards are taken for cards`() {
    assertTrue(ContactParser.looksLikeCard(SAMPLE_CARD.text(), "MX"))
    assertFalse(ContactParser.looksLikeCard("ABARROTES EJEMPLO\nCalle Muestra 45\nTel. 222 555 0100\n\nTOTAL $ 153.00\nGRACIAS POR SU COMPRA", "MX"))
    assertFalse(ContactParser.looksLikeCard(SAMPLE_CARD.text() + "\n" + "Texto de una carta. ".repeat(40), "MX"))
  }
}
