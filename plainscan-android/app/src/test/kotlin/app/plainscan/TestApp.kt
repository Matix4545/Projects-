package app.plainscan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import app.plainscan.ads.AdSource
import app.plainscan.data.Vault
import app.plainscan.pro.ProStore
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.CoroutineScope

/**
 * The app as Robolectric runs it. Robolectric's native graphics set themselves up lazily, the
 * first time an image is drawn, decoded or encoded, and doing that first on a background thread
 * (a thumbnail being decoded, say) can abort the test process. Using each of those paths here
 * sets everything up on the main thread before the app starts any background work.
 */
class TestApp : PlainScanApp() {
  val pro = FakeProStore()
  val ads = FakeAds()

  override fun createProStore(scope: CoroutineScope): ProStore = pro

  override fun adSource(): AdSource = ads

  override fun onCreate() {
    Vault.phone = FakePhoneKey()
    val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    bitmap.copyPixelsToBuffer(ByteBuffer.allocate(bitmap.byteCount))
    Canvas(bitmap).drawText("a", 1f, 6f, Paint())
    val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.recycle()
    Bitmap.createBitmap(bitmap, 0, 0, 8, 8, Matrix().apply { postRotate(90f) }, true).recycle()
    Bitmap.createScaledBitmap(bitmap, 4, 4, true).recycle()
    bitmap.recycle()
    super.onCreate()
  }
}
