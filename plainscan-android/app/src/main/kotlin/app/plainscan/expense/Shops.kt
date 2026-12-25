package app.plainscan.expense

import app.plainscan.data.DocNames
import app.plainscan.expense.ExpenseCategory.EATING_OUT
import app.plainscan.expense.ExpenseCategory.GROCERIES
import app.plainscan.expense.ExpenseCategory.HEALTH
import app.plainscan.expense.ExpenseCategory.HOME
import app.plainscan.expense.ExpenseCategory.SHOPPING
import app.plainscan.expense.ExpenseCategory.TRANSPORT
import app.plainscan.expense.ExpenseCategory.WORK
import app.plainscan.statement.StatementParser.Row

/**
 * The big chains, whose name is a logo that text recognition misses or a company nobody knows
 * ("Cadena Comercial…"), and the words that tell what a shop sells.
 */
internal object Shops {
  class Shop(val name: String, val category: ExpenseCategory)

  /**
   * [pattern] as it can appear in the text; [alone] for names that are also ordinary words, which
   * count only when they are all there is on the line.
   */
  private class Known(pattern: String, val name: String, val category: ExpenseCategory, val alone: Boolean = false) {
    val regex = Regex(if (alone) "^(?:$pattern)$" else "(?<![A-Z0-9])(?:$pattern)(?![A-Z0-9])")
  }

  private val KNOWN: List<Known> by lazy {
    listOf(
      // Mexico
      Known("OXXO GAS", "OXXO Gas", TRANSPORT),
      Known("OXXO", "OXXO", GROCERIES),
      Known("7[ -]?ELEVEN", "7-Eleven", GROCERIES),
      Known("BODEGA AURRERA|AURRERA", "Bodega Aurrera", GROCERIES),
      Known("WAL ?[-*]? ?MART", "Walmart", GROCERIES),
      Known("SAM'?S CLUB", "Sam's Club", GROCERIES),
      Known("SORIANA", "Soriana", GROCERIES),
      Known("CHEDRAUI", "Chedraui", GROCERIES),
      Known("LA COMER|CITY MARKET", "La Comer", GROCERIES),
      Known("COSTCO", "Costco", GROCERIES),
      Known("H-?E-?B", "H-E-B", GROCERIES),
      Known("TIENDAS 3B|TIENDAS TRES B", "Tiendas 3B", GROCERIES),
      Known("PEMEX|PETROLEOS MEXICANOS", "Pemex", TRANSPORT),
      Known("CAPUFE", "CAPUFE", TRANSPORT),
      Known("FARMACIAS? GUADALAJARA", "Farmacias Guadalajara", HEALTH),
      Known("FARMACIAS? DEL AHORRO", "Farmacias del Ahorro", HEALTH),
      Known("FARMACIAS? BENAVIDES", "Farmacias Benavides", HEALTH),
      Known("FARMACIAS? (?:DE )?SIMILARES", "Farmacias Similares", HEALTH),
      Known("SANBORNS", "Sanborns", SHOPPING),
      Known("LIVERPOOL", "Liverpool", SHOPPING),
      Known("PALACIO DE HIERRO", "Palacio de Hierro", SHOPPING),
      Known("COPPEL", "Coppel", SHOPPING),
      Known("ELEKTRA", "Elektra", SHOPPING),
      Known("COMISION FEDERAL DE ELECTRICIDAD|CFE SUMINISTRADOR", "CFE", HOME),
      Known("TELMEX|TELEFONOS DE MEXICO", "Telmex", HOME),
      Known("TELCEL|RADIOMOVIL DIPSA", "Telcel", HOME),
      Known("TOTALPLAY|TOTAL PLAY", "Totalplay", HOME),
      Known("IZZI", "izzi", HOME),
      Known("MEGACABLE", "Megacable", HOME),
      // United States and everywhere
      Known("THE HOME DEPOT|HOME DEPOT", "The Home Depot", HOME),
      Known("LOWE'?S", "Lowe's", HOME),
      Known("IKEA", "IKEA", HOME),
      Known("KROGER", "Kroger", GROCERIES),
      Known("SAFEWAY", "Safeway", GROCERIES),
      Known("PUBLIX", "Publix", GROCERIES),
      Known("TRADER JOE'?S", "Trader Joe's", GROCERIES),
      Known("WHOLE FOODS", "Whole Foods", GROCERIES),
      Known("ALDI", "ALDI", GROCERIES),
      Known("TARGET", "Target", SHOPPING, alone = true),
      Known("CHEVRON", "Chevron", TRANSPORT),
      Known("EXXON(?:MOBIL)?", "Exxon", TRANSPORT),
      Known("SHELL", "Shell", TRANSPORT),
      Known("CVS(?:/| )?PHARMACY|CVS", "CVS", HEALTH),
      Known("WALGREENS", "Walgreens", HEALTH),
      Known("STARBUCKS", "Starbucks", EATING_OUT),
      Known("MC ?DONALD'?S", "McDonald's", EATING_OUT),
      Known("BURGER KING", "Burger King", EATING_OUT),
      Known("DOMINO'?S", "Domino's", EATING_OUT),
      Known("SUBWAY", "Subway", EATING_OUT),
      Known("UBER EATS", "Uber Eats", EATING_OUT),
      Known("RAPPI", "Rappi", EATING_OUT),
      Known("DIDI FOOD", "DiDi Food", EATING_OUT),
      Known("UBER", "Uber", TRANSPORT),
      Known("DIDI", "DiDi", TRANSPORT),
      Known("OFFICE DEPOT", "Office Depot", WORK),
      Known("OFFICE ?MAX", "OfficeMax", WORK),
      Known("MERCADO ?LIBRE|MERCADO ?LIVRE", "Mercado Libre", SHOPPING),
      // Brazil
      Known("CARREFOUR", "Carrefour", GROCERIES),
      Known("PAO DE ACUCAR", "Pão de Açúcar", GROCERIES),
      Known("ASSAI ATACADISTA|ASSAI", "Assaí", GROCERIES),
      Known("ATACADAO", "Atacadão", GROCERIES),
      Known("POSTO IPIRANGA|IPIRANGA", "Ipiranga", TRANSPORT),
      Known("DROGASIL", "Drogasil", HEALTH),
      Known("DROGA ?RAIA", "Droga Raia", HEALTH),
      Known("IFOOD", "iFood", EATING_OUT),
      Known("MAGAZINE LUIZA|MAGALU", "Magazine Luiza", SHOPPING),
      // The rest of Latin America
      Known("ALMACENES EXITO", "Éxito", GROCERIES),
      Known("JUMBO", "Jumbo", GROCERIES, alone = true),
      Known("UNIMARC", "Unimarc", GROCERIES),
      Known("PLAZA VEA", "Plaza Vea", GROCERIES),
      Known("TOTTUS", "Tottus", GROCERIES),
      Known("FALABELLA", "Falabella", SHOPPING),
      Known("TERPEL", "Terpel", TRANSPORT),
      Known("COPEC", "Copec", TRANSPORT),
      Known("YPF", "YPF", TRANSPORT),
      Known("CRUZ VERDE", "Cruz Verde", HEALTH),
      Known("INKAFARMA", "Inkafarma", HEALTH),
      Known("FARMATODO", "Farmatodo", HEALTH),
    )
  }

  /** Whose name is at the top: further down, a ticket can mention anyone. */
  private const val TOP_ROWS = 10

  fun find(rows: List<Row>): Shop? {
    for (row in rows.take(TOP_ROWS)) {
      val plain = row.plain.trim()
      KNOWN.firstOrNull { it.regex.containsMatchIn(plain) }?.let { return Shop(it.name, it.category) }
    }
    return null
  }

  private val WORDS: Map<ExpenseCategory, Regex> =
    mapOf(
      GROCERIES to "SUPERMERCADOS?|SUPER|MINISUPER|ABARROTES|MERCADO|MERCADINHO|MINIMERCADO|CARNICERIA|FRUTERIA|TORTILLERIA|VERDULERIA|MERCEARIA|HORTIFRUTI|ACOUGUE|GROCER(?:Y|IES)|MARKET|FOODS",
      EATING_OUT to
        "RESTAURANTE?S?|CAFE|CAFETERIA|TAQUERIA|TACOS|PIZZAS?|PIZZERIA|SUSHI|COCINA|FONDA|ANTOJITOS|MARISCOS|MARISQUERIA|POLLOS|BURGERS?|HAMBURGUESAS|BAR|CANTINA|GRILL|MESERO|" +
          "COMENSALES|PROPINA|PANADERIA|PASTELERIA|LANCHONETE|PADARIA|CHURRASCARIA|PIZZARIA|GARCOM|DINER|BISTRO|BAKERY|KITCHEN|SERVER|GUESTS?|GRATUITY",
      TRANSPORT to
        "GASOLINA|GASOLINERA|GASOLINERIA|COMBUSTIBLES?|COMBUSTIVE(?:L|IS)|MAGNA|DIESEL|LITROS|POSTO|ETANOL|FUEL|GALLONS?|UNLEADED|PUMP|ESTACIONAMIENTO|ESTACIONAMENTO|PARQUEADERO|PARKING|" +
          "CASETA|PEAJE|PEDAGIO|TOLL|TAXI|AUTOBUSES|PASAJE|TALLER|LLANTAS|REFACCIONES|REFACCIONARIA|AUTOPARTES|AUTOPECAS",
      HOME to
        "KWH|ENERGIA ELECTRICA|ENERGIA ELETRICA|AGUA POTABLE|SERVICIO DE AGUA|CONTA DE AGUA|WATER BILL|GAS NATURAL|GAS L\\.?P|INTERNET|TELEFONIA|PREDIAL|RENTA|ALQUILER|ALUGUEL|RENT|CONDOMINIO|" +
          "FERRETERIA|FERRAGENS|TLAPALERIA|MUEBLERIA|MUEBLES|MOVEIS|PINTURAS|PLOMERIA|HARDWARE|FURNITURE",
      HEALTH to "FARMACIAS?|DROGARIA|DROGUERIA|BOTICA|PHARMACY|HOSPITAL|CLINICA|CLINIC|CONSULTORIO|LABORATORIOS?|DENTAL|DENTISTA|OPTICA|OTICA|MEDICO|MEDICAL|PACIENTE|PATIENT",
      SHOPPING to "ROPA|ZAPATERIA|CALZADO|BOUTIQUE|MODA|JOYERIA|PERFUMERIA|JUGUETERIA|LIBRERIA|LIVRARIA|ROUPAS|CALCADOS|CLOTHING|SHOES|FASHION|BOOKS",
      WORK to "PAPELERIA|PAPELARIA|COPIAS|IMPRESIONES|IMPRENTA|GRAFICA|STATIONERY|PRINTING|HONORARIOS|MENSAJERIA|PAQUETERIA|CORREIOS|COURIER|SHIPPING",
      )
      .mapValues { Regex("(?<![A-Z])(?:${it.value})(?![A-Z])") }

  /**
   * Words that only tell something in the heading: further down they are something on the shelf
   * (coffee), a way to pay (Mercado Pago) or small print (invoices by internet).
   */
  private val ONLY_ON_TOP =
    setOf(
      "SUPER", "MERCADO", "MARKET", "FOODS", "CAFE", "BAR", "COCINA", "KITCHEN", "INTERNET", "RENTA", "RENT", "PINTURAS", "HARDWARE", "ROPA", "ROUPAS",
      "MODA", "BOOKS", "COPIAS", "SHIPPING",
    )

  private const val HEADING_ROWS = 4

  /** What a shop called [store] sells, by its name and what the receipt says; null if nothing tells. */
  fun categoryOf(store: String, rows: List<Row>): ExpenseCategory? {
    val name = DocNames.plain(store)
    val text = rows.joinToString("\n") { it.plain }
    val heading = rows.take(HEADING_ROWS).joinToString("\n") { it.plain }
    val scores =
      WORDS.mapValues { (_, words) ->
        val inHeading = words.findAll(heading).map { it.value }.toSet()
        val below = words.findAll(text).map { it.value }.filter { it !in ONLY_ON_TOP }.toSet()
        (if (words.containsMatchIn(name)) 5 else 0) + (inHeading + below).size
      }
    return scores.maxBy { it.value }.takeIf { it.value > 0 }?.key
  }
}
