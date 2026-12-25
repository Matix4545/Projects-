package app.plainscan

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import app.plainscan.data.AppLanguage
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Starts the real app for a test that walks through its screens, with settings that suit
 * Robolectric: the app in Spanish, whatever the machine speaks, and no text recognition, which
 * needs Google Play services.
 */
// The v2 rule (StandardTestDispatcher) never goes idle under Robolectric while a text field is
// focused; the v1 rule drives these flows reliably.
@Suppress("DEPRECATION")
class FlowRule(
  private val pro: Boolean,
  val compose: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity> = createAndroidComposeRule<MainActivity>(),
  private val prepare: (AppContainer) -> Unit = {},
) : TestRule {
  val app: TestApp
    get() = ApplicationProvider.getApplicationContext()

  val container: AppContainer
    get() = app.container

  val main: MainViewModel
    // The screen has already created it, so no factory is needed to fetch it.
    get() = ViewModelProvider(compose.activity)[MainViewModel::class.java]

  override fun apply(base: Statement, description: Description): Statement =
    RuleChain.outerRule(
        object : ExternalResource() {
          override fun before() {
            app.pro.active = pro
            container.settings.update { it.copy(recognizeText = false, language = AppLanguage.SPANISH, proOffered = true) }
            // FileProvider caches folder paths in a static map, but Robolectric gives every test
            // new folders. A real phone has one set of folders, so this only matters here.
            androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.let {
              (it.get(null) as MutableMap<*, *>).clear()
            }
            prepare(container)
          }
        }
      )
      .around(compose)
      .apply(base, description)

  fun addDocument(name: String, pages: Int = 1): String = runBlocking {
    container.store.create(List(pages) { fakeScanPage(app, "$name-$it") }, name).id
  }

  fun waitForText(text: String, substring: Boolean = false, millis: Long = 5_000) =
    compose.waitUntil(millis) { compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }

  fun waitForDescription(text: String) =
    compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty() }
}
