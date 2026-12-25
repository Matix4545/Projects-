package app.plainscan.contact

import app.plainscan.R

/** The person or business on a business card, as it goes into the phone's contacts. */
data class BusinessCard(
  val name: String = "",
  val company: String = "",
  val jobTitle: String = "",
  val phones: List<CardPhone> = emptyList(),
  val emails: List<String> = emptyList(),
  val website: String = "",
  val address: String = "",
) {
  /** Whom the contact will be listed as: a shop's card often names nobody. */
  val title: String
    get() = name.ifBlank { company }

  val isEmpty: Boolean
    get() = title.isBlank() && jobTitle.isBlank() && phones.isEmpty() && emails.isEmpty() && website.isBlank() && address.isBlank()

  /** Without the spaces and empty fields left behind by typing. */
  fun tidy(): BusinessCard =
    BusinessCard(
      name = name.trim(),
      company = company.trim(),
      jobTitle = jobTitle.trim(),
      phones = phones.map { it.copy(number = it.number.trim()) }.filter { phone -> phone.number.any(Char::isDigit) },
      emails = emails.map(String::trim).filter(String::isNotEmpty),
      website = website.trim(),
      address = address.trim(),
    )
}

/** A phone number as printed. A comma before an extension is a pause: the phone dials it by itself. */
data class CardPhone(val number: String, val kind: Kind) {
  enum class Kind(val label: Int) {
    MOBILE(R.string.phone_mobile),
    WORK(R.string.phone_work),
    FAX(R.string.phone_fax),
  }

  val digits: String
    get() = number.substringBefore(',').filter(Char::isDigit)
}
