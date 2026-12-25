package app.plainscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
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

/**
 * Where the sheet of [photoOfSheet] is in its photo, in pixels, clockwise from the top left: a
 * letter page seen by a phone's camera tilted 24° one way and 7° the other.
 */
val SHEET_CORNERS = floatArrayOf(333.8f, 421.8f, 965.7f, 431.6f, 990.2f, 1354.3f, 137f, 1266.4f)

/** A photo of a printed page lying askew on a dark table, 1200 × 1600. */
fun photoOfSheet(lines: Int = 16): Bitmap {
  val sheet = printedSheet(lines)
  val photo = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
  val random = java.util.Random(7)
  val table = IntArray(1200 * 1600) { val v = 62 + random.nextInt(9); android.graphics.Color.rgb(v + 18, v + 4, v - 8) }
  photo.setPixels(table, 0, 1200, 0, 0, 1200, 1600)
  val matrix = Matrix()
  val w = sheet.width.toFloat()
  val h = sheet.height.toFloat()
  matrix.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, SHEET_CORNERS, 0, 4)
  Canvas(photo).drawBitmap(sheet, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
  return photo
}

/** A letter page with a heading and some lines of print; [bend] says how far down each column is moved. */
fun printedSheet(lines: Int = 16, bend: (Float) -> Float = { 0f }): Bitmap {
  val sheet = Bitmap.createBitmap(850, 1100, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(sheet)
  canvas.drawColor(android.graphics.Color.rgb(236, 233, 226))
  val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(35, 35, 45) }
  // Words as bars: the same on any machine, whatever its fonts.
  val random = java.util.Random(3)
  for (line in 0 until lines) {
    var x = 80f
    var word = 0
    while (x < 740f - (line % 4) * 45) {
      val width = 34f + (line * 7 + word * 13) % 46
      var at = x
      while (at < x + width) {
        val y = 120f + line * 56f + bend(at / 850f)
        val stroke = 2f + random.nextInt(4)
        canvas.drawRect(at, y, at + stroke, y + 14f, paint)
        at += stroke + 2f + random.nextInt(4)
      }
      x += width + 16f
      word++
    }
  }
  return sheet
}

/** Saves [bitmap] where the scanner leaves its photos, and returns its Uri. */
fun savedPhoto(context: Context, bitmap: Bitmap): Uri {
  val file = File(File(context.cacheDir, "fake-scanner").apply { mkdirs() }, "photo-${System.nanoTime()}.jpg")
  file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
  return Uri.fromFile(file)
}
