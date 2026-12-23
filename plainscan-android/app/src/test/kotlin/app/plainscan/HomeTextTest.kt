package app.plainscan

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the home page offers can be read whole, also by who needs big letters on a small phone. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(AndroidJUnit4::class)
class HomeTextTest {
  @get:Rule val flow = FlowRule(pro = false)

  private fun assertNothingIsCut() {
    flow.waitForText("Aún no hay escaneos")
    for (tag in listOf("id_card", "portal", "statement", "expense_control")) {
      val texts =
        flow.compose.onAllNodes(hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
          mutableListOf<TextLayoutResult>().also { node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }
        }
      assertTrue(tag, texts.isNotEmpty())
      for (text in texts) assertFalse("$tag: ${text.layoutInput.text}", text.multiParagraph.didExceedMaxLines)
    }
  }

  @Test @Config(qualifiers = "es-rMX-w360dp-h740dp-xhdpi", fontScale = 1.5f) fun withBigLetters() = assertNothingIsCut()

  @Test @Config(qualifiers = "es-rMX-w320dp-h640dp-xhdpi", fontScale = 1.3f) fun onASmallPhone() = assertNothingIsCut()
}
