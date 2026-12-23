package app.plainscan.export

import app.plainscan.export.OfficeFiles.XML_HEADER
import app.plainscan.export.OfficeFiles.xml
import java.io.OutputStream
import java.math.BigDecimal

/**
 * Writes a small Excel workbook (.xlsx): text, amounts with two decimals, dates and column
 * sums, with an optional bold, frozen heading row that has filters. Opens in Excel, Google
 * Sheets, LibreOffice and Numbers.
 */
object XlsxWriter {
  sealed interface Value

  data class Text(val text: String, val bold: Boolean = false) : Value

  /** An amount, shown as 1,234.56. */
  data class Money(val amount: BigDecimal, val bold: Boolean = false) : Value

  data class Whole(val number: Long) : Value

  /** A date as Excel counts days (see [app.plainscan.statement.Day.excelSerial]), shown as dd/mm/yyyy or mm/dd/yyyy. */
  data class Date(val serial: Long) : Value

  /** The sum of rows [fromRow]..[toRow] (from 1) of this column, with its value worked out already. */
  data class Sum(val fromRow: Int, val toRow: Int, val value: BigDecimal) : Value

  /**
   * One sheet. [widths] are column widths in characters. With [heading], the first row is
   * bold, stays in view when scrolling and has filter buttons.
   */
  class Sheet(val name: String, val widths: List<Int>, val rows: List<List<Value?>>, val heading: Boolean)

  /** Dates are shown as mm/dd/yyyy with [monthFirst], and otherwise as dd/mm/yyyy. */
  fun write(out: OutputStream, title: String, sheets: List<Sheet>, monthFirst: Boolean = false) {
    val strings = LinkedHashMap<String, Int>()
    fun stringIndex(s: String) = strings.getOrPut(s) { strings.size }
    val sheetXml = sheets.map { sheet(it, ::stringIndex) }

    val files = mutableListOf<Pair<String, String>>()
    files += "[Content_Types].xml" to contentTypes(sheets.size)
    files += "_rels/.rels" to ROOT_RELS
    files += "docProps/core.xml" to OfficeFiles.coreProperties(title)
    files += "xl/workbook.xml" to workbook(sheets)
    files += "xl/_rels/workbook.xml.rels" to workbookRels(sheets.size)
    files += "xl/styles.xml" to styles(if (monthFirst) "mm/dd/yyyy" else "dd/mm/yyyy")
    files += "xl/sharedStrings.xml" to sharedStrings(strings.keys)
    sheetXml.forEachIndexed { i, xml -> files += "xl/worksheets/sheet${i + 1}.xml" to xml }
    OfficeFiles.zip(out, files)
  }

  fun column(index: Int): String {
    var n = index + 1
    val sb = StringBuilder()
    while (n > 0) {
      val r = (n - 1) % 26
      sb.insert(0, 'A' + r)
      n = (n - 1) / 26
    }
    return sb.toString()
  }

  private fun sheet(sheet: Sheet, stringIndex: (String) -> Int): String {
    val sb = StringBuilder(XML_HEADER)
    sb.append("<worksheet xmlns=\"$MAIN_NS\" xmlns:r=\"$REL_NS\">")
    if (sheet.heading) {
      sb.append(
        "<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>" +
          "<selection pane=\"bottomLeft\" activeCell=\"A2\" sqref=\"A2\"/></sheetView></sheetViews>"
      )
    }
    sb.append("<sheetFormatPr defaultRowHeight=\"15\"/>")
    if (sheet.widths.isNotEmpty()) {
      sb.append("<cols>")
      sheet.widths.forEachIndexed { i, w -> sb.append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>") }
      sb.append("</cols>")
    }
    sb.append("<sheetData>")
    sheet.rows.forEachIndexed { r, row ->
      sb.append("<row r=\"${r + 1}\">")
      row.forEachIndexed { c, value ->
        if (value == null) return@forEachIndexed
        val ref = column(c) + (r + 1)
        val headingCell = sheet.heading && r == 0
        when (value) {
          is Text -> {
            val style = if (headingCell) S_HEADING else if (value.bold) S_BOLD else S_TEXT
            sb.append("<c r=\"$ref\" s=\"$style\" t=\"s\"><v>${stringIndex(value.text)}</v></c>")
          }
          is Money -> sb.append("<c r=\"$ref\" s=\"${if (value.bold) S_MONEY_BOLD else S_MONEY}\"><v>${value.amount.toPlainString()}</v></c>")
          is Whole -> sb.append("<c r=\"$ref\" s=\"$S_TEXT\"><v>${value.number}</v></c>")
          is Date -> sb.append("<c r=\"$ref\" s=\"$S_DATE\"><v>${value.serial}</v></c>")
          is Sum -> {
            val col = column(c)
            sb.append(
              "<c r=\"$ref\" s=\"$S_MONEY_BOLD\"><f>SUM($col${value.fromRow}:$col${value.toRow})</f><v>${value.value.toPlainString()}</v></c>"
            )
          }
        }
      }
      sb.append("</row>")
    }
    sb.append("</sheetData>")
    if (sheet.heading && sheet.rows.isNotEmpty()) {
      val lastColumn = column((sheet.rows.first().size - 1).coerceAtLeast(0))
      val lastRow = sheet.rows.indexOfLast { row -> row.none { it is Sum } && row.any { it != null } } + 1
      sb.append("<autoFilter ref=\"A1:$lastColumn${lastRow.coerceAtLeast(1)}\"/>")
    }
    sb.append("<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.75\" bottom=\"0.75\" header=\"0.3\" footer=\"0.3\"/>")
    sb.append("<pageSetup orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
    sb.append("</worksheet>")
    return sb.toString()
  }

  private fun workbook(sheets: List<Sheet>): String {
    val sb = StringBuilder(XML_HEADER)
    sb.append("<workbook xmlns=\"$MAIN_NS\" xmlns:r=\"$REL_NS\"><bookViews><workbookView/></bookViews><sheets>")
    sheets.forEachIndexed { i, s -> sb.append("<sheet name=\"${xml(sheetName(s.name))}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>") }
    sb.append("</sheets>")
    val filtered = sheets.withIndex().filter { it.value.heading && it.value.rows.isNotEmpty() }
    if (filtered.isNotEmpty()) {
      sb.append("<definedNames>")
      for ((i, s) in filtered) {
        val lastColumn = column((s.rows.first().size - 1).coerceAtLeast(0))
        val lastRow = s.rows.indexOfLast { row -> row.none { it is Sum } && row.any { it != null } } + 1
        val name = sheetName(s.name).replace("'", "''")
        sb.append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"$i\" hidden=\"1\">")
        sb.append(xml("'$name'!\$A\$1:\$$lastColumn\$${lastRow.coerceAtLeast(1)}"))
        sb.append("</definedName>")
      }
      sb.append("</definedNames>")
    }
    sb.append("</workbook>")
    return sb.toString()
  }

  /** Excel allows 31 characters and none of : \ / ? * [ ]. */
  private fun sheetName(name: String) = name.replace(Regex("""[:\\/?*\[\]]"""), " ").take(31).ifBlank { "Hoja" }

  private fun sharedStrings(strings: Collection<String>): String {
    val sb = StringBuilder(XML_HEADER)
    sb.append("<sst xmlns=\"$MAIN_NS\" count=\"${strings.size}\" uniqueCount=\"${strings.size}\">")
    for (s in strings) sb.append("<si><t xml:space=\"preserve\">${xml(s)}</t></si>")
    sb.append("</sst>")
    return sb.toString()
  }

  private fun contentTypes(sheets: Int): String {
    val sb = StringBuilder(XML_HEADER)
    sb.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
    sb.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
    sb.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
    sb.append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
    for (i in 1..sheets) {
      sb.append(
        "<Override PartName=\"/xl/worksheets/sheet$i.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
      )
    }
    sb.append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
    sb.append(
      "<Override PartName=\"/xl/sharedStrings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml\"/>"
    )
    sb.append("<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>")
    sb.append("</Types>")
    return sb.toString()
  }

  private fun workbookRels(sheets: Int): String {
    val sb = StringBuilder(XML_HEADER)
    sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
    for (i in 1..sheets) {
      sb.append(
        "<Relationship Id=\"rId$i\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet$i.xml\"/>"
      )
    }
    sb.append(
      "<Relationship Id=\"rId${sheets + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
    )
    sb.append(
      "<Relationship Id=\"rId${sheets + 2}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings\" Target=\"sharedStrings.xml\"/>"
    )
    sb.append("</Relationships>")
    return sb.toString()
  }

  private const val MAIN_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
  private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

  private val ROOT_RELS =
    XML_HEADER +
      "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
      "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
      "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>" +
      "</Relationships>"

  // Cell styles, by their place in cellXfs below.
  private const val S_TEXT = 0
  private const val S_HEADING = 1
  private const val S_DATE = 2
  private const val S_MONEY = 3
  private const val S_BOLD = 4
  private const val S_MONEY_BOLD = 5

  private fun styles(dates: String) =
    XML_HEADER +
      "<styleSheet xmlns=\"$MAIN_NS\">" +
      "<numFmts count=\"2\"><numFmt numFmtId=\"164\" formatCode=\"$dates\"/><numFmt numFmtId=\"165\" formatCode=\"#,##0.00\"/></numFmts>" +
      "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/><family val=\"2\"/></font>" +
      "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/><family val=\"2\"/></font></fonts>" +
      "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
      "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFDCE6F2\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>" +
      "<borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border>" +
      "<border><left/><right/><top/><bottom style=\"thin\"><color auto=\"1\"/></bottom><diagonal/></border></borders>" +
      "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
      "<cellXfs count=\"6\">" +
      "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
      "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\"/>" +
      "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
      "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
      "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>" +
      "<xf numFmtId=\"165\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\"/>" +
      "</cellXfs>" +
      "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>" +
      "</styleSheet>"
}
