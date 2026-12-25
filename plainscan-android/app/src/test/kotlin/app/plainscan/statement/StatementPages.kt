package app.plainscan.statement

import app.plainscan.data.AppLanguage
import app.plainscan.ocr.OcrLine
import app.plainscan.ocr.OcrWord
import app.plainscan.ocr.PageReader
import app.plainscan.ocr.PageWords
import java.io.File
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.delay

/** A made-up statement page as the text recognizer would report it: words with their boxes. */
fun statementPage(vararg rows: List<Triple<Int, String, Boolean>>): PageWords {
  val lines = mutableListOf<OcrLine>()
  var y = 120
  for (row in rows) {
    for ((x, text, alignRight) in row) {
      val parts = text.split(" ")
      var at = if (alignRight) x - parts.sumOf { it.length * 18 } - 12 * (parts.size - 1) else x
      val words = parts.map { word -> OcrWord(word, at, y, at + word.length * 18, y + 30).also { at += word.length * 18 + 12 } }
      lines += OcrLine(text, lines.size, words)
    }
    y += 46
  }
  return PageWords(2550, 3300, lines)
}

private fun l(x: Int, text: String) = Triple(x, text, false)

private fun r(x: Int, text: String) = Triple(x, text, true)

/** One month of an account at a made-up branch, over two pages, that adds up. */
val SAMPLE_STATEMENT =
  listOf(
    statementPage(
      listOf(l(60, "BBVA MEXICO"), l(1500, "ESTADO DE CUENTA")),
      listOf(l(60, "PERIODO DEL 01/11/2026 AL 30/11/2026")),
      listOf(l(60, "Saldo Anterior"), r(900, "10,000.00")),
      listOf(l(60, "Saldo Final"), r(900, "13,250.50")),
      listOf(l(60, "FECHA"), l(400, "DESCRIPCIÓN"), l(1150, "REFERENCIA"), r(1650, "CARGOS"), r(1900, "ABONOS"), r(2200, "SALDO")),
      listOf(l(60, "01/NOV"), l(400, "SPEI ENVIADO BANORTE"), l(1150, "0012345"), r(1650, "1,500.00"), r(2200, "8,500.00")),
    ),
    statementPage(
      listOf(l(60, "FECHA"), l(400, "DESCRIPCIÓN"), l(1150, "REFERENCIA"), r(1650, "CARGOS"), r(1900, "ABONOS"), r(2200, "SALDO")),
      listOf(l(60, "03/NOV"), l(400, "DEPOSITO NOMINA"), l(1150, "99881"), r(1900, "5,000.00"), r(2200, "13,500.00")),
      listOf(l(60, "15/NOV"), l(400, "PAGO TIENDA"), r(1650, "249.50"), r(2200, "13,250.50")),
    ),
  )

/** A fuller made-up month as a bank of each place prints it, for the screenshots on Google Play. */
fun storeStatement(language: AppLanguage, mexico: Boolean = true): PageWords {
  val opening = BigDecimal("18420.35")
  var balance = opening
  val amounts = listOf("24500.00", "-9800.00", "-1284.00", "-642.50", "7350.00", "-16400.00", "12800.00", "-3915.00", "-350.00")
  val days = listOf(2, 3, 5, 9, 12, 15, 19, 22, 28)
  fun money(v: BigDecimal): String {
    val text = String.format(Locale.US, "%,.2f", v)
    return if (language == AppLanguage.PORTUGUESE || language == AppLanguage.SPANISH && !mexico) text.map { if (it == ',') '.' else if (it == '.') ',' else it }.joinToString("") else text
  }
  val texts =
    when (language) {
      AppLanguage.SPANISH ->
        listOf(
          "SPEI RECIBIDO CLIENTE NORTE", "RENTA LOCAL COMERCIAL", "PAGO SERVICIO DE LUZ", "PAPELERIA Y CONSUMIBLES", "DEPOSITO EN VENTANILLA",
          "NOMINA QUINCENAL", "SPEI RECIBIDO CLIENTE SUR", "PAGO PROVISIONAL IMPUESTOS", "COMISION MANEJO DE CUENTA",
        ).map { if (mexico) it else it.replace("SPEI RECIBIDO", "TRANSFERENCIA DE").replace("RENTA", "ARRIENDO") }
      AppLanguage.PORTUGUESE ->
        listOf(
          "PIX RECEBIDO CLIENTE NORTE", "ALUGUEL DA LOJA", "PAGTO CONTA DE LUZ", "PAPELARIA E MATERIAIS", "DEPOSITO EM DINHEIRO",
          "FOLHA DE PAGAMENTO", "PIX RECEBIDO CLIENTE SUL", "PAGTO DAS SIMPLES NACIONAL", "TARIFA PACOTE DE SERVICOS",
        )
      AppLanguage.ENGLISH ->
        listOf(
          "ACH Credit Northside Client", "Shop Rent November", "Electric Company Payment", "Office Supplies", "Counter Deposit",
          "Payroll Transfer", "ACH Credit Southside Client", "Estimated Tax Payment", "Monthly Service Fee",
        )
    }
  val months = when (language) { AppLanguage.SPANISH -> "NOV"; AppLanguage.PORTUGUESE -> "11"; AppLanguage.ENGLISH -> "11" }
  val rows =
    texts.mapIndexed { i, text ->
      val value = BigDecimal(amounts[i])
      balance += value
      val day = "%02d".format(days[i])
      val date = if (language == AppLanguage.ENGLISH) "$months/$day" else "$day/$months"
      listOf(l(60, date), l(400, text), l(1150, "00${4120 + i * 37}"), r(if (value.signum() < 0) 1650 else 1950, money(value.abs())), r(2400, money(balance)))
    }
  val words =
    when (language) {
      AppLanguage.SPANISH ->
        listOf(
          "BANCO EJEMPLO", "ESTADO DE CUENTA", "PERIODO DEL 01/11/2026 AL 30/11/2026", "Saldo Anterior", "Saldo Final",
          "FECHA", "DESCRIPCIÓN", "REFERENCIA", "CARGOS", "ABONOS", "SALDO",
        )
      AppLanguage.PORTUGUESE ->
        listOf(
          "BANCO EXEMPLO", "EXTRATO DE CONTA CORRENTE", "PERIODO DE 01/11/2026 A 30/11/2026", "Saldo Anterior", "Saldo Final",
          "DATA", "HISTÓRICO", "DOCTO", "DÉBITO", "CRÉDITO", "SALDO",
        )
      AppLanguage.ENGLISH ->
        listOf(
          "SAMPLE BANK", "ACCOUNT STATEMENT", "Statement period 11/01/2026 to 11/30/2026", "Beginning balance", "Ending balance",
          "Date", "Description", "Reference", "Withdrawals", "Deposits", "Balance",
        )
    }
  return statementPage(
    listOf(l(60, words[0]), l(1500, words[1])),
    listOf(l(60, words[2])),
    listOf(l(60, words[3]), r(900, money(opening))),
    listOf(l(60, words[4]), r(900, money(balance))),
    listOf(l(60, words[5]), l(400, words[6]), l(1150, words[7]), r(1650, words[8]), r(1950, words[9]), r(2400, words[10])),
    *rows.toTypedArray(),
  )
}

/** Reads [pages] in the order they are asked for, instead of the pictures. */
class ScriptedReader(private val pages: List<PageWords>, private val delayMillis: Long = 0) : PageReader {
  private var next = 0

  override suspend fun prepare() = true

  override suspend fun read(file: File): PageWords {
    delay(delayMillis)
    return pages[next++ % pages.size]
  }
}
