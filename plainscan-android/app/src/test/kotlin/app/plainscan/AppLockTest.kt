package app.plainscan

import android.app.Activity
import android.app.KeyguardManager
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@Config(qualifiers = "w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class AppLockTest {
  @get:Rule val flow = FlowRule(pro = true)

  private val rule
    get() = flow.compose

  private fun phoneLock(on: Boolean) =
    shadowOf(flow.app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(on)

  private fun turnOn() {
    flow.waitForText("Aún no hay escaneos")
    rule.onNodeWithContentDescription("Ajustes").performClick()
    flow.waitForText("Candado")
    rule.onNodeWithText("Candado").performScrollTo().performClick()
  }

  @Test
  fun needsAPhoneWithALock() {
    phoneLock(false)
    turnOn()
    flow.waitForText("Primero ponle PIN", substring = true)
    assertFalse(flow.container.settings.current.lock)
  }

  @Test
  fun hidesEverythingAfterAWhileAway() {
    phoneLock(true)
    turnOn()
    rule.waitUntil(5_000) { flow.container.settings.current.lock }

    // Scanning and sharing leave the app for a moment: no need to unlock for that.
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    rule.waitForIdle()
    assertFalse(flow.container.lock.locked.value)

    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
    rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    flow.waitForText("EscaneaYA está cerrada")
    // What is underneath can't be read by a screen reader either.
    assertTrue(rule.onAllNodes(hasText("Candado")).fetchSemanticsNodes().isEmpty())

    // Android's own screen is asked for, and its answer opens the app.
    val asked = shadowOf(rule.activity).nextStartedActivityForResult
    rule.runOnUiThread { shadowOf(rule.activity).receiveResult(asked.intent, Activity.RESULT_CANCELED, null) }
    rule.waitForIdle()
    assertTrue(flow.container.lock.locked.value)
    rule.onNodeWithText("Abrir").performClick()
    val again = shadowOf(rule.activity).nextStartedActivityForResult
    assertEquals(asked.intent.action, again.intent.action)
    rule.runOnUiThread { shadowOf(rule.activity).receiveResult(again.intent, Activity.RESULT_OK, null) }
    flow.waitForText("Candado")
    assertFalse(flow.container.lock.locked.value)
  }
}
