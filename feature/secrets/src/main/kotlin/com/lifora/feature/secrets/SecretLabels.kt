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

private val fieldNames = mapOf(
    "username" to R.string.fld_username,
    "email" to R.string.fld_email,
    "password" to R.string.fld_password,
    "website" to R.string.fld_website,
    "otp" to R.string.fld_otp,
    "recovery_email" to R.string.fld_recovery_email,
    "recovery_phone" to R.string.fld_recovery_phone,
    "backup_codes" to R.string.fld_backup_codes,
    "access_token" to R.string.fld_access_token,
    "ssh_key" to R.string.fld_ssh_key,
    "db_type" to R.string.fld_db_type,
    "host" to R.string.fld_host,
    "port" to R.string.fld_port,
    "db_name" to R.string.fld_db_name,
    "connection_string" to R.string.fld_connection_string,
    "anon_key" to R.string.fld_anon_key,
    "service_key" to R.string.fld_service_key,
    "dashboard_url" to R.string.fld_dashboard_url,
    "provider" to R.string.fld_provider,
    "api_key" to R.string.fld_api_key,
    "api_secret" to R.string.fld_api_secret,
    "expires" to R.string.fld_expires,
    "ip" to R.string.fld_ip,
    "control_panel" to R.string.fld_control_panel,
    "domain" to R.string.fld_domain,
    "registrar" to R.string.fld_registrar,
    "renewal_date" to R.string.fld_renewal_date,
    "dns_notes" to R.string.fld_dns_notes,
    "key_alias" to R.string.fld_key_alias,
    "keystore_password" to R.string.fld_keystore_password,
    "key_password" to R.string.fld_key_password,
    "keystore_base64" to R.string.fld_keystore_base64,
    "sha1" to R.string.fld_sha1,
    "sha256" to R.string.fld_sha256,
    "platform" to R.string.fld_platform,
    "package_or_url" to R.string.fld_package_or_url,
    "repository" to R.string.fld_repository,
    "github_account" to R.string.fld_github_account,
    "database" to R.string.fld_database,
    "hosting" to R.string.fld_hosting,
    "store_listing" to R.string.fld_store_listing,
    "card_holder" to R.string.fld_card_holder,
    "card_number" to R.string.fld_card_number,
    "expiry" to R.string.fld_expiry,
    "cvv" to R.string.fld_cvv,
    "pin" to R.string.fld_pin,
    "bank" to R.string.fld_bank,
    "phone" to R.string.fld_phone,
    "network_name" to R.string.fld_network_name,
    "security" to R.string.fld_security,
    "note" to R.string.fld_note,
    "service" to R.string.fld_service,
    "keystore_file" to R.string.fld_keystore_file,
    "not_after" to R.string.fld_not_after,
    "project_id" to R.string.fld_project_id,
    "console_url" to R.string.fld_console_url,
    "web_api_key" to R.string.fld_web_api_key,
    "service_account" to R.string.fld_service_account,
    "account" to R.string.fld_account,
    "apple_id" to R.string.fld_apple_id,
    "team_id" to R.string.fld_team_id,
    "bundle_id" to R.string.fld_bundle_id,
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
fun SecretField.displayLabel(): String = label.ifBlank { labelKey?.let { fieldNames[it] }?.let { stringResource(it) } ?: labelKey.orEmpty() }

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
