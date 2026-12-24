package com.lifora.core.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import kotlinx.coroutines.delay

/**
 * Which language the microphone listens in: "bn" or "en". Bangla unless the user switched to English (whatever the
 * app's own language), because most speaking is in Bangla. Kept on the phone.
 */
object VoiceLang {
    private fun prefs(c: Context) = c.getSharedPreferences("voice", Context.MODE_PRIVATE)
    fun get(c: Context): String = prefs(c).getString("lang", "").orEmpty()
    fun set(c: Context, v: String) = prefs(c).edit().putString("lang", v).apply()

    /** The language used: the last one chosen, otherwise Bangla. */
    fun effective(c: Context): String = get(c).ifEmpty { "bn" }

    fun tag(lang: String): String = if (lang == "en") "en-US" else "bn-BD"
}

/**
 * Speech to text with the phone's own recognizer (Google; free). Opens Lifora's voice sheet: Bangla by default with a
 * বাংলা ⇄ English switch, the words appear while you speak, and you can correct them before they are used. When the
 * phone has no recognizer that works inside apps, Google's own voice window opens instead (same language). The
 * returned function opens it; false means the phone has no speech recognition at all.
 *
 * [preview] is shown under the words while speaking (e.g. what Lifora will make of them).
 */
@Composable
fun rememberVoiceInput(preview: (@Composable (String) -> Unit)? = null, onText: (String) -> Unit): () -> Boolean {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val popup = rememberGoogleVoicePopup(onText)
    if (open) VoiceSheet(onText = { open = false; onText(it) }, onFallback = { open = false; popup() }, onDismiss = { open = false }, preview = preview)
    return remember(popup) {
        {
            if (VoiceEngine.canListen(context)) { open = true; true } else popup()
        }
    }
}

/** Google's own voice window, listening in the chosen language (the fallback, and for phones without in-app recognition). */
@Composable
fun rememberGoogleVoicePopup(onText: (String) -> Unit): () -> Boolean {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?.let { onText(com.lifora.core.model.smart.SpokenNumbers.normalize(it)) }
    }
    return remember(launcher) {
        {
            val tag = VoiceLang.tag(VoiceLang.effective(context))
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            try {
                launcher.launch(intent)
                true
            } catch (e: ActivityNotFoundException) {
                false
            }
        }
    }
}

/** A microphone button; what is heard is passed to [onText]. The language is switched inside the voice sheet. */
@Composable
fun VoiceMic(onText: (String) -> Unit) {
    val voice = rememberVoiceInput(onText = onText)
    ActionIcon(Icons.Outlined.Mic, stringResource(R.string.voice_speak), { voice() })
}

/** A short buzz, when the user has not turned them off. */
@Composable
fun rememberVoiceHaptic(): (Int) -> Unit {
    val view = LocalView.current
    val context = LocalContext.current
    return remember(view) { { type -> if (VoicePrefs.haptics(context)) view.performHapticFeedback(type) } }
}

internal val HAPTIC_START get() = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
internal val HAPTIC_TICK get() = HapticFeedbackConstants.CLOCK_TICK
internal val HAPTIC_END get() = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.VIRTUAL_KEY

/** Pink to violet while listening, grey when stopped. */
private val LIVE = listOf(Color(0xFFEC4899), Color(0xFF8B5CF6))
private val IDLE = listOf(Color(0xFF94A3B8), Color(0xFF64748B))

/** "0:12" for a timer, in the app's digits. */
@Composable
private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val text = "%d:%02d".format(s / 60, s % 60)
    return LocalAppFormatter.current.digits(text)
}

/**
 * The microphone orb: breathes while waiting, grows with the voice, and a ring counts down the last half minute
 * before listening stops by itself.
 */
@Composable
fun VoiceOrb(engine: VoiceEngine, size: androidx.compose.ui.unit.Dp = 92.dp, onClick: (() -> Unit)? = null) {
    val active = engine.active && engine.error == null
    val still = LiforaThemeExtras.reduceMotion
    val breathe = if (still) 1f else rememberInfiniteTransition(label = "breathe").animateFloat(
        1f, 1.06f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "b",
    ).value
    val voice by animateFloatAsState(if (active) 1f + engine.level * 0.28f else 1f, label = "voice")
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(active) { while (active) { now = SystemClock.elapsedRealtime(); delay(250) } }
    val quiet = now - engine.lastHeard
    val countdown = if (active && quiet > VoiceEngine.IDLE_LIMIT_MS - 30_000) ((VoiceEngine.IDLE_LIMIT_MS - quiet).coerceAtLeast(0) / 30_000f) else null
    val ringColor = MaterialTheme.colorScheme.error
    Box(Modifier.size(size + 24.dp), contentAlignment = Alignment.Center) {
        // Soft glow behind the orb, bigger when the voice is louder.
        if (active) {
            Box(
                Modifier.size(size).scale((if (engine.phase == VoicePhase.HEARING) voice * 1.18f else breathe * 1.08f))
                    .clip(CircleShape).background(Brush.radialGradient(listOf(LIVE[1].copy(alpha = 0.35f), Color.Transparent))),
            )
        }
        Box(
            Modifier.size(size).scale(if (engine.phase == VoicePhase.HEARING) voice else if (active) breathe else 1f).clip(CircleShape)
                .background(Brush.linearGradient(if (active) LIVE else IDLE))
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Mic, null, tint = Color.White, modifier = Modifier.size(size * 0.44f))
        }
        if (countdown != null) {
            Canvas(Modifier.size(size + 14.dp)) {
                drawArc(ringColor, -90f, 360f * countdown, false, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

/** Bars that move with the voice (the last few seconds), flat and grey when not listening. */
@Composable
fun VoiceWave(engine: VoiceEngine, modifier: Modifier = Modifier) {
    val active = engine.active && engine.error == null
    val c1 = if (active) LIVE[0] else MaterialTheme.colorScheme.outlineVariant
    val c2 = if (active) LIVE[1] else MaterialTheme.colorScheme.outlineVariant
    val values = engine.levels.toList()
    Canvas(modifier.fillMaxWidth().height(36.dp)) {
        val n = values.size.coerceAtLeast(1)
        val gap = 3.dp.toPx()
        val w = ((size.width - gap * (n - 1)) / n).coerceAtLeast(2f)
        values.forEachIndexed { i, v ->
            val h = (size.height * (0.12f + 0.88f * (if (active) v else 0f))).coerceAtLeast(3.dp.toPx())
            val x = i * (w + gap)
            val t = i / (n - 1f).coerceAtLeast(1f)
            drawRoundRect(
                color = androidx.compose.ui.graphics.lerp(c1, c2, t).copy(alpha = 0.35f + 0.65f * (i + 1f) / n),
                topLeft = Offset(x, (size.height - h) / 2),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
    }
}

/** What the engine is doing, in a few words. */
@Composable
private fun statusText(engine: VoiceEngine): String = when {
    engine.error != null -> stringResource(engine.error!!)
    engine.phase == VoicePhase.WRITING -> stringResource(R.string.voice_ai_writing)
    engine.phase == VoicePhase.STARTING -> stringResource(R.string.voice_starting)
    engine.phase == VoicePhase.HEARING -> stringResource(R.string.voice_hearing)
    engine.active -> stringResource(
        when (engine.lang) {
            "en" -> R.string.voice_listening_en
            "auto" -> R.string.voice_listening_auto
            else -> R.string.voice_listening_bn
        },
    )
    engine.text.isNotBlank() -> stringResource(R.string.voice_check)
    else -> stringResource(R.string.voice_paused)
}

/**
 * The voice sheet: listens at once in the chosen language and keeps listening through pauses until Stop is tapped
 * (or a minute passes with nothing said). The words appear as they come; each sentence can be undone or swapped for
 * another guess; tapping the words stops listening so they can be corrected (no words are doubled). Corrections made
 * by hand are learned. বাংলা ⇄ English (⇄ Auto on Android 14+) switches the language.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSheet(
    onText: (String) -> Unit,
    onFallback: () -> Unit,
    onDismiss: () -> Unit,
    preview: (@Composable (String) -> Unit)? = null,
    title: String? = null,
) {
    val context = LocalContext.current
    val engine = rememberVoiceEngine()
    val haptic = rememberVoiceHaptic()
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok
        denied = !ok
        if (ok) engine.start()
    }
    LaunchedEffect(Unit) {
        if (!engine.available) { onFallback(); return@LaunchedEffect }
        if (allowed) engine.start() else ask.launch(Manifest.permission.RECORD_AUDIO)
    }
    // Buzz when listening starts, at each sentence, and when it stops.
    var startedOnce by remember { mutableStateOf(false) }
    LaunchedEffect(engine.phase) {
        when (engine.phase) {
            VoicePhase.LISTENING -> if (!startedOnce) { startedOnce = true; haptic(HAPTIC_START) }
            VoicePhase.STOPPED -> if (startedOnce) haptic(HAPTIC_END)
            else -> Unit
        }
    }
    var seen by remember { mutableIntStateOf(0) }
    LaunchedEffect(engine.segments.size) {
        if (engine.segments.size > seen && startedOnce) haptic(HAPTIC_TICK)
        seen = engine.segments.size
    }
    // Words corrected by hand: what they were when editing began (to learn the swaps).
    var editedFrom by remember { mutableStateOf<String?>(null) }
    fun learnEdits() {
        editedFrom?.let { VoicePrefs.learn(context, com.lifora.core.model.smart.VoiceLearning.swaps(it, engine.text)) }
        editedFrom = null
    }
    val focus = remember { FocusRequester() }
    var wantFocus by remember { mutableStateOf(false) }

    val close = { engine.release(); onDismiss() }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Language (Bangla by default) and how it is listening (offline / what was heard).
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (title != null) {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(
                    Modifier.then(if (title == null) Modifier.weight(1f) else Modifier).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val langs = buildList {
                        add("bn" to "বাংলা"); add("en" to "English")
                        if (VoiceEngine.autoLanguageAvailable) add("auto" to stringResource(R.string.voice_lang_auto))
                    }
                    langs.forEach { (code, label) ->
                        FilterChip(engine.lang == code, { if (allowed) engine.switchLanguage(code) }, label = { Text(label) })
                    }
                }
                if (engine.offline && !engine.cloud) {
                    Icon(Icons.Outlined.CloudOff, stringResource(R.string.voice_offline_badge), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp).size(18.dp))
                }
            }
            // Who listens: the phone or the user's AI, one tap apart (shown once an AI account that hears is set up).
            val aiReady by CloudSpeech.ready.collectAsState()
            if (aiReady == true && android.speech.SpeechRecognizer.isRecognitionAvailable(context)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val can = allowed && engine.phase != VoicePhase.WRITING
                    FilterChip(
                        !engine.cloud, { engine.switchListener(ai = false) }, label = { Text(stringResource(R.string.voice_by_phone)) }, enabled = can,
                        leadingIcon = { Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(16.dp)) },
                    )
                    FilterChip(
                        engine.cloud, { engine.switchListener(ai = true) }, label = { Text(stringResource(R.string.voice_by_ai)) }, enabled = can,
                        leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp)) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            VoiceOrb(engine, onClick = {
                if (!allowed) ask.launch(Manifest.permission.RECORD_AUDIO)
                else if (engine.active) engine.stop() else { learnEdits(); engine.start() }
            })
            VoiceWave(engine, Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(6.dp))
            // Status and timer.
            var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
            LaunchedEffect(engine.active) { while (engine.active) { now = SystemClock.elapsedRealtime(); delay(500) } }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Text(
                    if (denied && !allowed) stringResource(R.string.voice_err_permission) else statusText(engine),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (engine.error != null || (denied && !allowed)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (engine.startedAt > 0 && engine.active) {
                    Text(
                        "  ·  " + clock(now - engine.startedAt),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                engine.detected?.takeIf { engine.lang == "auto" }?.let {
                    Text("  ·  " + if (it == "en") "EN" else "বাং", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(12.dp))

            // The words: shown live while listening (tap to stop and correct), editable once stopped.
            AnimatedContent(if (engine.phase == VoicePhase.WRITING) null else engine.active, transitionSpec = { fadeIn().togetherWith(fadeOut()) }, label = "words") { listening ->
                if (listening == null) {
                    // The AI is writing the recording down; what was there before stays visible.
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 76.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(18.dp)).padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text(engine.text.ifBlank { stringResource(R.string.voice_ai_writing) }, style = MaterialTheme.typography.titleMedium)
                    }
                } else if (listening) {
                    val faint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    val editHint = stringResource(R.string.voice_tap_to_edit)
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 76.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                            .clickable(onClickLabel = editHint) {
                                if (engine.cloud) { engine.stop(); return@clickable }
                                engine.pause()
                                editedFrom = engine.text
                                wantFocus = true
                            }
                            .padding(14.dp),
                    ) {
                        if (engine.live.isBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (engine.cloud) Text(stringResource(R.string.voice_ai_hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                ExampleHint()
                            }
                        } else {
                            Text(
                                buildAnnotatedString {
                                    append(engine.text)
                                    if (engine.partial.isNotBlank()) {
                                        if (engine.text.isNotBlank()) append(" ")
                                        withStyle(SpanStyle(color = faint, fontStyle = FontStyle.Italic)) { append(engine.partial) }
                                    }
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Icon(Icons.Outlined.Edit, null, tint = faint, modifier = Modifier.align(Alignment.TopEnd).size(16.dp))
                    }
                } else {
                    LiforaTextField(
                        engine.text, { engine.setText(it) },
                        stringResource(R.string.voice_heard),
                        modifier = Modifier.focusRequester(focus).onFocusChanged { if (it.isFocused && editedFrom == null) editedFrom = engine.text },
                        singleLine = false, minLines = 2,
                    )
                    LaunchedEffect(wantFocus) { if (wantFocus) { runCatching { focus.requestFocus() }; wantFocus = false } }
                }
            }

            // Other guesses for the last sentence: one tap swaps it.
            val last = engine.segments.lastOrNull()
            AnimatedVisibility(last != null && last.alternatives.isNotEmpty(), enter = fadeIn() + slideInVertically { it / 2 }) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.voice_or), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    last?.alternatives?.forEach { alt ->
                        AssistChip(onClick = { engine.useAlternative(alt) }, label = { Text(alt, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
            }
            if (preview != null && engine.live.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth()) { preview(engine.live) }
            }
            Spacer(Modifier.height(8.dp))

            // Stop / say more, undo the last sentence, clear, Google's window.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (engine.active) {
                    TextButton(onClick = engine::stop) {
                        Icon(Icons.Outlined.Stop, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.voice_stop), color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    TextButton(enabled = engine.phase != VoicePhase.WRITING, onClick = {
                        if (!allowed) { ask.launch(Manifest.permission.RECORD_AUDIO); return@TextButton }
                        learnEdits()
                        engine.start()
                    }) {
                        Icon(Icons.Outlined.Mic, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(if (engine.text.isBlank()) R.string.voice_again else R.string.voice_more))
                    }
                }
                if (engine.segments.size > 1) {
                    ActionIcon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.voice_undo_last), { engine.removeLast() })
                }
                if (engine.text.isNotBlank()) TextButton(onClick = { engine.clear(); editedFrom = null }) { Text(stringResource(R.string.voice_clear)) }
                if (engine.canRetry) TextButton(onClick = engine::retry) { Text(stringResource(R.string.voice_ai_retry)) }
                Spacer(Modifier.weight(1f))
                if (engine.error == R.string.voice_err_language || engine.error == R.string.voice_err_other) {
                    TextButton(onClick = { engine.release(); onFallback() }) { Text(stringResource(R.string.voice_google)) }
                }
            }
            // Recording for the AI: the words come only after stopping, so that is the main button until then.
            if (engine.cloud && (engine.active || engine.phase == VoicePhase.WRITING)) GradientButton(
                stringResource(if (engine.active) R.string.voice_ai_stop else R.string.voice_ai_writing), engine::stop,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), enabled = engine.active,
            ) else GradientButton(
                stringResource(R.string.voice_use), {
                    val words = engine.live
                    engine.pause()
                    learnEdits()
                    engine.release()
                    onText(words.trim())
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), enabled = engine.live.isNotBlank(),
            )
        }
    }
}

/** "Try saying: …" — a different example every few seconds, until something is said. */
@Composable
private fun ExampleHint() {
    val examples = stringArrayResource(R.array.voice_examples)
    var i by remember { mutableIntStateOf(0) }
    val still = LiforaThemeExtras.reduceMotion
    LaunchedEffect(examples.size) { if (!still) while (true) { delay(3_500); i = (i + 1) % examples.size.coerceAtLeast(1) } }
    Column {
        Text(stringResource(R.string.voice_try), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AnimatedContent(examples.getOrElse(i) { "" }, transitionSpec = { (fadeIn() + slideInVertically { it / 2 }).togetherWith(fadeOut()) }, label = "example") { e ->
            Text("“$e”", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
        }
    }
}

/**
 * Hold-to-talk for the floating microphone: listening while the finger is down, shown in a small pill with the wave
 * and the words; on release the words are finished and passed on.
 */
@Composable
fun VoiceHoldPill(engine: VoiceEngine, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.inverseSurface)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = engine.live },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (engine.active) LIVE[0] else IDLE[0]))
            Spacer(Modifier.width(8.dp))
            if (engine.cloud) {
                Icon(Icons.Outlined.AutoAwesome, stringResource(R.string.voice_by_ai), tint = LIVE[0], modifier = Modifier.padding(end = 6.dp).size(16.dp))
            }
            Text(
                if (engine.error != null) stringResource(engine.error!!) else stringResource(if (engine.phase == VoicePhase.WRITING) R.string.voice_ai_writing else R.string.voice_hold_release),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.inverseOnSurface,
            )
        }
        VoiceWave(engine, Modifier.padding(vertical = 4.dp))
        if (engine.live.isNotBlank()) {
            Text(engine.live, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.inverseOnSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
