package app.plainscan.ocr

/**
 * A made-up paper of [width] × [height] with [text] printed [size] high, one block for every
 * paragraph, as the text recognizer would report it. All the people and places are invented.
 */
fun paperOf(text: String, width: Int, height: Int, size: Int): PageWords {
  val lines = mutableListOf<OcrLine>()
  var y = size * 2
  text.trimIndent().split("\n\n").forEachIndexed { block, part ->
    for (line in part.lines().filter(String::isNotBlank)) {
      var x = size * 2
      val words = line.trim().split(" ").map { w -> OcrWord(w, x, y, x + w.length * size / 2, y + size).also { x = it.right + size / 3 } }
      lines += OcrLine(line.trim(), block, words)
      y += size * 3 / 2
    }
    y += size
  }
  return PageWords(width, height, lines)
}

/** Cut to its edges: 85.6 × 54 mm. */
fun idCard(text: String) = paperOf(text, 1712, 1080, 44)

/** A letter-size sheet. */
fun sheet(text: String) = paperOf(text, 2550, 3300, 36)

fun ticket(text: String) = paperOf(text, 900, 2200, 34)

const val INE_FRONT =
  """
  MÉXICO
  INSTITUTO NACIONAL ELECTORAL
  CREDENCIAL PARA VOTAR

  NOMBRE
  EJEMPLO
  MUESTRA
  ANA

  DOMICILIO
  C MUESTRA 123
  COL CENTRO 06000
  CUAUHTEMOC, CDMX

  CLAVE DE ELECTOR EJMSAN90010109M000
  CURP EIMA900101MDFJSN00
  FECHA DE NACIMIENTO 01/01/1990
  SECCIÓN 0000
  VIGENCIA 2024 - 2034
  """

const val INE_BACK =
  """
  INSTITUTO NACIONAL ELECTORAL
  SECRETARÍA EJECUTIVA

  IDMEX0000000000<<0000000000000
  9001017M3412315MEX<00<<00000<0
  EJEMPLO<MUESTRA<<ANA<<<<<<<<<<
  """

const val PASSPORT_PAGE =
  """
  ESTADOS UNIDOS MEXICANOS
  PASAPORTE

  Tipo P Clave del país MEX Pasaporte No. G00000000

  Apellidos
  EJEMPLO MUESTRA
  Nombres
  ANA
  Nacionalidad
  MEXICANA

  P<MEXEJEMPLO<MUESTRA<<ANA<<<<<<<<<<<<<<<<<<<
  G000000000MEX9001017F3401019<<<<<<<<<<<<<<00
  """

val SAMPLE_INE = listOf(idCard(INE_FRONT), idCard(INE_BACK))

/** 125 × 88 mm. */
val SAMPLE_PASSPORT = paperOf(PASSPORT_PAGE, 1750, 1232, 44)
