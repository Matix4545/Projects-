package app.plainscan.data

import app.plainscan.R

/** What a document is for: its colour in the library, and the filter it falls under. */
enum class DocKind(val label: Int) {
  IDENTITY(R.string.kind_identity),
  BILL(R.string.kind_bill),
  BANK(R.string.kind_bank),
  TAX(R.string.kind_tax),
  WORK(R.string.kind_work),
  OTHER(R.string.kind_other);

  /** Whether the paper is one to keep from other eyes. */
  val delicate: Boolean
    get() = this == IDENTITY || this == BANK

  companion object {
    /**
     * What names start with, longest first ("Recibo Nomina" is about work, any other "Recibo" is
     * a bill), in every language: the documents stay when the app's language changes.
     */
    private val STARTS: List<Pair<String, DocKind>> by lazy {
      val papers = Paper.entries.flatMap { p -> AppLanguage.entries.map { p.nameIn(it).replace('_', ' ').uppercase() to p.kind } }
      val others =
        listOf(
          "SEMANAS" to WORK,
          "LICENCIA" to IDENTITY,
          "LICENSE" to IDENTITY,
          "ID" to IDENTITY,
          "RG" to IDENTITY,
          "CEDULA" to IDENTITY,
          "ACTA" to IDENTITY,
          "CERTIDAO" to IDENTITY,
          "COMPROBANTE" to BILL,
          "COMPROVANTE" to BILL,
          "CONTA" to BILL,
          "BILL" to BILL,
          "TICKET" to BILL,
          "ESTADO DE CUENTA" to BANK,
          "EXTRATO" to BANK,
          "STATEMENT" to BANK,
          "CONSTANCIA FISCAL" to TAX,
        )
      (papers + others).filter { it.second != OTHER }.distinct().sortedByDescending { it.first.length }
    }

    private fun byName(name: String): DocKind? {
      val plain = DocNames.plain(name.replace('_', ' ').replace('-', ' ')).trim()
      return STARTS.firstOrNull { (start, _) -> plain == start || plain.startsWith("$start ") }?.second
    }

    /** By the document's name, or failing that by what its text says it is. */
    fun of(doc: ScanDocument): DocKind =
      byName(doc.name) ?: doc.kind ?: DocNames.detect(doc.fullText)?.kind?.takeIf { it != OTHER } ?: if (doc.idCard != null) IDENTITY else OTHER
  }
}
