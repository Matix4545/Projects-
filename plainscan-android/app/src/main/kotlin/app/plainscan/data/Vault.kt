package app.plainscan.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.annotation.VisibleForTesting
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** What was sealed can't be opened here: it was sealed on another phone, or this one lost its key. */
class LostKeyException(cause: Throwable? = null) : IOException("Can't open what was sealed", cause)

/** Seals small secrets so that only this phone can open them again. */
interface PhoneKey {
  fun wrap(secret: ByteArray): ByteArray

  fun unwrap(wrapped: ByteArray): ByteArray
}

/**
 * Encrypts the files of protected documents (AES-256-GCM). Each document has a key of its own, in
 * its folder, sealed with one that Android keeps where not even the app can take it out.
 *
 * A folder with a key gets everything written to it encrypted, and every file says by its first
 * bytes whether it is: one that was left halfway between the two states can always be read.
 *
 * The phone's key isn't tied to the fingerprint on purpose. Android would destroy it when the
 * person changes their fingerprints or PIN, and the documents with it. Asking who is there is up
 * to the screens ([app.plainscan.AppLock]).
 */
object Vault {
  /** The document's key, in its folder. */
  const val KEY = "key"

  @VisibleForTesting @Volatile var phone: PhoneKey = AndroidPhoneKey()

  private val MAGIC = "EYA1".toByteArray()
  private const val IV = 12
  private const val TAG_BITS = 128
  private val random = SecureRandom()

  /** The keys of the documents in use, by folder: asking Android for one takes a moment. */
  private val keys = ConcurrentHashMap<String, SecretKey>()

  fun hasKey(folder: File): Boolean = File(folder, KEY).exists()

  /** Whether what is in [folder] can be read on this phone. */
  fun canOpen(folder: File): Boolean = !hasKey(folder) || runCatching { key(folder) }.isSuccess

  /** Everything written to [folder] from now on is encrypted. */
  fun makeKey(folder: File) {
    val secret = ByteArray(32).also(random::nextBytes)
    val part = File(folder, "$KEY.tmp")
    part.writeBytes(phone.wrap(secret))
    // Read back before anything depends on it: some phones have trouble with their keys.
    if (!phone.unwrap(part.readBytes()).contentEquals(secret)) throw LostKeyException()
    if (!part.renameTo(File(folder, KEY))) throw IOException("Couldn't keep the key")
    forget(folder)
  }

  /** Lets go of the key of [folder] in memory. */
  fun forget(folder: File) {
    keys.remove(folder.path)
  }

  private fun key(folder: File): SecretKey =
    keys[folder.path]
      ?: try {
        SecretKeySpec(phone.unwrap(File(folder, KEY).readBytes()), "AES").also { keys[folder.path] = it }
      } catch (e: Exception) {
        // Android's key store fails in its own ways, not all of them checked exceptions.
        throw LostKeyException(e)
      }

  fun isSealed(file: File): Boolean = file.exists() && file.inputStream().use { input -> MAGIC.all { input.read() == it.toInt() } }

  private fun isSealed(bytes: ByteArray) = bytes.size > MAGIC.size + IV && MAGIC.indices.all { bytes[it] == MAGIC[it] }

  /** What [file] says, whether it is encrypted or not. */
  fun read(file: File): ByteArray {
    val bytes = file.readBytes()
    if (!isSealed(bytes)) return bytes
    return try {
      open(file.parentFile!!, bytes)
    } catch (e: LostKeyException) {
      // Its protection may have been taken off between one line and the other.
      file.readBytes().takeUnless(::isSealed) ?: throw e
    }
  }

  /** Writes [file], encrypted if its folder has a key. */
  fun write(file: File, bytes: ByteArray) = alone { file.writeBytes(if (hasKey(file.parentFile!!)) seal(file.parentFile!!, bytes) else bytes) }

  fun write(file: File, block: (OutputStream) -> Unit) = alone {
    if (hasKey(file.parentFile!!)) write(file, ByteArrayOutputStream().also(block).toByteArray()) else file.outputStream().use(block)
  }

  /** Runs [block] with nothing being written meanwhile: a page that lands while its folder changes sides could miss the change. */
  fun <T> alone(block: () -> T): T = synchronized(keys, block)

  fun seal(folder: File, bytes: ByteArray): ByteArray {
    val iv = ByteArray(IV).also(random::nextBytes)
    val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key(folder), GCMParameterSpec(TAG_BITS, iv)) }
    return MAGIC + iv + cipher.doFinal(bytes)
  }

  fun open(folder: File, sealed: ByteArray): ByteArray {
    val key = key(folder)
    try {
      val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, MAGIC.size, IV)) }
      return cipher.doFinal(sealed, MAGIC.size + IV, sealed.size - MAGIC.size - IV)
    } catch (e: Exception) {
      throw LostKeyException(e)
    }
  }

  /** Encrypts [file] where it is. The one that can be read goes only once the other is known to open. */
  fun sealInPlace(file: File) {
    if (isSealed(file)) return
    val plain = file.readBytes()
    replace(file, seal(file.parentFile!!, plain)) { written -> open(file.parentFile!!, written).contentEquals(plain) }
  }

  /** The way back from [sealInPlace]. */
  fun unsealInPlace(file: File) {
    if (!isSealed(file)) return
    val plain = read(file)
    replace(file, plain) { written -> written.contentEquals(plain) }
  }

  private fun replace(file: File, bytes: ByteArray, good: (ByteArray) -> Boolean) {
    val part = File(file.path + PART)
    try {
      part.outputStream().use {
        it.write(bytes)
        it.fd.sync()
      }
      if (!good(part.readBytes()) || !part.renameTo(file)) throw IOException("Couldn't replace ${file.name}")
    } finally {
      part.delete()
    }
  }

  /** How a file that isn't whole yet ends. */
  const val PART = ".tmp"
  private const val CIPHER = "AES/GCM/NoPadding"
}

/** The key in Android's own key store, kept by the phone's hardware where it has any for that. */
class AndroidPhoneKey : PhoneKey {
  private val store: KeyStore by lazy { KeyStore.getInstance(STORE).apply { load(null) } }

  /**
   * Seals with a key this phone has, or a new one. What comes out says which key it was: should
   * Android lose sight of one for a while, another is made beside it and never in its place.
   */
  @Synchronized
  override fun wrap(secret: ByteArray): ByteArray {
    val alias = store.aliases().asSequence().firstOrNull { it.startsWith(PREFIX) && runCatching { find(it) }.isSuccess } ?: create()
    val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, find(alias)) }
    val name = alias.toByteArray()
    return byteArrayOf(name.size.toByte()) + name + byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + cipher.doFinal(secret)
  }

  @Synchronized
  override fun unwrap(wrapped: ByteArray): ByteArray {
    val name = wrapped.copyOfRange(1, 1 + wrapped[0])
    val iv = 1 + name.size + 1
    val body = iv + wrapped[iv - 1]
    val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, find(name.decodeToString()), GCMParameterSpec(128, wrapped, iv, body - iv)) }
    return cipher.doFinal(wrapped, body, wrapped.size - body)
  }

  private fun find(alias: String): SecretKey = store.getKey(alias, null) as? SecretKey ?: throw LostKeyException()

  private fun create(): String {
    val alias = PREFIX + UUID.randomUUID()
    val spec =
      KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    return alias
  }

  private companion object {
    const val STORE = "AndroidKeyStore"
    const val PREFIX = "documents-"
    const val CIPHER = "AES/GCM/NoPadding"
  }
}
