package app.plainscan.statement

import app.plainscan.ocr.OcrLine
import app.plainscan.ocr.OcrWord
import app.plainscan.ocr.PageReader
import app.plainscan.ocr.PageWords
import java.io.File
import java.math.BigDecimal
import java.util.Locale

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

/** A fuller made-up month, for the screenshots on Google Play. */
val STORE_STATEMENT: PageWords = run {
  val opening = BigDecimal("18420.35")
  var balance = opening
  val moves =
    listOf(
      Triple("02/NOV", "SPEI RECIBIDO CLIENTE NORTE", "24500.00"),
      Triple("03/NOV", "RENTA LOCAL COMERCIAL", "-9800.00"),
      Triple("05/NOV", "PAGO SERVICIO DE LUZ", "-1284.00"),
      Triple("09/NOV", "PAPELERIA Y CONSUMIBLES", "-642.50"),
      Triple("12/NOV", "DEPOSITO EN VENTANILLA", "7350.00"),
      Triple("15/NOV", "NOMINA QUINCENAL", "-16400.00"),
      Triple("19/NOV", "SPEI RECIBIDO CLIENTE SUR", "12800.00"),
      Triple("22/NOV", "PAGO PROVISIONAL IMPUESTOS", "-3915.00"),
      Triple("28/NOV", "COMISION MANEJO DE CUENTA", "-350.00"),
    )
  fun money(v: BigDecimal) = String.format(Locale.US, "%,.2f", v)
  val rows =
    moves.mapIndexed { i, (date, text, amount) ->
      val value = BigDecimal(amount)
      balance += value
      listOf(l(60, date), l(400, text), l(1150, "00${4120 + i * 37}"), r(if (value.signum() < 0) 1650 else 1950, money(value.abs())), r(2400, money(balance)))
    }
  statementPage(
    listOf(l(60, "BANCO EJEMPLO"), l(1500, "ESTADO DE CUENTA")),
    listOf(l(60, "PERIODO DEL 01/11/2026 AL 30/11/2026")),
    listOf(l(60, "Saldo Anterior"), r(900, money(opening))),
    listOf(l(60, "Saldo Final"), r(900, money(balance))),
    listOf(l(60, "FECHA"), l(400, "DESCRIPCIÓN"), l(1150, "REFERENCIA"), r(1650, "CARGOS"), r(1950, "ABONOS"), r(2400, "SALDO")),
    *rows.toTypedArray(),
  )
}

/** Reads [pages] in the order they are asked for, instead of the pictures. */
class ScriptedReader(private val pages: List<PageWords>) : PageReader {
  private var next = 0

  override suspend fun prepare() = true

  override suspend fun read(file: File): PageWords = pages[next++ % pages.size]
}
