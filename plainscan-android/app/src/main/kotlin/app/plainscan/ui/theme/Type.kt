package app.plainscan.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.plainscan.R

/** Archivo, by the Argentine foundry Omnibus-Type (SIL OFL, see licenses/). */
val Archivo =
  FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_medium, FontWeight.Medium),
    Font(R.font.archivo_semibold, FontWeight.SemiBold),
    Font(R.font.archivo_bold, FontWeight.Bold),
  )

/** The same type drawn wider and heavier, for the wordmark, headings and the scan button. */
val ArchivoDisplay = FontFamily(Font(R.font.archivo_display, FontWeight.ExtraBold))

private fun display(size: TextUnit, line: TextUnit) =
  TextStyle(fontFamily = ArchivoDisplay, fontWeight = FontWeight.ExtraBold, fontSize = size, lineHeight = line, letterSpacing = (-0.015).em)

private fun text(size: TextUnit, line: TextUnit, weight: FontWeight = FontWeight.Normal) =
  TextStyle(fontFamily = Archivo, fontWeight = weight, fontSize = size, lineHeight = line, letterSpacing = 0.sp)

val Typography =
  Typography(
    displayLarge = display(44.sp, 46.sp),
    displayMedium = display(38.sp, 40.sp),
    displaySmall = display(32.sp, 35.sp),
    headlineLarge = display(28.sp, 32.sp),
    headlineMedium = display(24.sp, 28.sp),
    headlineSmall = display(21.sp, 25.sp),
    titleLarge = display(19.sp, 23.sp),
    titleMedium = text(17.sp, 22.sp, FontWeight.SemiBold),
    titleSmall = text(15.sp, 19.sp, FontWeight.SemiBold),
    bodyLarge = text(16.sp, 23.sp),
    bodyMedium = text(14.5.sp, 20.sp),
    bodySmall = text(13.sp, 17.sp),
    labelLarge = text(15.sp, 19.sp, FontWeight.SemiBold),
    labelMedium = text(13.sp, 16.sp, FontWeight.Medium),
    labelSmall = text(11.5.sp, 14.sp, FontWeight.Medium),
  )

/** Digits of equal width, so amounts line up in columns. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
