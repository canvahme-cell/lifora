package com.lifora.feature.secrets

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.Code
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.lifora.core.data.secrets.VaultAction
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.SecretTemplate

/** Groups shown as filter chips in the vault list. */
enum class SecretGroup(val label: Int, val templates: Set<SecretTemplate>) {
    APPS(R.string.sec_cat_apps, setOf(SecretTemplate.APP_PROJECT)),
    LOGINS(R.string.sec_cat_logins, setOf(SecretTemplate.LOGIN, SecretTemplate.EMAIL_ACCOUNT, SecretTemplate.WIFI)),
    DEV(R.string.sec_cat_dev, setOf(SecretTemplate.GITHUB, SecretTemplate.DATABASE, SecretTemplate.API_KEY, SecretTemplate.SERVER, SecretTemplate.DOMAIN_HOSTING, SecretTemplate.SIGNING_KEY)),
    MONEY(R.string.sec_cat_money, setOf(SecretTemplate.BANK_CARD, SecretTemplate.MOBILE_BANKING)),
    OTHER(R.string.sec_cat_other, setOf(SecretTemplate.SECURE_NOTE, SecretTemplate.RECOVERY_CODES, SecretTemplate.CUSTOM)),
}

private val templateNames = mapOf(
    SecretTemplate.LOGIN to R.string.tpl_LOGIN,
    SecretTemplate.EMAIL_ACCOUNT to R.string.tpl_EMAIL_ACCOUNT,
    SecretTemplate.GITHUB to R.string.tpl_GITHUB,
    SecretTemplate.DATABASE to R.string.tpl_DATABASE,
    SecretTemplate.API_KEY to R.string.tpl_API_KEY,
    SecretTemplate.SERVER to R.string.tpl_SERVER,
    SecretTemplate.DOMAIN_HOSTING to R.string.tpl_DOMAIN_HOSTING,
    SecretTemplate.SIGNING_KEY to R.string.tpl_SIGNING_KEY,
    SecretTemplate.APP_PROJECT to R.string.tpl_APP_PROJECT,
    SecretTemplate.BANK_CARD to R.string.tpl_BANK_CARD,
    SecretTemplate.MOBILE_BANKING to R.string.tpl_MOBILE_BANKING,
    SecretTemplate.WIFI to R.string.tpl_WIFI,
    SecretTemplate.SECURE_NOTE to R.string.tpl_SECURE_NOTE,
    SecretTemplate.RECOVERY_CODES to R.string.tpl_RECOVERY_CODES,
    SecretTemplate.CUSTOM to R.string.tpl_CUSTOM,
)

/** A section template's own name. */
@Composable
fun com.lifora.core.model.secrets.SectionTemplate.label(): String = stringResource(
    when (this) {
        com.lifora.core.model.secrets.SectionTemplate.UPLOAD_KEY -> R.string.st_upload_key
        com.lifora.core.model.secrets.SectionTemplate.APP_SIGNING_KEY -> R.string.st_app_signing_key
        com.lifora.core.model.secrets.SectionTemplate.FIREBASE -> R.string.st_firebase
        com.lifora.core.model.secrets.SectionTemplate.PLAY_CONSOLE -> R.string.st_play_console
        com.lifora.core.model.secrets.SectionTemplate.APP_STORE -> R.string.st_app_store
        com.lifora.core.model.secrets.SectionTemplate.DATABASE -> R.string.st_database
        com.lifora.core.model.secrets.SectionTemplate.API_KEYS -> R.string.st_api_keys
        com.lifora.core.model.secrets.SectionTemplate.HOSTING -> R.string.st_hosting
        com.lifora.core.model.secrets.SectionTemplate.DOMAIN -> R.string.st_domain
        com.lifora.core.model.secrets.SectionTemplate.CUSTOM -> R.string.st_custom
    },
)

private val typeNames = mapOf(
    FieldType.TEXT to R.string.ft_TEXT,
    FieldType.USERNAME to R.string.ft_USERNAME,
    FieldType.EMAIL to R.string.ft_EMAIL,
    FieldType.URL to R.string.ft_URL,
    FieldType.PHONE to R.string.ft_PHONE,
    FieldType.NUMBER to R.string.ft_NUMBER,
    FieldType.DATE to R.string.ft_DATE,
    FieldType.PASSWORD to R.string.ft_PASSWORD,
    FieldType.PIN to R.string.ft_PIN,
    FieldType.SECRET to R.string.ft_SECRET,
    FieldType.MULTILINE to R.string.ft_MULTILINE,
    FieldType.OTP to R.string.ft_OTP,
    FieldType.FILE to R.string.ft_FILE,
)

private val actionNames = mapOf(
    VaultAction.CREATED to R.string.sec_act_CREATED,
    VaultAction.EDITED to R.string.sec_act_EDITED,
    VaultAction.VIEWED to R.string.sec_act_VIEWED,
    VaultAction.REVEALED to R.string.sec_act_REVEALED,
    VaultAction.COPIED to R.string.sec_act_COPIED,
    VaultAction.DELETED to R.string.sec_act_DELETED,
    VaultAction.RESTORED to R.string.sec_act_RESTORED,
    VaultAction.UNLOCKED to R.string.sec_act_UNLOCKED,
    VaultAction.UNLOCK_FAILED to R.string.sec_act_UNLOCK_FAILED,
    VaultAction.BIOMETRIC_UNLOCKED to R.string.sec_act_BIOMETRIC_UNLOCKED,
    VaultAction.PASSWORD_CHANGED to R.string.sec_act_PASSWORD_CHANGED,
    VaultAction.RECOVERED to R.string.sec_act_RECOVERED,
    VaultAction.EXPORTED to R.string.sec_act_EXPORTED,
    VaultAction.AUTOFILLED to R.string.sec_act_AUTOFILLED,
    VaultAction.SAVED_FROM_AUTOFILL to R.string.sec_act_SAVED_FROM_AUTOFILL,
    VaultAction.IMPORTED to R.string.sec_act_IMPORTED,
)

@Composable fun SecretTemplate.label(): String = stringResource(templateNames.getValue(this))

@Composable fun FieldType.label(): String = stringResource(typeNames.getValue(this))

@Composable fun VaultAction.label(): String = stringResource(actionNames.getValue(this))

@Composable
fun SecretField.displayLabel(): String = label.ifBlank { labelKey?.let { com.lifora.core.ui.secretFieldLabel(it) }.orEmpty() }

fun SecretTemplate.icon(): ImageVector = when (this) {
    SecretTemplate.LOGIN -> Icons.Outlined.Language
    SecretTemplate.EMAIL_ACCOUNT -> Icons.Outlined.Email
    SecretTemplate.GITHUB -> Icons.Outlined.Code
    SecretTemplate.DATABASE -> Icons.Outlined.Storage
    SecretTemplate.API_KEY -> Icons.Outlined.Key
    SecretTemplate.SERVER -> Icons.Outlined.Terminal
    SecretTemplate.DOMAIN_HOSTING -> Icons.Outlined.Dns
    SecretTemplate.SIGNING_KEY -> Icons.Outlined.VerifiedUser
    SecretTemplate.APP_PROJECT -> Icons.Outlined.Apps
    SecretTemplate.BANK_CARD -> Icons.Outlined.CreditCard
    SecretTemplate.MOBILE_BANKING -> Icons.Outlined.PhoneAndroid
    SecretTemplate.WIFI -> Icons.Outlined.Wifi
    SecretTemplate.SECURE_NOTE -> Icons.AutoMirrored.Outlined.Notes
    SecretTemplate.RECOVERY_CODES -> Icons.Outlined.Restore
    SecretTemplate.CUSTOM -> Icons.Outlined.Tune
}

fun SecretTemplate.colors(): List<Color> = when (this) {
    SecretTemplate.APP_PROJECT -> listOf(Color(0xFF6366F1), Color(0xFFEC4899))
    SecretTemplate.LOGIN, SecretTemplate.EMAIL_ACCOUNT -> listOf(Color(0xFF0EA5E9), Color(0xFF6366F1))
    SecretTemplate.GITHUB -> listOf(Color(0xFF334155), Color(0xFF64748B))
    SecretTemplate.DATABASE -> listOf(Color(0xFF10B981), Color(0xFF06B6D4))
    SecretTemplate.API_KEY -> listOf(Color(0xFFF59E0B), Color(0xFFF97316))
    SecretTemplate.SERVER, SecretTemplate.DOMAIN_HOSTING -> listOf(Color(0xFF8B5CF6), Color(0xFF6366F1))
    SecretTemplate.SIGNING_KEY -> listOf(Color(0xFF22C55E), Color(0xFF14B8A6))
    SecretTemplate.BANK_CARD, SecretTemplate.MOBILE_BANKING -> listOf(Color(0xFFF43F5E), Color(0xFFEC4899))
    SecretTemplate.WIFI -> listOf(Color(0xFF06B6D4), Color(0xFF3B82F6))
    else -> listOf(Color(0xFF7C3AED), Color(0xFFC084FC))
}

fun SecretItem.iconVector(): ImageVector = templateEnum.icon()

fun FieldType.icon(): ImageVector = when (this) {
    FieldType.PASSWORD, FieldType.PIN -> Icons.Outlined.Password
    FieldType.OTP -> Icons.Outlined.VerifiedUser
    FieldType.SECRET -> Icons.Outlined.Key
    FieldType.EMAIL -> Icons.Outlined.Email
    FieldType.URL -> Icons.Outlined.Language
    FieldType.FILE -> Icons.Outlined.AttachFile
    else -> Icons.AutoMirrored.Outlined.Notes
}

/** dev / staging / prod in the user's language. */
@Composable
fun envLabel(e: String): String = when (e) {
    "dev" -> stringResource(R.string.env_dev)
    "staging" -> stringResource(R.string.env_staging)
    "prod" -> stringResource(R.string.env_prod)
    else -> e
}
