package app.plainscan.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint

/** Covers the whole app until the phone's owner unlocks it. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
  LightTable {
    Surface(color = Tint.Ink, contentColor = Tint.OnInk, modifier = Modifier.fillMaxSize()) {
      Column(
        Modifier.systemBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Icon(painterResource(R.drawable.ic_lock), contentDescription = null, tint = Tint.Light, modifier = Modifier.size(76.dp))
        Spacer(Modifier.height(22.dp))
        Text(stringResource(R.string.locked_title), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
        Text(
          stringResource(R.string.locked_body),
          style = MaterialTheme.typography.bodyLarge,
          color = Tint.OnInkSoft,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(top = 8.dp, bottom = 30.dp),
        )
        MainButton(stringResource(R.string.unlock), onClick = onUnlock, modifier = Modifier.fillMaxWidth())
      }
    }
  }
}

@Preview(widthDp = 380, heightDp = 760)
@Composable
private fun LockPreview() = PlainScanTheme { LockScreen {} }
