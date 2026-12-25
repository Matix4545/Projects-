package app.plainscan.expense

import app.plainscan.data.AppLanguage
import app.plainscan.ocr.OcrLine
import app.plainscan.ocr.OcrWord
import app.plainscan.ocr.PageWords
import app.plainscan.statement.Day
import java.math.BigDecimal

private const val WIDTH = 800
private const val LETTER = 14
private const val HEIGHT = 26

/**
 * A made-up receipt as the text recognizer would report it, one string a line: "TOTAL|$85.50" has
 * what follows the bar against the right edge, as tills print it, and "#OXXO" is printed large.
 */
fun receipt(vararg printed: String): PageWords {
  val lines = mutableListOf<OcrLine>()
  var y = 50
  printed.forEachIndexed { i, line ->
    val scale = if (line.startsWith("#")) 2 else 1
    val (left, right) = line.removePrefix("#").split("|", limit = 2).let { it[0] to it.getOrNull(1) }
    fun words(text: String, from: Int): List<OcrWord> {
      var x = from
      return text.split(" ").filter(String::isNotEmpty).map { w -> OcrWord(w, x, y, x + w.length * LETTER * scale, y + HEIGHT * scale).also { x = it.right + LETTER * scale } }
    }
    if (left.isNotBlank()) lines += OcrLine(left, i, words(left, if (right == null) 120 else 50))
    // The recognizer reports the prices as a column of their own.
    if (right != null) lines += OcrLine(right, 100 + i, words(right, WIDTH - 50 - right.length * LETTER))
    y += HEIGHT * scale + 14
  }
  return PageWords(WIDTH, y + 50, lines)
}

/** The receipt in the tests of the screens: a shop that doesn't exist. */
val SAMPLE_RECEIPT =
  receipt(
    "#ABARROTES LA ESPERANZA",
    "RFC: XAXX010101000",
    "Av. Ejemplo 123, Col. Centro",
    "Fecha: 14/12/2026 18:42",
    "TICKET: 004512  CAJA: 2",
    "LECHE ENTERA 1L|28.50",
    "PAN DE CAJA|46.00",
    "HUEVO 18 PZ|58.90",
    "JABON 4 PZ|52.60",
    "SUBTOTAL|\$160.35",
    "IVA|\$25.65",
    "TOTAL|\$186.00",
    "EFECTIVO|\$200.00",
    "CAMBIO|\$14.00",
    "TOTAL DE ARTICULOS: 4",
    "¡GRACIAS POR SU COMPRA!",
  )

/** The same kind of receipt as it would be printed in each place, for the pictures of the screens. */
fun storeReceipt(language: AppLanguage): PageWords =
  when (language) {
    AppLanguage.SPANISH -> SAMPLE_RECEIPT
    AppLanguage.PORTUGUESE ->
      receipt(
        "#MERCADINHO EXEMPLO",
        "CNPJ: 00.000.000/0001-00",
        "Rua Exemplo, 123 - Centro",
        "14/12/2026 18:42:10",
        "LEITE INTEGRAL 1L|5,49",
        "PAO DE FORMA|9,90",
        "CAFE 500G|21,80",
        "Subtotal R$|37,19",
        "VALOR TOTAL R$|37,19",
        "Dinheiro|40,00",
        "Troco R$|2,81",
      )
    AppLanguage.ENGLISH ->
      receipt(
        "#CORNER GROCERY",
        "100 Sample St, Houston, TX",
        "12/14/2026 6:42 PM",
        "MILK 1 GAL|3.99",
        "BREAD|2.79",
        "COFFEE 12 OZ|9.49",
        "SUBTOTAL|16.27",
        "TAX|0.00",
        "TOTAL|\$16.27",
        "VISA ENDING 0000|\$16.27",
      )
  }

/** What was spent in the month of [storeReceipt] and the one before, in shops that don't exist. */
fun storeExpenses(language: AppLanguage): List<Expense> {
  fun e(day: Day, store: String, total: String, category: ExpenseCategory) = Expense("$store$day", store, day, BigDecimal(total), category, null, 0, 0)
  val (diner, fuel, paper, pharmacy) =
    when (language) {
      AppLanguage.SPANISH -> listOf("Fonda Doña Meche", "Gasolinera El Roble", "Papelería Lápiz y Papel", "Farmacia San José")
      AppLanguage.PORTUGUESE -> listOf("Restaurante Exemplo", "Posto Central", "Papelaria Lápis e Papel", "Farmácia São José")
      AppLanguage.ENGLISH -> listOf("Sample Diner", "Main Street Gas", "Paper & Pencil", "Oak Pharmacy")
    }
  return listOf(
    e(Day(2026, 12, 20), diner, "561.00", ExpenseCategory.EATING_OUT),
    e(Day(2026, 12, 18), fuel, "800.00", ExpenseCategory.TRANSPORT),
    e(Day(2026, 12, 9), paper, "214.30", ExpenseCategory.WORK),
    e(Day(2026, 12, 3), pharmacy, "329.50", ExpenseCategory.HEALTH),
    e(Day(2026, 12, 2), diner, "145.00", ExpenseCategory.EATING_OUT),
    e(Day(2026, 11, 16), fuel, "1900.00", ExpenseCategory.TRANSPORT),
    e(Day(2026, 11, 4), diner, "640.00", ExpenseCategory.EATING_OUT),
  )
}
