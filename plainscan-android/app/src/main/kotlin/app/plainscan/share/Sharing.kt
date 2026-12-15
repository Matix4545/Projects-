package app.plainscan.share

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

  fun sharePdf(context: Context, pdf: File, title: String) {
    val uri = uriFor(context, pdf)
    val send =
      Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TITLE, title)
        clipData = ClipData.newRawUri(pdf.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(Intent.createChooser(send, null))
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
