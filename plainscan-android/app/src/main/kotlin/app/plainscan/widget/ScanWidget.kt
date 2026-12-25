package app.plainscan.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.FontRes
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import app.plainscan.AppContainer
import app.plainscan.MainActivity
import app.plainscan.R
import app.plainscan.container
import app.plainscan.expense.Expense
import app.plainscan.expense.Month
import app.plainscan.expense.today
import app.plainscan.expense.total
import app.plainscan.ui.common.localMoney
import app.plainscan.ui.common.monthName
import app.plainscan.ui.theme.Tint
import kotlin.math.ceil
import kotlin.math.min
import kotlinx.coroutines.launch

/**
 * EscaneaYA on the phone's home screen: a button to scan and, for whoever keeps their expenses
 * here, what they have spent this month. Drawn with the app's own typeface and colours.
 */
class ScanWidget : AppWidgetProvider() {
  override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = draw(context, ids)

  override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = draw(context, intArrayOf(id))

  private fun draw(context: Context, ids: IntArray) {
    val container = context.container
    // Null when it isn't Android who calls. Without it, the app could be stopped halfway.
    val broadcast: PendingResult? = goAsync()
    container.appScope.launch {
      try {
        draw(context.applicationContext, ids, container.expenses.all())
      } finally {
        broadcast?.finish()
      }
    }
  }

  companion object {
    /** Redraws the ones on the home screen, if any, with [expenses] as they are now. */
    fun refresh(context: Context, expenses: List<Expense>) {
      val manager = AppWidgetManager.getInstance(context) ?: return
      draw(context, manager.getAppWidgetIds(ComponentName(context, ScanWidget::class.java)), expenses)
    }

    /** Whether the phone can put it on the home screen when the app asks. */
    fun canBeOffered(context: Context): Boolean =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true

    /** Asks the phone to put one on the home screen; Android has the person confirm it. */
    fun offer(context: Context): Boolean =
      canBeOffered(context) &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, ScanWidget::class.java), null, null)

    private fun draw(context: Context, ids: IntArray, expenses: List<Expense>) {
      if (ids.isEmpty()) return
      val manager = AppWidgetManager.getInstance(context)
      val container = context.container
      val face = WidgetFace.of(container, expenses, container.localized(context))
      for (id in ids) manager.updateAppWidget(id, views(context, face, manager.getAppWidgetOptions(id)))
    }

    @VisibleForTesting
    internal fun views(context: Context, face: WidgetFace, options: Bundle?): RemoteViews {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // Android picks the largest that fits, also while the person changes its size.
        return RemoteViews(WidgetSize.entries.associate { SizeF(it.width, it.height) to views(context, face, it) })
      }
      val width = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
      val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
      return views(context, face, WidgetSize.of(width, height))
    }

    @VisibleForTesting
    internal fun views(context: Context, face: WidgetFace, size: WidgetSize): RemoteViews {
      val views = RemoteViews(context.packageName, size.layout)
      views.setImageViewBitmap(R.id.widget_scan_label, words(context, face.scan, R.font.archivo_display, if (size == WidgetSize.ROW) 17f else 19f, Tint.Ink))
      views.setContentDescription(R.id.widget_scan, face.scan)
      views.setOnClickPendingIntent(R.id.widget_scan, open(context, MainActivity.ACTION_SCAN))
      if (size == WidgetSize.BUTTON) return views

      val amount = face.amount
      if (amount != null) {
        views.setImageViewBitmap(R.id.widget_title, words(context, face.title, R.font.archivo_medium, 13f, Tint.OnInkSoft))
        views.setImageViewBitmap(R.id.widget_amount, words(context, amount, R.font.archivo_display, 25f, Tint.OnInk))
        views.setContentDescription(R.id.widget_told, "${face.title}: $amount")
      } else {
        views.setImageViewBitmap(R.id.widget_title, words(context, face.title, R.font.archivo_display, 17f, Tint.OnInk, size.wrap, size.lines))
        views.setContentDescription(R.id.widget_told, face.title)
      }
      views.setViewVisibility(R.id.widget_amount, if (amount != null) View.VISIBLE else View.GONE)
      views.setOnClickPendingIntent(R.id.widget_told, open(context, if (amount != null) MainActivity.ACTION_EXPENSES else Intent.ACTION_MAIN))
      return views
    }

    private fun open(context: Context, action: String): PendingIntent {
      // Over the screen that is open, if there is one, instead of a second copy of the app.
      val intent = Intent(context, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
      return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /**
     * [text] drawn in one of the app's fonts, [size] sp tall or, if it takes that to fit, less: at
     * most [lines] lines no longer than [wrap] dp.
     */
    private fun words(context: Context, text: String, @FontRes font: Int, size: Float, color: Color, wrap: Float? = null, lines: Int = 1): Bitmap {
      val metrics = context.resources.displayMetrics
      val paint =
        TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG).apply {
          typeface = ResourcesCompat.getFont(context, font)
          // A home screen has only so much room: past a point, larger letters would be cut off.
          textSize = min(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, metrics), size * metrics.density * 1.3f)
          fontFeatureSettings = "tnum"
          this.color = color.toArgb()
        }
      fun lay(): StaticLayout {
        val oneLine = ceil(paint.measureText(text)).toInt().coerceAtLeast(1)
        val most = if (wrap == null) oneLine else min(oneLine, (wrap * metrics.density).toInt())
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, most).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
      }
      var layout = lay()
      val smallest = paint.textSize * 0.6f
      while (layout.lineCount > lines && paint.textSize > smallest) {
        paint.textSize *= 0.95f
        layout = lay()
      }
      val width = (0 until layout.lineCount).maxOf { ceil(layout.getLineWidth(it)).toInt() }.coerceIn(1, layout.width)
      return createBitmap(width, layout.height).also { bitmap ->
        bitmap.density = metrics.densityDpi
        Canvas(bitmap).withTranslation { layout.draw(this) }
      }
    }
  }
}

/**
 * The shapes it takes, by the least room each needs in dp. A question goes in at most [lines] lines
 * of [wrap] dp.
 */
internal enum class WidgetSize(val width: Float, val height: Float, val layout: Int, val wrap: Float = 0f, val lines: Int = 0) {
  BUTTON(110f, 40f, R.layout.widget_button),
  ROW(230f, 56f, R.layout.widget_row, wrap = 160f, lines = 2),
  TALL(140f, 130f, R.layout.widget_tall, wrap = 108f, lines = 2),
  LARGE(230f, 130f, R.layout.widget_tall, wrap = 174f, lines = 2);

  companion object {
    /** For a widget of [width] by [height] dp; both are 0 where the home screen doesn't say. */
    fun of(width: Int, height: Int): WidgetSize =
      when {
        width == 0 || height == 0 -> ROW
        else -> entries.filter { it.width <= width && it.height <= height }.maxByOrNull { it.width * it.height } ?: BUTTON
      }
  }
}

/** What it says: [amount] under [title], or only [title] when there is no amount to give. */
internal data class WidgetFace(val title: String, val amount: String?, val scan: String) {
  companion object {
    /**
     * What has been spent this month, for someone who writes it down. With the app locked the
     * amount isn't shown: anyone holding the phone would see it.
     */
    fun of(container: AppContainer, expenses: List<Expense>, context: Context): WidgetFace {
      val scan = context.getString(R.string.scan)
      if (expenses.isEmpty() || container.settings.current.lock || !container.pro.state.value.active) {
        return WidgetFace(context.getString(R.string.home_question), null, scan)
      }
      val month = today().let { Month(it.year, it.month) }
      return WidgetFace(context.getString(R.string.widget_spent, monthName(month)), localMoney(expenses.filter { it.month == month }.total()), scan)
    }
  }
}
