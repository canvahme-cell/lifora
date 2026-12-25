package com.lifora.core.ui

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Puts the copied key or password straight into its field, on the phone only. */
@Composable
fun PasteSecretButton(modifier: Modifier = Modifier, onPaste: (String) -> Unit) {
    val context = LocalContext.current
    AssistChip(
        onClick = {
            val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            if (text.isEmpty()) Toast.makeText(context, R.string.paste_empty, Toast.LENGTH_SHORT).show() else onPaste(text)
        },
        label = { Text(stringResource(R.string.paste_key)) },
        leadingIcon = { Icon(Icons.Outlined.ContentPaste, null, Modifier.size(18.dp)) },
        modifier = modifier,
    )
}
