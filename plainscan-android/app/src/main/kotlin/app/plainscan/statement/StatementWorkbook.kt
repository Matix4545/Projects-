package app.plainscan.statement

import app.plainscan.data.AppLanguage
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
 * A statement as an Excel workbook for an accountant: the movements, one row each with real
 * dates and numbers, filters and totals; and a summary, whether each statement adds up. The
 * headings are in the app's language.
 */
object StatementWorkbook {
  fun write(out: OutputStream, statement: Statement, title: String) = 
    XlsxWriter.write(out, title, sheets(statement), monthFirst = AppLanguage.current == AppLanguage.ENGLISH && AppLanguage.country == "US")

  internal fun sheets(statement: Statement, language: AppLanguage = AppLanguage.current): List<Sheet> {
    val words =
      when (language) {
        AppLanguage.SPANISH -> SPANISH
        AppLanguage.ENGLISH -> ENGLISH
        AppLanguage.PORTUGUESE -> PORTUGUESE
      }
    return listOf(movements(statement, words), summary(statement, words))
  }

  private class Words(
    val movements: String,
    val headings: List<String>,
    val check: String,
    val summary: String,
    val bank: String,
    val unknownBank: String,
    val type: String,
    val card: String,
    val account: String,
    val from: String,
    val to: String,
    val toCheck: String,
    val totalCharges: String,
    val totalCredits: String,
    val addsUp: String,
    val cannotTell: String,
    val checkHeadings: List<String>,
    val yes: String,
    val no: String,
    val note: String,
  )

  private val SPANISH =
    Words(
      movements = "Movimientos",
      headings = listOf("Fecha", "Descripción", "Referencia", "Cargo", "Abono", "Saldo", "Página", "Revisar"),
      check = "Revisar",
      summary = "Resumen",
      bank = "Banco",
      unknownBank = "No identificado",
      type = "Tipo",
      card = "Tarjeta de crédito",
      account = "Cuenta",
      from = "Desde",
      to = "Hasta",
      toCheck = "Por revisar",
      totalCharges = "Total de cargos",
      totalCredits = "Total de abonos",
      addsUp = "¿Cuadra?",
      cannotTell = "No se encontraron el saldo inicial y el final para comprobarlo.",
      checkHeadings = listOf("Estado de cuenta", "Saldo inicial", "Cargos", "Abonos", "Saldo final", "Diferencia", "¿Cuadra?"),
      yes = "Sí",
      no = "No",
      note = "Leído de un escaneo con EscaneaYA. Compáralo con el original antes de usarlo.",
    )

  private val ENGLISH =
    Words(
      movements = "Transactions",
      headings = listOf("Date", "Description", "Reference", "Debit", "Credit", "Balance", "Page", "Check"),
      check = "Check",
      summary = "Summary",
      bank = "Bank",
      unknownBank = "Not identified",
      type = "Type",
      card = "Credit card",
      account = "Account",
      from = "From",
      to = "To",
      toCheck = "To check",
      totalCharges = "Total debits",
      totalCredits = "Total credits",
      addsUp = "Adds up?",
      cannotTell = "The beginning and ending balances weren't found, so it couldn't be checked.",
      checkHeadings = listOf("Statement", "Beginning balance", "Debits", "Credits", "Ending balance", "Difference", "Adds up?"),
      yes = "Yes",
      no = "No",
      note = "Read from a scan with EscaneaYA. Compare it with the original before using it.",
    )

  private val PORTUGUESE =
    Words(
      movements = "Lançamentos",
      headings = listOf("Data", "Descrição", "Referência", "Débito", "Crédito", "Saldo", "Página", "Revisar"),
      check = "Revisar",
      summary = "Resumo",
      bank = "Banco",
      unknownBank = "Não identificado",
      type = "Tipo",
      card = "Cartão de crédito",
      account = "Conta",
      from = "De",
      to = "Até",
      toCheck = "A revisar",
      totalCharges = "Total de débitos",
      totalCredits = "Total de créditos",
      addsUp = "Bate?",
      cannotTell = "O saldo inicial e o final não foram encontrados para conferir.",
      checkHeadings = listOf("Extrato", "Saldo inicial", "Débitos", "Créditos", "Saldo final", "Diferença", "Bate?"),
      yes = "Sim",
      no = "Não",
      note = "Lido de uma digitalização com o EscaneaYA. Compare com o original antes de usar.",
    )

  private fun movements(statement: Statement, words: Words): Sheet {
    val rows = mutableListOf<List<Value?>>(words.headings.map { Text(it) })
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
          if (m.check || m.date == null) Text(words.check) else null,
        )
    }
    if (statement.movements.isNotEmpty()) {
      val last = statement.movements.size + 1
      rows +=
        listOf(null, Text("Total", bold = true), null, Sum(2, last, statement.totalCharges), Sum(2, last, statement.totalCredits), null, null, null)
    }
    return Sheet(words.movements, listOf(12, 48, 22, 14, 14, 14, 9, 11), rows, heading = true)
  }

  private fun summary(statement: Statement, words: Words): Sheet {
    val rows = mutableListOf<List<Value?>>()
    fun line(label: String, value: Value?) {
      rows += listOf(Text(label, bold = true), value)
    }
    line(words.bank, Text(statement.bank ?: words.unknownBank))
    line(words.type, Text(if (statement.creditCard) words.card else words.account))
    statement.periodStart?.let { line(words.from, Date(it.excelSerial)) }
    statement.periodEnd?.let { line(words.to, Date(it.excelSerial)) }
    line(words.movements, Whole(statement.movements.size.toLong()))
    line(words.toCheck, Whole(statement.toCheck.toLong()))
    line(words.totalCharges, Money(statement.totalCharges))
    line(words.totalCredits, Money(statement.totalCredits))
    rows += listOf(null)
    if (statement.checks.isEmpty()) {
      line(words.addsUp, Text(words.cannotTell))
    } else {
      rows += words.checkHeadings.map { Text(it, bold = true) }
      statement.checks.forEachIndexed { i, c ->
        rows +=
          listOf(
            Whole(i + 1L),
            Money(c.opening),
            Money(c.charges),
            Money(c.credits),
            Money(c.closing),
            Money(c.difference),
            Text(if (c.addsUp) words.yes else words.no),
          )
      }
    }
    rows += listOf(null)
    rows += listOf(Text(words.note))
    return Sheet(words.summary, listOf(20, 18, 14, 14, 14, 14, 11), rows, heading = false)
  }
}
