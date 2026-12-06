package com.lifora.core.sync.google

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.security.BackupCrypto
import com.lifora.core.security.DatabasePassphrase
import com.lifora.core.security.FileCipher
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private val Context.drivePrefs: DataStore<Preferences> by preferencesDataStore(name = "drive_prefs")

data class DriveBackupStatus(
    val connected: Boolean = false,
    val email: String = "",
    val hasPassword: Boolean = false,
    val auto: Boolean = true,
    val lastAt: Long = 0,
    val lastSize: Long = 0,
    val lastError: String = "",
)

/**
 * Encrypted full backups (data and every file) in the user's Google Drive (hidden app folder): by hand, and
 * automatically on Wi-Fi whenever important files changed (checked daily), at least once a week.
 */
@Singleton
class DriveBackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: LiforaDatabase,
    private val passphrase: DatabasePassphrase,
    private val files: FileCipher,
) {
    private val api = DriveApi()
    private val prefs get() = context.drivePrefs
    private val lock = Mutex()

    val status: Flow<DriveBackupStatus> = prefs.data.map { p ->
        DriveBackupStatus(p[CONNECTED] ?: false, p[EMAIL].orEmpty(), p[KEY] != null, p[AUTO] ?: true, p[LAST_AT] ?: 0, p[LAST_SIZE] ?: 0, p[LAST_ERROR].orEmpty())
    }

    suspend fun markConnected(email: String?) {
        prefs.edit { it[CONNECTED] = true; email?.let { e -> it[EMAIL] = e }; it.remove(LAST_ERROR) }
        if (prefs.data.first()[AUTO] != false) schedule(context)
    }

    suspend fun disconnect() {
        prefs.edit { it[CONNECTED] = false; it.remove(EMAIL) }
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    suspend fun setAuto(on: Boolean) {
        prefs.edit { it[AUTO] = on }
        if (on) schedule(context) else WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    /** Derives and keeps (encrypted with the phone's file key) the key made from the backup password. */
    suspend fun setPassword(password: CharArray) {
        val key = withContext(Dispatchers.Default) { BackupCrypto.newKey(password) }
        val sealed = files.encrypt(key.encode(), "drive_backup_key")
        prefs.edit { it[KEY] = Base64.getEncoder().encodeToString(sealed) }
    }

    private suspend fun key(): BackupCrypto.Key? = prefs.data.first()[KEY]?.let {
        runCatching { BackupCrypto.Key.decode(files.decrypt(Base64.getDecoder().decode(it), "drive_backup_key")) }.getOrNull()
    }

    suspend fun list(token: String): List<DriveFile> = withContext(Dispatchers.IO) {
        api.list(token).filter { it.name.endsWith(EXT) }
    }

    /** Makes a backup, uploads it, keeps the newest [KEEP]. */
    suspend fun backup(token: String): Unit = lock.withLock {
        val key = key() ?: throw IllegalStateException("no backup password")
        withContext(Dispatchers.IO) {
            val out = File(context.cacheDir, "lifora$EXT")
            try {
                FullBackup.create(context, db, passphrase.get(), files.exportKey(), key, out)
                val name = "lifora-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")) + EXT
                api.upload(token, out, name)
                val size = out.length()
                api.list(token).filter { it.name.endsWith(EXT) }.sortedByDescending { it.modifiedAt }.drop(KEEP).forEach { runCatching { api.delete(token, it.id) } }
                prefs.edit { it[LAST_AT] = System.currentTimeMillis(); it[LAST_SIZE] = size; it.remove(LAST_ERROR) }
            } catch (e: Exception) {
                prefs.edit { it[LAST_ERROR] = if (e is DriveException && e.unauthorized) ERR_RECONNECT else ERR_FAILED }
                throw e
            } finally {
                out.delete()
            }
        }
    }

    /** Downloads [file] and gets it ready; the app must then restart. Throws BackupCrypto.WrongPasswordException. */
    suspend fun restore(token: String, file: DriveFile, password: CharArray) = lock.withLock {
        withContext(Dispatchers.IO) {
            val tmp = File(context.cacheDir, "restore$EXT")
            try {
                api.download(token, file.id, tmp)
                FullBackup.stage(context, tmp, password)
            } finally {
                tmp.delete()
            }
        }
    }

    /**
     * When the last backup is older than the newest important file or record (vault documents, photos, scans, any
     * attachment, or records changed since). Checked every day; nothing is uploaded when nothing changed.
     */
    private suspend fun changedSince(at: Long): Boolean = withContext(Dispatchers.IO) {
        val sql = db.openHelper.readableDatabase
        fun max(q: String): Long = runCatching { sql.query(q).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L } }.getOrDefault(0L)
        maxOf(max("SELECT MAX(created_at) FROM attachment"), max("SELECT MAX(updated_at) FROM record WHERE kind IN ('DOCUMENT','HEALTH','ASSET')")) > at
    }

    /** The daily check: backs up when important files changed, and at least once a week; only with Drive still granted. */
    suspend fun autoBackup(): Boolean {
        val p = prefs.data.first()
        if (p[CONNECTED] != true || p[AUTO] == false || p[KEY] == null) return true
        val last = p[LAST_AT] ?: 0L
        val weekOld = System.currentTimeMillis() - last > 7L * 86_400_000
        if (!weekOld && !changedSince(last)) return true
        val access = runCatching { GoogleAuth.drive(context) }.getOrNull() ?: return false
        if (access !is DriveAccess.Granted) {
            prefs.edit { it[LAST_ERROR] = ERR_RECONNECT }
            return true
        }
        return runCatching { backup(access.token) }.isSuccess
    }

    companion object {
        const val EXT = ".lfbk"
        const val KEEP = 3
        const val ERR_RECONNECT = "RECONNECT"
        const val ERR_FAILED = "FAILED"
        private const val WORK = "drive_backup"
        private val CONNECTED = booleanPreferencesKey("connected")
        private val EMAIL = stringPreferencesKey("email")
        private val KEY = stringPreferencesKey("key")
        private val AUTO = booleanPreferencesKey("auto")
        private val LAST_AT = longPreferencesKey("last_at")
        private val LAST_SIZE = longPreferencesKey("last_size")
        private val LAST_ERROR = stringPreferencesKey("last_error")

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<DriveBackupWorker>(1, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build())
                    .build(),
            )
        }
    }
}

@androidx.hilt.work.HiltWorker
class DriveBackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repo: DriveBackupRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (repo.autoBackup() || runAttemptCount >= 3) Result.success() else Result.retry()
}
