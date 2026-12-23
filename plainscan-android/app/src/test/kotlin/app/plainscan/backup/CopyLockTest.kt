package app.plainscan.backup

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Random
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CopyLockTest {
  private val password = "clave de prueba ñ 1"

  private fun bytes(size: Int) = ByteArray(size).also { Random(size.toLong()).nextBytes(it) }

  private fun lock(plain: ByteArray) = ByteArrayOutputStream().also { out -> CopyLock.lock(out, password).use { it.write(plain) } }.toByteArray()

  private fun unlock(sealed: ByteArray, password: String = this.password) = CopyLock.unlock(ByteArrayInputStream(sealed), password).use { it.readBytes() }

  @Test
  fun stretchesPasswordsLikeEveryoneElse() {
    val salt = bytes(16)
    for (rounds in listOf(1, 2, 1000)) {
      val spec = PBEKeySpec("contraseña".toCharArray(), salt, rounds, 256)
      val expected = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(spec).encoded
      assertArrayEquals(expected, CopyLock.stretch("contraseña", salt, rounds))
    }
    // An ñ typed as one letter or as n and a tilde is the same ñ.
    assertArrayEquals(CopyLock.stretch("ma\u00f1ana", salt, 2), CopyLock.stretch("man\u0303ana", salt, 2))
  }

  @Test
  fun whatGoesInComesOut() {
    val piece = 1 shl 16
    for (size in listOf(0, 1, piece - 1, piece, piece + 1, 3 * piece)) {
      val plain = bytes(size)
      val sealed = lock(plain)
      assertTrue(CopyLock.isLocked(BufferedInputStream(ByteArrayInputStream(sealed))))
      assertArrayEquals("$size bytes", plain, unlock(sealed))
      if (size > 100) assertFalse(String(sealed, Charsets.ISO_8859_1).contains(String(plain, 40, 40, Charsets.ISO_8859_1)))
    }
    assertFalse("The same thing twice doesn't look the same", lock(bytes(50)).contentEquals(lock(bytes(50))))
    assertFalse(CopyLock.isLocked(BufferedInputStream(ByteArrayInputStream("PK..".toByteArray()))))
  }

  @Test
  fun onlyThePasswordOpensIt() {
    val sealed = lock(bytes(500))
    assertThrows(WrongPasswordException::class.java) { unlock(sealed, "clave de prueba ñ 2") }
    assertThrows(WrongPasswordException::class.java) { unlock(sealed, "") }
    assertThrows(WrongPasswordException::class.java) { unlock(sealed.copyOf(20)) }
  }

  @Test
  fun anyChangeIsNoticed() {
    val piece = (1 shl 16) + 16
    val header = 36
    val plain = bytes(200_000)
    val sealed = lock(plain)
    fun damaged(bytes: ByteArray) = assertThrows(IOException::class.java) { unlock(bytes) }
    // Cut short, even right where a piece ends.
    damaged(sealed.copyOf(sealed.size - 1))
    damaged(sealed.copyOf(header + 2 * piece))
    // One bit, somewhere after the start.
    damaged(sealed.copyOf().also { it[header + piece + 1000] = (it[header + piece + 1000].toInt() xor 1).toByte() })
    // Two pieces the other way around.
    damaged(sealed.copyOfRange(0, header + piece) + sealed.copyOfRange(header + 2 * piece, header + 3 * piece) + sealed.copyOfRange(header + piece, header + 2 * piece) + sealed.copyOfRange(header + 3 * piece, sealed.size))
    // Something more at the end.
    damaged(sealed + 0)
    // What came before the cut is good.
    val before = ByteArray(1 shl 16)
    CopyLock.unlock(ByteArrayInputStream(sealed.copyOf(header + 2 * piece)), password).read(before)
    assertArrayEquals(plain.copyOf(1 shl 16), before)
  }

  @Test
  fun aFileCantKeepThePhoneBusy() {
    val sealed = lock(bytes(10))
    ByteBuffer.wrap(sealed).putInt(9, Int.MAX_VALUE)
    val started = System.currentTimeMillis()
    val error = assertThrows(IOException::class.java) { unlock(sealed) }
    assertFalse(error is WrongPasswordException)
    assertTrue(System.currentTimeMillis() - started < 1_000)
    assertEquals(1.toByte(), sealed[8])
  }
}
