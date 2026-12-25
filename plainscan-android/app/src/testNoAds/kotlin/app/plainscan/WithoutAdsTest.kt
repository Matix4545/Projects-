package app.plainscan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.ads.NoAds
import app.plainscan.ads.createAdSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith

/** The version without ads keeps its promise: it can't use the internet. */
@RunWith(AndroidJUnit4::class)
class WithoutAdsTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Test
  fun hasNoAdsAndNoInternet() {
    assertFalse(BuildConfig.ADS)
    assertSame(NoAds, createAdSource(context))
    val asked = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
    assertFalse(Manifest.permission.INTERNET in asked)
    assertFalse(Manifest.permission.ACCESS_NETWORK_STATE in asked)
  }
}
