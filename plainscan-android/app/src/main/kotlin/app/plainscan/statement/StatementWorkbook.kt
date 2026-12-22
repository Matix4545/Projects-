package app.plainscan.statement

import app.plainscan.export.XlsxWriter
import app.plainscan.export.XlsxWriter.Date
import app.plainscan.export.XlsxWriter.Money
import app.plainscan.export.XlsxWriter.Sheet
import app.plainscan.export.XlsxWriter.Sum
import app.plainscan.export.XlsxWriter.Text
import app.plainscan.export.XlsxWriter.Value
import app.plainscan.export.XlsxWriter.Whole
import java.io.OutputStream

/**
 * A statement as an Excel workbook for an accountant: "Movimientos", one row each with real
 * dates and numbers, filters and totals; and "Resumen", whether each statement adds up.
 */
object StatementWorkbook {
  private val HEADINGS = listOf("Fecha", "Descripción", "Referencia", "Cargo", "Abono", "Saldo", "Página", "Revisar")

  fun write(out: OutputStream, statement: Statement, title: String) = XlsxWriter.write(out, title, sheets(statement))

  internal fun sheets(statement: Statement): List<Sheet> = listOf(movements(statement), summary(statement))

  private fun movements(statement: Statement): Sheet {
    val rows = mutableListOf<List<Value?>>(HEADINGS.map { Text(it) })
    for (m in statement.movements) {
      rows +=
        listOf(
          m.date?.let { Date(it.excelSerial) },
          Text(m.description),
          m.reference?.let { Text(it) },
          m.charge?.let { Money(it) },
          m.credit?.let { Money(it) },
          m.balance?.let { Money(it) },
          Whole(m.page.toLong()),
          if (m.check || m.date == null) Text("Revisar") else null,
        )
    }
    if (statement.movements.isNotEmpty()) {
      val last = statement.movements.size + 1
      rows +=
        listOf(null, Text("Total", bold = true), null, Sum(2, last, statement.totalCharges), Sum(2, last, statement.totalCredits), null, null, null)
    }
    return Sheet("Movimientos", listOf(12, 48, 22, 14, 14, 14, 9, 11), rows, heading = true)
  }

  private fun summary(statement: Statement): Sheet {
    val rows = mutableListOf<List<Value?>>()
    fun line(label: String, value: Value?) {
      rows += listOf(Text(label, bold = true), value)
    }
    line("Banco", Text(statement.bank ?: "No identificado"))
    line("Tipo", Text(if (statement.creditCard) "Tarjeta de crédito" else "Cuenta"))
    statement.periodStart?.let { line("Desde", Date(it.excelSerial)) }
    statement.periodEnd?.let { line("Hasta", Date(it.excelSerial)) }
    line("Movimientos", Whole(statement.movements.size.toLong()))
    line("Por revisar", Whole(statement.toCheck.toLong()))
    line("Total de cargos", Money(statement.totalCharges))
    line("Total de abonos", Money(statement.totalCredits))
    rows += listOf(null)
    if (statement.checks.isEmpty()) {
      line("¿Cuadra?", Text("No se encontraron el saldo inicial y el final para comprobarlo."))
    } else {
      rows +=
        listOf("Estado de cuenta", "Saldo inicial", "Cargos", "Abonos", "Saldo final", "Diferencia", "¿Cuadra?").map { Text(it, bold = true) }
      statement.checks.forEachIndexed { i, c ->
        rows +=
          listOf(
            Whole(i + 1L),
            Money(c.opening),
            Money(c.charges),
            Money(c.credits),
            Money(c.closing),
            Money(c.difference),
            Text(if (c.addsUp) "Sí" else "No"),
          )
      }
    }
    rows += listOf(null)
    rows += listOf(Text("Leído de un escaneo con EscaneaYA. Compáralo con el original antes de usarlo."))
    return Sheet("Resumen", listOf(20, 18, 14, 14, 14, 14, 11), rows, heading = false)
  }
}
