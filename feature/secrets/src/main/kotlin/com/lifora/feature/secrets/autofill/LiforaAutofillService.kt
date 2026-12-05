package com.lifora.feature.secrets.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import com.lifora.core.common.Ids
import com.lifora.core.data.secrets.SecretsRepository
import com.lifora.core.data.secrets.VaultAction
import com.lifora.core.model.secrets.AutofillMatch
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.feature.secrets.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the user typed on a login screen, kept in memory only until they unlock and save it. */
object PendingSave {
    @Volatile var form: ParsedForm? = null
}

/**
 * Lifora as the phone's password autofill. Nothing is ever filled while the vault is locked: the user taps
 * "Unlock Lifora" and confirms with fingerprint or master password first. Lifora never fills into itself.
 */
@AndroidEntryPoint
class LiforaAutofillService : AutofillService() {
    @Inject lateinit var repo: SecretsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onFillRequest(request: FillRequest, signal: CancellationSignal, callback: FillCallback) {
        // Autofill must never crash the app that is being filled: any problem simply means "no suggestions".
        val form = try {
            val structure = request.fillContexts.lastOrNull()?.structure ?: return callback.onSuccess(null)
            FormParser.parse(structure)
        } catch (e: Throwable) {
            return callback.onSuccess(null)
        }
        if (form.isEmpty || form.packageName == packageName) return callback.onSuccess(null)
        val job = scope.launch {
            try {
                val response = FillResponse.Builder()
                if (repo.isUnlocked()) {
                    repo.autofillMatches(form.packageName, form.webDomain).take(5).forEach { item ->
                        dataset(this@LiforaAutofillService, form, item)?.let(response::addDataset)
                    }
                }
                // Always offer the vault: unlock and/or pick any login.
                response.addDataset(pickerDataset(form))
                if (form.passwordIds.isNotEmpty()) {
                    val type = if (form.usernameIds.isNotEmpty()) SaveInfo.SAVE_DATA_TYPE_PASSWORD or SaveInfo.SAVE_DATA_TYPE_USERNAME else SaveInfo.SAVE_DATA_TYPE_PASSWORD
                    response.setSaveInfo(SaveInfo.Builder(type, form.allIds.toTypedArray()).build())
                }
                callback.onSuccess(response.build())
            } catch (e: Throwable) {
                runCatching { callback.onSuccess(null) }
            }
        }
        signal.setOnCancelListener { job.cancel() }
    }

    private fun pickerDataset(form: ParsedForm): Dataset {
        val label = getString(if (repo.isUnlocked()) R.string.af_search_vault else R.string.af_unlock)
        val presentation = row(this, label, getString(R.string.af_brand))
        val intent = Intent(this, AutofillAuthActivity::class.java)
            .putExtra(AutofillAuthActivity.EXTRA_PACKAGE, form.packageName)
            .putExtra(AutofillAuthActivity.EXTRA_DOMAIN, form.webDomain)
            .putExtra(AutofillAuthActivity.EXTRA_USER_IDS, form.usernameIds.toTypedArray())
            .putExtra(AutofillAuthActivity.EXTRA_PASS_IDS, form.passwordIds.toTypedArray())
        val flags = PendingIntent.FLAG_CANCEL_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val sender = PendingIntent.getActivity(this, (form.webDomain ?: form.packageName).hashCode(), intent, flags).intentSender
        val b = Dataset.Builder(presentation)
        form.allIds.forEach { b.setValue(it, null, presentation) }
        return b.setAuthentication(sender).build()
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val form = try {
            val structure = request.fillContexts.lastOrNull()?.structure ?: return callback.onFailure(null)
            FormParser.parse(structure)
        } catch (e: Throwable) {
            return callback.onFailure(null)
        }
        if (form.passwordValue == null) return callback.onFailure(null)
        if (repo.isUnlocked()) {
            scope.launch {
                runCatching { saveLogin(this@LiforaAutofillService, repo, form) }
                callback.onSuccess()
            }
            return
        }
        PendingSave.form = form
        if (Build.VERSION.SDK_INT >= 28) {
            val intent = Intent(this, AutofillAuthActivity::class.java).putExtra(AutofillAuthActivity.EXTRA_SAVE, true)
            val flags = PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
            callback.onSuccess(PendingIntent.getActivity(this, 77, intent, flags).intentSender)
        } else {
            callback.onFailure(getString(R.string.af_open_to_save))
        }
    }

    companion object {
        fun row(context: Context, title: String, subtitle: String): RemoteViews =
            RemoteViews(context.packageName, R.layout.autofill_row).apply {
                setTextViewText(R.id.af_title, title)
                setTextViewText(R.id.af_subtitle, subtitle)
            }

        /** A ready-to-fill dataset for one login, or null when it has nothing to fill. */
        fun dataset(context: Context, form: ParsedForm, item: SecretItem): Dataset? {
            val user = AutofillMatch.username(item)
            val pass = AutofillMatch.password(item)
            if (user == null && pass == null) return null
            val presentation = row(context, item.title.ifBlank { user.orEmpty() }, user ?: "••••••")
            val b = Dataset.Builder(presentation)
            var any = false
            if (user != null) form.usernameIds.forEach { b.setValue(it, AutofillValue.forText(user)); any = true }
            if (pass != null) form.passwordIds.forEach { b.setValue(it, AutofillValue.forText(pass)); any = true }
            return if (any) b.build() else null
        }

        fun dataset(context: Context, userIds: List<AutofillId>, passIds: List<AutofillId>, item: SecretItem): Dataset? =
            dataset(context, ParsedForm(userIds, passIds, null, null, null, null), item)

        /** Saves what was typed as a new login, or updates the password of a matching login with the same username. */
        suspend fun saveLogin(context: Context, repo: SecretsRepository, form: ParsedForm) {
            val pass = form.passwordValue ?: return
            val user = form.usernameValue.orEmpty()
            val existing = repo.autofillMatches(form.packageName, form.webDomain).firstOrNull { AutofillMatch.username(it) == user }
            if (existing != null) {
                if (AutofillMatch.password(existing) == pass) return
                val fields = existing.fields.map { f ->
                    if ((f.type == com.lifora.core.model.secrets.FieldType.PASSWORD) && f.value == AutofillMatch.password(existing)) f.copy(value = pass) else f
                }
                repo.save(existing.copy(fields = fields))
            } else {
                val label = form.packageName?.let { pkg ->
                    runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
                }
                val title = form.webDomain?.removePrefix("www.") ?: label ?: form.packageName.orEmpty()
                val website = form.webDomain?.let { "https://$it" } ?: form.packageName?.let { "androidapp://$it" }.orEmpty()
                val fields = SecretTemplate.LOGIN.fields.map { (key, type) ->
                    val value = when (key) {
                        "username" -> if ('@' !in user) user else ""
                        "email" -> if ('@' in user) user else ""
                        "password" -> pass
                        "website" -> website
                        else -> ""
                    }
                    SecretField(Ids.newId(), key, type = type, value = value)
                }
                repo.save(SecretItem(id = "", template = SecretTemplate.LOGIN.name, title = title, fields = fields, tags = listOf("autofill")))
            }
            repo.log(VaultAction.SAVED_FROM_AUTOFILL, null)
        }
    }
}
