package app.plainscan.contact

import app.plainscan.ocr.OcrLine
import app.plainscan.ocr.PageWords
import java.text.Normalizer

/**
 * Works out who a business card belongs to. Nothing on a card says "this is the name", so each
 * line is weighed by what it says (job titles, legal endings, streets), by how large it is
 * printed, and by what the e-mail and the web page repeat of it. Whatever comes out is shown to
 * the person to correct before it is saved.
 */
object ContactParser {
  /** A line of the card, with [text] as what is left of it once the phones, mails and pages are taken out. */
  private class Line(val page: Int, val block: Int, val height: Float, val left: Int, val top: Int, val bottom: Int, val full: String, var text: String) {
    /** Whether something was taken out of the line. */
    val touched: Boolean
      get() = text != full

    val plain: String
      get() = plain(text)

    val centerY: Float
      get() = (top + bottom) / 2f
  }

  /** Reads the sides of a card ([pages], null for one that couldn't be read) on a phone of [country]. */
  fun parse(pages: List<PageWords?>, country: String): BusinessCard {
    val lines =
      pages.flatMapIndexed { page, words -> words?.lines.orEmpty().filter { it.text.isNotBlank() }.map { toLine(page, it) } }
    if (lines.isEmpty()) return BusinessCard()

    for (line in lines) for (licence in LICENCES) line.text = licence.replace(line.text, " ")
    val emails = takeEmails(lines)
    val pagesFound = takeWebsites(lines)
    val website = pagesFound.firstOrNull { !CardWords.SOCIAL.containsMatchIn(it) } ?: pagesFound.firstOrNull().orEmpty()
    val phones = takePhones(lines, country)
    for (line in lines) line.text = withoutLabels(line)

    val domain = domainWord(website.takeUnless { CardWords.SOCIAL.containsMatchIn(it) }) ?: emails.firstNotNullOfOrNull { domainWord(it.substringAfter('@')) }
    val left = lines.filter { line -> line.text.count(Char::isLetterOrDigit) >= 2 }.flatMap(::split).toMutableList()
    val address = takeAddress(left)
    val typical = lines.map { it.height }.sorted().let { it[it.size / 2] }
    val name = takeName(left, emails, domain, typical)
    val job = takeJob(left)
    val company = findCompany(left, domain, typical)
    return BusinessCard(name, company, job, phones, emails, website, address)
  }

  /**
   * Whether [text], read off a page or two, is the card of a person or a business: worth saving
   * as a contact. Many have no e-mail, and a shop's names nobody.
   */
  fun looksLikeCard(text: String, country: String): Boolean {
    if (text.length !in 20..700 || '@' !in text && text.count(Char::isDigit) < 7) return false
    val all = plain(text)
    if (CardWords.NOT_A_CARD.containsMatchIn(all) || "TOTAL" in all && PRICE.containsMatchIn(all)) return false
    val blocks = text.split("\n\n")
    val lines = blocks.flatMapIndexed { block, part -> part.lines().filter(String::isNotBlank).map { OcrLine(it, block, emptyList()) } }
    val card = parse(listOf(PageWords(0, 0, lines)), country)
    val phone = card.phones.any { it.digits.length >= 7 }
    val online = card.emails.isNotEmpty() || card.website.isNotEmpty()
    val company = plain(card.company)
    val business = company.isNotEmpty() && (CardWords.BUSINESS.containsMatchIn(company) || CardWords.LEGAL.containsMatchIn(company))
    if (card.name.isNotEmpty()) {
      // A name and a phone are also on a parcel: something has to say what the person does, or where.
      return phone && (online || business || card.jobTitle.isNotEmpty() || lines.any { hasHonorific(toLine(0, it)) }) ||
        card.emails.isNotEmpty() && (business || card.jobTitle.isNotEmpty())
    }
    return text.length <= 400 && phone && company.isNotEmpty() && (online || business && card.address.isNotEmpty())
  }

  private val PRICE = Regex("\\d[.,]\\d{2}(?!\\d)")

  private fun toLine(page: Int, line: OcrLine): Line {
    val heights = line.words.map { it.height }.sorted()
    val text = line.text.replace(Regex("\\s+"), " ").trim()
    return Line(
      page = page,
      block = line.block,
      height = if (heights.isEmpty()) 0f else heights[heights.size / 2].toFloat(),
      left = line.words.minOfOrNull { it.left } ?: 0,
      top = line.words.minOfOrNull { it.top } ?: 0,
      bottom = line.words.maxOfOrNull { it.bottom } ?: 0,
      full = text,
      text = text,
    )
  }

  // --- E-mail and web page -----------------------------------------------------------------

  // Reading a card often puts a space around the @ or the dots, or a comma for a dot.
  private val EMAIL = Regex("([\\p{L}0-9][\\p{L}0-9._%+\\-]*) ?@ ?([\\p{L}0-9\\-]+(?: ?[.,] ?[\\p{L}0-9\\-]+)*)")

  private fun takeEmails(lines: List<Line>): List<String> {
    val found = LinkedHashSet<String>()
    for ((i, line) in lines.withIndex()) {
      // "ana.lopez@" with the rest under it, on cards with long addresses.
      if (line.text.endsWith("@") && i + 1 < lines.size && lines[i + 1].block == line.block) {
        val next = lines[i + 1]
        line.text = line.text + next.text
        next.text = ""
      }
      line.text =
        EMAIL.replace(line.text) { match ->
          val user = match.groupValues[1]
          if (CardWords.LABELS.matches(plain(user))) return@replace match.value
          val (domain, rest) = cutDomain(match.groupValues[2]) ?: return@replace match.value
          found += simple("$user@$domain")
          " $rest"
        }
    }
    return found.toList()
  }

  private val WEBSITE = Regex("(?<![\\p{L}0-9@.])(?:https?: ?// ?)?(www ?[.,] ?)?([\\p{L}0-9\\-]{2,}(?: ?[.,] ?[\\p{L}0-9\\-]+)+)(/[^\\s|]*)?", RegexOption.IGNORE_CASE)

  private fun takeWebsites(lines: List<Line>): List<String> {
    val found = LinkedHashSet<String>()
    for (line in lines) {
      line.text =
        WEBSITE.replace(line.text) { match ->
          val www = match.groupValues[1].isNotEmpty()
          val name = match.groupValues[2]
          // Without "www", only something typed as one word: "Lic. Ana" is not a page.
          if (!www && (' ' in name || ',' in name)) return@replace match.value
          val (domain, rest) = cutDomain(name) ?: return@replace match.value
          if (domain.none(Char::isLetter) || domain.substringBefore('.').length < 2) return@replace match.value
          val path = if (rest.isEmpty()) match.groupValues[3].trimEnd('.', ',', ';', '/') else ""
          found += (if (www) "www." else "") + simple(domain) + path
          " $rest"
        }
    }
    return found.toList()
  }

  /** Splits "empresa.com.mx, Tel" after the web address, or null if it isn't one. */
  private fun cutDomain(text: String): Pair<String, String>? {
    val parts = text.split(Regex(" ?[.,] ?"))
    if (parts.size < 2) return null
    var last = 0
    for (i in 1 until parts.size) {
      val isEnd = simple(parts[i]) in CardWords.DOMAIN_ENDS
      if (isEnd) last = i else if (last > 0) break
    }
    if (last == 0) return null
    val rest = parts.drop(last + 1).joinToString(" ")
    return parts.take(last + 1).joinToString(".") to rest
  }

  /** "delvalle" of "www.delvalle.com.mx"; null for mail services, which aren't where anyone works. */
  private fun domainWord(address: String?): String? {
    val parts = address?.substringBefore('/')?.removePrefix("www.")?.split('.') ?: return null
    val word = parts.dropLast(1).lastOrNull { it !in CardWords.DOMAIN_ENDS } ?: return null
    return word.takeIf { it.length >= 2 && it !in CardWords.FREE_MAIL }
  }

  // --- Phones --------------------------------------------------------------------------------

  /** Licences and tax numbers, which could pass for a phone or for the number of a street. */
  private val LICENCES =
    listOf(
      Regex("\\bRFC\\b[ :.]*[A-ZÑ&]{3,4} ?-?\\d{6} ?-?[A-Z0-9]{3}\\b", RegexOption.IGNORE_CASE),
      Regex("\\d{2}\\.\\d{3}\\.\\d{3}/\\d{4}-\\d{2}"),
      Regex("\\d{3}\\.\\d{3}\\.\\d{3}-\\d{1,2}(?!\\d)"),
      Regex("\\d{1,2}\\.\\d{3}\\.\\d{3}-[\\dkK](?!\\d)"),
      Regex(
        "\\b(?:C[eé]d(?:ula)?|Reg(?:istro)?|CRM|CRO|OAB|CREA|CAU|CRC|CRECI|RFC|NIT|RUC|RUT|CUIT|CUIL|CNPJ|CPF|D\\.? ?G\\.? ?P|S\\.? ?S\\.? ?A|License|Lic\\. ?No)\\b\\.?" +
          "(?:[ /\\-]?(?:Prof(?:esional)?|Esp(?:ecialidad)?|No|N[uú]m|#|[A-Z]{2})\\b\\.?)*[ :#/\\-]*\\d[\\d.\\-/]*",
        RegexOption.IGNORE_CASE,
      ),
    )

  /** Postal codes, often right before a phone. */
  private val POSTAL_CODES =
    listOf(
      Regex("\\b(?:C\\.? ?P\\.?|CEP|ZIP)\\s*:?\\s*\\d{5}(?:-?\\d{3})?(?!\\d)", RegexOption.IGNORE_CASE),
      Regex("(?<!\\d)\\d{5}-\\d{3}(?!\\d)"),
      Regex(
        "\\b(?:A[KLRZ]|C[AOT]|D[CE]|FL|GA|HI|I[ADLN]|K[SY]|LA|M[ADEINOST]|N[CDEHJMVY]|O[HKR]|PA|PR|RI|S[CD]|T[NX]|UT|V[AT]|W[IVY]) \\d{5}(?:-\\d{4})?(?!\\d)"
      ),
    )

  private val PHONE = Regex("(?<![\\p{L}0-9.])(?:\\(?\\+ ?)?\\(?\\d(?:[ ().\\-–]{0,3}\\d){7,25}(?!\\d)")
  private val EXTENSION = Regex("^[ ,;()\\-]*(?:ext(?:ensi[oó]n|\\.)?|ramal|r\\.|x)[ .:]*(\\d{1,6})\\)?", RegexOption.IGNORE_CASE)
  private val MOBILE_LABEL = Regex("\\b(?:CEL(?:ULAR(?:ES)?|S)?|MOVIL(?:ES)?|MOBILE|CELL|WHATS ?(?:APP)?|WSP|WA|ZAP)\\b|\\b[CM]\\b(?=[ .:]*$)")
  private val FAX_LABEL = Regex("\\bFAX\\b|\\bF\\b(?=[ .:]*$)")
  private val ANY_LABEL = Regex("\\b(?:TEL(?:EFONO|EFONE|F)?S?|PHONE|PH|FONES?|OFICINA|OFFICE|OFNA|CONMUTADOR|DIRECTO|DIRECT|FIJO|COMERCIAL|T|P|O)\\b")

  private fun takePhones(lines: List<Line>, country: String): List<CardPhone> {
    val found = mutableListOf<CardPhone>()
    for (line in lines) {
      if (line.text.count(Char::isDigit) < 8) continue
      var text = line.text.replace(Regex("\\b0 ?xx ?", RegexOption.IGNORE_CASE), "")
      for (other in POSTAL_CODES) text = other.replace(text) { " ".repeat(it.value.length) }
      val matches = PHONE.findAll(text).toList()
      if (matches.isEmpty()) continue
      val kept = StringBuilder()
      var from = 0
      for (match in matches) {
        val before = text.substring(from, match.range.first)
        val after = text.substring(match.range.last + 1)
        val extension = EXTENSION.find(after)
        val numbers = apart(match.value)
        for ((i, part) in numbers.withIndex()) {
          val number = cleanNumber(part, country) + extension?.takeIf { i == numbers.lastIndex }?.let { "," + it.groupValues[1] }.orEmpty()
          // "Cel. 55 1234 5678 / 55 8765 4321": the second is what the first was.
          val sameAsLast = i > 0 || (from > 0 && before.none(Char::isLetter))
          found += CardPhone(number, if (sameAsLast) found.last().kind else kind(label(before, line, lines), number, country))
        }
        kept.append(before).append(' ')
        from = match.range.last + 1 + (extension?.range?.last?.plus(1) ?: 0)
      }
      line.text = kept.append(text.substring(from)).toString()
    }
    // The same number on both sides, or once with the country's code.
    val unique = mutableListOf<CardPhone>()
    for (phone in found) {
      val same = unique.indexOfFirst { it.digits.takeLast(8) == phone.digits.takeLast(8) }
      when {
        same < 0 -> unique += phone
        phone.digits.length > unique[same].digits.length -> unique[same] = phone.copy(kind = minOf(phone.kind, unique[same].kind))
      }
    }
    return unique.sortedBy { it.kind == CardPhone.Kind.FAX }
  }

  /** Two numbers with nothing but a space or a dash between them, as in "55 1234 5678 - 55 8765 4321". */
  private fun apart(text: String): List<String> {
    fun digits(part: String) = part.count(Char::isDigit)
    if (digits(text) <= (if ('+' in text) 15 else 13)) return listOf(text)
    val cut =
      text.indices
        .filter { text[it] == ' ' && digits(text.take(it)) >= 8 && digits(text.drop(it)) >= 8 }
        .minByOrNull { kotlin.math.abs(digits(text.take(it)) - digits(text.drop(it))) } ?: return listOf(text)
    return listOf(text.take(cut), text.drop(cut).trimStart(' ', '-', '–', '.'))
  }

  /** What is printed before a number: on its line, to its left, or as a heading above it. */
  private fun label(before: String, line: Line, lines: List<Line>): String {
    val own = plain(before)
    if (own.any(Char::isLetter)) return own
    fun isLabel(other: Line) = other !== line && other.page == line.page && plain(other.full).let { it.length <= 24 && withoutLabel(it).none(Char::isLetterOrDigit) }
    if (line.height > 0) {
      lines
        .filter { isLabel(it) && it.left < line.left && kotlin.math.abs(it.centerY - line.centerY) < line.height * 0.6f }
        .maxByOrNull { it.left }
        ?.let { return plain(it.full) }
    }
    val above = lines.getOrNull(lines.indexOf(line) - 1)
    return if (above != null && above.block == line.block && isLabel(above)) plain(above.full) else ""
  }

  private fun kind(label: String, number: String, country: String): CardPhone.Kind {
    val national = number.substringBefore(',').filter(Char::isDigit).let { if (number.startsWith("+55")) it.drop(2) else it }
    return when {
      MOBILE_LABEL.containsMatchIn(label) -> CardPhone.Kind.MOBILE
      FAX_LABEL.containsMatchIn(label) && !ANY_LABEL.containsMatchIn(label) -> CardPhone.Kind.FAX
      // In Brazil, mobiles are the ones with nine digits after the area code.
      (country == "BR" || number.startsWith("+55")) && national.length == 11 && national[2] == '9' -> CardPhone.Kind.MOBILE
      else -> CardPhone.Kind.WORK
    }
  }

  private fun cleanNumber(text: String, country: String): String {
    var number = text.replace('–', '-').replace(Regex("\\(\\+ ?(\\d+)\\)"), "+$1 ").replace(Regex("\\+ "), "+")
    if (number.count { it == '(' } != number.count { it == ')' }) number = number.replace("(", " ").replace(")", " ")
    number = number.replace(Regex("\\s+"), " ").trim()
    val digits = number.filter(Char::isDigit)
    // Mexico did away with dialling 01, 044 and 045 in 2019; old cards still have them.
    if (country == "MX" && !number.startsWith("+")) {
      val prefix = listOf("044", "045", "01").firstOrNull { digits.startsWith(it) && digits.length == it.length + 10 }
      if (prefix != null) {
        number = number.replace(Regex("^\\(?" + prefix.toList().joinToString("[ \\-]?") + "\\)?[ .\\-]*"), "")
        if (number.count { it == '(' } != number.count { it == ')' }) number = number.replace("(", " ").replace(")", " ").trim()
      }
    }
    return number
  }

  // --- Lines ----------------------------------------------------------------------------------

  private fun withoutLabel(plain: String): String = CardWords.LABELS.replace(plain, " ")

  /** A line that had a phone, a mail or a page on it, without the word that announced it. */
  private fun withoutLabels(line: Line): String {
    val touched = line.touched
    val plain = plain(line.text)
    val rest = withoutLabel(plain).filter(Char::isLetterOrDigit)
    // Icons next to a phone are read as a stray letter or two.
    if (rest.length <= (if (touched) 3 else 0)) return ""
    if (!touched) {
      // "@delvalle" next to the logo of a social network.
      return if (line.text.startsWith("@")) "" else line.text.replace(Regex("^(?:Dirección|Domicilio|Endereço|Address) ?: ?", RegexOption.IGNORE_CASE), "")
    }
    // The plain text is as long as the text itself, so what is found in one is cut from the other.
    val kept = StringBuilder(line.text)
    if (plain.length == line.text.length) for (label in CardWords.LABELS.findAll(plain)) for (i in label.range) kept[i] = ' '
    return kept.toString().replace(Regex("\\s+"), " ").trim(' ', '.', ',', ':', ';', '-', '/', '|', '•', '·')
  }

  /** "Ana López | Directora General" as two lines: each part is weighed by itself. */
  private fun split(line: Line): List<Line> {
    val plain = line.plain
    if (plain.any(Char::isDigit) || CardWords.STREET.containsMatchIn(plain) || CardWords.LEGAL.containsMatchIn(plain)) return listOf(line)
    fun part(text: String) = Line(line.page, line.block, line.height, line.left, line.top, line.bottom, line.full, text.trim())
    val parts = line.text.split(Regex(" ?[|•·] ?")).filter(String::isNotBlank).map(::part)
    // Dashes and commas also belong inside companies and places: only between a name and a job.
    return parts.flatMap { whole ->
      val halves = whole.text.split(Regex(" [\\-–—] |, "), limit = 2).map(::part)
      if (halves.size == 2 && nameWords(halves[0]) != null && !isJob(halves[0]) && isJob(halves[1])) halves else listOf(whole)
    }
  }

  // --- Address ----------------------------------------------------------------------------------

  private fun takeAddress(lines: MutableList<Line>): String {
    fun isStreet(line: Line): Boolean {
      val plain = line.plain
      val number = plain.any(Char::isDigit)
      val street = CardWords.STREET.containsMatchIn(plain)
      return (street && (number || CardWords.STREET.findAll(plain).count() > 1 || ',' in plain)) || (number && CardWords.PREMISES.containsMatchIn(plain) && !CardWords.JOB.containsMatchIn(plain))
    }
    fun isPlace(line: Line): Boolean {
      val plain = line.plain
      if (CardWords.LEGAL.containsMatchIn(plain) || CardWords.JOB.containsMatchIn(plain)) return false
      if (plain.none(Char::isDigit) && CardWords.BUSINESS.containsMatchIn(plain) && !plain.startsWith("CENTRO")) return false
      return CardWords.STREET.containsMatchIn(plain) || CardWords.PLACE.containsMatchIn(plain) || Regex("(?<!\\d)\\d{5}(?!\\d)|\\d{5}-\\d{3}").containsMatchIn(plain)
    }
    val first = lines.indexOfFirst(::isStreet).takeIf { it >= 0 } ?: return ""
    val taken = mutableListOf(lines[first])
    // The colony, the city and the postal code follow the street, sometimes read as other blocks.
    var i = first + 1
    while (i < lines.size && lines[i].page == lines[first].page && taken.size < 5) {
      val next = lines[i]
      val between = i + 1 < lines.size && next.block == taken.last().block && lines[i + 1].block == next.block && (isStreet(lines[i + 1]) || isPlace(lines[i + 1]))
      // "León" and "Hidalgo" are also surnames: apart from the street, a place needs more than its name.
      val apart = next.block != taken.last().block && next.text.none { it.isDigit() || it == ',' }
      if (!isStreet(next) && !(isPlace(next) && !apart) && !(between && !CardWords.JOB.containsMatchIn(next.plain))) break
      taken += next
      i++
    }
    // "Torre Norte, Piso 5" over the street.
    val before = lines.getOrNull(first - 1)
    if (before != null && before.page == lines[first].page && before.block == lines[first].block && (isStreet(before) || Regex("^(?:TORRE|EDIFICIO|EDIF|PLAZA|CENTRO COMERCIAL)\\b").containsMatchIn(before.plain))) {
      taken.add(0, before)
    }
    lines.removeAll(taken)
    return taken.joinToString(", ") { it.text.trim(' ', ',', ';', '-', '|', '•') }.replace(Regex("\\s+"), " ")
  }

  // --- Name, job title and company ----------------------------------------------------------------

  private fun isJob(line: Line): Boolean {
    val plain = line.plain
    if (!CardWords.JOB.containsMatchIn(plain) || CardWords.LEGAL.containsMatchIn(plain)) return false
    // "Ventas: 55 1234 5678" is who answers there, not what the person does.
    if (line.touched && plain in setOf("VENTAS", "VENDAS", "SALES", "GERENCIA")) return false
    // "Agente de Seguros" is a job; "Contadores Asociados" and "Veterinaria San Roque" are businesses.
    // Spanish and Portuguese put the job first, and English last: "Real Estate Agent".
    val business = CardWords.BUSINESS.findAll(plain).map { it.range }.toList()
    if (business.isEmpty()) return true
    val jobs = CardWords.JOB.findAll(plain).map { it.range }.toList()
    val first = jobs.first().first == 0 && business.first().first > 0 && !Regex("\\b(?:ASOCIADOS|ASSOCIADOS|ASSOCIATES)\\b").containsMatchIn(plain)
    return first || jobs.last().last == plain.lastIndex && business.first().first > 0 && business.last().last < plain.lastIndex
  }

  /** The words of a person's name on [line], without "Lic." and the like, or null if it can't be one. */
  private fun nameWords(line: Line): List<String>? {
    val text = line.text.replace(Regex("[|•·]"), " ").trim(' ', '.', ',', '-')
    if (text.any(Char::isDigit) || text.any { !it.isLetter() && it !in " .,'’-" }) return null
    var words = text.split(Regex("[ ,]+")).filter(String::isNotEmpty)
    fun honorific(word: String) = plain(word).replace(".", "") in CardWords.HONORIFICS
    // "C.P. Ana López, MBA"; but the C of "Ana C. López" stays.
    while (words.size > 1 && honorific(words.first())) words = words.drop(1)
    while (words.size > 2 && honorific(words.last()) && (words.last().endsWith(".") || words.last().all(Char::isUpperCase))) words = words.dropLast(1)
    if (words.isEmpty() || words.size > 6) return null
    val real = words.filter { plain(it).trim('.') !in CardWords.PARTICLES }
    if (real.isEmpty() || real.any { !it.first().isUpperCase() }) return null
    return words
  }

  private fun hasHonorific(line: Line): Boolean {
    val words = line.text.split(' ')
    return words.size > 2 && words.first().let { it.endsWith(".") || it.length > 3 } && plain(words.first()).replace(".", "") in CardWords.HONORIFICS
  }

  private fun takeName(lines: MutableList<Line>, emails: List<String>, domain: String?, typical: Float): String {
    val users = emails.map { it.substringBefore('@') }
    val tallest = lines.maxOfOrNull { it.height }?.coerceAtLeast(1f) ?: return ""
    fun score(line: Line): Float? {
      val words = nameWords(line) ?: return null
      val plain = words.map { plain(it).trim('.') }.filter { it !in CardWords.PARTICLES }
      if (isJob(line) || CardWords.LEGAL.containsMatchIn(line.plain)) return null
      val given = plain.count { it in CardWords.GIVEN_NAMES }
      val inMail = plain.count { word -> word.length >= 3 && users.any { user -> simple(word) in user } }
      if (plain.size == 1 && given == 0 && inMail == 0) return null
      var score = 0f
      if (hasHonorific(line)) score += 4f
      score += minOf(given, 2) * 2.5f + minOf(inMail, 2) * 2.5f
      if (plain.size in 2..4) score += 1.5f
      if (typical > 0) score += (line.height / tallest) * 1.5f
      val i = lines.indexOf(line)
      if (lines.getOrNull(i + 1)?.let { it.page == line.page && isJob(it) } == true) score += 2f
      if (CardWords.BUSINESS.containsMatchIn(line.plain) || CardWords.STREET.containsMatchIn(line.plain)) score -= 4f
      // "Ana López" of analopez.com still counts by her name.
      if (domain != null && simple(line.text).filter(Char::isLetterOrDigit) == domain.filter(Char::isLetterOrDigit)) score -= 2f
      return score
    }
    val best = lines.mapNotNull { line -> score(line)?.let { line to it } }.maxByOrNull { it.second } ?: return ""
    // Two words with capitals could as well be a slogan: something else has to say it is a person.
    if (best.second < 3.4f) return ""
    val line = best.first
    var words = nameWords(line)!!
    val taken = mutableListOf(line)
    // Many cards put the given names over the printed.
    val i = lines.indexOf(line)
    fun real(some: List<String>) = some.map { plain(it).trim('.') }.filter { it !in CardWords.PARTICLES }
    fun goesWith(other: Line?): Boolean {
      if (other == null || other.page != line.page || other.block != line.block || isJob(other)) return false
      if (typical > 0 && (other.height > line.height * 1.25f || other.height < line.height * 0.8f)) return false
      val more = nameWords(other) ?: return false
      return real(more).size + real(words).size <= 5 && !CardWords.BUSINESS.containsMatchIn(other.plain) && !CardWords.LEGAL.containsMatchIn(other.plain)
    }
    val printed = real(words)
    if (printed.size <= 2) {
      val onlyGiven = printed.all { it in CardWords.GIVEN_NAMES }
      val below = lines.getOrNull(i + 1)
      val above = lines.getOrNull(i - 1)
      if ((onlyGiven || printed.size == 1) && goesWith(below)) {
        words = words + nameWords(below!!)!!
        taken += below
      } else if (!onlyGiven && goesWith(above) && real(nameWords(above!!)!!).all { it in CardWords.GIVEN_NAMES }) {
        words = nameWords(above)!! + words
        taken += above
      }
    }
    lines.removeAll(taken)
    return words.joinToString(" ") { properCase(it, words) }.trimEnd('.', ',')
  }

  /** "LÓPEZ" → "López" and "DE" → "de", for names printed all in capitals. */
  private fun properCase(word: String, all: List<String>): String {
    if (all.any { w -> w.any(Char::isLowerCase) }) return word
    if (plain(word) in CardWords.PARTICLES && word != all.first()) return word.lowercase()
    val result = StringBuilder()
    for ((i, c) in word.withIndex()) result.append(if (i == 0 || !word[i - 1].isLetter()) c else c.lowercaseChar())
    return result.toString()
  }

  private fun takeJob(lines: MutableList<Line>): String {
    val first = lines.firstOrNull(::isJob) ?: return ""
    val taken = mutableListOf(first)
    val next = lines.getOrNull(lines.indexOf(first) + 1)
    if (next != null && next.page == first.page && next.block == first.block && next.text.none(Char::isDigit) && !CardWords.LEGAL.containsMatchIn(next.plain)) {
      val cut = Regex("(?: (?:DE|DEL|DE LA|DO|DA|OF|Y|E|AND|EN|EM|&)|[,&/\\-])$").containsMatchIn(first.plain) || next.text.first().isLowerCase()
      // Two positions, one under the other: "Socia fundadora" / "Directora general".
      if (cut || isJob(next)) taken += next
    }
    lines.removeAll(taken)
    val joined = taken.map { it.text.trim(' ', '.', ',', '-', '/', '|', '•') }
    val second = joined.getOrNull(1) ?: return joined[0]
    return if (isJob(taken[1]) && !second.first().isLowerCase() && !Regex("(?:DE|DEL|LA|DO|DA|OF|Y|E|AND|EN|EM|&|,|/|-)$").containsMatchIn(taken[0].plain)) "${joined[0]}, $second" else "${joined[0]} $second"
  }

  private fun findCompany(lines: List<Line>, domain: String?, typical: Float): String {
    val tallest = lines.maxOfOrNull { it.height }?.coerceAtLeast(1f) ?: 1f
    fun score(line: Line): Float {
      val plain = line.plain
      val letters = simple(line.text).filter(Char::isLetterOrDigit)
      val words = plain.split(Regex("[^A-Z0-9&]+")).filter { it.length >= 2 && it !in CardWords.PARTICLES }
      if (words.isEmpty() || words.size > 8) return 0f
      var score = 0f
      if (CardWords.LEGAL.containsMatchIn(plain)) score += 5f
      if (CardWords.BUSINESS.containsMatchIn(plain)) score += 3f
      if (domain != null) {
        val flat = domain.filter(Char::isLetterOrDigit)
        score +=
          when {
            letters.length >= 3 && (letters in flat || flat in letters) -> 4f
            words.any { it.length >= 4 && simple(it) in flat } -> 3f
            words.size >= 2 && words.joinToString("") { it.take(1) }.lowercase() == flat -> 3f
            else -> 0f
          }
      }
      if (typical > 0 && line.height > typical * 1.25f) score += 1.5f * line.height / tallest
      return score
    }
    val best = lines.map { it to score(it) }.maxByOrNull { it.second }
    if (best != null && best.second >= 3f) return best.first.text.trim(' ', ',', '|', '•', '-')
    // A logo the reader couldn't make out: the web address still says whose card it is.
    if (domain != null) return domain.split('-').joinToString(" ") { part -> part.replaceFirstChar(Char::uppercaseChar) }
    val large = best?.takeIf { typical > 0 && it.first.height > typical * 1.4f && it.first.text.count(Char::isLetter) >= 3 }
    return large?.first?.text?.trim(' ', ',', '|', '•', '-').orEmpty()
  }

  /** Upper case without accents, one character for each of [text]'s. */
  private fun plain(text: String): String = buildString(text.length) { for (c in text) append(bare(c).uppercaseChar()) }

  /** Lower case without accents, as in web addresses. */
  private fun simple(text: String): String = buildString(text.length) { for (c in text) append(bare(c).lowercaseChar()) }

  private fun bare(c: Char): Char = if (c.code < 128) c else Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first()
}
