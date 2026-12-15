package app.plainscan

import android.content.Context
import android.net.Uri
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Writes a JPEG like the scanner would hand back, and returns its file Uri. */
fun fakeScanPage(context: Context, label: String, width: Int = 600, height: Int = 800): Uri {
  val img = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
  val g = img.createGraphics()
  g.color = Color.WHITE
  g.fillRect(0, 0, width, height)
  g.color = Color.BLACK
  g.drawString(label, 20, 40)
  g.dispose()
  val dir = File(context.cacheDir, "fake-scanner").apply { mkdirs() }
  val file = File(dir, "$label-${System.nanoTime()}.jpg")
  check(ImageIO.write(img, "jpg", file))
  return Uri.fromFile(file)
}

/** A photo-like page (a gradient with grain) that JPEG can't squeeze much at high quality. */
fun noisyScanPage(context: Context, label: String, width: Int, height: Int): Uri {
  val random = java.util.Random(label.hashCode().toLong())
  val img = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
  for (y in 0 until height) {
    for (x in 0 until width) {
      val base = 120 + (x * 80 / width) + (y * 40 / height)
      fun grain() = (base + random.nextInt(90) - 45).coerceIn(0, 255)
      img.setRGB(x, y, (grain() shl 16) or (grain() shl 8) or grain())
    }
  }
  val dir = File(context.cacheDir, "fake-scanner").apply { mkdirs() }
  val file = File(dir, "$label-${System.nanoTime()}.jpg")
  val writer = ImageIO.getImageWritersByFormatName("jpg").next()
  val params = writer.defaultWriteParam.apply {
    compressionMode = javax.imageio.ImageWriteParam.MODE_EXPLICIT
    compressionQuality = 0.92f
  }
  ImageIO.createImageOutputStream(file).use { out ->
    writer.output = out
    writer.write(null, javax.imageio.IIOImage(img, null, null), params)
  }
  writer.dispose()
  return Uri.fromFile(file)
}
