package com.lifora.core.data.secrets

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lifora.core.data.R
import com.lifora.core.model.secrets.SecretItem
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Expiry dates of vault items (renewals, API keys, certificates), kept outside the encrypted vault so they can be
 * reminded about while it is locked. Only the item's id and the date are kept — never its title or any value.
 */
object VaultExpiryIndex {
    private const val PREFS = "vault_expiry"

    fun update(c: Context, items: List<SecretItem>) {
        val o = JSONObject()
        items.forEach { i -> VaultExpiry.dates(i).minOrNull()?.let { o.put(i.id, it) } }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("dates", o.toString()).apply()
    }

    fun all(c: Context): Map<String, Long> = runCatching {
        val o = JSONObject(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("dates", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getLong(it) }
    }.getOrDefault(emptyMap())

    /** Dates within [days] that were not reminded yet (pure part, unit tested). */
    fun due(dates: Map<String, Long>, reminded: Set<String>, now: Long, days: Int = 30): Map<String, Long> =
        dates.filter { (id, at) -> at - now <= days * 86_400_000L && "$id@$at" !in reminded }

    fun reminded(c: Context): Set<String> = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("reminded", emptySet()).orEmpty()
    fun markReminded(c: Context, keys: Collection<String>) {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putStringSet("reminded", (reminded(c) + keys).toSet()).apply()
    }
}

/** Once a day: "1 vault item expires on 12 Jan" (no title is shown), once per date, 30 days before. */
@HiltWorker
class VaultExpiryWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val due = VaultExpiryIndex.due(VaultExpiryIndex.all(context), VaultExpiryIndex.reminded(context), System.currentTimeMillis())
        if (due.isEmpty()) return Result.success()
        val first = android.text.format.DateFormat.getMediumDateFormat(context).format(java.util.Date(due.values.min()))
        com.lifora.core.data.reminders.ReminderScheduler.showInfo(
            context, com.lifora.core.data.notify.NotifyType.TASKS, 7_304,
            "🔐 " + context.getString(R.string.vx_title, due.size), context.getString(R.string.vx_text, first), quick = "secrets",
        )
        VaultExpiryIndex.markReminded(context, due.map { (id, at) -> "$id@$at" })
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("vault-expiry", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<VaultExpiryWorker>(1, TimeUnit.DAYS).build())
        }
    }
}
