package com.lifora.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.theme.LocalReduceMotion
import kotlinx.coroutines.delay

/** Springy "press in, bounce back" scale for anything tappable. */
fun Modifier.pressScale(interaction: InteractionSource, pressedScale: Float = 0.95f): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Fades and lifts content in when it first appears. [index] staggers items in a list.
 * Runs once per [key]; with reduced motion the content simply appears.
 */
fun Modifier.reveal(index: Int = 0, key: Any? = Unit): Modifier = composed {
    if (LocalReduceMotion.current) return@composed this
    var shown by rememberSaveable(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        if (!shown) {
            delay(index.coerceAtMost(10) * 55L)
            shown = true
        }
    }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "reveal",
    )
    val lift = with(LocalDensity.current) { 28.dp.toPx() }
    graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * lift
        val s = 0.96f + 0.04f * progress
        scaleX = s
        scaleY = s
    }
}

/** A number that counts up/down to its new value. */
@Composable
fun animatedLong(target: Long, durationMillis: Int = 900): Long {
    if (LocalReduceMotion.current) return target
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) {
        anim.animateTo(target.toFloat(), tween(durationMillis, easing = FastOutSlowInEasing))
    }
    return anim.value.toLong()
}
