package app.plainscan.pro

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.MainActivity
import app.plainscan.TestApp
import app.plainscan.data.AppLanguage
import app.plainscan.ui.common.formatDate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Someone who tries Pro is told before they are charged, and only if they will be. */
@RunWith(AndroidJUnit4::class)
class TrialTest {
  private val app: TestApp = ApplicationProvider.getApplicationContext()
  private var time = System.currentTimeMillis()
  private val start = time
  private val trial = Trial(app, app.pro) { time }
  private val yearly = ProPlan(ProPeriod.YEAR, "\$99.99", 99_990_000, "MXN", trialDays = 7)

  private val alarms
    get() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms

  private val notices: List<Notification>
    get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

  @Before
  fun subscribed() {
    app.container.settings.update { it.copy(language = AppLanguage.SPANISH) }
    app.pro.active = true
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
  }

  private fun remind() = runBlocking { trial.remind() }

  @Test
  fun theNoticeComesTwoDaysBeforeTheCharge() {
    trial.begin(yearly)
    val alarm = alarms.single()
    assertEquals(start + 5 * DAY, alarm.triggerAtMs)
    val receiver = shadowOf(alarm.operation).savedIntent
    assertEquals(TrialReceiver::class.java.name, receiver.component!!.className)
    assertEquals(Trial.ACTION_REMIND, receiver.action)

    time = start + 5 * DAY
    assertTrue(remind())
    val notice = notices.single()
    assertEquals("Tu prueba gratis termina el ${formatDate(start + 7 * DAY)}", notice.extras.getString(Notification.EXTRA_TITLE))
    assertTrue("\$99.99 al año" in notice.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    assertEquals(MainActivity.ACTION_PRO, shadowOf(notice.contentIntent).savedIntent.action)
    // Once.
    assertFalse(remind())
    assertEquals(1, notices.size)
  }

  @Test
  fun whoeverCancelledIsLeftAlone() {
    trial.begin(yearly)
    app.pro.state.update { it.copy(renews = false) }
    time = start + 5 * DAY
    assertFalse(remind())
    assertTrue(notices.isEmpty())
  }

  @Test
  fun withoutProOrPermissionThereIsNoNotice() {
    trial.begin(yearly)
    time = start + 5 * DAY
    shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    assertFalse(remind())
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    trial.begin(yearly)
    app.pro.active = false
    assertFalse(remind())
    assertTrue(notices.isEmpty())
  }

  @Test
  fun aPhoneThatWasOffGivesItWhenItIsBack() {
    trial.begin(yearly)
    time = start + 6 * DAY
    trial.schedule()
    assertEquals(time, alarms.last().triggerAtMs)
    assertTrue(remind())
    // And not at all when it is too late to do anything about it.
    trial.begin(yearly)
    time += 8 * DAY
    assertFalse(remind())
  }

  @Test
  fun aPlanWithoutATrialHasNothingToRemind() {
    trial.begin(yearly.copy(trialDays = 0))
    assertNull(trial.running)
    assertTrue(alarms.isEmpty())
    // Too short to be told in time.
    trial.begin(yearly.copy(trialDays = 2))
    assertNotNull(trial.running)
    assertTrue(alarms.isEmpty())
  }

  @Test
  fun itIsOverWhenItEnds() {
    trial.begin(yearly)
    assertEquals(RunningTrial(start + 7 * DAY, "\$99.99", ProPeriod.YEAR), trial.running)
    time = start + 7 * DAY
    assertNull(trial.running)
  }

  private companion object {
    const val DAY = 86_400_000L
  }
}
