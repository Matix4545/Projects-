package app.plainscan.contact

import app.plainscan.data.AppLanguage
import app.plainscan.ocr.OcrLine
import app.plainscan.ocr.OcrWord
import app.plainscan.ocr.PageWords

/** One printed line of a made-up card: how tall it is printed and where it starts. */
class Printed(val text: String, val height: Int = 30, val x: Int = 60, val sameRow: Boolean = false)

fun big(text: String) = Printed(text, height = 58)

fun small(text: String, x: Int = 60) = Printed(text, height = 26, x = x)

/** A made-up card as the text recognizer would report it: groups of lines, words with their boxes. */
fun card(vararg blocks: List<Printed>): PageWords {
  val lines = mutableListOf<OcrLine>()
  var y = 60
  blocks.forEachIndexed { block, printed ->
    for (line in printed) {
      if (line.sameRow) y -= line.height + 14
      var at = line.x
      val words = line.text.split(" ").map { word -> OcrWord(word, at, y, at + word.length * line.height / 2, y + line.height).also { at = it.right + line.height / 3 } }
      lines += OcrLine(line.text, block, words)
      y += line.height + 14
    }
    y += 40
  }
  return PageWords(1050, 600, lines)
}

/** The card shown in the tests of the screens: a name, a company and a phone that belong to nobody. */
val SAMPLE_CARD =
  card(
    listOf(big("Constructora del Valle")),
    listOf(Printed("Arq. Ana López García", 44), small("Directora de Proyectos")),
    listOf(small("Tel. 55 5555 0100 ext. 12"), small("Cel. 55 5555 0199"), small("ana.lopez@delvalle.example.com"), small("www.delvalle.example.com")),
    listOf(small("Av. Ejemplo 123, Piso 4"), small("Col. Centro, 06000 Ciudad de México")),
  )

/** The same kind of card as it would be printed in each place, for the pictures of the screens. */
fun storeCard(language: AppLanguage): PageWords =
  when (language) {
    AppLanguage.SPANISH -> SAMPLE_CARD
    AppLanguage.PORTUGUESE ->
      card(
        listOf(big("Construtora Exemplo")),
        listOf(Printed("Mariana Souza Lima", 44), small("Gerente de Projetos")),
        listOf(small("Tel. (11) 3555-0100"), small("Cel. (11) 95555-0199"), small("mariana@construtoraexemplo.com.br")),
        listOf(small("Rua Exemplo, 123 - Sala 45"), small("Centro, São Paulo - SP, 01000-000")),
      )
    AppLanguage.ENGLISH ->
      card(
        listOf(big("Sample Builders LLC")),
        listOf(Printed("Emily Carter", 44), small("Project Manager")),
        listOf(small("Office (713) 555-0100"), small("Cell (713) 555-0199"), small("emily@samplebuilders.example.com")),
        listOf(small("100 Sample Street, Suite 200"), small("Houston, TX 77002")),
      )
  }
