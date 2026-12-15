package app.plainscan.scan

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

/**
 * Remembers a function that opens Google's on-device document scanner: live edge
 * detection, automatic capture, cropping, filters and stain/finger removal. It runs inside
 * Google Play services, so the app itself needs no camera or internet permission.
 *
 * [onScanned] receives the page images (JPEG) when the user taps Save in the scanner.
 */
@Composable
fun rememberDocumentScanner(
  galleryImport: Boolean,
  onScanned: (List<Uri>) -> Unit,
  onError: (Throwable) -> Unit,
): () -> Unit {
  val activity = LocalActivity.current
  val scanned by rememberUpdatedState(onScanned)
  val failed by rememberUpdatedState(onError)
  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
      if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
      val pages = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages.orEmpty().map { it.imageUri }
      if (pages.isNotEmpty()) scanned(pages)
    }
  return remember(activity, galleryImport, launcher) {
    {
      val host = activity
      if (host == null) {
        failed(IllegalStateException("No activity"))
      } else {
        val options =
          GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(galleryImport)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        try {
          GmsDocumentScanning.getClient(options)
            .getStartScanIntent(host)
            .addOnSuccessListener { sender ->
              runCatching { launcher.launch(IntentSenderRequest.Builder(sender).build()) }.onFailure(failed)
            }
            .addOnFailureListener { failed(it) }
        } catch (e: Exception) {
          // Play services missing or too old on this phone.
          failed(e)
        }
      }
    }
  }
}
