package app.plainscan.statement

import app.plainscan.data.AppLanguage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatementWorkbookTest {
  private fun workbook(statement: Statement): ByteArray =
    ByteArrayOutputStream().also { StatementWorkbook.write(it, statement, "Prueba <&> 1") }.toByteArray()

  private fun parts(bytes: ByteArray): Map<String, String> {
    val parts = linkedMapOf<String, String>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
      generateSequence { zip.nextEntry }.forEach { parts[it.name] = zip.readBytes().toString(Charsets.UTF_8) }
    }
    return parts
  }

  @Test
  fun writesRealNumbersDatesAndTotals() {
    val statement = StatementParser.parse(SAMPLE_STATEMENT, Day(2026, 12, 15))
    assertTrue(statement.addsUp)
    val bytes = workbook(statement)
    // Checked with a spreadsheet library too: see the folder in this property, if it is set.
    System.getProperty("screenshots.dir")?.takeIf { it.isNotBlank() }?.let { File(it, "muestra.xlsx").apply { parentFile?.mkdirs() }.writeBytes(bytes) }
    val parts = parts(bytes)
    for ((name, xml) in parts) {
      // Every part is well-formed XML.
      if (name.endsWith(".xml") || name.endsWith(".rels")) DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
    }
    val sheet = parts.getValue("xl/worksheets/sheet1.xml")
    // 1 Nov 2026 is day 46327 for Excel.
    assertTrue(sheet, "<v>46327</v>" in sheet)
    assertTrue(sheet, "<v>1500.00</v>" in sheet || "<v>1500</v>" in sheet)
    assertTrue(sheet, "SUBTOTAL(109,D2:D4)" in sheet || "SUM(D2:D4)" in sheet)
    assertEquals(46327L, Day(2026, 11, 1).excelSerial)
  }

  @Test
  fun writesItsHeadingsInTheLanguageOfTheApp() {
    val statement = StatementParser.parse(SAMPLE_STATEMENT, Day(2026, 12, 15))
    fun names(language: AppLanguage) = StatementWorkbook.sheets(statement, language).map { it.name }
    assertEquals(listOf("Movimientos", "Resumen"), names(AppLanguage.SPANISH))
    assertEquals(listOf("Transactions", "Summary"), names(AppLanguage.ENGLISH))
    assertEquals(listOf("Lançamentos", "Resumo"), names(AppLanguage.PORTUGUESE))
  }
}
