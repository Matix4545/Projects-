package app.plainscan.sign

import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.ui.sign.SignFrame
import app.plainscan.ui.sign.SignPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SignFrameTest {
  /** A signature three times wider than tall, on a letter page. */
  private val frame = SignFrame(ratio = 1 / 3f, pageAspect = 11 / 8.5f)

  private fun assertOnPage(box: RectF) =
    assertTrue(box.toString(), box.left >= -0.001f && box.top >= -0.001f && box.right <= 1.001f && box.bottom <= 1.001f)

  @Test
  fun sizesFromTinyToAlmostTheWholePage() {
    val place = SignPlacement()
    assertEquals(0.05f, frame.resize(place, 0f).width, 0.001f)
    assertEquals(0.96f, frame.resize(place, 1f).width, 0.001f)
    for (i in 0..10) {
      val sized = frame.resize(place, i / 10f)
      assertEquals(i / 10f, frame.sliderOf(sized), 0.001f)
      assertOnPage(frame.box(sized))
    }
    // Out of range, as the last tap on a button may be.
    assertEquals(0.05f, frame.resize(place, -0.05f).width, 0.001f)
  }

  @Test
  fun aTallSignatureStopsAtThePagesHeight() {
    val tall = SignFrame(ratio = 4f, pageAspect = 0.7f)
    val box = tall.box(tall.resize(SignPlacement(), 1f))
    assertEquals(0.96f, box.height(), 0.001f)
    assertOnPage(box)
  }

  @Test
  fun neverLeavesThePage() {
    for (x in listOf(-1f, 0f, 1f, 2f)) for (y in listOf(-1f, 0f, 1f, 2f)) assertOnPage(frame.box(frame.fit(SignPlacement(x, y, 0.4f))))
  }

  @Test
  fun theOppositeCornerStaysPutWhileOneIsPulled() {
    val from = SignPlacement(0.4f, 0.5f, 0.3f)
    val before = frame.box(from)
    // Along the diagonal, the corner goes where the finger does.
    val larger = frame.box(frame.pull(from, 0.1f, 0.1f * frame.ratio / frame.pageAspect))
    assertEquals(before.left, larger.left, 0.001f)
    assertEquals(before.top, larger.top, 0.001f)
    assertEquals(before.right + 0.1f, larger.right, 0.001f)
    assertEquals(before.width() / before.height(), larger.width() / larger.height(), 0.01f)

    val smaller = frame.box(frame.pull(from, -0.9f, -0.9f))
    assertEquals(0.05f, smaller.width(), 0.001f)
    assertEquals(before.left, smaller.left, 0.001f)

    val huge = frame.box(frame.pull(from, 3f, 3f))
    assertEquals(before.left, huge.left, 0.001f)
    assertEquals(before.top, huge.top, 0.001f)
    assertOnPage(huge)
  }
}
