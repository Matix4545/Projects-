package app.plainscan.data

import app.plainscan.pro.PlayProStore
import app.plainscan.pro.ProPeriod
import app.plainscan.pro.ProPlan
import app.plainscan.pro.yearlySaving
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NamesAndKindsTest {
  @Test
  fun namesReadLikeWords() {
    assertEquals("Recibo Luz Dic 2026", DocNames.pretty("Recibo_Luz_Dic2026"))
    assertEquals("Escaneo 15 Dic 2026", DocNames.pretty("Escaneo_15Dic2026"))
    assertEquals("Escaneo 15 Dic 2026 (2)", DocNames.pretty("Escaneo_15Dic2026_2"))
    assertEquals("Mi contrato", DocNames.pretty("Mi contrato"))
    assertEquals("Banco_del_Bajio", DocNames.fileWord("Banco del Bajío"))
  }

  @Test
  fun tellsNamesPeopleChoseFromNamesPhonesMakeUp() {
    for (name in listOf("Contrato casa", "INE mama frente", "estado_cuenta_noviembre", "Factura A-1022")) assertTrue(name, Importer.saysSomething(name))
    for (name in
      listOf("DOC-20261203-WA0001", "IMG_20261203_101500", "msf_1000", "image", "scan0001", "Screenshot_20261203", "WhatsApp Image 2026-12-03 at 10.15.00 AM", "a3f9bc7d-19aa-4e55-9c1d-aabbccddeeff")) {
      assertFalse(name, Importer.saysSomething(name))
    }
  }

  private fun doc(name: String, text: String = "") =
    ScanDocument("1", name, 0, 0, listOf("p.jpg"), if (text.isEmpty()) emptyMap() else mapOf("p.jpg" to text), File("/none"))

  @Test
  fun sortsDocumentsByWhatTheyAreFor() {
    assertEquals(DocKind.IDENTITY, DocKind.of(doc("INE_Dic2026")))
    assertEquals(DocKind.WORK, DocKind.of(doc("Recibo_Nomina_Dic2026")))
    assertEquals(DocKind.BILL, DocKind.of(doc("Recibo_Luz_Dic2026")))
    assertEquals(DocKind.BANK, DocKind.of(doc("Estado_Cuenta_BBVA_Nov2026")))
    assertEquals(DocKind.TAX, DocKind.of(doc("Papeles", "CONSTANCIA DE SITUACIÓN FISCAL")))
    // "Inesperado" doesn't start with the word INE.
    assertEquals(DocKind.OTHER, DocKind.of(doc("Inesperado")))
  }

  @Test
  fun savingIsWorkedOutFromTheStoresPrices() {
    fun plan(period: ProPeriod, micros: Long, currency: String = "MXN") = ProPlan(period, "", micros, currency)
    assertEquals(16, yearlySaving(plan(ProPeriod.MONTH, 9_990_000), plan(ProPeriod.YEAR, 99_990_000)))
    assertEquals(46, yearlySaving(plan(ProPeriod.MONTH, 39_000_000), plan(ProPeriod.YEAR, 249_000_000)))
    assertNull(yearlySaving(plan(ProPeriod.MONTH, 9_990_000), plan(ProPeriod.YEAR, 199_990_000)))
    assertNull(yearlySaving(plan(ProPeriod.MONTH, 9_990_000), plan(ProPeriod.YEAR, 99_990_000, "USD")))
  }

  @Test
  fun readsTrialLengths() {
    assertEquals(7, PlayProStore.periodDays("P7D"))
    assertEquals(7, PlayProStore.periodDays("P1W"))
    assertEquals(30, PlayProStore.periodDays("P1M"))
  }
}
