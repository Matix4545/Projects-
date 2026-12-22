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
 * EscaneaYA's own colours, taken from its icon: purple ink and the cyan light of the scan
 * line. Ink frames every screen; paper sits on it; the light marks where to act and what is
 * being read.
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
  /** Mexican pink. */
  val Pink = Color(0xFFFF4FA3)
  val Marigold = Color(0xFFFFB21A)
  val Green = Color(0xFF35D399)
}

/** Colours Material's scheme has no slot for. */
@Immutable
data class Accents(
  /** The big scan button. */
  val scan: Color,
  val onScan: Color,
  val scanLight: Color,
  /** Money coming in, and balances that add up. */
  val good: Color,
  val goodContainer: Color,
  /** Something to look at again. */
  val warn: Color,
  val warnContainer: Color,
  val onContainer: Color,
  // The folded corner of a document, by kind.
  val identity: Color,
  val bill: Color,
  val bank: Color,
  val tax: Color,
  val work: Color,
  val other: Color,
)

private val LightAccents =
  Accents(
    scan = Tint.Ink,
    onScan = Color.White,
    scanLight = Tint.Light,
    good = Color(0xFF08744F),
    goodContainer = Color(0xFFD3F6E6),
    warn = Color(0xFF8F5300),
    warnContainer = Color(0xFFFFEBC4),
    onContainer = Color(0xFF17122E),
    identity = Color(0xFFE6007E),
    bill = Color(0xFFFFA400),
    bank = Color(0xFF12A974),
    tax = Color(0xFF7A3FF2),
    work = Color(0xFF1F7BEA),
    other = Color(0xFF9D97C2),
  )

private val DarkAccents =
  Accents(
    scan = Tint.Light,
    onScan = Tint.InkDeep,
    scanLight = Tint.Ink,
    good = Color(0xFF5FE0AE),
    goodContainer = Color(0xFF0C4532),
    warn = Color(0xFFFFC65C),
    warnContainer = Color(0xFF4B3206),
    onContainer = Color(0xFFF1EFFB),
    identity = Color(0xFFFF4FA3),
    bill = Color(0xFFFFB21A),
    bank = Color(0xFF35D399),
    tax = Color(0xFFA47BFF),
    work = Color(0xFF5AA2FF),
    other = Color(0xFF8780B5),
  )

private val LocalAccents = staticCompositionLocalOf { LightAccents }

val MaterialTheme.accents: Accents
  @Composable get() = LocalAccents.current

private val LightColors =
  lightColorScheme(
    primary = Color(0xFF33209A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2DDFF),
    onPrimaryContainer = Color(0xFF1B0F57),
    secondary = Color(0xFF006A82),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC6F4FF),
    onSecondaryContainer = Color(0xFF00313D),
    tertiary = Color(0xFF08744F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD3F6E6),
    onTertiaryContainer = Color(0xFF00301F),
    error = Color(0xFFC3083F),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAE0),
    onErrorContainer = Color(0xFF400012),
    background = Color(0xFFF1F1FA),
    onBackground = Color(0xFF17122E),
    surface = Color(0xFFF1F1FA),
    onSurface = Color(0xFF17122E),
    surfaceVariant = Color(0xFFE2E0F2),
    onSurfaceVariant = Color(0xFF575374),
    surfaceTint = Color(0xFF33209A),
    outline = Color(0xFF837FA3),
    outlineVariant = Color(0xFFD5D2E8),
    inverseSurface = Color(0xFF1B0F57),
    inverseOnSurface = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFF3FE3FF),
    surfaceDim = Color(0xFFDAD8EA),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFAFAFE),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE6E4F4),
  )

private val DarkColors =
  darkColorScheme(
    primary = Color(0xFF6FE6FF),
    onPrimary = Color(0xFF120A3D),
    primaryContainer = Color(0xFF36269A),
    onPrimaryContainer = Color(0xFFE9E5FF),
    secondary = Color(0xFF8AE9FF),
    onSecondary = Color(0xFF003642),
    secondaryContainer = Color(0xFF0B4655),
    onSecondaryContainer = Color(0xFFC6F4FF),
    tertiary = Color(0xFF5FE0AE),
    onTertiary = Color(0xFF003824),
    tertiaryContainer = Color(0xFF0C4532),
    onTertiaryContainer = Color(0xFFC3F7E0),
    error = Color(0xFFFFB2BE),
    onError = Color(0xFF66001F),
    errorContainer = Color(0xFF8D0A34),
    onErrorContainer = Color(0xFFFFDAE0),
    background = Color(0xFF0D0A1E),
    onBackground = Color(0xFFECEAF8),
    surface = Color(0xFF0D0A1E),
    onSurface = Color(0xFFECEAF8),
    surfaceVariant = Color(0xFF332D55),
    onSurfaceVariant = Color(0xFFB6B0D6),
    surfaceTint = Color(0xFF6FE6FF),
    outline = Color(0xFF7F78A8),
    outlineVariant = Color(0xFF332D55),
    inverseSurface = Color(0xFFECEAF8),
    inverseOnSurface = Color(0xFF17122E),
    inversePrimary = Color(0xFF33209A),
    surfaceDim = Color(0xFF0D0A1E),
    surfaceBright = Color(0xFF322B57),
    surfaceContainerLowest = Color(0xFF151029),
    surfaceContainerLow = Color(0xFF1B1635),
    surfaceContainer = Color(0xFF17122E),
    surfaceContainerHigh = Color(0xFF231C44),
    surfaceContainerHighest = Color(0xFF2C2552),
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
