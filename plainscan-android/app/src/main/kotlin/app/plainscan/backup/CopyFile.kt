package app.plainscan.backup

import app.plainscan.expense.Expense
import app.plainscan.expense.ExpenseStore
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONException
import org.json.JSONObject

/**
 * What a copy says about itself, at its start: when it was made, how big what is in it is, and
 * which documents it has, each with when it was last changed.
 */
class CopyContents(val createdAt: Long, val bytes: Long, val documents: Map<String, Long>) {
  fun toJson(): String =
    JSONObject()
      .put("app", APP)
      .put("v", 1)
      .put("createdAt", createdAt)
      .put("bytes", bytes)
      .put("documents", JSONObject().apply { documents.forEach { (id, updatedAt) -> put(id, updatedAt) } })
      .toString()

  companion object {
    private const val APP = "escaneaya"

    /** Null if [text] isn't what a copy starts with. */
    fun fromJson(text: String): CopyContents? =
      try {
        val json = JSONObject(text)
        val documents = json.getJSONObject("documents")
        if (json.getString("app") != APP) null
        else CopyContents(json.getLong("createdAt"), json.getLong("bytes"), documents.keys().asSequence().associateWith(documents::getLong))
      } catch (e: JSONException) {
        null
      }
  }
}

/**
 * The file a copy is: a zip, so that the pages can be taken out on a computer even without the
 * app. What it has inside comes first, then the expenses and signatures, then the documents one
 * by one, each closed by its `meta.json`; that way a copy that was cut short still gives back
 * every document that made it whole.
 */
internal object CopyFile {
  const val CONTENTS = "escaneaya.json"
  const val EXPENSES = "expenses.json"
  private const val SIGNATURES = "signatures/"
  private const val DOCUMENTS = "docs/"

  /** Letters, digits, dots and dashes, and never a way out of the folder. */
  private val SAFE = Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,120}")

  /** Pages are a few megabytes; anything like this isn't one. */
  private const val MAX_FILE = 200_000_000L

  fun isSafeName(name: String): Boolean = SAFE.matches(name)

  class Writer(out: OutputStream) : AutoCloseable {
    private val zip = ZipOutputStream(out.buffered(1 shl 16))

    fun contents(contents: CopyContents) = text(CONTENTS, contents.toJson())

    fun expenses(expenses: List<Expense>) = text(EXPENSES, ExpenseStore.toJson(expenses))

    fun signature(file: File) = file(SIGNATURES + file.name, file)

    fun document(id: String, name: String, file: File) = file("$DOCUMENTS$id/$name", file)

    private fun text(name: String, text: String) {
      zip.setLevel(Deflater.DEFAULT_COMPRESSION)
      zip.putNextEntry(ZipEntry(name))
      zip.write(text.toByteArray())
      zip.closeEntry()
    }

    private fun file(name: String, file: File) {
      // Pictures don't get any smaller: trying to would only take longer.
      zip.setLevel(if (file.extension == "json") Deflater.DEFAULT_COMPRESSION else Deflater.NO_COMPRESSION)
      zip.putNextEntry(ZipEntry(name))
      file.inputStream().use { it.copyTo(zip) }
      zip.closeEntry()
    }

    override fun close() = zip.close()
  }

  sealed interface Part {
    data object Expenses : Part

    data class Signature(val name: String) : Part

    data class Page(val document: String, val name: String) : Part
  }

  class Reader(input: InputStream) : AutoCloseable {
    private val zip = ZipInputStream(input.buffered(1 shl 16))

    /** What is in the copy, or null if this file isn't one. Has to be asked first. */
    fun contents(): CopyContents? =
      if (runCatching { zip.nextEntry }.getOrNull()?.name != CONTENTS) null else CopyContents.fromJson(text())

    /** The next thing in the copy; null at the end. Names that no copy would have are passed over. */
    fun next(): Part? {
      while (true) {
        val name = (zip.nextEntry ?: return null).name
        val inside = name.substringAfter('/')
        when {
          name == EXPENSES -> return Part.Expenses
          name.startsWith(SIGNATURES) && isSafeName(inside) -> return Part.Signature(inside)
          name.startsWith(DOCUMENTS) -> {
            val parts = inside.split('/')
            if (parts.size == 2 && parts.all(::isSafeName)) return Part.Page(parts[0], parts[1])
          }
        }
      }
    }

    /** What the current part says. */
    fun text(): String = zip.readBytes().decodeToString()

    /** Saves the current part as [file]. */
    fun saveTo(file: File) {
      file.outputStream().use { out ->
        val buffer = ByteArray(1 shl 16)
        var left = MAX_FILE
        while (true) {
          val n = zip.read(buffer)
          if (n < 0) break
          left -= n
          if (left < 0) throw IOException("${file.name} is too big")
          out.write(buffer, 0, n)
        }
      }
    }

    override fun close() = zip.close()
  }
}
