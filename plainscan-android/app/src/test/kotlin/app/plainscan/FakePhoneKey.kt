package app.plainscan

import app.plainscan.data.PhoneKey
import java.io.IOException
import kotlin.experimental.xor

/** Stands in for Android's key store, which Robolectric doesn't have. Another [phone] can't open what this one sealed. */
class FakePhoneKey(private val phone: Byte = 7) : PhoneKey {
  /** Fails from here on, as a phone with a broken key store does. */
  var broken = false

  override fun wrap(secret: ByteArray): ByteArray = if (broken) throw IllegalStateException("No key store") else byteArrayOf(phone) + secret.map { it xor phone }

  override fun unwrap(wrapped: ByteArray): ByteArray =
    if (broken || wrapped[0] != phone) throw IOException("Another phone's") else ByteArray(wrapped.size - 1) { wrapped[it + 1] xor phone }
}
