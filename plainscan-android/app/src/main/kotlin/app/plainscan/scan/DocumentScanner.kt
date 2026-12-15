package app.plainscan.scan

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.IntentSender
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import app.plainscan.R
import com.google.android.gms.common.ConnectionResult
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.documentscanner.GmsDocumentScanner
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Why the scanner couldn't open. [detail] is the technical reason, for the curious. */
data class ScannerProblem(val playServicesMissing: Boolean, val detail: String)

/**
 * Opens Google's document scanner: live edge detection, automatic capture, cropping,
 * filters and many pages in one go. It runs inside Google Play services, so the app needs no
 * camera or internet permission.
 *
 * Play services downloads the scanner the first time an app asks for it, and it can't open
 * until that's done. So [launch] first makes sure it's there, showing [preparing] progress
 * while Play services fetches it. If the scanner still can't start, [problem] says why and
 * the user can take a photo with the camera app or pick pictures instead.
 */
@Stable
class DocumentScannerLauncher internal constructor() {
  /** Non-null while Play services downloads the scanner: progress 0..1, or -1 when unknown. */
  var preparing by mutableStateOf<Float?>(null)
    internal set

  /** Set when the scanner couldn't start, until the user dismisses it. */
  var problem by mutableStateOf<ScannerProblem?>(null)
    internal set

  internal var onLaunch: () -> Unit = {}
  internal var onCancel: () -> Unit = {}
  internal var onTakePhoto: () -> Unit = {}
  internal var onPickPictures: () -> Unit = {}

  fun launch() = onLaunch()

  /** Stops waiting for the scanner download. */
  fun cancel() = onCancel()

  fun dismissProblem() {
    problem = null
  }

  /** Takes one photo with the phone's camera app, as a plain page (no edge detection). */
  fun takePhoto() {
    problem = null
    onTakePhoto()
  }

  /** Picks pictures from the phone, each becoming a page. */
  fun pickPictures() {
    problem = null
    onPickPictures()
  }
}

/**
 * Remembers a [DocumentScannerLauncher]. [onScanned] receives the pages (JPEG files) when the
 * user saves the scan, or the photo/pictures chosen instead. [pageLimit] 0 means no limit.
 * Show [ScannerDialogs] for the returned launcher somewhere in the same screen.
 */
@Composable
fun rememberDocumentScanner(galleryImport: Boolean, pageLimit: Int = 0, onScanned: (List<Uri>) -> Unit): DocumentScannerLauncher {
  val activity = LocalActivity.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val scanned by rememberUpdatedState(onScanned)
  val state = remember { DocumentScannerLauncher() }

  val scanLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
      if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
      val pages = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages.orEmpty().map { it.imageUri }
      if (pages.isNotEmpty()) scanned(pages)
    }

  // Fallbacks for when the scanner can't run on this phone.
  var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
  val camera =
    rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
      val file = photoPath?.let(::File)
      photoPath = null
      if (file == null) return@rememberLauncherForActivityResult
      if (taken && file.length() > 0) scanned(listOf(Uri.fromFile(file))) else file.delete()
    }
  val picker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
      if (uris.isNotEmpty()) scanned(uris)
    }

  var job by remember { mutableStateOf<Job?>(null) }
  state.onLaunch = launch@{
    if (job?.isActive == true) return@launch
    val host = activity
    if (host == null) {
      state.problem = ScannerProblem(playServicesMissing = false, detail = "No activity")
      return@launch
    }
    job =
      scope.launch {
        try {
          val scanner = GmsDocumentScanning.getClient(scannerOptions(galleryImport, pageLimit))
          val sender = startIntent(host, scanner) { state.preparing = it ?: -1f }
          state.preparing = null
          scanLauncher.launch(IntentSenderRequest.Builder(sender).build())
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          state.problem = problemFor(e)
        } finally {
          state.preparing = null
        }
      }
  }
  state.onCancel = {
    job?.cancel()
    state.preparing = null
  }
  state.onTakePhoto = {
    val dir = File(context.cacheDir, "capture").apply { mkdirs() }
    val file = File(dir, "photo-${UUID.randomUUID()}.jpg")
    photoPath = file.path
    try {
      camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
    } catch (e: ActivityNotFoundException) {
      photoPath = null
      Toast.makeText(context, R.string.no_camera_app, Toast.LENGTH_LONG).show()
    }
  }
  state.onPickPictures = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
  return state
}

private fun scannerOptions(galleryImport: Boolean, pageLimit: Int): GmsDocumentScannerOptions =
  GmsDocumentScannerOptions.Builder()
    .setGalleryImportAllowed(galleryImport)
    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
    .apply { if (pageLimit > 0) setPageLimit(pageLimit) }
    .build()

/** Thrown when Play services itself is missing, disabled or too old. */
private class PlayServicesUnavailable(val status: Int) : Exception("Google Play services status $status")

/**
 * Gets the scanner's start intent, first asking Play services to download the scanner if it
 * hasn't yet. The scanner refuses to open while its download is still settling in, so a
 * refusal right after a download is retried a few times.
 */
private suspend fun startIntent(activity: Activity, scanner: GmsDocumentScanner, onPreparing: (Float?) -> Unit): IntentSender {
  val status = PlayModules.playServicesStatus(activity)
  if (status != ConnectionResult.SUCCESS) throw PlayServicesUnavailable(status)

  var downloaded = false
  if (PlayModules.available(activity, scanner) == false) {
    onPreparing(null)
    downloaded = PlayModules.install(activity, scanner, onProgress = onPreparing)
  }
  var retries = 0
  while (true) {
    try {
      return scanner.getStartScanIntent(activity).await()
    } catch (e: MlKitException) {
      if (e.errorCode != MlKitException.UNAVAILABLE) throw e
      if (!downloaded) {
        // Play services didn't report the scanner as missing, but it isn't ready: fetch it now.
        onPreparing(null)
        downloaded = true
        if (!PlayModules.install(activity, scanner, onProgress = onPreparing)) throw e
      } else if (retries++ < RETRIES_AFTER_DOWNLOAD) {
        onPreparing(null)
        delay(RETRY_DELAY_MS)
      } else {
        throw e
      }
    }
  }
}

private fun problemFor(e: Exception): ScannerProblem {
  val detail =
    when (e) {
      is PlayServicesUnavailable -> "Google Play services: ${statusName(e.status)}"
      is MlKitException -> "${e.message} (code ${e.errorCode})"
      else -> "${e.javaClass.simpleName}: ${e.message}" + where(e)
    }
  return ScannerProblem(playServicesMissing = e is PlayServicesUnavailable, detail = detail)
}

/** Where an unexpected error happened, e.g. " (MlKitContext.get)", so a screenshot of it says enough. */
private fun where(e: Exception): String =
  e.stackTrace.firstOrNull()?.let { " (${it.className.substringAfterLast('.')}.${it.methodName})" }.orEmpty()

private fun statusName(status: Int): String =
  when (status) {
    ConnectionResult.SERVICE_MISSING -> "missing"
    ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED -> "needs an update"
    ConnectionResult.SERVICE_UPDATING -> "updating"
    ConnectionResult.SERVICE_DISABLED -> "disabled"
    ConnectionResult.SERVICE_INVALID -> "not genuine"
    else -> "status $status"
  }

private const val RETRIES_AFTER_DOWNLOAD = 5
private const val RETRY_DELAY_MS = 2_000L
