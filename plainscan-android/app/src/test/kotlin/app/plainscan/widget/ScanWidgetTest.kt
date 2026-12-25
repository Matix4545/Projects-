package app.plainscan.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.MainActivity
import app.plainscan.R
import app.plainscan.TestApp
import app.plainscan.data.AppLanguage
import app.plainscan.expense.Expense
import app.plainscan.expense.ExpenseCategory
import app.plainscan.expense.Month
import app.plainscan.expense.today
import app.plainscan.statement.Day
import app.plainscan.ui.common.monthName
import java.io.File
import java.math.BigDecimal
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The widget on the phone's home screen. */
@Config(qualifiers = "es-rMX-w411dp-h891dp-xxhdpi")
@RunWith(AndroidJUnit4::class)
class ScanWidgetTest {
  private val app: TestApp = ApplicationProvider.getApplicationContext()
  private val container
    get() = app.container

  private val manager = AppWidgetManager.getInstance(app)

  @Before
  fun spanish() {
    app.pro.active = true
    container.settings.update { it.copy(language = AppLanguage.SPANISH, lock = false) }
  }

  private fun spend(total: String, day: Day = today()) = runBlocking {
    container.expenses.save(Expense(Expense.newId(), "Papelería", day, BigDecimal(total), ExpenseCategory.WORK, null, 1, 1))
  }

  private fun place(): Int = shadowOf(manager).createWidget(ScanWidget::class.java, R.layout.widget_row)

  /** What a screen reader says of the side that tells. */
  private fun told(id: Int): String? = shadowOf(manager).getViewFor(id)?.findViewById<View>(R.id.widget_told)?.contentDescription?.toString()

  /** It is drawn in the background. */
  private fun waitFor(id: Int, text: String) {
    val end = System.currentTimeMillis() + 10_000
    while (told(id) != text) {
      assertTrue("“${told(id)}” instead of “$text”", System.currentTimeMillis() < end)
      shadowOf(android.os.Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
  }

  private fun month() = monthName(Month(today().year, today().month))

  @Test
  @Config(sdk = [WHOLE])
  fun saysWhatWasSpentThisMonthAndKeepsUp() {
    spend("186.00")
    // Not this month's.
    spend("999.00", Day(2020, 1, 5))
    val id = place()
    waitFor(id, "Gastado en ${month()}: \$186.00")
    spend("14.50")
    waitFor(id, "Gastado en ${month()}: \$200.50")
  }

  @Test
  @Config(sdk = [WHOLE])
  fun hidesTheAmountBehindTheLock() {
    spend("186.00")
    val id = place()
    waitFor(id, "Gastado en ${month()}: \$186.00")
    container.settings.update { it.copy(lock = true) }
    waitFor(id, "¿Qué trámite traes hoy?")
  }

  @Test
  @Config(sdk = [WHOLE])
  fun withoutExpensesOrProItAsksInstead() {
    val id = place()
    waitFor(id, "¿Qué trámite traes hoy?")
    spend("186.00")
    waitFor(id, "Gastado en ${month()}: \$186.00")
    app.pro.active = false
    waitFor(id, "¿Qué trámite traes hoy?")
  }

  @Test
  @Config(sdk = [WHOLE])
  fun followsTheLanguageOfTheApp() {
    val id = place()
    waitFor(id, "¿Qué trámite traes hoy?")
    container.settings.update { it.copy(language = AppLanguage.ENGLISH) }
    waitFor(id, "What do you need to get done?")
  }

  @Test
  fun eachSideOpensItsOwn() {
    val face = WidgetFace("Gastado en diciembre", "\$186.00", "Escanear")
    val view = shown(face, WidgetSize.ROW)
    assertEquals(MainActivity.ACTION_SCAN, opened(view, R.id.widget_scan).action)
    assertEquals(MainActivity.ACTION_EXPENSES, opened(view, R.id.widget_told).action)
    assertEquals(Intent.ACTION_MAIN, opened(shown(face.copy(amount = null), WidgetSize.TALL), R.id.widget_told).action)
    assertEquals(MainActivity.ACTION_SCAN, opened(shown(face, WidgetSize.BUTTON), R.id.widget_scan).action)
  }

  private fun opened(view: View, id: Int): Intent {
    view.findViewById<View>(id).performClick()
    return requireNotNull(shadowOf(app).nextStartedActivity)
  }

  @Test
  fun takesTheShapeThatFits() {
    assertEquals(WidgetSize.BUTTON, WidgetSize.of(110, 70))
    assertEquals(WidgetSize.BUTTON, WidgetSize.of(80, 40))
    assertEquals(WidgetSize.ROW, WidgetSize.of(320, 90))
    assertEquals(WidgetSize.TALL, WidgetSize.of(160, 190))
    // One row of a home screen with tall cells.
    assertEquals(WidgetSize.LARGE, WidgetSize.of(297, 130))
    assertEquals(WidgetSize.ROW, WidgetSize.of(0, 0))
  }

  @Test
  fun theQuestionLeavesRoomAroundIt() {
    val density = app.resources.displayMetrics.density
    for (language in listOf(AppLanguage.SPANISH, AppLanguage.ENGLISH, AppLanguage.PORTUGUESE)) {
      container.settings.update { it.copy(language = language) }
      val ask = WidgetFace(container.localized(app).getString(R.string.home_question), null, "Scan")
      for ((size, width, height) in listOf(Triple(WidgetSize.LARGE, 297, 130), Triple(WidgetSize.TALL, 140, 130), Triple(WidgetSize.ROW, 320, 70))) {
        val picture = shown(ask, size, width, height).findViewById<ImageView>(R.id.widget_title)
        val around = (picture.parent as View).height - picture.height
        assertTrue("$language $size: $around", around >= 12 * density)
      }
    }
  }

  @Test
  fun theLongestAmountFitsWithoutBeingCut() {
    val row = shown(WidgetFace("Gastado en septiembre", "\$1,234,567.89", "Escanear"), WidgetSize.ROW, 250, 74)
    for (id in listOf(R.id.widget_title, R.id.widget_amount)) {
      val picture = row.findViewById<ImageView>(id)
      val whole = picture.drawable.toBitmap()
      assertTrue(picture.width > 0 && picture.right <= (picture.parent as View).width)
      // Smaller, but all of it, in proportion.
      assertEquals(whole.width.toFloat() / whole.height, picture.width.toFloat() / picture.height, 0.05f * whole.width / whole.height)
    }
  }

  private fun shown(face: WidgetFace, size: WidgetSize, width: Int = 340, height: Int = 78, context: Context = app): View {
    val parent = FrameLayout(app)
    val view = ScanWidget.views(context, face, size).apply(context, parent)
    parent.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    val density = app.resources.displayMetrics.density
    fun exactly(dp: Int) = View.MeasureSpec.makeMeasureSpec((dp * density).toInt(), View.MeasureSpec.EXACTLY)
    parent.measure(exactly(width), exactly(height))
    parent.layout(0, 0, parent.measuredWidth, parent.measuredHeight)
    return parent
  }

  /**
   * Pictures of it, for the list of widgets of older phones (`res/drawable-*-nodpi/widget_preview.png`)
   * and to look at. Skipped unless run with `-PscreenshotsDir=/some/folder`.
   */
  @Test
  fun pictures() {
    val root = System.getProperty("screenshots.dir")
    assumeTrue(!root.isNullOrEmpty())
    val dir = File(root, "widget").apply { mkdirs() }
    fun shoot(name: String, view: View) =
      File(dir, "$name.png").outputStream().use { draw(view).compress(Bitmap.CompressFormat.PNG, 100, it) }
    val face = WidgetFace("Gastado en diciembre", "\$2,235.80", "Escanear")
    val ask = WidgetFace("¿Qué trámite traes hoy?", null, "Escanear")
    shoot("fila", shown(face, WidgetSize.ROW))
    shoot("fila-pregunta", shown(ask, WidgetSize.ROW))
    shoot("fila-angosta", shown(face, WidgetSize.ROW, 250, 64))
    shoot("fila-larga", shown(face.copy(amount = "\$1,234,567.89"), WidgetSize.ROW, 250, 74))
    shoot("alto", shown(face, WidgetSize.TALL, 165, 180))
    shoot("alto-pregunta", shown(ask, WidgetSize.TALL, 165, 180))
    shoot("grande", shown(face, WidgetSize.LARGE, 297, 130))
    shoot("boton", shown(face, WidgetSize.BUTTON, 150, 74))
    shoot("boton-chico", shown(face, WidgetSize.BUTTON, 110, 48))
    for ((language, month) in listOf(AppLanguage.ENGLISH to "December", AppLanguage.SPANISH to "diciembre", AppLanguage.PORTUGUESE to "dezembro")) {
      container.settings.update { it.copy(language = language) }
      val texts = container.localized(app)
      val sample = if (language == AppLanguage.PORTUGUESE) "R\$ 2.235,80" else "\$2,235.80"
      shoot("preview-$language", shown(WidgetFace(texts.getString(R.string.widget_spent, month), sample, texts.getString(R.string.scan)), WidgetSize.ROW))
      val asks = WidgetFace(texts.getString(R.string.home_question), null, texts.getString(R.string.scan))
      shoot("pregunta-fila-$language", shown(asks, WidgetSize.ROW))
      shoot("pregunta-alto-$language", shown(asks, WidgetSize.TALL, 140, 130))
      shoot("pregunta-grande-$language", shown(asks, WidgetSize.LARGE, 297, 130))
    }
  }

  private fun draw(view: View): Bitmap = createBitmap(view.width, view.height).also { view.draw(Canvas(it)) }

  private companion object {
    /** From Android 12 on it comes in all its sizes at once, and Robolectric doesn't know which one to show. */
    const val WHOLE = 30
  }
}
