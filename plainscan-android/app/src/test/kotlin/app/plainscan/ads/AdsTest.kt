package app.plainscan.ads

import android.app.Activity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.FakeAds
import app.plainscan.FakeProStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

/** When an ad may be shown, and above all when it may not. */
@RunWith(AndroidJUnit4::class)
class AdsTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val activity = Robolectric.buildActivity(Activity::class.java).get()
  private val source = FakeAds().apply { included = true }
  private val pro = FakeProStore()
  private var time = 1_800_000_000_000L
  private var ads = Ads(context, source, pro) { time }

  private fun sendAndLeave() {
    ads.documentSent(activity)
    ads.documentLeft(activity)
  }

  private fun asked() = source.asked.toList().also { source.asked.clear() }

  @Test
  fun theCardWaitsForTheThirdDocument() {
    ads.homeShown(activity, documents = 0)
    ads.homeShown(activity, documents = 2)
    assertEquals(emptyList<String>(), asked())
    ads.homeShown(activity, documents = 3)
    assertEquals(listOf("card"), asked())
  }

  @Test
  fun withProNothingIsAskedFor() {
    pro.active = true
    ads.homeShown(activity, documents = 9)
    repeat(5) { sendAndLeave() }
    assertEquals(listOf("clear"), asked())
  }

  @Test
  fun theFirstTwoPdfsGoOutWithoutAFullScreenAd() {
    source.loaded = true
    repeat(2) { sendAndLeave() }
    assertEquals(emptyList<String>(), asked())
    sendAndLeave()
    assertEquals(listOf("load", "show"), asked())
  }

  @Test
  fun onlyOneFullScreenAdADay() {
    source.loaded = true
    repeat(3) { sendAndLeave() }
    asked()
    repeat(4) { sendAndLeave() }
    time += 23 * 3_600_000L
    // Closing the app doesn't forget it.
    ads = Ads(context, source, pro) { time }
    sendAndLeave()
    assertEquals(emptyList<String>(), asked())
    time += 3_600_000L
    sendAndLeave()
    assertEquals(listOf("load", "show"), asked())
  }

  @Test
  fun anAdThatDidNotArriveDoesNotCountAsTheOneOfTheDay() {
    repeat(3) { sendAndLeave() }
    asked()
    sendAndLeave()
    assertEquals(listOf("load", "show"), asked())
  }

  @Test
  fun lookingAtDocumentsNeverBringsOne() {
    source.loaded = true
    repeat(2) { sendAndLeave() }
    repeat(5) { ads.documentLeft(activity) }
    assertEquals(emptyList<String>(), asked())
    // Sent once, left twice: only the first time comes after sending.
    ads.documentSent(activity)
    ads.documentLeft(activity)
    ads.documentLeft(activity)
    assertEquals(listOf("load", "show"), asked())
  }

  @Test
  fun aClockSetBackDoesNotBlockItForYears() {
    source.loaded = true
    repeat(3) { sendAndLeave() }
    asked()
    time -= 400 * 24 * 3_600_000L
    sendAndLeave()
    assertEquals(listOf("load", "show"), asked())
  }
}
