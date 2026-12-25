package app.plainscan

import androidx.navigation3.runtime.NavKey
import app.plainscan.pro.ProFeature
import kotlinx.serialization.Serializable

/** A screen that shows document [about]: if it is protected, only to its owner. */
interface AboutDocument {
  val about: String?
}

@Serializable data object LibraryKey : NavKey

@Serializable data class DocumentKey(val id: String) : NavKey, AboutDocument {
  override val about: String
    get() = id
}

@Serializable data class PagesKey(val id: String, val index: Int) : NavKey, AboutDocument {
  override val about: String
    get() = id
}

@Serializable data class TextKey(val id: String) : NavKey, AboutDocument {
  override val about: String
    get() = id
}

@Serializable data object SettingsKey : NavKey

@Serializable data object ToolsKey : NavKey

/** Placing a signature on [page] of document [id]. */
@Serializable data class SignKey(val id: String, val page: String) : NavKey, AboutDocument {
  override val about: String
    get() = id
}

/**
 * Cleaning up [page] of document [id]: white paper, darker ink, or back to the photo. With
 * [restore] it starts at the strongest setting, for old and faded paper.
 */
@Serializable data class EnhanceKey(val id: String, val page: String, val restore: Boolean = false) : NavKey, AboutDocument {
  override val about: String
    get() = id
}

/** Placing the corners of [page] of document [id] on its photo. */
@Serializable data class CropKey(val id: String, val page: String) : NavKey, AboutDocument {
  override val about: String
    get() = id
}

/** Marking up [page] of document [id]. */
@Serializable data class EditKey(val id: String, val page: String) : NavKey, AboutDocument {
  override val about: String
    get() = id
}

/** The movements of the bank statement scanned or imported as document [id]. */
@Serializable data class StatementKey(val id: String) : NavKey, AboutDocument {
  override val about: String
    get() = id
}

/** Whose business card was scanned as document [id], to be saved as a contact. */
@Serializable data class ContactKey(val id: String) : NavKey, AboutDocument {
  override val about: String
    get() = id
}

/** What was spent, month by month. */
@Serializable data object ExpensesKey : NavKey

/** One expense: the one with id [expense], that of the receipt scanned as [document], or, with neither, one to type in. */
@Serializable data class ExpenseKey(val document: String? = null, val expense: String? = null) : NavKey, AboutDocument {
  override val about: String?
    get() = document
}

/** Joining documents into one. */
@Serializable data object MergeKey : NavKey

/** What EscaneaYA Pro is, opened by tapping [feature] (or from the home screen, null). */
@Serializable data class ProKey(val feature: ProFeature? = null, val first: Boolean = false) : NavKey
