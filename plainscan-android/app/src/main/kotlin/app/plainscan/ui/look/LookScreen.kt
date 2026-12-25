package app.plainscan.ui.look

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import app.plainscan.Look
import app.plainscan.R
import app.plainscan.data.Images
import app.plainscan.expense.Spot
import app.plainscan.ocr.Found
import app.plainscan.ocr.Sighting
import app.plainscan.ui.common.PageImages
import app.plainscan.ui.common.localMoney
import app.plainscan.ui.common.sheet
import app.plainscan.ui.theme.Tint
import app.plainscan.ui.theme.accents
import app.plainscan.ui.theme.tabular
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The scan just taken, while it is being made into a document: the scanner's light goes over the
 * person's own paper, marks the words that tell what it is, and says it. Then it goes down the
 * whole screen once, and leaves behind what came of it, which was opening underneath.
 *
 * It takes no longer than the work does, but for the last pass; a tap skips even that, and going
 * back leaves the work to itself. [onOver] is called at the end of it.
 */
@Composable
fun LookScreen(look: Look, onOver: () -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val touch = LocalHapticFeedback.current
  val photo by produceState<ImageBitmap?>(null, look.photo) { value = look.photo?.let { load(context, it) } }
  val page by produceState<ImageBitmap?>(null, look.page) { value = look.page?.let { PageImages.load(it, DETAIL) } }

  val waiting = rememberInfiniteTransition(label = "light").animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "light")
  val last = remember { Animatable(WAITING) }
  val leaving = remember { Animatable(0f) }
  var hurry by remember { mutableStateOf(false) }

  LaunchedEffect(look.seen != null) { if (look.seen != null) touch.performHapticFeedback(HapticFeedbackType.Confirm) }
  LaunchedEffect(look.done, hurry) {
    if (!look.done) return@LaunchedEffect
    if (last.value == WAITING) last.snapTo(waiting.value)
    if (!hurry) {
      last.animateTo(1f, tween((260 + 420 * (1 - last.value)).roundToInt(), easing = FastOutSlowInEasing))
      // Long enough to read a line.
      if (look.seen != null) delay(750)
    }
    leaving.animateTo(1f, tween(460, easing = FastOutSlowInEasing))
    onOver()
  }
  BackHandler(onBack = onOver)

  Box(
    modifier
      .fillMaxSize()
      .drawWithContent {
        val y = size.height * leaving.value
        clipRect(top = y) { this@drawWithContent.drawContent() }
        if (leaving.value > 0f && leaving.value < 1f) drawRect(Tint.Light, Offset(0f, y - 2.dp.toPx()), Size(size.width, 4.dp.toPx()))
      }
      .background(MaterialTheme.accents.frame)
      // Also keeps what is underneath out of reach until it can be seen.
      .pointerInput(Unit) { detectTapGestures { if (leaving.value == 0f) hurry = true } }
      .testTag("look")
  ) {
    Column(
      Modifier.fillMaxSize().safeDrawingPadding().padding(vertical = 24.dp),
      verticalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterVertically),
    ) {
      Sheet(
        photo = photo,
        page = page,
        marks = look.seen?.marks.orEmpty(),
        waiting = waiting,
        last = last.asState(),
        leaving = leaving.asState(),
        modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
      )
      Words(look, Modifier.fillMaxWidth().padding(horizontal = 24.dp))
    }
  }
}

/** The paper, dull where the light hasn't been and crisp where it has. */
@Composable
private fun Sheet(
  photo: ImageBitmap?,
  page: ImageBitmap?,
  marks: List<Spot>,
  waiting: State<Float>,
  last: State<Float>,
  leaving: State<Float>,
  modifier: Modifier,
) {
  val shown = page ?: photo
  val aspect by animateFloatAsState(shown?.let { it.height.toFloat() / it.width } ?: 1.294f, tween(220), label = "aspect")
  val made by animateFloatAsState(if (page != null) 1f else 0f, tween(220), label = "made")
  val lastPass by remember { derivedStateOf { last.value != WAITING } }
  val glow by animateFloatAsState(if (marks.isNotEmpty() && lastPass) 1f else 0f, tween(260), label = "glow")
  // The photo stays where the light hasn't been, if it is the same picture: nothing was cut off it.
  val before = if (photo != null && page != null && abs(aspect(photo) - aspect(page)) > 0.03f * aspect(page)) page else photo ?: page
  fun at() = if (last.value == WAITING) waiting.value else last.value
  BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val width = min(min(maxWidth * 0.76f, 360.dp), maxHeight / aspect)
    Box(
      Modifier.size(width, width * aspect).drawWithContent {
        drawContent()
        val out = 22.dp.toPx()
        val y = size.height * at()
        val here = (1f - leaving.value * 5f).coerceAtLeast(0f)
        if (here > 0f) drawLine(Tint.Light, Offset(-out, y), Offset(size.width + out, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round, alpha = here)
      }
    ) {
      Canvas(Modifier.fillMaxSize().then(if (aspect > 1f) Modifier.sheet() else Modifier.clip(RoundedCornerShape(12.dp)))) {
        val y = size.height * at()
        if (before == null) drawRect(Tint.InkRaised) else fill(before, filter = DULL)
        clipRect(bottom = y) {
          if (photo != null && made < 1f) fill(photo)
          if (page != null) fill(page, alpha = made)
          for (mark in marks) {
            val passed = ((y / size.height - (mark.top + mark.bottom) / 2) / 0.04f).coerceIn(0f, 1f)
            if (glow * passed <= 0f) continue
            drawRoundRect(
              lerp(Color.White, Tint.Light, 0.62f * glow * passed),
              Offset(mark.left * size.width, mark.top * size.height),
              Size((mark.right - mark.left) * size.width, (mark.bottom - mark.top) * size.height),
              CornerRadius(3.dp.toPx()),
              // Like a marker pen: the paper takes the colour, and the print stays black.
              blendMode = BlendMode.Multiply,
            )
          }
        }
      }
    }
  }
}

private fun DrawScope.fill(image: ImageBitmap, alpha: Float = 1f, filter: ColorFilter? = null) =
  drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = alpha, colorFilter = filter, filterQuality = FilterQuality.Medium)

private fun aspect(image: ImageBitmap) = image.height.toFloat() / image.width

/** What is going on, and then what it is. */
@Composable
private fun Words(look: Look, modifier: Modifier) {
  val status = stringResource(if (look.read) R.string.recognizing else R.string.saving_scan)
  AnimatedContent(
    targetState = look.seen,
    transitionSpec = { (fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 5 }) togetherWith fadeOut(tween(100)) },
    contentAlignment = Alignment.TopCenter,
    label = "words",
    // The paper doesn't move when the words change.
    modifier = modifier.heightIn(min = 124.dp).semantics { liveRegion = LiveRegionMode.Polite },
  ) { seen ->
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
      if (seen == null) {
        Text(status, style = MaterialTheme.typography.headlineSmall, color = Tint.OnInk, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
      } else {
        val (title, body) = say(seen)
        Text(
          title,
          style = if (seen.amount != null) MaterialTheme.typography.displayLarge.tabular() else MaterialTheme.typography.displaySmall,
          color = Tint.OnInk,
          textAlign = TextAlign.Center,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          body,
          style = MaterialTheme.typography.bodyLarge,
          color = Tint.OnInkSoft,
          textAlign = TextAlign.Center,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(top = 6.dp),
        )
      }
    }
  }
}

/** [seen] in two lines: the one that matters, and what it was read on or what comes of it. */
@Composable
private fun say(seen: Sighting): Pair<String, String> =
  when (seen.found) {
    Found.RECEIPT -> {
      val body = if (seen.name.isBlank()) stringResource(R.string.seen_receipt) else stringResource(R.string.seen_receipt_from, seen.name)
      seen.amount?.let { localMoney(it) to body } ?: (body to stringResource(R.string.seen_receipt_body))
    }
    Found.BUSINESS_CARD -> {
      val card = stringResource(R.string.seen_card)
      if (seen.name.isBlank()) card to stringResource(R.string.seen_card_body) else seen.name to card
    }
    Found.STATEMENT -> stringResource(R.string.seen_statement) to stringResource(R.string.seen_statement_body)
    Found.ID_CARD -> stringResource(R.string.seen_id) to stringResource(R.string.seen_id_body)
    Found.PASSPORT -> stringResource(R.string.seen_passport) to stringResource(R.string.seen_id_body)
  }

private suspend fun load(context: Context, photo: Uri): ImageBitmap? =
  withContext(Dispatchers.IO) {
    // The scanner's copy is thrown away once it has been saved, which could be before this.
    runCatching { context.contentResolver.openInputStream(photo)?.use { it.readBytes() }?.let { Images.decodeUpright(it, DETAIL) }?.asImageBitmap() }.getOrNull()
  }

/** Pixels on the long side: as large as a phone shows it. */
private const val DETAIL = 1400

/** Where the last pass is before there is one. */
private const val WAITING = -1f

/** Paper the light hasn't reached. */
private val DULL =
  ColorFilter.colorMatrix(
    ColorMatrix().apply {
      setToSaturation(0.25f)
      timesAssign(ColorMatrix().apply { setToScale(0.46f, 0.44f, 0.58f, 1f) })
    }
  )
