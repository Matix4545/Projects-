package app.plainscan.ui.enhance

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.PageEnhancer
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.LightTable
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.Pill
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint

/**
 * Cleans up one page: the photo as taken, in colour or in black and white, at three
 * strengths. Holding a finger on the picture shows the photo as taken.
 */
@Composable
fun EnhanceScreen(
  state: EnhanceState,
  onBack: () -> Unit,
  onChoose: (EnhanceChoice) -> Unit,
  onStrength: (PageEnhancer.Strength) -> Unit,
  onSave: () -> Unit,
  modifier: Modifier = Modifier,
  /** Opened to rescue an old or faded page, rather than to tidy up a good one. */
  restoring: Boolean = false,
) {
  var comparing by remember { mutableStateOf(false) }
  LightTable {
    Scaffold(
      modifier = modifier,
      topBar = {
        InkTopBar(
          title = stringResource(if (restoring) R.string.restore_title else R.string.enhance_title),
          onBack = onBack,
          busy = state.working || state.saving,
        )
      },
      bottomBar = {
        BottomPanel {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val looks =
              listOf(
                EnhanceChoice.ORIGINAL to R.string.enhance_original,
                EnhanceChoice.COLOR to R.string.enhance_color,
                EnhanceChoice.GRAY to R.string.enhance_gray,
              )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              for ((choice, label) in looks) {
                Pill(stringResource(label), selected = state.choice == choice, onClick = { onChoose(choice) }, modifier = Modifier.weight(1f))
              }
            }
            if (state.choice != EnhanceChoice.ORIGINAL) {
              val strengths =
                listOf(
                  PageEnhancer.Strength.SOFT to R.string.strength_soft,
                  PageEnhancer.Strength.NORMAL to R.string.strength_normal,
                  PageEnhancer.Strength.STRONG to R.string.strength_strong,
                )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((strength, label) in strengths) {
                  Pill(
                    stringResource(label),
                    selected = state.strength == strength,
                    onClick = { onStrength(strength) },
                    modifier = Modifier.weight(1f),
                  )
                }
              }
            }
            Text(
              stringResource(R.string.enhance_tip),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MainButton(
              stringResource(R.string.save_page),
              onClick = onSave,
              icon = R.drawable.ic_check,
              enabled = state.readable && !state.working,
              busy = state.saving,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      },
    ) { padding ->
      Box(
        Modifier.padding(padding)
          .fillMaxSize()
          .pointerInput(Unit) {
            detectTapGestures(
              onPress = {
                comparing = true
                tryAwaitRelease()
                comparing = false
              }
            )
          },
        contentAlignment = Alignment.Center,
      ) {
        val shown: Bitmap? = if (comparing) state.before else state.after ?: state.before
        if (shown != null) {
          Image(
            bitmap = shown.asImageBitmap(),
            contentDescription = stringResource(if (comparing) R.string.enhance_before else R.string.enhance_after),
            modifier = Modifier.fillMaxSize().padding(14.dp),
          )
        } else if (!state.readable) {
          Text(stringResource(R.string.error_generic), textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
        }
        Surface(
          color = Tint.Ink,
          contentColor = if (comparing) Tint.Marigold else Tint.OnInk,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
        ) {
          Text(
            stringResource(if (comparing) R.string.enhance_showing_before else R.string.enhance_hold_hint),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
          )
        }
      }
    }
  }
}

@Preview(showBackground = true, widthDp = 380, heightDp = 760, locale = "es-rMX")
@Composable
private fun EnhanceScreenPreview() {
  val page = Bitmap.createBitmap(850, 1100, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
  PlainScanTheme {
    EnhanceScreen(
      state = EnhanceState(before = page, after = page, working = false, strength = PageEnhancer.Strength.STRONG, choice = EnhanceChoice.GRAY),
      onBack = {},
      onChoose = {},
      onStrength = {},
      onSave = {},
    )
  }
}
