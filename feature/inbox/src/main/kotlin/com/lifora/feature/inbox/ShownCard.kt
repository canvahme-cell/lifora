package com.lifora.feature.inbox

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.ai.Change
import com.lifora.core.ai.Found
import com.lifora.core.ai.Shown
import com.lifora.core.ai.TalkEvent
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.smart.AiChange
import com.lifora.core.ui.EntityRef
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.LocalEntityOpener
import com.lifora.core.ui.time12
import java.time.LocalDate

private val Green = Color(0xFF10B981)

/** What can be done with one line of the talk by pressing it long. */
internal class LineMenu(val copy: Boolean, val note: Boolean, val onNote: () -> Unit, val onDelete: () -> Unit)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WithMenu(text: String, menu: LineMenu?, modifier: Modifier, align: Alignment, content: @Composable () -> Unit) {
    if (menu == null) { Box(modifier, contentAlignment = align) { content() }; return }
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val more = stringResource(R.string.talk_line_menu)
    Box(modifier, contentAlignment = align) {
        Box(Modifier.clip(RoundedCornerShape(16.dp)).combinedClickable(onLongClickLabel = more, onLongClick = { open = true }, onClick = {})) { content() }
        DropdownMenu(open, { open = false }) {
            if (menu.copy) DropdownMenuItem({ Text(stringResource(R.string.talk_copy)) }, { open = false; com.lifora.core.data.capture.ClipboardHub.copy(context, "", text) })
            if (menu.note) DropdownMenuItem({ Text(stringResource(R.string.talk_as_note)) }, { open = false; menu.onNote() })
            DropdownMenuItem({ Text(stringResource(R.string.talk_delete_line), color = MaterialTheme.colorScheme.error) }, { open = false; menu.onDelete() })
        }
    }
}

/** An answer from the user's own data: a few figures, the things themselves (as they are now), and what to ask next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShownCard(s: Shown, vm: CaptureFlowViewModel, last: Boolean) {
    if (s.title.isNotBlank() || s.facts.isNotEmpty() || s.items.isNotEmpty()) GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
        if (s.title.isNotBlank()) Text(s.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
        s.facts.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { f ->
                    Column(Modifier.weight(1f).background(Brush.linearGradient(listOf(Violet.copy(alpha = 0.13f), Indigo.copy(alpha = 0.07f))), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(f.value, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(f.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        var all by rememberSaveable { mutableStateOf(false) }
        val few = if (all || s.items.size <= 6) s.items else s.items.take(5)
        few.forEach { f -> key(f.type, f.id) { FoundRow(f, vm, last) } }
        if (few.size < s.items.size) TextButton(onClick = { all = true }) { Text(stringResource(R.string.talk_show_all, LocalAppFormatter.current.number(s.items.size.toLong()))) }
    }
    if (last && s.next.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        s.next.forEach { n -> AssistChip(onClick = { vm.send(n) }, label = { Text(n) }) }
    }
}

/** One found thing. A task shows how it stands now and can be finished or moved here. */
@Composable
private fun FoundRow(f: Found, vm: CaptureFlowViewModel, last: Boolean) {
    val now by remember(f) { vm.now(f) }.collectAsStateWithLifecycle(initialValue = null)
    val opener = LocalEntityOpener.current
    val format = LocalAppFormatter.current
    val r = now?.record
    val done = now?.done == true
    val ticks = r?.kind == RecordKind.TASK || r?.kind == RecordKind.HABIT
    val late = r?.kind == RecordKind.TASK && !done && (r.dueAt ?: Long.MAX_VALUE) < System.currentTimeMillis()
    val title = r?.title ?: f.label.ifBlank { stringResource(R.string.talk_item) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { opener(EntityRef(f.type, f.id, r?.kind?.name.orEmpty())) }.padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ticks) {
                val label = stringResource(if (done) R.string.talk_undone else R.string.talk_done) + ": " + title
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Checkbox) { vm.change(Change(f, if (done) AiChange.Act.REOPEN else AiChange.Act.DONE)) }.semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(24.dp).background(if (done) Green else Color.Transparent, CircleShape).border(2.dp, if (done) Green else MaterialTheme.colorScheme.outline, CircleShape), contentAlignment = Alignment.Center) {
                        if (done) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            } else Box(Modifier.padding(horizontal = 16.dp).size(8.dp).background(Violet, CircleShape))
            Column(Modifier.weight(1f)) {
                Text(
                    title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = if (done && r?.kind == RecordKind.TASK) TextDecoration.LineThrough else null,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                val info = when {
                    done -> r?.doneAt?.let { stringResource(R.string.talk_done_at, format.dateTime(it)) }
                    late -> stringResource(R.string.talk_late, format.dateTime(r!!.dueAt!!))
                    else -> r?.dueAt?.let { format.dateTime(it) }
                }
                if (info != null) Text(info, style = MaterialTheme.typography.bodySmall, color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (last && r?.kind == RecordKind.TASK && !done) Row(Modifier.padding(start = 50.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val remind = stringResource(R.string.talk_remind_say, title)
            Small(stringResource(R.string.talk_tomorrow)) { vm.change(Change(f, AiChange.Act.MOVE, date = LocalDate.now().plusDays(1).toString())) }
            Small(stringResource(R.string.talk_remind)) { vm.send(remind) }
        }
    }
}

@Composable
private fun Small(text: String, onClick: () -> Unit) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Violet.copy(alpha = 0.1f)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** Something was done in the talk: saved, remembered, changed. */
@Composable
internal fun Event(l: TalkLine, menu: LineMenu?) {
    val (icon, text) = when (l.event) {
        TalkEvent.VAULT -> Icons.Outlined.Lock to R.string.talk_ev_vault
        TalkEvent.REMEMBERED -> Icons.Outlined.Psychology to R.string.talk_ev_remembered
        TalkEvent.FORGOT -> Icons.Outlined.Psychology to R.string.talk_ev_forgot
        TalkEvent.CHANGED -> Icons.Outlined.Check to R.string.talk_ev_changed
        TalkEvent.SKILL -> Icons.Outlined.AutoFixHigh to R.string.talk_ev_skill
        TalkEvent.UNDONE -> Icons.AutoMirrored.Outlined.Undo to R.string.talk_ev_undone
        else -> Icons.Outlined.Check to R.string.talk_ev_saved
    }
    WithMenu(l.items.joinToString("\n"), menu, Modifier.fillMaxWidth().padding(start = 34.dp), Alignment.CenterStart) {
        Row(Modifier.background(Green.copy(alpha = 0.1f), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = Green, modifier = Modifier.size(18.dp))
            Text(if (l.items.isEmpty()) stringResource(text) else stringResource(text) + ": " + l.items.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** What waits for the user's yes: changes to what is there, a fact to remember, a new skill. */
@Composable
internal fun Waiting(vm: CaptureFlowViewModel, talk: Talk) {
    if (talk.changes.isNotEmpty()) Panel(stringResource(R.string.talk_changes)) {
        val f = LocalAppFormatter.current
        talk.changes.forEach { c ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.item.label, style = MaterialTheme.typography.bodyLarge)
                    val whenTo = listOfNotNull(
                        c.date?.let { f.date(LocalDate.parse(it).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()) },
                        c.time?.let { f.time12(java.time.LocalTime.parse(it)) },
                    ).joinToString(" · ")
                    Text(
                        stringResource(when (c.act) { AiChange.Act.DONE -> R.string.talk_act_done; AiChange.Act.REOPEN -> R.string.talk_act_reopen; AiChange.Act.MOVE -> R.string.talk_act_move; AiChange.Act.REMIND -> R.string.talk_act_remind }) + if (whenTo.isEmpty()) "" else ": $whenTo",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (talk.changes.size > 1) ActionIcon(Icons.Outlined.Close, stringResource(R.string.talk_drop), { vm.dropChange(c) })
            }
        }
        YesNo(stringResource(R.string.talk_do_it), stringResource(R.string.talk_no), vm::answerChanges)
    }
    talk.offer?.let { fact ->
        Panel(stringResource(R.string.talk_remember_ask)) {
            Text(fact, style = MaterialTheme.typography.bodyLarge)
            YesNo(stringResource(R.string.talk_remember), stringResource(R.string.talk_no), vm::answerOfferToRemember)
        }
    }
    talk.skill?.let { d ->
        Panel(stringResource(if (talk.skillOffered) R.string.talk_skill_offer else R.string.talk_skill_new)) {
            LiforaTextField(d.name, { vm.changeSkill(d.copy(name = it)) }, stringResource(R.string.talk_skill_name))
            LiforaTextField(d.whenTo, { vm.changeSkill(d.copy(whenTo = it)) }, stringResource(R.string.talk_skill_when), singleLine = false)
            LiforaTextField(d.how, { vm.changeSkill(d.copy(how = it)) }, stringResource(R.string.talk_skill_how), singleLine = false, minLines = 3)
            if (vm.skillRefused.collectAsStateWithLifecycle().value) Text(stringResource(R.string.talk_skill_secret), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            YesNo(stringResource(R.string.talk_skill_keep), stringResource(R.string.talk_no), vm::answerSkill, enabled = d.complete)
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().background(Violet.copy(alpha = 0.09f), shape).border(1.dp, Violet.copy(alpha = 0.28f), shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun YesNo(yes: String, no: String, onAnswer: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        GradientButton(yes, { onAnswer(true) }, Modifier.weight(1f), enabled = enabled)
        GlassButton(no, { onAnswer(false) })
    }
}

