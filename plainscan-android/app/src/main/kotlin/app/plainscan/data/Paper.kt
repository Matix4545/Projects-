package app.plainscan.data

import app.plainscan.data.AppLanguage.ENGLISH
import app.plainscan.data.AppLanguage.PORTUGUESE
import app.plainscan.data.AppLanguage.SPANISH

/**
 * The paperwork the app knows by name: what it is called in each language, as part of a file
 * name, and how to tell from its text (upper case, no accents) that this is what it is.
 *
 * Most specific first: a bank statement or a CFE bill is also a CFDI, for example. The papers
 * of any country are recognized whatever the app's language is.
 */
enum class Paper(val kind: DocKind, private val es: String, private val en: String, private val pt: String, private val test: (String) -> Boolean) {
  ID_CARD(
    DocKind.IDENTITY,
    "INE",
    "ID_Card",
    "Identidade",
    { t ->
      has(t, "INSTITUTO NACIONAL ELECTORAL", "CREDENCIAL PARA VOTAR", "INSTITUTO FEDERAL ELECTORAL") ||
        (isCard(t) && has(t, "CARTEIRA DE IDENTIDADE", "REGISTRO GERAL", "IDENTIFICATION CARD"))
    },
  ),
  PASSPORT(
    DocKind.IDENTITY,
    "Pasaporte",
    "Passport",
    "Passaporte",
    { t ->
      ("PASAPORTE" in t && has(t, "MEXICO", "P<MEX")) ||
        ("PASSAPORTE" in t && has(t, "REPUBLICA FEDERATIVA DO BRASIL", "P<BRA")) ||
        ("PASSPORT" in t && "P<" in t)
    },
  ),
  LICENSE(
    DocKind.IDENTITY,
    "Licencia",
    "Driver_License",
    "CNH",
    { t ->
      has(t, "LICENCIA DE CONDUCIR", "LICENCIA PARA CONDUCIR", "LICENCIA DE MANEJO", "CARTEIRA NACIONAL DE HABILITACAO") ||
        (isCard(t) && has(t, "DRIVER LICENSE", "DRIVER'S LICENSE"))
    },
  ),
  PROFESSIONAL_ID(DocKind.IDENTITY, "Cedula_Profesional", "Professional_License", "Registro_Profissional", { has(it, "CEDULA PROFESIONAL") }),
  TAX_STATUS(DocKind.TAX, "Constancia_SAT", "Constancia_SAT", "Constancia_SAT", { has(it, "CONSTANCIA DE SITUACION FISCAL") }),
  WORK_WEEKS(DocKind.WORK, "Semanas_IMSS", "Semanas_IMSS", "Semanas_IMSS", { has(it, "SEMANAS COTIZADAS") }),
  CURP(DocKind.IDENTITY, "CURP", "CURP", "CURP", { has(it, "CLAVE UNICA DE REGISTRO DE POBLACION", "CONSTANCIA DE LA CLAVE UNICA") }),
  CPF(DocKind.IDENTITY, "CPF", "CPF", "CPF", { has(it, "COMPROVANTE DE SITUACAO CADASTRAL NO CPF") }),
  BIRTH_CERTIFICATE(
    DocKind.IDENTITY,
    "Acta_Nacimiento",
    "Birth_Certificate",
    "Certidao_Nascimento",
    { has(it, "ACTA DE NACIMIENTO", "CERTIDAO DE NASCIMENTO", "CERTIFICATE OF LIVE BIRTH", "CERTIFICATE OF BIRTH") },
  ),
  MARRIAGE_CERTIFICATE(
    DocKind.IDENTITY,
    "Acta_Matrimonio",
    "Marriage_Certificate",
    "Certidao_Casamento",
    { has(it, "ACTA DE MATRIMONIO", "CERTIDAO DE CASAMENTO", "CERTIFICATE OF MARRIAGE", "MARRIAGE CERTIFICATE") },
  ),
  POWER_BILL(
    DocKind.BILL,
    "Recibo_Luz",
    "Electric_Bill",
    "Conta_Luz",
    { t ->
      has(t, "COMISION FEDERAL DE ELECTRICIDAD", "CONTA DE ENERGIA ELETRICA", "ELECTRIC BILL", "ELECTRICITY BILL") ||
        ("CFE" in t && has(t, "KWH", "SUMINISTRADOR")) ||
        ("KWH" in t && has(t, "ENERGIA ELETRICA"))
    },
  ),
  PHONE_BILL(DocKind.BILL, "Recibo_Telmex", "Telmex_Bill", "Conta_Telmex", { has(it, "TELMEX", "TELEFONOS DE MEXICO") }),
  INTERNET_BILL(DocKind.BILL, "Recibo_Internet", "Internet_Bill", "Conta_Internet", { has(it, "TOTALPLAY", "MEGACABLE", "IZZI TELECOM") }),
  WATER_BILL(
    DocKind.BILL,
    "Recibo_Agua",
    "Water_Bill",
    "Conta_Agua",
    { t ->
      has(t, "SISTEMA DE AGUAS", "SACMEX", "SERVICIO DE AGUA POTABLE", "AGUA POTABLE Y ALCANTARILLADO", "CONTA DE AGUA", "SABESP", "WATER BILL")
    },
  ),
  GAS_BILL(DocKind.BILL, "Recibo_Gas", "Gas_Bill", "Conta_Gas", { has(it, "GAS NATURAL", "NATURGY", "CONTA DE GAS", "NATURAL GAS BILL") }),
  PAYSLIP(
    DocKind.WORK,
    "Recibo_Nomina",
    "Pay_Stub",
    "Holerite",
    { t ->
      has(t, "RECIBO DE NOMINA", "HOLERITE", "CONTRACHEQUE", "DEMONSTRATIVO DE PAGAMENTO", "PAY STUB", "EARNINGS STATEMENT") ||
        ("NOMINA" in t && "PERCEPCIONES" in t)
    },
  ),
  STATEMENT(
    DocKind.BANK,
    "Estado_Cuenta",
    "Bank_Statement",
    "Extrato_Bancario",
    { has(it, "ESTADO DE CUENTA", "EXTRATO BANCARIO", "EXTRATO DE CONTA", "EXTRATO MENSAL", "BANK STATEMENT", "ACCOUNT STATEMENT") },
  ),
  INVOICE(
    DocKind.TAX,
    "Factura",
    "Invoice",
    "Nota_Fiscal",
    { has(it, "COMPROBANTE FISCAL DIGITAL", "FOLIO FISCAL", "CFDI", "NOTA FISCAL", "DANFE", "INVOICE NUMBER", "INVOICE NO", "TAX INVOICE") },
  ),
  SCHOOL_CERTIFICATE(
    DocKind.OTHER,
    "Certificado_Estudios",
    "School_Certificate",
    "Historico_Escolar",
    { has(it, "CERTIFICADO DE ESTUDIOS", "CERTIFICADO DE TERMINACION DE ESTUDIOS", "HISTORICO ESCOLAR", "OFFICIAL TRANSCRIPT") },
  ),
  IMSS(DocKind.WORK, "IMSS", "IMSS", "IMSS", { has(it, "INSTITUTO MEXICANO DEL SEGURO SOCIAL") }),
  CONTRACT(
    DocKind.OTHER,
    "Contrato",
    "Contract",
    "Contrato",
    { t -> ("CONTRATO" in t && "CLAUSULA" in t) || ("AGREEMENT" in t && "HEREINAFTER" in t) },
  ),

  // Offered or given as names, but not something a text says it is.
  PROOF_OF_ADDRESS(DocKind.BILL, "Comprobante_Domicilio", "Proof_of_Address", "Comprovante_Residencia", { false }),
  RECEIPT(DocKind.BILL, "Recibo", "Receipt", "Recibo", { false }),
  /** Several papers for one errand, in one document. */
  FILE(DocKind.OTHER, "Expediente", "Merged", "Dossie", { false });

  /** Its name in the app's language, e.g. "Recibo_Luz". */
  val fileName: String
    get() = nameIn(AppLanguage.current)

  fun nameIn(language: AppLanguage): String =
    when (language) {
      SPANISH -> es
      ENGLISH -> en
      PORTUGUESE -> pt
    }

  companion object {
    /** Offered as one-tap names when renaming: the usual paperwork where each language is spoken. */
    fun suggestions(language: AppLanguage): List<Paper> =
      when (language) {
        SPANISH ->
          listOf(ID_CARD, PROOF_OF_ADDRESS, POWER_BILL, TAX_STATUS, CURP, BIRTH_CERTIFICATE, STATEMENT, LICENSE, PASSPORT, INVOICE)
        ENGLISH ->
          listOf(ID_CARD, PROOF_OF_ADDRESS, RECEIPT, INVOICE, STATEMENT, LICENSE, PASSPORT, CONTRACT, PAYSLIP, BIRTH_CERTIFICATE)
        PORTUGUESE ->
          listOf(ID_CARD, CPF, PROOF_OF_ADDRESS, POWER_BILL, LICENSE, INVOICE, STATEMENT, RECEIPT, PASSPORT, BIRTH_CERTIFICATE)
      }

    /** The paper whose text this is ([plain]: upper case, no accents), or null if it isn't clear. */
    internal fun of(plain: String): Paper? = entries.firstOrNull { it.test(plain) }
  }
}

private fun has(text: String, vararg words: String): Boolean = words.any { it in text }

/** Forms also ask for a license or an ID; the card itself says little else. */
private fun isCard(text: String): Boolean = text.length < 700
