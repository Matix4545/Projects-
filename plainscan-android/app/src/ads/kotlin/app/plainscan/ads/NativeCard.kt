package app.plainscan.ads

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.FontRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import app.plainscan.R
import com.google.android.libraries.ads.mobile.sdk.nativead.MediaView
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAd
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdView

/**
 * A native ad as a card in the document list. It says what it is before anything else and has an
 * outline instead of a document's folded corner, so nobody takes it for one of their papers.
 */
class NativeCard(val ad: NativeAd) : AdCard {
  @Composable
  override fun Content(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val look =
      AdLook(
        label = stringResource(R.string.ad_label),
        card = colors.surfaceContainerLow.toArgb(),
        line = colors.outlineVariant.toArgb(),
        text = colors.onSurface.toArgb(),
        soft = colors.onSurfaceVariant.toArgb(),
        button = colors.primaryContainer.toArgb(),
        onButton = colors.onPrimaryContainer.toArgb(),
      )
    key(ad, look) {
      AndroidView(
        factory = { adView(it, ad, look) },
        // This lets go of the view; the ad itself lives on for the next time the list is shown.
        onRelease = { it.destroy() },
        modifier = modifier.fillMaxWidth().testTag("ad"),
      )
    }
  }
}

private data class AdLook(
  val label: String,
  @param:ColorInt val card: Int,
  @param:ColorInt val line: Int,
  @param:ColorInt val text: Int,
  @param:ColorInt val soft: Int,
  @param:ColorInt val button: Int,
  @param:ColorInt val onButton: Int,
)

/** AdMob only counts taps on real views that are registered with it, so this one isn't Compose. */
private fun adView(context: Context, ad: NativeAd, look: AdLook): NativeAdView {
  val density = context.resources.displayMetrics.density
  fun dp(value: Int) = (value * density + 0.5f).toInt()
  fun box(@ColorInt fill: Int, radius: Int, @ColorInt line: Int? = null) =
    GradientDrawable().apply {
      setColor(fill)
      cornerRadius = radius * density
      if (line != null) setStroke(dp(1), line)
    }
  fun text(value: String?, size: Float, @FontRes font: Int, @ColorInt color: Int, lines: Int) =
    TextView(context).apply {
      text = value
      setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
      typeface = ResourcesCompat.getFont(context, font)
      setTextColor(color)
      maxLines = lines
      ellipsize = TextUtils.TruncateAt.END
      visibility = if (value.isNullOrBlank()) View.GONE else View.VISIBLE
    }
  fun below(gap: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(gap) }
  fun View.rounded(radius: Int) {
    clipToOutline = true
    outlineProvider =
      object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius * density)
      }
  }

  val headline = text(ad.headline, 15f, R.font.archivo_semibold, look.text, 2)
  val body = text(ad.body, 13f, R.font.archivo_regular, look.soft, 2)
  val advertiser = text(ad.advertiser ?: ad.store, 11.5f, R.font.archivo_medium, look.soft, 1)
  val label = text(look.label, 11.5f, R.font.archivo_semibold, look.card, 1)
  label.background = box(look.soft, 5)
  label.setPadding(dp(6), dp(2), dp(6), dp(2))
  val button = text(ad.callToAction, 14f, R.font.archivo_semibold, look.onButton, 1)
  button.gravity = Gravity.CENTER
  button.minHeight = dp(40)
  button.setPadding(dp(14), dp(4), dp(14), dp(4))
  button.background = RippleDrawable(ColorStateList.valueOf(look.onButton and 0x33FFFFFF), box(look.button, 12), null)

  val heading =
    LinearLayout(context).apply {
      gravity = Gravity.CENTER_VERTICAL
      // AdMob draws its AdChoices mark over the top right corner.
      setPadding(0, 0, dp(18), 0)
      addView(label, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
      addView(advertiser, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(8) })
    }
  val words =
    LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      addView(heading, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
      addView(headline, below(6))
      addView(body, below(3))
      addView(button, below(8))
    }

  // Under 120 dp a side, AdMob sends no ads with video.
  val content = ad.mediaContent
  val media = if (content.hasVideoContent || content.mainImage != null) MediaView(context) else null
  media?.imageScaleType = ImageView.ScaleType.CENTER_CROP
  media?.mediaContent = content
  val icon = if (media == null) ad.icon?.drawable?.let { image -> ImageView(context).apply { setImageDrawable(image) } } else null
  val row =
    LinearLayout(context).apply {
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(12), dp(12), dp(12), dp(12))
      (media ?: icon)?.let { picture ->
        val side = dp(if (media != null) 124 else 56)
        picture.rounded(12)
        addView(picture, LinearLayout.LayoutParams(side, side).apply { marginEnd = dp(12) })
      }
      addView(words, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }

  return NativeAdView(context).apply {
    background = box(look.card, 16, look.line)
    addView(row, MATCH_PARENT, WRAP_CONTENT)
    headlineView = headline
    bodyView = body
    callToActionView = button
    if (ad.advertiser != null) advertiserView = advertiser else storeView = advertiser
    iconView = icon
    registerNativeAd(ad, media)
  }
}
