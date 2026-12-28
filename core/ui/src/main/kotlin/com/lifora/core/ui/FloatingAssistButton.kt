package com.lifora.core.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The assistant's floating button on Lifora's main screens:
 * - **tap** opens its window ([onOpen]), to speak, type or add something,
 * - **hold** listens while the finger is down and sends the words on release (like a voice message),
 * - **drag** moves it; it settles at the nearer side and stays there.
 *
 * [onText] gets the words said while it was held. [waiting]: something is unfinished in its window, shown as a dot.
 */
@Composable
fun FloatingAssistButton(onOpen: () -> Unit, onText: (String) -> Unit, modifier: Modifier = Modifier, waiting: Boolean = false) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic = rememberVoiceHaptic()
    val openSheet by androidx.compose.runtime.rememberUpdatedState(onOpen)
    val engine = rememberVoiceEngine()
    var holding by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    val label = stringResource(if (waiting) R.string.assist_fab_waits else R.string.voice_fab)
    val size = 54.dp

    // After a hold: wait for the last words, then hand them over.
    LaunchedEffect(finishing, engine.phase) {
        if (finishing && (engine.phase == VoicePhase.STOPPED || engine.phase == VoicePhase.ERROR)) {
            finishing = false
            val words = engine.text
            // The pill is gone now, so say why no words came.
            if (words.isBlank()) engine.error?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
            engine.clear()
            engine.dropRecognizer()
            if (words.isNotBlank()) onText(words)
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val sizePx = with(density) { size.toPx() }
        val margin = with(density) { 10.dp.toPx() }
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val (side0, y0) = remember { VoicePrefs.micSpot(context) }
        val x = remember { Animatable(if (side0 < 0.5f) margin else w - sizePx - margin) }
        val y = remember { Animatable((y0 * h).coerceIn(h * 0.1f, h * 0.84f)) }
        val pressScale by animateFloatAsState(if (holding) 1.25f + engine.level * 0.25f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "press")

        // The hold pill: what is being heard, above the bottom of the screen.
        AnimatedVisibility(
            holding || finishing, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 120.dp),
        ) {
            VoiceHoldPill(engine, Modifier.fillMaxWidth())
        }

        Box(
            Modifier
                .offset { IntOffset(x.value.roundToInt(), y.value.roundToInt()) }
                .size(size)
                .scale(pressScale)
                .shadow(14.dp, CircleShape, ambientColor = Color(0xFF8B5CF6), spotColor = Color(0xFF8B5CF6))
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFFEC4899), Color(0xFF8B5CF6), Color(0xFF6366F1))))
                .alpha(0.97f)
                .semantics {
                    contentDescription = label
                    onClick(label) { openSheet(); true }
                }
                .pointerInput(w, h) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        // Up before the long-press time: a tap; moved: a drag; still down: hold to talk.
                        var dragStart: androidx.compose.ui.input.pointer.PointerInputChange? = null
                        var tapped = false
                        val decided = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            val c = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            if (c != null) dragStart = c else tapped = currentEvent.changes.any { !it.pressed }
                            true
                        }
                        when {
                            dragStart != null -> {
                                drag(dragStart!!.id) { change ->
                                    val d = change.positionChange()
                                    scope.launch {
                                        x.snapTo((x.value + d.x).coerceIn(0f, w - sizePx))
                                        y.snapTo((y.value + d.y).coerceIn(h * 0.08f, h * 0.86f))
                                    }
                                    change.consume()
                                }
                                // Settle at the nearer side and remember the place.
                                val right = x.value + sizePx / 2 > w / 2
                                scope.launch {
                                    x.animateTo(if (right) w - sizePx - margin else margin, spring(Spring.DampingRatioMediumBouncy))
                                    VoicePrefs.setMicSpot(context, if (right) 1f else 0f, y.value / h)
                                }
                            }
                            tapped -> openSheet()
                            decided == null -> {
                                // Held: talk while the finger is down (needs the microphone allowed; else the sheet asks).
                                val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (!ok || !engine.available) {
                                    openSheet()
                                } else {
                                    haptic(HAPTIC_START)
                                    engine.clear()
                                    holding = true
                                    engine.start()
                                    do {
                                        val e = awaitPointerEvent()
                                        e.changes.forEach { it.consume() }
                                    } while (e.changes.any { it.pressed })
                                    holding = false
                                    finishing = true
                                    haptic(HAPTIC_END)
                                    engine.stop()
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (holding) Icons.Outlined.Mic else Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        if (waiting) Box(
            Modifier.offset { IntOffset((x.value + sizePx * 0.72f).roundToInt(), y.value.roundToInt()) }.size(15.dp).clip(CircleShape)
                .background(Color.White).padding(2.dp).clip(CircleShape).background(Color(0xFFF59E0B)),
        )
    }
}
