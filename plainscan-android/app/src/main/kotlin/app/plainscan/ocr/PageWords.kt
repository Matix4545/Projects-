package app.plainscan.ocr

/** A word the text recognizer found, with its box in page pixels. */
data class OcrWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
  val height: Int
    get() = bottom - top

  val centerX: Float
    get() = (left + right) / 2f

  val centerY: Float
    get() = (top + bottom) / 2f
}

/** A line of text as the recognizer grouped it; lines with the same [block] form a paragraph. */
data class OcrLine(val text: String, val block: Int, val words: List<OcrWord>)

/** Everything read on one page image of [width] × [height] pixels. */
data class PageWords(val width: Int, val height: Int, val lines: List<OcrLine>) {
  val words: List<OcrWord>
    get() = lines.flatMap { it.words }

  /** The page's text: paragraphs separated by a blank line, lines kept as they are. */
  fun text(): String =
    lines.groupBy { it.block }.values.joinToString("\n\n") { block -> block.joinToString("\n") { it.text } }
}
