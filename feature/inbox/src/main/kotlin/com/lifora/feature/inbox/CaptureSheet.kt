package com.lifora.feature.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.launch
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

/**
 * Quick Capture: type anything and it lands in the Inbox.
 * Voice, camera and files arrive in later milestones and are shown disabled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureSheet(
    onDismiss: () -> Unit,
    onOpenInbox: () -> Unit = {},
    onScanReceipt: () -> Unit = {},
    onOpenLinks: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    viewModel: InboxViewModel = hiltViewModel(),
    flow: CaptureFlowViewModel = hiltViewModel(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val text by flow.text.collectAsStateWithLifecycle()
    val phase by flow.phase.collectAsStateWithLifecycle()
    val suggestion by flow.suggestion.collectAsStateWithLifecycle()
    val categories by flow.categories.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        flow.reset()
        runCatching { focus.requestFocus() }
    }
    val talking = flow.talk.collectAsStateWithLifecycle().value.started && phase == CapturePhase.Editing
    // Animate the sheet away, then remove it.
    val close: () -> Unit = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                // The talk scrolls by itself, above the place to answer.
                .then(if (talking) Modifier else Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())),
        ) {
            androidx.compose.animation.AnimatedContent(
                targetState = phase is CapturePhase.Saved || phase is CapturePhase.Added || phase is CapturePhase.Many || phase is CapturePhase.LinkSaved || phase is CapturePhase.AddedAll,
                transitionSpec = { (androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.96f)).togetherWith(androidx.compose.animation.fadeOut()) },
                label = "capture",
            ) { done ->
                if (done) {
                    val accounts by flow.accounts.collectAsStateWithLifecycle()
                    val businesses by flow.businesses.collectAsStateWithLifecycle()
                    CaptureResult(
                        phase, categories, canAddNow = true,
                        onAddNow = { e -> flow.addNow(e?.proposal) },
                        onOpenInbox = { onOpenInbox(); onDismiss() },
                        onMore = { flow.reset(); scope.launch { runCatching { focus.requestFocus() } } },
                        onDone = close,
                        onOpenLinks = { onOpenLinks(); onDismiss() },
                        accounts = accounts, businesses = businesses, place = flow.place.collectAsStateWithLifecycle().value,
                    )
                } else {
                    if (talking) ClosingOpener(onDismiss) { TalkScreen(flow, onOpenVault = { onOpenVault(); close() }) }
                    else Column {
                        val asks by flow.aiReady.collectAsStateWithLifecycle()
                        if (asks) TalkGreeting(flow) else Text(stringResource(R.string.capture_title), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.size(12.dp))
                        OutlinedTextField(
                            value = text,
                            onValueChange = flow::setText,
                            placeholder = { Text(stringResource(R.string.capture_hint)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 130.dp)
                                .focusRequester(focus),
                            shape = RoundedCornerShape(20.dp),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        )
                        Spacer(Modifier.size(6.dp))
                        val people by flow.people.collectAsStateWithLifecycle()
                        CompletionChips(text, categories, people, flow::setText)
                        val parts by flow.parts.collectAsStateWithLifecycle()
                        val aiReady by flow.aiReady.collectAsStateWithLifecycle()
                        if (!aiReady) SplitHint(parts) { flow.saveParts(parts) }
                        LinkHint(text)
                        if (!aiReady || (suggestion != null && suggestion?.kind != com.lifora.core.model.smart.SmartKind.SECRET)) LiveSuggestion(suggestion, categories)
                        if (asks) AskButton(flow)
                        Spacer(Modifier.size(6.dp))
                        val voice = com.lifora.core.ui.rememberVoiceInput { heard ->
                            val all = if (text.isBlank()) heard else "$text $heard"
                            if (asks) { flow.fromVoice = true; flow.give(all) } else flow.setText(all)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(
                                onClick = { voice() },
                                label = { Text(stringResource(R.string.capture_voice)) },
                                leadingIcon = { Icon(Icons.Outlined.Mic, null, Modifier.size(18.dp)) },
                            )
                            AssistChip(
                                onClick = onScanReceipt,
                                label = { Text(stringResource(R.string.capture_receipt)) },
                                leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)) },
                            )
                            val context = androidx.compose.ui.platform.LocalContext.current
                            val reading by viewModel.readingPhoto.collectAsStateWithLifecycle()
                            // Up to 10 photos at once (receipts, screenshots of messages): one Inbox item each.
                            val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
                                val photos = uris.mapNotNull { uri -> runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
                                if (photos.isNotEmpty()) {
                                    viewModel.capturePhotos(photos)
                                    close()
                                }
                            }
                            AssistChip(
                                onClick = { pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                enabled = !reading,
                                label = { Text(stringResource(R.string.capture_photo)) },
                                leadingIcon = { Icon(Icons.Outlined.Image, null, Modifier.size(18.dp)) },
                            )
                        }
                        Spacer(Modifier.size(16.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f))
                            if (phase == CapturePhase.Saving) {
                                androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.size(12.dp))
                            }
                            // A login / key goes to the encrypted Vault, never saved to the Inbox in the clear.
                            val secret = flow.looksSecret.collectAsStateWithLifecycle().value
                            if (asks) {
                                val link = com.lifora.core.model.records.LinkTools.onlyLink(text) != null
                                if (!secret && text.isNotBlank()) com.lifora.core.designsystem.component.GlassButton(stringResource(if (link) R.string.cap_save_link else R.string.cap_keep_inbox), flow::save)
                            } else if (secret) {
                                GradientButton(
                                    stringResource(R.string.cap_save_vault),
                                    onClick = { if (flow.stageSecret()) { onOpenVault(); close() } },
                                    icon = Icons.Outlined.Lock,
                                    enabled = text.isNotBlank(),
                                )
                            } else {
                                GradientButton(
                                    stringResource(if (com.lifora.core.model.records.LinkTools.onlyLink(text) != null) R.string.cap_save_link else R.string.capture_save),
                                    onClick = flow::save,
                                    enabled = text.isNotBlank() && phase == CapturePhase.Editing,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.size(16.dp))
        }
    }
}

@Composable
private fun DisabledChip(icon: ImageVector, label: String) {
    AssistChip(
        onClick = {},
        enabled = false,
        label = { Text(label) },
        leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) },
        modifier = Modifier.width(IntrinsicChipWidth),
    )
}

private val IntrinsicChipWidth = 104.dp
