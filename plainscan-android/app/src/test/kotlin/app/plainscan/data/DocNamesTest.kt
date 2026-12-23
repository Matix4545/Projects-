package app.plainscan.data

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DocNamesTest {
  private fun millis(year: Int, month: Int, day: Int): Long =
    Calendar.getInstance().apply { set(year, month - 1, day, 12, 0, 0) }.timeInMillis

  @Test
  fun namesLikePeopleFilePaperwork() {
    val dec15 = millis(2026, 12, 15)
    assertEquals("Escaneo_15Dic2026", DocNames.scan(dec15))
    assertEquals("INE_Dic2026", DocNames.typed(Paper.ID_CARD, dec15))
    assertEquals("Recibo_Luz_Ene2027", DocNames.typed(Paper.POWER_BILL, millis(2027, 1, 3)))
  }

  @Test
  fun takenNamesGetANumber() {
    assertEquals("INE_Dic2026", DocNames.unique("INE_Dic2026", listOf("Recibo_Luz_Dic2026")))
    assertEquals("INE_Dic2026_2", DocNames.unique("INE_Dic2026", listOf("ine_dic2026")))
    assertEquals("INE_Dic2026_3", DocNames.unique("INE_Dic2026", listOf("INE_Dic2026", "INE_Dic2026_2")))
  }

  @Test
  fun recognisesCommonMexicanPaperwork() {
    assertEquals("INE", DocNames.detect("INSTITUTO NACIONAL ELECTORAL\nMÉXICO\nCREDENCIAL PARA VOTAR\nNOMBRE")?.fileName)
    assertEquals("Recibo_Luz", DocNames.detect("CFE Suministrador de Servicios Básicos\nConsumo 250 kWh\nTotal a pagar")?.fileName)
    assertEquals("Recibo_Luz", DocNames.detect("Comisión Federal de Electricidad")?.fileName)
    assertEquals("Constancia_SAT", DocNames.detect("CÉDULA DE IDENTIFICACIÓN FISCAL\nCONSTANCIA DE SITUACIÓN FISCAL\nCFDI")?.fileName)
    assertEquals("Acta_Nacimiento", DocNames.detect("Estados Unidos Mexicanos\nActa de Nacimiento")?.fileName)
    assertEquals("CURP", DocNames.detect("Constancia de la Clave Única de Registro de Población")?.fileName)
    assertEquals("Recibo_Telmex", DocNames.detect("TELMEX\nTeléfonos de México S.A.B. de C.V.")?.fileName)
    // A bank statement is also a CFDI, but "estado de cuenta" says more.
    assertEquals("Estado_Cuenta", DocNames.detect("BBVA\nESTADO DE CUENTA\nEste documento es una representación impresa de un CFDI")?.fileName)
    assertEquals("Factura", DocNames.detect("Folio fiscal: 1234\nUso CFDI: G03")?.fileName)
    assertEquals("Semanas_IMSS", DocNames.detect("Instituto Mexicano del Seguro Social\nReporte de semanas cotizadas")?.fileName)
    assertNull(DocNames.detect("Lista del súper: leche, huevo, tortillas"))
    assertNull(DocNames.detect(""))
  }

  @Test
  fun namesDocumentsInTheLanguageOfTheApp() {
    val dec15 = millis(2026, 12, 15)
    val before = AppLanguage.current
    try {
      AppLanguage.current = AppLanguage.ENGLISH
      assertEquals("Scan_15Dec2026", DocNames.scan(dec15))
      assertEquals("Bank_Statement_Dec2026", DocNames.typed(Paper.STATEMENT, dec15))
      AppLanguage.current = AppLanguage.PORTUGUESE
      assertEquals("Extrato_Bancario_Dez2026", DocNames.typed(Paper.STATEMENT, dec15))
      // Papers are recognised in any of the languages, whatever the app is in.
      assertEquals(Paper.POWER_BILL, DocNames.detect("CFE Suministrador de Servicios Básicos\nTotal a pagar"))
      assertEquals(Paper.ID_CARD, DocNames.detect("REPÚBLICA FEDERATIVA DO BRASIL\nCARTEIRA DE IDENTIDADE"))
    } finally {
      AppLanguage.current = before
    }
  }
}
