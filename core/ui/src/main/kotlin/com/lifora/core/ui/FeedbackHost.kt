package com.lifora.core.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.common.Feedback
import com.lifora.core.common.FeedbackEvent
import com.lifora.core.common.FeedbackKind
import kotlinx.coroutines.delay

private fun FeedbackKind.colors(): List<Color> = when (this) {
    FeedbackKind.CREATED, FeedbackKind.ADDED -> listOf(Color(0xFF059669), Color(0xFF10B981))
    FeedbackKind.SAVED -> listOf(Color(0xFF2563EB), Color(0xFF06B6D4))
    FeedbackKind.DELETED -> listOf(Color(0xFFDC2626), Color(0xFFF97316))
    FeedbackKind.PAID -> listOf(Color(0xFF7C3AED), Color(0xFFDB2777))
    FeedbackKind.DONE -> listOf(Color(0xFF16A34A), Color(0xFF84CC16))
    FeedbackKind.INFO -> listOf(Color(0xFF4F46E5), Color(0xFF6366F1))
    FeedbackKind.WARNING -> listOf(Color(0xFFD97706), Color(0xFFF59E0B))
}

private fun FeedbackKind.icon(): ImageVector = when (this) {
    FeedbackKind.CREATED -> Icons.Outlined.AddCircle
    FeedbackKind.ADDED -> Icons.Outlined.PlaylistAdd
    FeedbackKind.SAVED -> Icons.Outlined.Edit
    FeedbackKind.DELETED -> Icons.Outlined.DeleteOutline
    FeedbackKind.PAID -> Icons.Outlined.Payments
    FeedbackKind.DONE -> Icons.Outlined.CheckCircle
    FeedbackKind.INFO -> Icons.Outlined.Info
    FeedbackKind.WARNING -> Icons.Outlined.WarningAmber
}

/**
 * Shows each [Feedback] message as a colourful card that drops in from the top, stays about three seconds (longer
 * when it has a button), and leaves by itself or when swiped up. Messages wait their turn; none are lost.
 */
@Composable
fun FeedbackHost(modifier: Modifier = Modifier) {
    val queue = remember { mutableStateListOf<FeedbackEvent>() }
    var current by remember { mutableStateOf<FeedbackEvent?>(null) }
    var visible by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) { Feedback.events.collect { queue.add(it) } }
    LaunchedEffect(queue.size, current) {
        if (current == null && queue.isNotEmpty()) {
            current = queue.removeAt(0)
            visible = true
            runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        }
    }
    LaunchedEffect(current, visible) {
        val e = current ?: return@LaunchedEffect
        if (visible) {
            delay(if (e.action != null) 4_500 else 2_800)
            visible = false
        }
        delay(320)
        if (!visible && current === e) current = null
    }
    Box(modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = 12.dp, end = 12.dp, top = 60.dp, bottom = 6.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = visible && current != null,
            enter = slideInVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) { -it * 2 } +
                fadeIn(tween(180)) + scaleIn(initialScale = 0.9f),
            exit = slideOutVertically(tween(260)) { -it * 2 } + fadeOut(tween(220)),
        ) {
            val e = current ?: return@AnimatedVisibility
            FeedbackCard(e, onDismiss = { visible = false })
        }
    }
}

@Composable
private fun FeedbackCard(e: FeedbackEvent, onDismiss: () -> Unit) {
    var drag by remember { mutableStateOf(0f) }
    val title = when {
        e.titleRes != 0 -> stringResource(e.titleRes, *e.args.toTypedArray())
        else -> e.title
    }
    val colors = e.kind.colors()
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .shadow(16.dp, shape, ambientColor = colors.first(), spotColor = colors.first())
            .clip(shape)
            .background(Brush.linearGradient(colors))
            .draggable(rememberDraggableState { d -> drag += d }, Orientation.Vertical, onDragStopped = { if (drag < -30f) onDismiss(); drag = 0f })
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
            Icon(e.kind.icon(), null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (e.detail.isNotBlank()) Text(e.detail, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val act = e.action
        if (act != null && e.actionRes != 0) {
            TextButton(onClick = { act(); onDismiss() }) {
                Text(stringResource(e.actionRes), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}
