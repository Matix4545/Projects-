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
