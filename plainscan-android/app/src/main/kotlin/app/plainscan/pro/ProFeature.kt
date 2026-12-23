package app.plainscan.pro

import app.plainscan.R

/**
 * What EscaneaYA Pro adds. Scanning (any number of pages, cleaned up, no watermark), keeping
 * the scans and sending them as a PDF is free; everything else is here. To make something
 * free, stop asking for it in Navigation.kt and remove it from this list.
 */
enum class ProFeature(val icon: Int, val title: Int, val body: Int) {
  RECOGNIZE(R.drawable.ic_scan, R.string.pro_recognize, R.string.pro_recognize_body),
  ID_CARD(R.drawable.ic_id_card, R.string.pro_id_card, R.string.pro_id_card_body),
  LIGHT_PDF(R.drawable.ic_compress, R.string.pro_light, R.string.pro_light_body),
  STATEMENT(R.drawable.ic_bank, R.string.pro_statement, R.string.pro_statement_body),
  CONTACT(R.drawable.ic_contact, R.string.pro_contact, R.string.pro_contact_body),
  EXPENSES(R.drawable.ic_receipt, R.string.pro_expenses, R.string.pro_expenses_body),
  RESTORE(R.drawable.ic_enhance, R.string.pro_restore, R.string.pro_restore_body),
  EDIT(R.drawable.ic_marker, R.string.pro_edit, R.string.pro_edit_body),
  SIGN(R.drawable.ic_signature, R.string.pro_sign, R.string.pro_sign_body),
  TEXT(R.drawable.ic_text, R.string.pro_text, R.string.pro_text_body),
  CONVERT(R.drawable.ic_word, R.string.pro_convert, R.string.pro_convert_body),
  IMPORT(R.drawable.ic_import, R.string.pro_import, R.string.pro_import_body),
  MERGE(R.drawable.ic_merge, R.string.pro_merge, R.string.pro_merge_body),
  SPLIT(R.drawable.ic_split, R.string.pro_split, R.string.pro_split_body),
  LOCK(R.drawable.ic_lock, R.string.pro_lock, R.string.pro_lock_body),
  PROTECT(R.drawable.ic_protect, R.string.pro_protect, R.string.pro_protect_body),
}
