package app.plainscan.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** Hands documents to other apps. Every hand-off goes through Android's own share sheet. */
object Sharing {
  private fun uriFor(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.files", file)

  const val PDF = "application/pdf"
  const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

  const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

  /** WhatsApp, then WhatsApp Business. */
  private val WHATSAPP = listOf("com.whatsapp", "com.whatsapp.w4b")

  private fun sendIntent(context: Context, file: File, mime: String, title: String): Intent {
    val uri = uriFor(context, file)
    return Intent(Intent.ACTION_SEND).apply {
      type = mime
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_TITLE, title)
      clipData = ClipData.newRawUri(file.name, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  fun sharePdf(context: Context, pdf: File, title: String) = shareFile(context, pdf, PDF, title)

  fun shareFile(context: Context, file: File, mime: String, title: String) {
    context.startActivity(Intent.createChooser(sendIntent(context, file, mime, title), null))
  }

  /** The installed WhatsApp that can receive a PDF, or null if there is none. */
  fun whatsApp(context: Context): String? =
    WHATSAPP.firstOrNull { pkg ->
      Intent(Intent.ACTION_SEND).setType(PDF).setPackage(pkg).resolveActivity(context.packageManager) != null
    }

  /** Sends [file] straight to WhatsApp's chat picker; falls back to the share sheet. */
  fun sendToWhatsApp(context: Context, file: File, title: String, mime: String = PDF) {
    val pkg = whatsApp(context) ?: return shareFile(context, file, mime, title)
    try {
      context.startActivity(sendIntent(context, file, mime, title).setPackage(pkg))
    } catch (e: ActivityNotFoundException) {
      shareFile(context, file, mime, title)
    }
  }

  fun shareImages(context: Context, images: List<File>, title: String) {
    if (images.isEmpty()) return
    val uris = images.map { uriFor(context, it) }
    val send =
      if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
      } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)) }
      }
    send.apply {
      type = "image/jpeg"
      putExtra(Intent.EXTRA_TITLE, title)
      clipData = ClipData.newRawUri(title, uris[0]).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
  }

  fun shareText(context: Context, text: String, title: String) {
    val send =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_TITLE, title)
      }
    context.startActivity(Intent.createChooser(send, null))
  }

  fun copyText(context: Context, text: String, label: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
  }

  /** Opens Android's print dialog for [pdf]. Needs an Activity context. */
  fun print(context: Context, pdf: File, jobName: String, pageCount: Int) {
    val manager = context.getSystemService(PrintManager::class.java) ?: return
    val adapter =
      object : PrintDocumentAdapter() {
        override fun onLayout(
          oldAttributes: PrintAttributes?,
          newAttributes: PrintAttributes,
          cancellationSignal: CancellationSignal,
          callback: LayoutResultCallback,
          extras: Bundle?,
        ) {
          if (cancellationSignal.isCanceled) {
            callback.onLayoutCancelled()
            return
          }
          val info =
            PrintDocumentInfo.Builder(pdf.name)
              .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
              .setPageCount(pageCount)
              .build()
          callback.onLayoutFinished(info, oldAttributes != newAttributes)
        }

        override fun onWrite(
          pages: Array<out PageRange>,
          destination: ParcelFileDescriptor,
          cancellationSignal: CancellationSignal,
          callback: WriteResultCallback,
        ) {
          try {
            FileInputStream(pdf).use { input -> FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) } }
            if (cancellationSignal.isCanceled) callback.onWriteCancelled()
            else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
          } catch (e: Exception) {
            callback.onWriteFailed(e.message)
          }
        }
      }
    manager.print(jobName, adapter, null)
  }
}
