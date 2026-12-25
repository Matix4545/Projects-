package app.plainscan.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.max

/** Small helpers for decoding page images without running out of memory. */
object Images {
  /** Decodes [file], encrypted or not, so that its longest side is at most about [maxSide] pixels. */
  fun decodeSampled(file: File, maxSide: Int): Bitmap? {
    if (Vault.isSealed(file)) return decodeSampled(Vault.read(file), maxSide)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
    return BitmapFactory.decodeFile(file.path, options)
  }

  fun decodeSampled(bytes: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
  }

  /** The photo in [bytes] turned upright, whichever way the camera was held. */
  fun decodeUpright(bytes: ByteArray, maxSide: Int): Bitmap? {
    val orientation =
      runCatching { ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        .getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    return decodeSampled(bytes, maxSide)?.let { normalize(it, maxSide, orientation) }
  }

  /** Largest power of two that keeps the image at or above [maxSide] on its long side. */
  fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
    var sample = 1
    while (max(width, height) / (sample * 2) >= maxSide) sample *= 2
    return sample
  }

  /** Scales [bitmap] down so its long side is at most [maxSide], and applies an EXIF orientation. */
  fun normalize(bitmap: Bitmap, maxSide: Int, exifOrientation: Int = ExifInterface.ORIENTATION_NORMAL): Bitmap {
    val matrix = Matrix()
    val longSide = max(bitmap.width, bitmap.height)
    if (longSide > maxSide) {
      val s = maxSide.toFloat() / longSide
      matrix.postScale(s, s)
    }
    when (exifOrientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.postRotate(90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.postRotate(270f)
        matrix.postScale(-1f, 1f)
      }
    }
    if (matrix.isIdentity) return bitmap
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
  }

  /**
   * [bitmap] at [width] × [height], halving it on the way so that fine print turns to grey
   * instead of to speckle. Returns [bitmap] itself when it is that size already.
   */
  fun shrink(bitmap: Bitmap, width: Int, height: Int): Bitmap {
    var current = bitmap
    while (current.width != width || current.height != height) {
      val next = Bitmap.createScaledBitmap(current, max(width, current.width / 2), max(height, current.height / 2), true)
      if (current !== bitmap) current.recycle()
      current = next
    }
    return current
  }

  fun rotate(bitmap: Bitmap, degrees: Float): Bitmap {
    val matrix = Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
  }
}
