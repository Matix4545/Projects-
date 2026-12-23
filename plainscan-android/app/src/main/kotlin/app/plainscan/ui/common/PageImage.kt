package app.plainscan.ui.common

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import app.plainscan.R
import app.plainscan.data.Images
import app.plainscan.data.Vault
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decoded page images, sized for where they are shown. */
object PageImages {
  private val cache =
    object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
      override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

  private fun key(file: File, maxSide: Int) = "${file.path}@$maxSide"

  fun peek(file: File, maxSide: Int): ImageBitmap? = cache.get(key(file, maxSide))

  /** Drops the images of the pages in [folder]. */
  fun forget(folder: File) = cache.snapshot().keys.filter { it.startsWith(folder.path + "/") }.forEach(cache::remove)

  suspend fun load(file: File, maxSide: Int): ImageBitmap? {
    peek(file, maxSide)?.let { return it }
    val bitmap = withContext(Dispatchers.IO) { runCatching { Images.decodeSampled(file, maxSide) }.getOrNull() } ?: return null
    return bitmap.asImageBitmap().also { cache.put(key(file, maxSide), it) }
  }
}

/** Shows a page image, decoded in the background; a plain placeholder until then. */
@Composable
fun PageImage(
  file: File?,
  maxSide: Int,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  contentScale: ContentScale = ContentScale.Fit,
  alignment: Alignment = Alignment.Center,
) {
  val image by
    produceState(initialValue = file?.let { PageImages.peek(it, maxSide) }, file, maxSide) {
      if (value == null && file != null) value = PageImages.load(file, maxSide)
    }
  val bitmap = image
  if (bitmap != null) {
    Image(
      bitmap = bitmap,
      contentDescription = contentDescription,
      modifier = modifier,
      contentScale = contentScale,
      alignment = alignment,
    )
  } else {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest))
  }
}

/** Height ÷ width of the image in [file], read without decoding it. */
fun imageAspect(file: File): Float {
  val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  if (Vault.isSealed(file)) Vault.read(file).let { BitmapFactory.decodeByteArray(it, 0, it.size, options) } else BitmapFactory.decodeFile(file.path, options)
  return if (options.outWidth > 0 && options.outHeight > 0) options.outHeight.toFloat() / options.outWidth else 1.294f
}

/** What goes where the first page of a protected document would be seen. */
@Composable
fun ProtectedPicture(iconSize: Dp, modifier: Modifier = Modifier) {
  Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
    Icon(
      painterResource(R.drawable.ic_protect),
      contentDescription = stringResource(R.string.protected_mark),
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(iconSize),
    )
  }
}
