package app.plainscan.scan

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Google's scanner and text recognition are parts of Google Play services that it downloads
 * the first time an app needs them. Play services does the download, not this app (which
 * has no internet permission). Until it's done, those features can't start.
 */
object PlayModules {
  /** Play services' status on this phone: [ConnectionResult.SUCCESS] when it's there and up to date. */
  fun playServicesStatus(context: Context): Int =
    runCatching { GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(context) }
      .getOrDefault(ConnectionResult.SERVICE_MISSING)

  /** Whether every one of [apis] is downloaded; null if Play services couldn't say. */
  suspend fun available(context: Context, vararg apis: OptionalModuleApi): Boolean? =
    withTimeoutOrNull(CHECK_TIMEOUT_MS) {
      runCatching { ModuleInstall.getClient(context).areModulesAvailable(*apis).await().areModulesAvailable() }.getOrNull()
    }

  /**
   * Asks Play services to download [apis] now and waits for it. [onProgress] gets 0..1 when
   * the size is known, or null. Returns true once they are installed, false if the download
   * failed, was cancelled or took longer than [timeoutMs].
   */
  suspend fun install(
    context: Context,
    vararg apis: OptionalModuleApi,
    timeoutMs: Long = INSTALL_TIMEOUT_MS,
    onProgress: (Float?) -> Unit = {},
  ): Boolean {
    val client = ModuleInstall.getClient(context)
    return withTimeoutOrNull(timeoutMs) {
      suspendCancellableCoroutine { cont ->
        val listener =
          object : InstallStatusListener {
            override fun onInstallStatusUpdated(update: ModuleInstallStatusUpdate) {
              update.progressInfo?.let { info ->
                val total = info.totalBytesToDownload
                onProgress(if (total > 0) (info.bytesDownloaded.toFloat() / total).coerceIn(0f, 1f) else null)
              }
              val done =
                when (update.installState) {
                  InstallState.STATE_COMPLETED -> true
                  InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> false
                  else -> return
                }
              client.unregisterListener(this)
              if (cont.isActive) cont.resume(done)
            }
          }
        cont.invokeOnCancellation { client.unregisterListener(listener) }
        val request = ModuleInstallRequest.Builder().apply { apis.forEach { addApi(it) } }.setListener(listener).build()
        client
          .installModules(request)
          .addOnSuccessListener { response ->
            if (response.areModulesAlreadyInstalled()) {
              client.unregisterListener(listener)
              if (cont.isActive) cont.resume(true)
            }
          }
          .addOnFailureListener {
            client.unregisterListener(listener)
            if (cont.isActive) cont.resume(false)
          }
      }
    } ?: false
  }

  /**
   * Starts downloading whatever is missing in the background, so it's ready by the time the
   * user taps Scan. Safe to call on every start; does nothing without Play services.
   */
  suspend fun prefetch(context: Context, vararg apis: OptionalModuleApi) {
    if (playServicesStatus(context) != ConnectionResult.SUCCESS) return
    if (available(context, *apis) != false) return
    runCatching {
      val request = ModuleInstallRequest.Builder().apply { apis.forEach { addApi(it) } }.build()
      ModuleInstall.getClient(context).installModules(request).await()
    }
  }

  private const val CHECK_TIMEOUT_MS = 10_000L
  private const val INSTALL_TIMEOUT_MS = 5 * 60_000L
}
