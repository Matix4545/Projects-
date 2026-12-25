package app.plainscan.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * EscaneaYA's own colours, taken from its icon: ink, paper and the light of the scan line. Ink is
 * the app's black and paper its white; the light is the only accent, and it marks the one thing to
 * do on a screen and what is being read. Anything else is grey, except what went wrong.
 */
object Tint {
  val Ink = Color(0xFF1B0F57)
  /** One step up from [Ink], for things that sit on it. */
  val InkRaised = Color(0xFF2E1E7D)
  val InkDeep = Color(0xFF120A3D)
  /** The scan line. */
  val Light = Color(0xFF3FE3FF)
  val OnInk = Color(0xFFFFFFFF)
  val OnInkSoft = Color(0xFFC3BCEE)
}

/** Colours Material's scheme has no slot for. */
@Immutable
data class Accents(
  /** The ink on top of every screen. In the dark it is deeper, so it doesn't glow. */
  val frame: Color,
  /** The one thing to do on a screen. */
  val action: Color,
  val onAction: Color,
  /** Something to look at again. */
  val warn: Color,
  val warnContainer: Color,
  val onWarnContainer: Color,
  /** The back of a sheet of paper, seen where its corner is folded. */
  val fold: Color,
)

private val LightAccents =
  Accents(
    frame = Tint.Ink,
    action = Tint.Light,
    onAction = Tint.InkDeep,
    warn = Color(0xFF8F5300),
    warnContainer = Color(0xFFFFEBC4),
    onWarnContainer = Color(0xFF15131C),
    fold = Color(0xFFD0CFD9),
  )

private val DarkAccents =
  Accents(
    frame = Color(0xFF150D44),
    action = Tint.Light,
    onAction = Tint.InkDeep,
    warn = Color(0xFFFFC65C),
    warnContainer = Color(0xFF3D2A08),
    onWarnContainer = Color(0xFFF2F1F6),
    fold = Color(0xFF55535F),
  )

private val LocalAccents = staticCompositionLocalOf { LightAccents }

val MaterialTheme.accents: Accents
  @Composable get() = LocalAccents.current

private val LightColors =
  lightColorScheme(
    primary = Color(0xFF1B0F57),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6E5EB),
    onPrimaryContainer = Color(0xFF1B0F57),
    secondary = Color(0xFF1B0F57),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E5EB),
    onSecondaryContainer = Color(0xFF15131C),
    tertiary = Color(0xFF1B0F57),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE6E5EB),
    onTertiaryContainer = Color(0xFF15131C),
    error = Color(0xFFC3083F),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAE0),
    onErrorContainer = Color(0xFF400012),
    background = Color(0xFFF3F3F6),
    onBackground = Color(0xFF15131C),
    surface = Color(0xFFF3F3F6),
    onSurface = Color(0xFF15131C),
    surfaceVariant = Color(0xFFE6E5EB),
    onSurfaceVariant = Color(0xFF5E5C68),
    surfaceTint = Color(0xFF1B0F57),
    outline = Color(0xFF888693),
    outlineVariant = Color(0xFFDAD9E0),
    inverseSurface = Color(0xFF1B0F57),
    inverseOnSurface = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF3FE3FF),
    surfaceDim = Color(0xFFDBDAE0),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF3F3F6),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE6E5EB),
  )

private val DarkColors =
  darkColorScheme(
    primary = Color(0xFFF2F1F6),
    onPrimary = Color(0xFF15131C),
    primaryContainer = Color(0xFF2F2E39),
    onPrimaryContainer = Color(0xFFF2F1F6),
    secondary = Color(0xFFF2F1F6),
    onSecondary = Color(0xFF15131C),
    secondaryContainer = Color(0xFF2F2E39),
    onSecondaryContainer = Color(0xFFF2F1F6),
    tertiary = Color(0xFFF2F1F6),
    onTertiary = Color(0xFF15131C),
    tertiaryContainer = Color(0xFF2F2E39),
    onTertiaryContainer = Color(0xFFF2F1F6),
    error = Color(0xFFFFB2BE),
    onError = Color(0xFF66001F),
    errorContainer = Color(0xFF8D0A34),
    onErrorContainer = Color(0xFFFFDAE0),
    background = Color(0xFF100F15),
    onBackground = Color(0xFFF2F1F6),
    surface = Color(0xFF100F15),
    onSurface = Color(0xFFF2F1F6),
    surfaceVariant = Color(0xFF2F2E39),
    onSurfaceVariant = Color(0xFFABA9B6),
    surfaceTint = Color(0xFFF2F1F6),
    outline = Color(0xFF7C7A88),
    outlineVariant = Color(0xFF2F2E39),
    inverseSurface = Color(0xFFF2F1F6),
    inverseOnSurface = Color(0xFF15131C),
    inversePrimary = Color(0xFF1B0F57),
    surfaceDim = Color(0xFF100F15),
    surfaceBright = Color(0xFF383742),
    surfaceContainerLowest = Color(0xFF0B0A0F),
    surfaceContainerLow = Color(0xFF1B1A22),
    surfaceContainer = Color(0xFF100F15),
    surfaceContainerHigh = Color(0xFF23222B),
    surfaceContainerHighest = Color(0xFF2F2E39),
  )

private val AppShapes =
  Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
  )

@Composable
fun PlainScanTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalAccents provides if (darkTheme) DarkAccents else LightAccents) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, typography = Typography, shapes = AppShapes, content = content)
  }
}
