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
    "RG",
    { t ->
      // Contracts and forms also name the ID that people show.
      (isShort(t) && has(t, "INSTITUTO NACIONAL ELECTORAL", "CREDENCIAL PARA VOTAR", "INSTITUTO FEDERAL ELECTORAL", "IDMEX")) ||
        (isCard(t) &&
          has(
            t, "CARTEIRA DE IDENTIDADE", "REGISTRO GERAL", "IDENTIFICATION CARD", "CEDULA DE CIUDADANIA", "CEDULA DE IDENTIDAD",
            "DOCUMENTO NACIONAL DE IDENTIDAD",
          ))
    },
  ),
  PASSPORT(
    DocKind.IDENTITY,
    "Pasaporte",
    "Passport",
    "Passaporte",
    { t ->
      PASSPORT_CODE.containsMatchIn(t) ||
        isShort(t) &&
          (("PASAPORTE" in t && has(t, "MEXICO", "P<")) ||
            ("PASSAPORTE" in t && has(t, "REPUBLICA FEDERATIVA DO BRASIL", "P<")) ||
            ("PASSPORT" in t && "P<" in t))
    },
  ),
  LICENSE(
    DocKind.IDENTITY,
    "Licencia",
    "Driver_License",
    "CNH",
    { t ->
      (isShort(t) && has(t, "LICENCIA DE CONDUCIR", "LICENCIA PARA CONDUCIR", "LICENCIA DE MANEJO", "CARTEIRA NACIONAL DE HABILITACAO")) ||
        (isCard(t) && has(t, "DRIVER LICENSE", "DRIVER'S LICENSE"))
    },
  ),
  PROFESSIONAL_ID(DocKind.IDENTITY, "Cedula_Profesional", "Professional_License", "Registro_Profissional", { has(it, "CEDULA PROFESIONAL") }),
  TAX_STATUS(DocKind.TAX, "Constancia_SAT", "Constancia_SAT", "Constancia_SAT", { has(it, "CONSTANCIA DE SITUACION FISCAL") }),
  WORK_WEEKS(DocKind.WORK, "Semanas_IMSS", "Semanas_IMSS", "Semanas_IMSS", { has(it, "SEMANAS COTIZADAS") }),
  CURP(DocKind.IDENTITY, "CURP", "CURP", "CURP", { has(it, "CLAVE UNICA DE REGISTRO DE POBLACION", "CONSTANCIA DE LA CLAVE UNICA") }),
  CPF(DocKind.IDENTITY, "CPF", "CPF", "CPF", { has(it, "COMPROVANTE DE SITUACAO CADASTRAL NO CPF") }),
  VOTER_CARD(DocKind.IDENTITY, "Titulo_Elector", "Voter_Card", "Titulo_Eleitor", { has(it, "TITULO ELEITORAL", "VOTER REGISTRATION CARD") }),
  SOCIAL_SECURITY_CARD(
    DocKind.IDENTITY,
    "Tarjeta_Seguro_Social",
    "Social_Security_Card",
    "Social_Security",
    { "SOCIAL SECURITY" in it && "THIS NUMBER HAS BEEN ESTABLISHED FOR" in it },
  ),
  COMPANY_ID(DocKind.TAX, "Tarjeta_CNPJ", "CNPJ_Card", "Cartao_CNPJ", { has(it, "COMPROVANTE DE INSCRICAO E DE SITUACAO CADASTRAL") }),
  WORK_CARD(DocKind.WORK, "Carteira_Trabalho", "Carteira_Trabalho", "Carteira_Trabalho", { has(it, "CARTEIRA DE TRABALHO") }),
  INSS(DocKind.WORK, "Extracto_INSS", "INSS_Record", "Extrato_INSS", { has(it, "EXTRATO PREVIDENCIARIO", "CADASTRO NACIONAL DE INFORMACOES SOCIAIS") }),
  FGTS(DocKind.WORK, "Extracto_FGTS", "FGTS_Record", "Extrato_FGTS", { "FGTS" in it && has(it, "EXTRATO", "CONTA VINCULADA") }),
  W2(DocKind.TAX, "W2", "W2", "W2", { has(it, "WAGE AND TAX STATEMENT") }),
  TAX_RETURN(
    DocKind.TAX,
    "Declaracion_Impuestos",
    "Tax_Return",
    "Imposto_Renda",
    { has(it, "INDIVIDUAL INCOME TAX RETURN", "DECLARACAO DE AJUSTE ANUAL", "IMPOSTO SOBRE A RENDA - PESSOA FISICA") },
  ),
  VEHICLE(
    DocKind.OTHER,
    "Tarjeta_Circulacion",
    "Vehicle_Registration",
    "CRLV",
    { has(it, "TARJETA DE CIRCULACION", "CERTIFICADO DE REGISTRO E LICENCIAMENTO", "VEHICLE REGISTRATION") },
  ),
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
        ("KWH" in t && has(t, "ENERGIA ELETRICA", "ENEL", "CEMIG", "COPEL", "CPFL", "NEOENERGIA", "EQUATORIAL", "ENERGISA", "ELECTRIC"))
    },
  ),
  PHONE_BILL(DocKind.BILL, "Recibo_Telmex", "Telmex_Bill", "Conta_Telmex", { has(it, "TELMEX", "TELEFONOS DE MEXICO") }),
  INTERNET_BILL(DocKind.BILL, "Recibo_Internet", "Internet_Bill", "Conta_Internet", { t -> has(t, "TOTALPLAY", "MEGACABLE", "IZZI TELECOM", "SERVICO DE COMUNICACAO MULTIMIDIA", "INTERNET BILL") }),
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
  BOLETO(
    DocKind.BILL,
    "Boleto",
    "Boleto",
    "Boleto",
    { t -> has(t, "FICHA DE COMPENSACAO", "RECIBO DO PAGADOR") || ("NOSSO NUMERO" in t && "BENEFICIARIO" in t) },
  ),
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
    { t -> ("CONTRATO" in t && "CLAUSULA" in t) || ("AGREEMENT" in t && "HEREINAFTER" in t) || has(t, "LEASE AGREEMENT") },
  ),

  // What no single word on them tells: see app.plainscan.ocr.Recognizer.
  RECEIPT(DocKind.BILL, "Recibo", "Receipt", "Recibo", { false }),
  BUSINESS_CARD(DocKind.CONTACT, "Tarjeta", "Business_Card", "Cartao", { false }),

  // Offered or given as names, but not something a text says it is.
  PROOF_OF_ADDRESS(DocKind.BILL, "Comprobante_Domicilio", "Proof_of_Address", "Comprovante_Residencia", { false }),
  /** Several papers for one errand, in one document. */
  FILE(DocKind.OTHER, "Expediente", "Merged", "Dossie", { false });

  /** Its name in the app's language, e.g. "Recibo_Luz". Only in Mexico is an ID card an INE. */
  val fileName: String
    get() = if (this == ID_CARD && AppLanguage.current == SPANISH && AppLanguage.country != "MX") "Identificacion" else nameIn(AppLanguage.current)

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
          if (AppLanguage.country == "MX") {
            listOf(ID_CARD, PROOF_OF_ADDRESS, POWER_BILL, TAX_STATUS, CURP, BIRTH_CERTIFICATE, STATEMENT, LICENSE, PASSPORT, INVOICE)
          } else {
            listOf(ID_CARD, PROOF_OF_ADDRESS, POWER_BILL, STATEMENT, INVOICE, LICENSE, PASSPORT, BIRTH_CERTIFICATE, PAYSLIP, CONTRACT)
          }
        ENGLISH ->
          listOf(LICENSE, ID_CARD, RECEIPT, INVOICE, STATEMENT, PROOF_OF_ADDRESS, TAX_RETURN, W2, CONTRACT, PASSPORT, PAYSLIP, BIRTH_CERTIFICATE)
        PORTUGUESE ->
          listOf(ID_CARD, LICENSE, PROOF_OF_ADDRESS, POWER_BILL, BOLETO, INVOICE, STATEMENT, PAYSLIP, CPF, BIRTH_CERTIFICATE, PASSPORT)
      }

    /** The paper a document called [name] is, in whatever language it was named, or null. */
    fun named(name: String): Paper? =
      entries
        .flatMap { paper -> AppLanguage.entries.map { paper.nameIn(it) to paper } }
        .filter { (start, _) -> name == start || name.startsWith(start + "_") }
        .maxByOrNull { (start, _) -> start.length }
        ?.second

    /** The paper whose text this is ([plain]: upper case, no accents), or null if it isn't clear. */
    internal fun of(plain: String): Paper? = entries.firstOrNull { it.test(plain) }
  }
}

private fun has(text: String, vararg words: String): Boolean = words.any { it in text }

/** Forms also ask for a license or an ID; the card itself says little else. */
private fun isCard(text: String): Boolean = text.length < 700

/** No longer than the two sides of a card. */
private fun isShort(text: String): Boolean = text.length < 1_000

/** The start of the two lines for machines at the foot of any country's passport. */
private val PASSPORT_CODE = Regex("P<[A-Z]{3}[A-Z<]*<<")
