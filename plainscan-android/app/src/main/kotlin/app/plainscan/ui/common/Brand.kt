package app.plainscan.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint
import app.plainscan.ui.theme.accents

// The pieces that make a screen look like EscaneaYA: ink on top, a line of scanner light under
// it, and paper with a folded corner.

/** A sheet of paper: rounded corners, with the top right one folded over. */
class SheetShape(private val corner: Dp, private val fold: Dp) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
    with(density) {
      val r = corner.toPx().coerceAtMost(size.minDimension / 2)
      val f = fold.toPx().coerceAtMost(size.minDimension - r)
      val w = size.width
      val h = size.height
      Outline.Generic(
        Path().apply {
          moveTo(0f, r)
          quadraticTo(0f, 0f, r, 0f)
          lineTo(w - f, 0f)
          lineTo(w, f)
          lineTo(w, h - r)
          quadraticTo(w, h, w - r, h)
          lineTo(r, h)
          quadraticTo(0f, h, 0f, h - r)
          close()
        }
      )
    }
}

/** Clips to a sheet of paper with a folded corner. */
@Composable
fun Modifier.sheet(corner: Dp = 14.dp, fold: Dp = 24.dp): Modifier {
  val back = MaterialTheme.accents.fold
  return clip(SheetShape(corner, fold)).drawWithContent {
    drawContent()
    val f = fold.toPx()
    val r = 5.dp.toPx()
    drawPath(
      Path().apply {
        moveTo(size.width - f, 0f)
        lineTo(size.width, f)
        lineTo(size.width - f + r, f)
        quadraticTo(size.width - f, f, size.width - f, f - r)
        close()
      },
      back,
    )
  }
}

/** The scanner's line of light. While [busy], a brighter stretch runs along it. */
@Composable
fun ScanLine(busy: Boolean, modifier: Modifier = Modifier, height: Dp = 3.dp) {
  val at =
    if (busy) {
      rememberInfiniteTransition(label = "scan line")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "scan line")
        .value
    } else {
      null
    }
  Box(
    modifier.fillMaxWidth().height(height).drawBehind {
      drawRect(if (at == null) Tint.Light else Tint.Light.copy(alpha = 0.35f).compositeOn(Tint.Ink))
      if (at != null) {
        val w = size.width * 0.35f
        drawRect(Tint.Light, topLeft = Offset(at * (size.width + w) - w, 0f), size = Size(w, size.height))
      }
    }
  )
}

private fun Color.compositeOn(back: Color): Color =
  Color(red * alpha + back.red * (1 - alpha), green * alpha + back.green * (1 - alpha), blue * alpha + back.blue * (1 - alpha))

/** Ink that reaches up behind the status bar, with white content. */
@Composable
fun InkSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Surface(color = MaterialTheme.accents.frame, contentColor = Tint.OnInk, modifier = modifier.fillMaxWidth(), content = content)
}

/** The bar on top of every screen but the home one. */
@Composable
fun InkTopBar(
  title: String,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  busy: Boolean = false,
  line: Boolean = true,
  onTitleClick: (() -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
) {
  InkSurface(modifier) {
    Column(Modifier.statusBarsPadding()) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 64.dp).padding(horizontal = 4.dp)) {
        BarIcon(R.drawable.ic_arrow_back, stringResource(R.string.back), onBack)
        Column(
          Modifier.weight(1f)
            .then(if (onTitleClick != null) Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onTitleClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
          Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
          )
          if (subtitle != null) {
            Text(
              subtitle,
              style = MaterialTheme.typography.labelMedium,
              color = Tint.OnInkSoft,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        actions()
      }
      if (line) ScanLine(busy = busy)
    }
  }
}

@Composable
fun BarIcon(@DrawableRes icon: Int, label: String, onClick: () -> Unit, enabled: Boolean = true) {
  IconButton(onClick = onClick, enabled = enabled) { Icon(painterResource(icon), contentDescription = label) }
}

/** Marks what needs EscaneaYA Pro, before anyone taps it. */
@Composable
fun ProTag(modifier: Modifier = Modifier) {
  Text(stringResource(R.string.pro_tag), style = MaterialTheme.typography.labelMedium, color = LocalContentColor.current.copy(alpha = 0.7f), modifier = modifier)
}

/** [ProTag] for places too small for a word. */
@Composable
fun ProMark(modifier: Modifier = Modifier) {
  Icon(
    painterResource(R.drawable.ic_star),
    contentDescription = stringResource(R.string.pro_tag),
    tint = LocalContentColor.current.copy(alpha = 0.7f),
    modifier = modifier.size(12.dp),
  )
}

/** Shrinks a little under the finger, so a tap is answered before the screen changes. */
@Composable
fun Modifier.pressFeedback(source: InteractionSource, to: Float = 0.97f): Modifier {
  val pressed by source.collectIsPressedAsState()
  val scale by animateFloatAsState(if (pressed) to else 1f, tween(if (pressed) 80 else 180), label = "press")
  return graphicsLayer {
    scaleX = scale
    scaleY = scale
  }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleLarge) {
  Text(text, style = style, modifier = modifier.semantics { heading() })
}

/** The main thing to do on a screen, so there is only one, and the only thing in the accent colour. */
@Composable
fun MainButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  @DrawableRes icon: Int? = null,
  enabled: Boolean = true,
  busy: Boolean = false,
) {
  val touch = remember { MutableInteractionSource() }
  val colors = MaterialTheme.accents
  Button(
    onClick = onClick,
    enabled = enabled && !busy,
    shape = MaterialTheme.shapes.large,
    contentPadding = ButtonPadding,
    colors =
      ButtonDefaults.buttonColors(
        containerColor = colors.action,
        contentColor = colors.onAction,
        disabledContainerColor = if (busy) colors.action else MaterialTheme.colorScheme.surfaceContainerHighest,
        disabledContentColor = if (busy) colors.onAction else MaterialTheme.colorScheme.onSurfaceVariant,
      ),
    interactionSource = touch,
    modifier = modifier.heightIn(min = 58.dp).pressFeedback(touch),
  ) {
    if (busy) {
      CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp, color = LocalContentColor.current)
      Spacer(Modifier.width(10.dp))
    } else if (icon != null) {
      Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(22.dp))
      Spacer(Modifier.width(10.dp))
    }
    Text(text, style = MaterialTheme.typography.titleMedium)
  }
}

private val ButtonPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)

/** The other way to go, below a [MainButton]. */
@Composable
fun SecondButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
  val touch = remember { MutableInteractionSource() }
  OutlinedButton(
    onClick = onClick,
    shape = MaterialTheme.shapes.large,
    contentPadding = ButtonPadding,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    interactionSource = touch,
    modifier = modifier.heightIn(min = 58.dp).pressFeedback(touch),
  ) {
    if (icon != null) {
      Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(22.dp))
      Spacer(Modifier.width(10.dp))
    }
    Text(text, style = MaterialTheme.typography.titleMedium)
  }
}

/** A square button that goes beside a [MainButton]. */
@Composable
fun SideButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.primaryContainer,
    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    modifier = modifier.size(58.dp).semantics { role = Role.Button },
  ) {
    Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), contentDescription = label) }
  }
}

/** One of a few options in a row: filters, sizes, looks. */
@Composable
fun Pill(
  text: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  trailing: (@Composable () -> Unit)? = null,
) {
  Surface(
    selected = selected,
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
    contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = modifier,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier.heightIn(min = 42.dp).padding(horizontal = 14.dp),
    ) {
      Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (trailing != null) {
        Spacer(Modifier.width(6.dp))
        trailing()
      }
    }
  }
}

/** Where a screen's main buttons live, within reach of the thumb. */
@Composable
fun BottomPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
    Column {
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) { content() }
    }
  }
}

/** Screens for working on one page sit on a dark light-table, so the paper is what shines. */
@Composable
fun LightTable(content: @Composable () -> Unit) = PlainScanTheme(darkTheme = true, content = content)

/** A tool under a page on the light-table: icon over a word. */
@Composable
fun TableTool(
  @DrawableRes icon: Int,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  selected: Boolean = false,
  pro: Boolean = false,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = MaterialTheme.shapes.medium,
    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
    contentColor =
      when {
        selected -> MaterialTheme.colorScheme.onPrimary
        enabled -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
      },
    modifier = modifier,
  ) {
    Box {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 2.dp, vertical = 9.dp),
      ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.padding(top = 5.dp))
      }
      if (pro) ProMark(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 8.dp))
    }
  }
}

/** The scan button: a viewfinder that closes in on the page when it is pressed. */
@Composable
fun ScanButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
  val colors = MaterialTheme.accents
  val touch = remember { MutableInteractionSource() }
  val pressed by touch.collectIsPressedAsState()
  val inset by animateDpAsState(if (pressed) 16.dp else 11.dp, tween(if (pressed) 80 else 180), label = "viewfinder")
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(22.dp),
    color = colors.action,
    contentColor = colors.onAction,
    interactionSource = touch,
    modifier = modifier.pressFeedback(touch).semantics { role = Role.Button },
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier =
        Modifier.fillMaxWidth()
          .heightIn(min = 68.dp)
          .drawBehind { viewfinder(colors.onAction, inset = inset.toPx(), arm = 15.dp.toPx(), stroke = 2.5.dp.toPx()) }
          .padding(horizontal = 32.dp),
    ) {
      Text(stringResource(R.string.scan), style = MaterialTheme.typography.headlineSmall, maxLines = 1)
    }
  }
}

/** Four corner brackets, as in a camera's viewfinder. */
fun DrawScope.viewfinder(color: Color, inset: Float, arm: Float, stroke: Float) {
  val r = arm * 0.45f
  val l = inset
  val t = inset
  val rt = size.width - inset
  val b = size.height - inset
  val path =
    Path().apply {
      moveTo(l, t + arm)
      lineTo(l, t + r)
      quadraticTo(l, t, l + r, t)
      lineTo(l + arm, t)
      moveTo(rt - arm, t)
      lineTo(rt - r, t)
      quadraticTo(rt, t, rt, t + r)
      lineTo(rt, t + arm)
      moveTo(rt, b - arm)
      lineTo(rt, b - r)
      quadraticTo(rt, b, rt - r, b)
      lineTo(rt - arm, b)
      moveTo(l + arm, b)
      lineTo(l + r, b)
      quadraticTo(l, b, l, b - r)
      lineTo(l, b - arm)
    }
  drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
}

/**
 * A page going from a dull photo to a crisp scan as the light passes over it: once to show what
 * the app does, or again and again while it is [working]. A [blank] page is one with nothing on
 * it that could be read.
 */
@Composable
fun PaperArt(modifier: Modifier = Modifier, working: Boolean = false, blank: Boolean = false) {
  val pass =
    if (working) {
      rememberInfiniteTransition(label = "paper")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "paper")
        .value
    } else {
      var seen by rememberSaveable { mutableStateOf(false) }
      val once = remember { Animatable(if (seen) RESTING else 0f) }
      LaunchedEffect(Unit) {
        once.animateTo(RESTING, tween(1200, delayMillis = 250, easing = FastOutSlowInEasing))
        seen = true
      }
      once.value
    }
  val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
  val fold = MaterialTheme.accents.fold
  Box(
    modifier.size(width = 132.dp, height = 164.dp).drawBehind {
      val w = size.width
      val h = size.height
      val f = 30.dp.toPx()
      val r = 10.dp.toPx()
      val page =
        Path().apply {
          moveTo(0f, r)
          quadraticTo(0f, 0f, r, 0f)
          lineTo(w - f, 0f)
          lineTo(w, f)
          lineTo(w, h - r)
          quadraticTo(w, h, w - r, h)
          lineTo(r, h)
          quadraticTo(0f, h, 0f, h - r)
          close()
        }
      fun page(paper: Color, ink: Color, accent: Color) {
        drawPath(page, paper)
        drawPath(
          Path().apply {
            moveTo(w - f, 0f)
            lineTo(w, f)
            lineTo(w - f, f)
            close()
          },
          accent,
        )
        if (blank) return
        val m = 18.dp.toPx()
        val s = 6.dp.toPx()
        drawLine(ink, Offset(m, 30.dp.toPx()), Offset(w * 0.55f, 30.dp.toPx()), strokeWidth = s * 1.5f, cap = StrokeCap.Round)
        val ends = listOf(0.86f, 0.78f, 0.84f, 0.5f)
        ends.forEachIndexed { i, end ->
          val y = (56 + i * 17).dp.toPx()
          drawLine(ink, Offset(m, y), Offset(w * end, y), strokeWidth = s * 0.8f, cap = StrokeCap.Round)
        }
        drawLine(ink, Offset(w * 0.52f, h - 26.dp.toPx()), Offset(w * 0.86f, h - 26.dp.toPx()), strokeWidth = s * 1.5f, cap = StrokeCap.Round)
      }
      page(if (dark) Color(0xFF35343F) else Color(0xFFDDDCE3), if (dark) Color(0xFF5A5866) else Color(0xFFBAB8C4), fold)
      val y = h * pass
      drawContext.canvas.save()
      drawContext.canvas.clipRect(0f, 0f, w, y)
      page(Color.White, Tint.Ink, if (dark) Color(0xFFD0CFD9) else fold)
      drawContext.canvas.restore()
      if (pass > 0f && pass < 1f) {
        val out = 14.dp.toPx()
        drawLine(Tint.Light, Offset(-out, y), Offset(w + out, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
      }
    }
  )
}

/** Where the light stops on the page of [PaperArt], part of it still to be read. */
private const val RESTING = 0.62f

/**
 * What a screen says when it has nothing to show: what happened, why or what to do about it, and
 * the way on, in [actions]. Never a dead end.
 */
@Composable
fun NothingHere(
  title: String,
  body: String?,
  modifier: Modifier = Modifier,
  art: (@Composable () -> Unit)? = { PaperArt() },
  actions: @Composable ColumnScope.() -> Unit = {},
) {
  Column(modifier.fillMaxWidth().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    if (art != null) {
      art()
      Spacer(Modifier.height(22.dp))
    }
    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
    if (body != null) {
      Text(
        body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 8.dp),
      )
    }
    actions()
  }
}

/** [NothingHere] in the middle of a screen, after something couldn't be read. */
@Composable
fun CouldNotRead(title: String, body: String?, modifier: Modifier = Modifier, actions: @Composable ColumnScope.() -> Unit) {
  Box(modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
    NothingHere(title, body, Modifier.padding(vertical = 24.dp), art = { PaperArt(blank = true) }) {
      Spacer(Modifier.height(24.dp))
      actions()
    }
  }
}

/** [CouldNotRead] for a [message] of the kind a snackbar shows: what happened, and then what to do about it. */
@Composable
fun CouldNotRead(message: String, modifier: Modifier = Modifier, actions: @Composable ColumnScope.() -> Unit) {
  val end = message.indexOf(". ")
  if (end < 0) CouldNotRead(message.removeSuffix("."), null, modifier, actions)
  else CouldNotRead(message.take(end), message.drop(end + 2), modifier, actions)
}

/** Where words will go once they are read. */
@Composable
fun TextLoading(modifier: Modifier = Modifier) {
  val color = MaterialTheme.colorScheme.surfaceContainerHighest
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(11.dp)) {
    for (width in listOf(0.92f, 1f, 0.84f, 0.55f)) Box(Modifier.fillMaxWidth(width).height(12.dp).background(color, RoundedCornerShape(6.dp)))
  }
}
