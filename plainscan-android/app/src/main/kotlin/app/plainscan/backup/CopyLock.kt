package app.plainscan.backup

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor

/** The password isn't this copy's, or the file is damaged right from its start: they can't be told apart. */
class WrongPasswordException : IOException("Wrong password")

/**
 * A copy with a password: what a copy is, encrypted with a key made from the password. Nothing
 * outside says what is in it, and without the password nobody can open it, not even the app.
 *
 * It goes in pieces, each sealed with its place in line and whether it is the last (AES-256-GCM):
 * pieces can't be changed, moved or left out without it being noticed, a file cut short gives
 * back what came before the cut, and none of it has to fit in memory.
 */
internal object CopyLock {
  private val MAGIC = "EYACOPIA".toByteArray()
  private const val VERSION: Byte = 1
  private const val SALT = 16
  private const val PREFIX = 7
  private const val HEADER = 8 + 1 + 4 + SALT + PREFIX
  private const val PIECE = 1 shl 16
  private const val TAG = 16

  /** What OWASP asks for with this hash. A second or two on a phone; years for whoever tries passwords one by one. */
  private const val ROUNDS = 210_000

  /** Whether [input] is a copy with a password. Nothing is taken out of it. */
  fun isLocked(input: BufferedInputStream): Boolean {
    input.mark(MAGIC.size)
    val locked = MAGIC.all { input.read() == it.toInt() }
    input.reset()
    return locked
  }

  /** Whatever is written to the result ends up encrypted in [out]. It isn't whole until closed. */
  fun lock(out: OutputStream, password: String): OutputStream {
    val random = SecureRandom()
    val salt = ByteArray(SALT).also(random::nextBytes)
    val prefix = ByteArray(PREFIX).also(random::nextBytes)
    val header = ByteBuffer.allocate(HEADER).put(MAGIC).put(VERSION).putInt(ROUNDS).put(salt).put(prefix).array()
    val key = SecretKeySpec(stretch(password, salt, ROUNDS), "AES")
    out.write(header)
    return LockingStream(out, Pieces(key, prefix, header))
  }

  /** What is inside [input], which has to be a copy with a password. */
  fun unlock(input: InputStream, password: String): InputStream {
    val header = ByteArray(HEADER)
    try {
      DataInputStream(input).readFully(header)
    } catch (e: EOFException) {
      throw WrongPasswordException()
    }
    val said = ByteBuffer.wrap(header, MAGIC.size, HEADER - MAGIC.size)
    val version = said.get()
    val rounds = said.getInt()
    // The file comes from outside: it doesn't get to keep the phone busy for hours.
    if (version != VERSION || rounds !in 10_000..5_000_000) throw IOException("A copy from a newer app")
    val salt = ByteArray(SALT).also(said::get)
    val prefix = ByteArray(PREFIX).also(said::get)
    return UnlockingStream(PushbackInputStream(input.buffered(PIECE + TAG), 1), Pieces(SecretKeySpec(stretch(password, salt, rounds), "AES"), prefix, header))
      .also { it.first() }
  }

  /** Seals or opens one piece after another. */
  private class Pieces(private val key: SecretKeySpec, private val prefix: ByteArray, private val header: ByteArray) {
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private var count = 0

    fun next(mode: Int, bytes: ByteArray, length: Int, last: Boolean): ByteArray {
      if (count == Int.MAX_VALUE) throw IOException("Too big")
      val nonce = ByteBuffer.allocate(PREFIX + 5).put(prefix).putInt(count++).put(if (last) 1 else 0).array()
      cipher.init(mode, key, GCMParameterSpec(TAG * 8, nonce))
      cipher.updateAAD(header)
      return cipher.doFinal(bytes, 0, length)
    }
  }

  private class LockingStream(private val out: OutputStream, private val pieces: Pieces) : OutputStream() {
    private val piece = ByteArray(PIECE)
    private var filled = 0
    private var closed = false

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
      var from = off
      var left = len
      while (left > 0) {
        // A full piece waits for what comes next: the last one has to say that it is.
        if (filled == PIECE) put(last = false)
        val n = minOf(left, PIECE - filled)
        b.copyInto(piece, filled, from, from + n)
        filled += n
        from += n
        left -= n
      }
    }

    private fun put(last: Boolean) {
      out.write(pieces.next(Cipher.ENCRYPT_MODE, piece, filled, last))
      filled = 0
    }

    override fun flush() = out.flush()

    override fun close() {
      if (closed) return
      closed = true
      out.use { put(last = true) }
    }
  }

  private class UnlockingStream(private val input: PushbackInputStream, private val pieces: Pieces) : InputStream() {
    private val sealed = ByteArray(PIECE + TAG)
    private var piece = ByteArray(0)
    private var at = 0
    private var ended = false

    /** Opens the first piece, which tells whether the password is right. */
    fun first() {
      try {
        advance()
      } catch (e: GeneralSecurityException) {
        throw WrongPasswordException()
      }
    }

    private fun advance() {
      var n = 0
      while (n < sealed.size) {
        val read = input.read(sealed, n, sealed.size - n)
        if (read < 0) break
        n += read
      }
      val next = input.read()
      if (next >= 0) input.unread(next)
      ended = next < 0
      piece = pieces.next(Cipher.DECRYPT_MODE, sealed, n, last = ended)
      at = 0
    }

    override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
      if (len == 0) return 0
      while (at == piece.size) {
        if (ended) return -1
        try {
          advance()
        } catch (e: GeneralSecurityException) {
          throw IOException("The copy is damaged or cut short", e)
        }
      }
      val n = minOf(len, piece.size - at)
      piece.copyInto(b, off, at, at + n)
      at += n
      return n
    }

    override fun close() = input.close()
  }

  /**
   * PBKDF2 with HMAC-SHA512, 32 bytes. Written out because Android only has it from version 8 on.
   * Letters with accents are the same however the keyboard makes them.
   */
  internal fun stretch(password: String, salt: ByteArray, rounds: Int): ByteArray {
    // Java takes no empty key; to HMAC, one zero is the same as nothing.
    val secret = Normalizer.normalize(password, Normalizer.Form.NFC).toByteArray().takeIf { it.isNotEmpty() } ?: ByteArray(1)
    val mac = Mac.getInstance("HmacSHA512").apply { init(SecretKeySpec(secret, "HmacSHA512")) }
    mac.update(salt)
    val u = mac.doFinal(byteArrayOf(0, 0, 0, 1))
    val sum = u.copyOf()
    repeat(rounds - 1) {
      mac.update(u)
      mac.doFinal(u, 0)
      for (i in sum.indices) sum[i] = sum[i] xor u[i]
    }
    return sum.copyOf(32)
  }
}
