package app.plainscan.pdf

/**
 * The few facts about a JPEG that a PDF needs to embed it as-is: pixel size and colour
 * components. Read from the frame header, without decoding the image.
 */
data class JpegInfo(val width: Int, val height: Int, val components: Int) {
  companion object {
    /** Returns null when [bytes] is not a baseline/progressive JPEG we can embed directly. */
    fun parse(bytes: ByteArray): JpegInfo? {
      if (bytes.size < 4 || u8(bytes, 0) != 0xFF || u8(bytes, 1) != 0xD8) return null
      var i = 2
      while (i + 3 < bytes.size) {
        if (u8(bytes, i) != 0xFF) return null
        var marker = u8(bytes, i + 1)
        // Fill bytes: any number of 0xFF may precede a marker.
        while (marker == 0xFF && i + 2 < bytes.size) {
          i++
          marker = u8(bytes, i + 1)
        }
        i += 2
        // Standalone markers carry no length.
        if (marker == 0x01 || marker in 0xD0..0xD7) continue
        if (marker == 0xD9 || marker == 0xDA) return null // end of image / start of scan
        if (i + 1 >= bytes.size) return null
        val length = (u8(bytes, i) shl 8) or u8(bytes, i + 1)
        if (length < 2) return null
        val isFrame = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
        if (isFrame) {
          if (i + 7 >= bytes.size) return null
          val height = (u8(bytes, i + 3) shl 8) or u8(bytes, i + 4)
          val width = (u8(bytes, i + 5) shl 8) or u8(bytes, i + 6)
          val components = u8(bytes, i + 7)
          // Only Huffman-coded baseline (C0), extended (C1) and progressive (C2) frames
          // are understood by every PDF reader.
          if (marker !in 0xC0..0xC2) return null
          if (width <= 0 || height <= 0) return null
          return JpegInfo(width, height, components)
        }
        i += length
      }
      return null
    }

    private fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xFF
  }
}
