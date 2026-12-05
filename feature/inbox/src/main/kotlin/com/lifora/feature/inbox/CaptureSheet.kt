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
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

/**
 * Quick Capture: type anything and it lands in the Inbox.
 * Voice, camera and files arrive in later milestones and are shown disabled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureSheet(
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onScanReceipt: () -> Unit = {},
    viewModel: InboxViewModel = hiltViewModel(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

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
                .imePadding(),
        ) {
            Text(stringResource(R.string.capture_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.size(12.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.capture_hint)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 130.dp)
                    .focusRequester(focus),
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Spacer(Modifier.size(12.dp))
            val voice = com.lifora.core.ui.rememberVoiceInput { heard -> text = if (text.isBlank()) heard else "$text $heard" }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = { voice() },
                    label = { Text(stringResource(R.string.capture_voice)) },
                    leadingIcon = { Icon(Icons.Outlined.Mic, null, Modifier.size(18.dp)) },
                    modifier = Modifier.width(IntrinsicChipWidth),
                )
                AssistChip(
                    onClick = onScanReceipt,
                    label = { Text(stringResource(R.string.capture_receipt)) },
                    leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)) },
                )
                val context = androidx.compose.ui.platform.LocalContext.current
                val reading by viewModel.readingPhoto.collectAsStateWithLifecycle()
                val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
                    if (uri != null) {
                        runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()?.let {
                            viewModel.capturePhoto(it)
                            onSaved()
                        }
                    }
                }
                AssistChip(
                    onClick = { pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = !reading,
                    label = { Text(stringResource(R.string.capture_photo)) },
                    leadingIcon = { Icon(Icons.Outlined.Image, null, Modifier.size(18.dp)) },
                )
            }
            Text(
                stringResource(R.string.capture_more_soon),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                GradientButton(
                    stringResource(R.string.capture_save),
                    onClick = {
                        viewModel.capture(text)
                        text = ""
                        onSaved()
                    },
                    enabled = text.isNotBlank(),
                )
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
