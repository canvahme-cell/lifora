package com.lifora.feature.inbox

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.ai.AiException
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.LinkTools
import com.lifora.core.model.smart.AiAsk
import com.lifora.core.model.smart.Batch
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.VoicePrefs
import com.lifora.core.ui.VoiceSpeaker
import com.lifora.core.ui.rememberVoiceInput
import com.lifora.feature.lock.canUseStrongBiometric
import com.lifora.feature.lock.findFragmentActivity
import com.lifora.feature.lock.showStrongBiometricPrompt
import kotlinx.coroutines.delay

/** The app is locked: what was talked about waits behind the fingerprint. */
@Composable
internal fun LockedTalk(onUnlock: (() -> Unit)?, onOpenApp: (() -> Unit)?) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().background(Violet.copy(alpha = 0.09f), shape).border(1.dp, Violet.copy(alpha = 0.28f), shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.talk_locked), style = MaterialTheme.typography.bodyMedium)
        if (onUnlock != null) GradientButton(stringResource(R.string.talk_unlock), onUnlock, icon = Icons.Outlined.Fingerprint, modifier = Modifier.fillMaxWidth())
        else if (onOpenApp != null) GradientButton(stringResource(R.string.cap_open_app), onOpenApp, modifier = Modifier.fillMaxWidth())
    }
}

internal val Pink = Color(0xFFEC4899)
internal val Violet = Color(0xFF8B5CF6)
internal val Indigo = Color(0xFF6366F1)

/** Lifora's face in the talk: a small orb that breathes while it is working something out. */
@Composable
internal fun Orb(size: Dp, busy: Boolean = false) {
    val pulse = if (!busy || LiforaThemeExtras.reduceMotion) 1f
    else rememberInfiniteTransition(label = "orb").animateFloat(0.88f, 1.08f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "o").value
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).scale(pulse).clip(CircleShape).background(Brush.linearGradient(listOf(Pink, Violet, Indigo))))
        Icon(Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
    }
}

/** Before the first words: who is listening, and the talk that was left open. */
@Composable
internal fun TalkGreeting(vm: CaptureFlowViewModel) {
    val left by vm.left.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Orb(40.dp)
            Column {
                Text(stringResource(R.string.talk_hello), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.talk_hello_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        left?.let { t ->
            AssistChip(
                onClick = vm::goOn, leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, tint = Violet, modifier = Modifier.size(18.dp)) },
                label = { Text(stringResource(R.string.talk_go_on, t.cards.first().p.title.take(28))) },
            )
        }
    }
}

/** Sends the first words. What was spoken, shared or copied goes by itself; typing is sent when the user says so. */
@Composable
internal fun AskButton(vm: CaptureFlowViewModel, mic: Boolean = false) {
    val text by vm.text.collectAsStateWithLifecycle()
    val given by vm.given.collectAsStateWithLifecycle()
    val secret by vm.looksSecret.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(given) {
        val t = given ?: return@LaunchedEffect
        if (!VoicePrefs.aiAuto(context) || t.trim().length < 3 || LinkTools.onlyLink(t) != null || Batch.split(t).size > 1) return@LaunchedEffect
        delay(if (vm.fromVoice) 350 else 1_200)
        // A bank's message or the user's own rule needs no AI.
        val known = vm.suggestion.value
        if (vm.fromVoice || known == null || known.kind == SmartKind.SECRET) vm.send(t)
    }
    if (text.isBlank() && mic) {
        val voice = rememberVoiceInput { heard -> vm.fromVoice = true; vm.give(heard) }
        GradientButton(stringResource(R.string.talk_speak), { voice() }, icon = Icons.Outlined.Mic, modifier = Modifier.fillMaxWidth())
        return
    }
    if (text.isBlank() || LinkTools.onlyLink(text) != null) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (secret) Text(stringResource(R.string.cap_ai_secret), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        GradientButton(stringResource(R.string.talk_send), { vm.send() }, icon = Icons.AutoMirrored.Outlined.Send, modifier = Modifier.fillMaxWidth())
    }
}

/** The talk: what the user said, what Lifora made of it as cards, what it still asks, and the place to answer. */
@Composable
internal fun TalkScreen(vm: CaptureFlowViewModel, onOpenVault: (() -> Unit)?, /** The whole screen: answers can be copied, kept and deleted. */ full: Boolean = false,
    /** Stands under the cards. */ after: @Composable () -> Unit = {},
    /** In place of the usual line to answer in. */ composer: (@Composable () -> Unit)? = null) {
    val talk by vm.talk.collectAsStateWithLifecycle()
    val busy by vm.aiBusy.collectAsStateWithLifecycle()
    val error by vm.aiError.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()
    val lastMine = talk.lines.lastOrNull { it.mine }?.id
    var top by remember { mutableIntStateOf(0) }
    // The newest words go to the top, so that the answer is read from its beginning.
    LaunchedEffect(lastMine, busy) { repeat(2) { withFrameNanos { } }; scroll.animateScrollTo(top) }
    val answer = talk.lines.lastOrNull { it.event == null }?.takeIf { !it.mine }
    var spoken by rememberSaveable { mutableIntStateOf(-1) }
    val context = LocalContext.current
    LaunchedEffect(answer?.id) {
        if (answer != null && answer.id != spoken) {
            spoken = answer.id
            if (vm.fromVoice && VoicePrefs.readBack(context)) VoiceSpeaker.say(context, answer.text.replace(Regex("[*#_`]+"), ""))
        }
    }
    Column(if (full) Modifier.fillMaxSize() else Modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f, fill = full).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The cards belong to the last answer, so what was said before stands above them.
            talk.lines.forEach { l ->
                val menu = if (full) LineMenu(copy = l.event == null, note = !l.mine && l.event == null && !l.private, onNote = { vm.keepAsNote(l) }, onDelete = { vm.deleteLine(l.id) }) else null
                when {
                    l.event != null -> Event(l, menu)
                    l.mine -> Mine(l.text, if (l.id == lastMine) Modifier.onGloballyPositioned { top = it.positionInParent().y.toInt() } else Modifier, menu)
                    else -> {
                        Lifora(if (l.id == answer?.id) l.text.lines().let { a -> if (talk.asks.isEmpty()) a else a.dropLast(1) }.joinToString("\n") else l.text, menu = menu)
                        l.shown?.let { ShownCard(it, vm, last = l.id == answer?.id && !busy) }
                    }
                }
            }
            if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                Orb(26.dp, busy = true)
                Text(stringResource(if (talk.cards.isEmpty()) R.string.talk_looking else R.string.talk_changing), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            error?.takeIf { !busy }?.let {
                Column {
                    Lifora(stringResource(if (it == AiException.Kind.NO_KEY.name) R.string.inbox_ai_no_key else R.string.cap_ai_failed), problem = true)
                    TextButton(onClick = vm::retry, modifier = Modifier.padding(start = 26.dp)) { Text(stringResource(R.string.cap_ai_again)) }
                }
            }
            val waiting by vm.namesWaiting.collectAsStateWithLifecycle()
            if (waiting && !busy && (talk.cards.any { it.p.kind == SmartKind.SECRET } || VAULT.any { talk.words.contains(it, ignoreCase = true) })) VaultNames(vm)
            if (!busy) Waiting(vm, talk)
            TalkCards(vm, onOpenVault) { if (!busy) talk.asks.forEach { Question(it) { a -> vm.send(a) } } }
            // Only for something to keep, or when the AI could not be asked: an answered question does not belong in the Inbox.
            after()
            if (!full && !busy && (talk.cards.isNotEmpty() || error != null) && talk.words.isNotBlank() && talk.cards.none { it.p.kind == SmartKind.SECRET } && "•••" !in talk.words) {
                TextButton(onClick = vm::keepWords, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.cap_keep_inbox)) }
            }
        }
        if (composer != null) composer()
        else Composer(vm, busy, answering = talk.cards.isNotEmpty() || talk.asks.isNotEmpty() || talk.changes.isNotEmpty())
    }
}

/** Only decides whether the offer below is shown. */
private val VAULT = listOf("ভল্ট", "ভোল্ট", "vault")

/** Lets Lifora read the names in the Vault, once: a fingerprint, or the master password. The Vault stays locked. */
@Composable
private fun VaultNames(vm: CaptureFlowViewModel) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val finger = remember { vm.vaultFingerprint && activity != null && canUseStrongBiometric(context) }
    val problem by vm.namesError.collectAsStateWithLifecycle()
    var typing by rememberSaveable { mutableStateOf(false) }
    // Never saved with the screen.
    var password by remember { mutableStateOf("") }
    val again = stringResource(R.string.talk_names_again)
    val title = stringResource(R.string.talk_names_title)
    val sub = stringResource(R.string.talk_names_desc)
    val usePassword = stringResource(R.string.talk_names_password)
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().background(Violet.copy(alpha = 0.09f), shape).border(1.dp, Violet.copy(alpha = 0.28f), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (typing || !finger) {
            LiforaTextField(password, { password = it }, stringResource(R.string.talk_names_master), keyboardType = KeyboardType.Password, visualTransformation = PasswordVisualTransformation(), isError = problem != null)
            GradientButton(stringResource(R.string.talk_names_ok), { val p = password; password = ""; vm.readNames(p, again) }, enabled = password.isNotEmpty(), modifier = Modifier.fillMaxWidth())
        } else {
            GradientButton(stringResource(R.string.talk_names_finger), { showStrongBiometricPrompt(activity!!, title, sub, usePassword) { vm.readNames(null, again) } }, icon = Icons.Outlined.Fingerprint, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { typing = true }) { Text(usePassword) }
        }
        if (problem != null) Text(stringResource(R.string.talk_names_wrong), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** Signs of Markdown; plain sentences are shown as they are. */
private val MARKS = Regex("(?m)^\\s*([-*#>]|\\d+[.)])\\s|\\*\\*|\\n\\s*\\n")

@Composable
private fun Mine(text: String, modifier: Modifier, menu: LineMenu? = null) {
    WithMenu(text, menu, modifier.fillMaxWidth().padding(start = 48.dp), Alignment.CenterEnd) {
        Text(
            text, color = Color.White, style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.background(Brush.linearGradient(listOf(Indigo, Violet)), RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun Lifora(text: String, problem: Boolean = false, menu: LineMenu? = null) {
    if (text.isBlank()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(end = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Orb(26.dp)
        if (problem) Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 2.dp))
        else WithMenu(text, menu, Modifier.weight(1f).padding(top = 2.dp), Alignment.CenterStart) { if (MARKS.containsMatchIn(text)) com.lifora.core.ui.MarkdownText(text) else Text(text, style = MaterialTheme.typography.bodyLarge) }
    }
}

/** Something Lifora has to know, with the likely answers to tap. Any other answer is said or typed below. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Question(q: AiAsk, onAnswer: (String) -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().background(Violet.copy(alpha = 0.09f), shape).border(1.dp, Violet.copy(alpha = 0.28f), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(q.text, style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            q.options.forEach { o -> GlassButton(o, { onAnswer(o) }) }
        }
    }
}

/** Where the user answers: by voice, which is sent at once, or in writing. */
@Composable
internal fun Composer(vm: CaptureFlowViewModel, busy: Boolean, answering: Boolean = false) {
    val hint = stringResource(if (answering) R.string.talk_hint else R.string.talk_hint_ask)
    val text by vm.text.collectAsStateWithLifecycle()
    val voice = rememberVoiceInput { heard -> vm.fromVoice = true; if (vm.aiBusy.value) vm.setText(heard) else vm.send(listOf(text, heard).filter { it.isNotBlank() }.joinToString(" ").also { vm.setText("") }) }
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape).padding(start = 16.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.weight(1f).heightIn(min = 44.dp, max = 120.dp), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            BasicTextField(
                text, vm::setText, modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(Violet), maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { vm.send() }),
            )
        }
        if (text.isBlank()) Round(Icons.Outlined.Mic, stringResource(R.string.capture_voice), listOf(Pink, Violet), !busy) { voice() }
        else Round(Icons.AutoMirrored.Outlined.Send, stringResource(R.string.talk_send), listOf(Violet, Indigo), !busy) { vm.send() }
    }
}

@Composable
internal fun Round(icon: ImageVector, label: String, colors: List<Color>, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).alpha(if (on) 1f else 0.45f).clip(CircleShape).background(Brush.linearGradient(colors)).clickable(enabled = on, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(21.dp)) }
}
