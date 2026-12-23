package app.plainscan.share

import android.content.ContentValues
import android.content.Intent
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Intents.Insert
import android.provider.ContactsContract.RawContacts
import app.plainscan.contact.BusinessCard
import app.plainscan.contact.CardPhone

/**
 * Hands a contact to the phone's own Contacts app, filled in, where the person saves it. That
 * way this app never sees who else is in the address book and needs no permission.
 */
object Contacts {
  const val VCARD = "text/x-vcard"

  private val PHONE_EXTRAS =
    listOf(Insert.PHONE to Insert.PHONE_TYPE, Insert.SECONDARY_PHONE to Insert.SECONDARY_PHONE_TYPE, Insert.TERTIARY_PHONE to Insert.TERTIARY_PHONE_TYPE)
  private val EMAIL_EXTRAS =
    listOf(Insert.EMAIL to Insert.EMAIL_TYPE, Insert.SECONDARY_EMAIL to Insert.SECONDARY_EMAIL_TYPE, Insert.TERTIARY_EMAIL to Insert.TERTIARY_EMAIL_TYPE)

  /** Opens "new contact" with [card] filled in. */
  fun insert(card: BusinessCard): Intent =
    Intent(Insert.ACTION).apply {
      type = RawContacts.CONTENT_TYPE
      fun put(key: String, value: String) {
        if (value.isNotBlank()) putExtra(key, value)
      }
      put(Insert.NAME, card.name)
      put(Insert.COMPANY, card.company)
      put(Insert.JOB_TITLE, card.jobTitle)
      card.phones.zip(PHONE_EXTRAS) { phone, (number, type) ->
        putExtra(number, phone.number)
        putExtra(type, phone.kind.androidType)
      }
      card.emails.zip(EMAIL_EXTRAS) { email, (address, type) ->
        putExtra(address, email)
        putExtra(type, Email.TYPE_WORK)
      }
      if (card.address.isNotBlank()) {
        putExtra(Insert.POSTAL, card.address)
        putExtra(Insert.POSTAL_TYPE, StructuredPostal.TYPE_WORK)
      }
      // The web page, and what doesn't fit in the three phones and mails above.
      val rows = ArrayList<ContentValues>()
      if (card.website.isNotBlank()) rows += row(Website.CONTENT_ITEM_TYPE, Website.URL to card.website, Website.TYPE to Website.TYPE_WORK)
      for (phone in card.phones.drop(PHONE_EXTRAS.size)) rows += row(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER to phone.number, Phone.TYPE to phone.kind.androidType)
      for (email in card.emails.drop(EMAIL_EXTRAS.size)) rows += row(Email.CONTENT_ITEM_TYPE, Email.ADDRESS to email, Email.TYPE to Email.TYPE_WORK)
      if (rows.isNotEmpty()) putParcelableArrayListExtra(Insert.DATA, rows)
      // Come back here once it is saved, instead of staying on the contact's page.
      putExtra("finishActivityOnSaveCompleted", true)
    }

  private val CardPhone.Kind.androidType: Int
    get() =
      when (this) {
        CardPhone.Kind.MOBILE -> Phone.TYPE_MOBILE
        CardPhone.Kind.WORK -> Phone.TYPE_WORK
        CardPhone.Kind.FAX -> Phone.TYPE_FAX_WORK
      }

  private fun row(mime: String, vararg values: Pair<String, Any>): ContentValues =
    ContentValues().apply {
      put(Data.MIMETYPE, mime)
      for ((key, value) in values) if (value is Int) put(key, value) else put(key, value.toString())
    }

  /** [card] as a vCard 3.0, the version every phone and WhatsApp understand. */
  fun vCard(card: BusinessCard): String =
    buildList {
        add("BEGIN:VCARD")
        add("VERSION:3.0")
        // Where given names end and surnames begin isn't printed on the card.
        add("N:;${escape(card.title)};;;")
        add("FN:${escape(card.title)}")
        if (card.company.isNotBlank()) add("ORG:${escape(card.company)}")
        if (card.jobTitle.isNotBlank()) add("TITLE:${escape(card.jobTitle)}")
        for (phone in card.phones) {
          val type =
            when (phone.kind) {
              CardPhone.Kind.MOBILE -> "CELL"
              CardPhone.Kind.WORK -> "WORK,VOICE"
              CardPhone.Kind.FAX -> "WORK,FAX"
            }
          add("TEL;TYPE=$type:${phone.number}")
        }
        for (email in card.emails) add("EMAIL;TYPE=INTERNET,WORK:${escape(email)}")
        if (card.website.isNotBlank()) add("URL:${escape(card.website)}")
        if (card.address.isNotBlank()) add("ADR;TYPE=WORK:;;${escape(card.address)};;;;")
        add("END:VCARD")
      }
      .joinToString("\r\n", postfix = "\r\n")

  private fun escape(text: String): String =
    text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(Regex("\\s*\\R\\s*"), "\\\\n")
}
