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

  companion object {
    // Most specific first: a "Recibo Nomina" is about work, any other "Recibo" is a bill.
    private val STARTS =
      listOf(
        "RECIBO NOMINA" to WORK,
        "SEMANAS" to WORK,
        "IMSS" to WORK,
        "INE" to IDENTITY,
        "PASAPORTE" to IDENTITY,
        "LICENCIA" to IDENTITY,
        "CEDULA" to IDENTITY,
        "CURP" to IDENTITY,
        "ACTA" to IDENTITY,
        "RECIBO" to BILL,
        "COMPROBANTE" to BILL,
        "TICKET" to BILL,
        "ESTADO CUENTA" to BANK,
        "ESTADO DE CUENTA" to BANK,
        "CONSTANCIA SAT" to TAX,
        "CONSTANCIA FISCAL" to TAX,
        "FACTURA" to TAX,
      )

    private fun byName(name: String): DocKind? {
      val plain = DocNames.plain(name.replace('_', ' ').replace('-', ' ')).trim()
      return STARTS.firstOrNull { (start, _) -> plain == start || plain.startsWith("$start ") }?.second
    }

    /** By the document's name, or failing that by what its text says it is. */
    fun of(doc: ScanDocument): DocKind =
      byName(doc.name) ?: DocNames.detect(doc.fullText)?.let(::byName) ?: if (doc.idCard != null) IDENTITY else OTHER
  }
}
