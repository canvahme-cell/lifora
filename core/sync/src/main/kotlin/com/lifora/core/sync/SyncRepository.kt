package com.lifora.core.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.data.reminders.ReminderScheduler
import com.lifora.core.data.secrets.SecretsRepository
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.security.FileCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private val Context.syncPrefs: DataStore<Preferences> by preferencesDataStore(name = "sync_prefs")

data class SyncStatus(
    val signedIn: Boolean = false,
    val email: String = "",
    val lastSyncAt: Long = 0,
    val lastError: String = "",
    val pending: Int = 0,
    val vaultConflict: Boolean = false,
    val running: Boolean = false,
)

/** Account (Supabase e-mail sign-in), the encrypted session, and running sync. */
@Singleton
class SyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: LiforaDatabase,
    private val cipher: FileCipher,
    private val secrets: SecretsRepository,
    private val search: SearchRepository,
    private val reminders: ReminderScheduler,
) {
    private val api = SupabaseApi(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY)
    private val prefs get() = context.syncPrefs
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val running = MutableStateFlow(false)
    private val pending = MutableStateFlow(0)
    val isRunning: StateFlow<Boolean> = running.asStateFlow()

    val status: Flow<SyncStatus> = prefs.data.map { p ->
        SyncStatus(
            signedIn = p[SESSION] != null,
            email = p[EMAIL].orEmpty(),
            lastSyncAt = p[LAST_SYNC] ?: 0,
            lastError = p[LAST_ERROR].orEmpty(),
            vaultConflict = p[VAULT_CONFLICT] == "1",
        )
    }

    suspend fun signedIn(): Boolean = prefs.data.first()[SESSION] != null

    fun pendingNow(): Int = runCatching { SyncEngine(db.openHelper.writableDatabase).pendingCount() }.getOrDefault(0)

    private suspend fun session(): Session? = prefs.data.first()[SESSION]?.let {
        runCatching { json.decodeFromString(Session.serializer(), String(cipher.decrypt(Base64.getDecoder().decode(it), "sync_session"))) }.getOrNull()
    }

    private suspend fun saveSession(s: Session) = prefs.edit {
        it[SESSION] = Base64.getEncoder().encodeToString(cipher.encrypt(json.encodeToString(Session.serializer(), s).toByteArray(), "sync_session"))
        it[EMAIL] = s.email
    }

    suspend fun signIn(email: String, password: String) = withContext(Dispatchers.IO) { start(api.signIn(email.trim(), password)) }

    suspend fun signUp(email: String, password: String) = withContext(Dispatchers.IO) { start(api.signUp(email.trim(), password)) }

    suspend fun signInWithGoogle(idToken: String, nonce: String) = withContext(Dispatchers.IO) { start(api.signInWithGoogle(idToken, nonce)) }

    suspend fun resetPassword(email: String) = withContext(Dispatchers.IO) { api.resetPassword(email.trim()) }

    private suspend fun start(s: Session) {
        val p = prefs.data.first()
        // A different account (or the first sign-in on this phone): upload everything, download everything.
        if (p[USER] != s.userId) {
            SyncEngine(db.openHelper.writableDatabase).enqueueAll()
            prefs.edit { it[LAST_REV] = 0; it[USER] = s.userId; it[VAULT_PUSHED] = 0; it.remove(VAULT_CONFLICT) }
        }
        saveSession(s)
        schedule(context)
        syncNow(context)
    }

    /**
     * Everything Lifora holds, as one JSON file (table → rows). Secrets stay encrypted inside; open them by importing
     * the vault backup with the master password.
     */
    suspend fun exportAll(): String = withContext(Dispatchers.IO) {
        val sql = db.openHelper.readableDatabase
        val tables = com.lifora.core.database.SyncSchema.syncedTables(sql)
        kotlinx.serialization.json.buildJsonObject {
            put("format", kotlinx.serialization.json.JsonPrimitive("lifora-export"))
            put("version", kotlinx.serialization.json.JsonPrimitive(1))
            put("exportedAt", kotlinx.serialization.json.JsonPrimitive(System.currentTimeMillis()))
            put("tables", kotlinx.serialization.json.buildJsonObject {
                tables.forEach { t ->
                    sql.query("SELECT * FROM \"$t\"").use { c ->
                        put(t, kotlinx.serialization.json.JsonArray(buildList { while (c.moveToNext()) add(SyncEngine.rowJson(c)) }))
                    }
                }
            })
        }.toString()
    }

    /** Runs [block] with a fresh session (refreshed when about to expire); null when signed out. */
    internal suspend fun <T> withSession(block: (SupabaseApi, Session) -> T): T? = withContext(Dispatchers.IO) {
        var s = session() ?: return@withContext null
        if (s.expiresAt - 60_000 < System.currentTimeMillis()) {
            s = api.refresh(s)
            saveSession(s)
        }
        block(api, s)
    }

    /** Stops syncing. Data stays on this phone. */
    suspend fun signOut() {
        session()?.let { s -> withContext(Dispatchers.IO) { api.signOut(s) } }
        prefs.edit { it.remove(SESSION); it.remove(LAST_ERROR) }
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    /** One full sync. Returns false when it could not run (signed out, offline, server error). */
    suspend fun sync(): Boolean = lock.withLock {
        var s = session() ?: return@withLock false
        running.value = true
        try {
            withContext(Dispatchers.IO) {
                if (s.expiresAt - 60_000 < System.currentTimeMillis()) {
                    s = api.refresh(s)
                    saveSession(s)
                }
                val p = prefs.data.first()
                val engine = SyncEngine(db.openHelper.writableDatabase)
                val remote = object : SyncRemote {
                    override fun pull(sinceRev: Long, limit: Int) = api.pull(s, sinceRev, limit)
                    override fun push(rows: List<RemoteRow>) = api.push(s, rows)
                }
                val vault = object : VaultHeaderSync {
                    override fun header() = secrets.syncHeader()
                    override fun adopt(text: String, updatedAt: Long) =
                        secrets.adoptSyncHeader(text, updatedAt) != SecretsRepository.HeaderResult.CONFLICT
                }
                var vaultAt = p[VAULT_PUSHED] ?: 0
                val report = engine.sync(remote, p[LAST_REV] ?: 0, vault, vaultAt) { vaultAt = it }
                prefs.edit {
                    it[LAST_REV] = report.lastRev
                    it[LAST_SYNC] = System.currentTimeMillis()
                    it[VAULT_PUSHED] = vaultAt
                    it.remove(LAST_ERROR)
                    if (report.vaultConflict) it[VAULT_CONFLICT] = "1" else it.remove(VAULT_CONFLICT)
                }
                if (report.pulled > 0) {
                    db.invalidationTracker.refreshVersionsAsync()
                    runCatching { search.rebuild() }
                    runCatching { reminders.reschedule() }
                }
                pending.value = engine.pendingCount()
            }
            true
        } catch (e: SyncException) {
            if (e.kind == SyncException.Kind.SIGNED_OUT || e.kind == SyncException.Kind.BAD_LOGIN) prefs.edit { it.remove(SESSION) }
            prefs.edit { it[LAST_ERROR] = e.kind.name }
            false
        } catch (e: Exception) {
            prefs.edit { it[LAST_ERROR] = SyncException.Kind.SERVER.name }
            false
        } finally {
            running.value = false
        }
    }

    companion object {
        private val SESSION = stringPreferencesKey("session")
        private val EMAIL = stringPreferencesKey("email")
        private val USER = stringPreferencesKey("user")
        private val LAST_REV = longPreferencesKey("last_rev")
        private val LAST_SYNC = longPreferencesKey("last_sync")
        private val LAST_ERROR = stringPreferencesKey("last_error")
        private val VAULT_PUSHED = longPreferencesKey("vault_pushed")
        private val VAULT_CONFLICT = stringPreferencesKey("vault_conflict")
        private const val PERIODIC = "lifora_sync_periodic"
        private const val NOW = "lifora_sync_now"

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Every hour while signed in (when online). */
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).setConstraints(online).build(),
            )
        }

        fun syncNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build(),
            )
        }
    }
}

@androidx.hilt.work.HiltWorker
class SyncWorker @dagger.assisted.AssistedInject constructor(
    @dagger.assisted.Assisted context: Context,
    @dagger.assisted.Assisted params: androidx.work.WorkerParameters,
    private val repo: SyncRepository,
) : androidx.work.CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when {
        !repo.signedIn() -> Result.success()
        repo.sync() || runAttemptCount >= 3 -> Result.success()
        else -> Result.retry()
    }
}
