package com.lifora.feature.finance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import com.lifora.core.ui.FormSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.R as UiR

@Composable
internal fun AddPersonDialog(onSave: (name: String, phone: String) -> Unit, onDismiss: () -> Unit, initialName: String = "") {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var phone by rememberSaveable { mutableStateOf("") }
    FormSheet(
        onDismissRequest = onDismiss,
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        title = { Text(stringResource(R.string.fin_add_person)) },
        text = {
            Column {
                LiforaTextField(name, { name = it }, stringResource(R.string.fin_person_name))
                Spacer(Modifier.height(8.dp))
                LiforaTextField(phone, { phone = it }, stringResource(R.string.fin_person_phone), keyboardType = KeyboardType.Phone)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(name.trim(), phone.trim())
                onDismiss()
            }, enabled = name.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}
