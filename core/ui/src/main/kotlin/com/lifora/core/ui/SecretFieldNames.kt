package com.lifora.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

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

/** A login field's name in the user's language; a name that is not built in is shown as it is. */
@Composable
fun secretFieldLabel(label: String): String = fieldNames[label]?.let { stringResource(it) } ?: when (label) {
    "text", "" -> stringResource(R.string.fld_note)
    "key", "secret" -> stringResource(R.string.fld_api_key)
    "url" -> stringResource(R.string.fld_website)
    else -> label
}
