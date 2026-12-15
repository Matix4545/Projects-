package app.plainscan

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Starts the real app in Robolectric and walks through the main screens. */
// A typical phone screen; Robolectric's default is much smaller.
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class AppFlowTest {
  // The v2 rule (StandardTestDispatcher) never goes idle under Robolectric while a text
  // field is focused; the v1 rule drives these flows reliably.
  @Suppress("DEPRECATION")
  @get:Rule
  val rule = createAndroidComposeRule<MainActivity>()

  private val container
    get() = rule.activity.container

  @Before
  fun freshFileProviderPaths() {
    // FileProvider caches folder paths in a static map, but Robolectric gives every test new
    // folders. A real phone has one set of folders, so this only matters here.
    androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.let {
      (it.get(null) as MutableMap<*, *>).clear()
    }
  }

  @Before
  fun noBackgroundTextReading() {
    // Text recognition needs Google Play services, which Robolectric doesn't have.
    container.settings.update { it.copy(recognizeText = false) }
  }

  private fun addDocument(name: String, pages: Int = 1): String = runBlocking {
    val sources = List(pages) { fakeScanPage(rule.activity, "$name-$it") }
    container.store.create(sources, name).id
  }

  // Robolectric measures text oddly, so the button's label can drop out of the merged tree.
  private fun scanButton() = rule.onNodeWithTag("scan")

  private fun waitForText(text: String) = rule.waitUntil(5_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

  @Test
  fun emptyLibraryInvitesYouToScan() {
    waitForText("No scans yet")
    scanButton().assertExists()
    rule.onNodeWithText("No ads. No account. Your scans stay on this phone.").assertExists()
  }

  @Test
  fun openDocumentAndSharePdf() {
    addDocument("Electric bill", pages = 2)
    waitForText("Electric bill")
    rule.onNodeWithText("2 pages", substring = true).assertExists()

    rule.onNodeWithText("Electric bill").performClick()
    waitForText("Share PDF")
    rule.onNodeWithText("Add pages").assertExists()

    rule.onNodeWithText("Share PDF").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    val chooser = shadow.nextStartedActivity
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
    assertEquals(Intent.ACTION_SEND, send.action)
    assertEquals("application/pdf", send.type)
    @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
    assertEquals("content", uri.scheme)
    assertEquals("app.plainscan.files", uri.authority)
    assertTrue(uri.toString(), uri.path!!.endsWith("/Electric bill.pdf"))
    assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    // The shared file is a real PDF the receiving app can read.
    val bytes = rule.activity.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    assertTrue(String(bytes, 0, 8, Charsets.US_ASCII).startsWith("%PDF-1.4"))
  }

  @Test
  fun shareFromTheListInOneTap() {
    addDocument("Receipt")
    waitForText("Receipt")
    rule.onNodeWithContentDescription("Share PDF").performClick()
    val shadow = shadowOf(rule.activity)
    rule.waitUntil(5_000) { shadow.peekNextStartedActivity() != null }
    assertEquals(Intent.ACTION_CHOOSER, shadow.nextStartedActivity.action)
  }

  @Test
  fun searchFindsTextInsideScans() {
    val id = addDocument("Scan Dec 15")
    addDocument("Passport copy")
    runBlocking {
      val doc = container.store.get(id)!!
      container.store.setPageText(id, mapOf(doc.pages[0] to "Invoice number 4471, amount due 84.20"))
    }
    waitForText("Passport copy")
    rule.onNodeWithContentDescription("Search").performClick()
    rule.onNodeWithText("Search names and text").performTextInput("invoice")
    waitForText("Invoice number 4471, amount due 84.20")
    rule.onNodeWithText("Scan Dec 15").assertExists()
    rule.onNodeWithText("Passport copy").assertDoesNotExist()
  }

  // Renaming is covered by DocumentStoreTest: Robolectric never settles while the rename
  // dialog's text field has focus, so the dialog itself is not driven here.
  @Test
  fun deleteFromTheDocumentScreen() {
    val id = addDocument("Lease")
    waitForText("Lease")
    rule.onNodeWithText("Lease").performClick()
    waitForText("Share PDF")

    rule.onNodeWithContentDescription("More options").performClick()
    rule.onNodeWithText("Delete").performClick() // menu item
    waitForText("Delete this document?")
    rule.onNodeWithText("Delete").performClick() // confirm
    rule.waitUntil(5_000) { container.store.get(id) == null }
    waitForText("No scans yet")
  }

  @Test
  fun survivesRecreationOnTheDocumentScreen() {
    addDocument("Tax form", pages = 3)
    waitForText("Tax form")
    rule.onNodeWithText("Tax form").performClick()
    waitForText("Share PDF")
    rule.activityRule.scenario.recreate()
    waitForText("Share PDF")
    rule.onNodeWithText("3 pages", substring = true).assertExists()
  }

  @Test
  fun scannerErrorIsShownInsteadOfCrashing() {
    // Robolectric has no Google Play services, so the scanner can't open: the user gets a message.
    waitForText("No scans yet")
    scanButton().performClick()
    waitForText("The scanner couldn’t start. It needs an up-to-date Google Play services.")
  }

  @Test
  fun settingsArePersisted() {
    waitForText("No scans yet")
    rule.onNodeWithContentDescription("Settings").performClick()
    waitForText("Page size")
    rule.onNodeWithText("Letter").performClick()
    rule.onNodeWithText("Share right after scanning").performClick()
    val saved = app.plainscan.data.AppSettings(rule.activity).current
    assertEquals(app.plainscan.pdf.PaperSize.LETTER, saved.paperSize)
    assertTrue(saved.shareAfterScan)
    assertNotNull(saved)
  }
}
