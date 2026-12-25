package app.plainscan.ads

import android.content.Context

/** This copy of the app has no ads and no internet permission; src/ads has the other version. */
@Suppress("UNUSED_PARAMETER") fun createAdSource(context: Context): AdSource = NoAds
