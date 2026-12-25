package app.plainscan.ads

import android.content.Context

/** This copy of the app has ads; src/noAds has the other version. */
fun createAdSource(context: Context): AdSource = AdMobSource(context)
