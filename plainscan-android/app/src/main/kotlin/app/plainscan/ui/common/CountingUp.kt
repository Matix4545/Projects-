package app.plainscan.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.math.BigDecimal
import java.math.RoundingMode

/** [amount], counted up to from zero the first time it is shown. */
@Composable
fun countingUp(amount: BigDecimal): BigDecimal {
  var counted by rememberSaveable { mutableStateOf(false) }
  val part = remember { Animatable(if (counted) 1f else 0f) }
  LaunchedEffect(Unit) {
    part.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    counted = true
  }
  return if (part.value >= 1f) amount else amount.multiply(part.value.toBigDecimal()).setScale(amount.scale(), RoundingMode.DOWN)
}
