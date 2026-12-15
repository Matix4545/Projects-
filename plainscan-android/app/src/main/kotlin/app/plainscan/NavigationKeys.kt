package app.plainscan

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object LibraryKey : NavKey

@Serializable data class DocumentKey(val id: String) : NavKey

@Serializable data class PagesKey(val id: String, val index: Int) : NavKey

@Serializable data class TextKey(val id: String) : NavKey

@Serializable data object SettingsKey : NavKey

@Serializable data object ToolsKey : NavKey

/** Placing a signature on [page] of document [id]. */
@Serializable data class SignKey(val id: String, val page: String) : NavKey
