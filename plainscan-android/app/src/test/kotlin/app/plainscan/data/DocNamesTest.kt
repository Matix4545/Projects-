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
    assertEquals("INE_Dic2026", DocNames.typed("INE", dec15))
    assertEquals("Recibo_Luz_Ene2027", DocNames.typed("Recibo_Luz", millis(2027, 1, 3)))
  }

  @Test
  fun takenNamesGetANumber() {
    assertEquals("INE_Dic2026", DocNames.unique("INE_Dic2026", listOf("Recibo_Luz_Dic2026")))
    assertEquals("INE_Dic2026_2", DocNames.unique("INE_Dic2026", listOf("ine_dic2026")))
    assertEquals("INE_Dic2026_3", DocNames.unique("INE_Dic2026", listOf("INE_Dic2026", "INE_Dic2026_2")))
  }

  @Test
  fun recognisesCommonMexicanPaperwork() {
    assertEquals("INE", DocNames.detect("INSTITUTO NACIONAL ELECTORAL\nMÉXICO\nCREDENCIAL PARA VOTAR\nNOMBRE"))
    assertEquals("Recibo_Luz", DocNames.detect("CFE Suministrador de Servicios Básicos\nConsumo 250 kWh\nTotal a pagar"))
    assertEquals("Recibo_Luz", DocNames.detect("Comisión Federal de Electricidad"))
    assertEquals("Constancia_SAT", DocNames.detect("CÉDULA DE IDENTIFICACIÓN FISCAL\nCONSTANCIA DE SITUACIÓN FISCAL\nCFDI"))
    assertEquals("Acta_Nacimiento", DocNames.detect("Estados Unidos Mexicanos\nActa de Nacimiento"))
    assertEquals("CURP", DocNames.detect("Constancia de la Clave Única de Registro de Población"))
    assertEquals("Recibo_Telmex", DocNames.detect("TELMEX\nTeléfonos de México S.A.B. de C.V."))
    // A bank statement is also a CFDI, but "estado de cuenta" says more.
    assertEquals("Estado_Cuenta", DocNames.detect("BBVA\nESTADO DE CUENTA\nEste documento es una representación impresa de un CFDI"))
    assertEquals("Factura", DocNames.detect("Folio fiscal: 1234\nUso CFDI: G03"))
    assertEquals("Semanas_IMSS", DocNames.detect("Instituto Mexicano del Seguro Social\nReporte de semanas cotizadas"))
    assertNull(DocNames.detect("Lista del súper: leche, huevo, tortillas"))
    assertNull(DocNames.detect(""))
  }
}
