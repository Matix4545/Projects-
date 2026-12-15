package app.plainscan.ui.enhance

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.data.PageEnhancer
import app.plainscan.ui.theme.PlainScanTheme

/**
 * Cleans up one page: the photo as taken, in colour or in black and white, at three
 * strengths. Holding a finger on the picture shows the photo as taken.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnhanceScreen(
  state: EnhanceState,
  onBack: () -> Unit,
  onChoose: (EnhanceChoice) -> Unit,
  onStrength: (PageEnhancer.Strength) -> Unit,
  onSave: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var comparing by remember { mutableStateOf(false) }
  Scaffold(
    modifier = modifier,
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
          }
        },
        title = { Text(stringResource(R.string.enhance_title)) },
        actions = {
          TextButton(onClick = onSave, enabled = state.readable && !state.working && !state.saving) {
            Text(stringResource(R.string.save))
          }
        },
      )
    },
    bottomBar = {
      Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
          Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          val looks =
            listOf(
              EnhanceChoice.ORIGINAL to R.string.enhance_original,
              EnhanceChoice.COLOR to R.string.enhance_color,
              EnhanceChoice.GRAY to R.string.enhance_gray,
            )
          SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            looks.forEachIndexed { i, (choice, label) ->
              SegmentedButton(
                selected = state.choice == choice,
                onClick = { onChoose(choice) },
                shape = SegmentedButtonDefaults.itemShape(i, looks.size),
                label = { Text(stringResource(label), maxLines = 1) },
              )
            }
          }
          if (state.choice != EnhanceChoice.ORIGINAL) {
            val strengths =
              listOf(
                PageEnhancer.Strength.SOFT to R.string.strength_soft,
                PageEnhancer.Strength.NORMAL to R.string.strength_normal,
                PageEnhancer.Strength.STRONG to R.string.strength_strong,
              )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
              strengths.forEachIndexed { i, (strength, label) ->
                SegmentedButton(
                  selected = state.strength == strength,
                  onClick = { onStrength(strength) },
                  shape = SegmentedButtonDefaults.itemShape(i, strengths.size),
                  label = { Text(stringResource(label), maxLines = 1) },
                )
              }
            }
          }
          Text(
            stringResource(R.string.enhance_tip),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
          modifier = Modifier.fillMaxSize().padding(12.dp),
        )
      } else if (!state.readable) {
        Text(stringResource(R.string.error_generic), textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
      }
      if (state.working || state.saving) CircularProgressIndicator()
      Surface(
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp),
      ) {
        Text(
          stringResource(if (comparing) R.string.enhance_showing_before else R.string.enhance_hold_hint),
          color = MaterialTheme.colorScheme.inverseOnSurface,
          style = MaterialTheme.typography.labelMedium,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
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
