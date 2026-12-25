package com.lifora.core.data.secrets

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifora.core.common.ApplicationScope
import com.lifora.core.common.Ids
import com.lifora.core.common.IoDispatcher
import com.lifora.core.data.trash.TrashSource
import com.lifora.core.database.dao.SecretDao
import com.lifora.core.database.entity.SecretItemEntity
import com.lifora.core.database.entity.SecretLogEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.model.TrashedItem
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.VaultOutline
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.security.vault.BiometricVaultKey
import com.lifora.core.security.vault.VaultCrypto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import com.lifora.core.model.secrets.ItemKind
import com.lifora.core.model.secrets.AutofillMatch
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Clock
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

private val Context.vaultPrefs: DataStore<Preferences> by preferencesDataStore(name = "vault_prefs")

enum class VaultState { NOT_SET_UP, LOCKED, UNLOCKED }

enum class VaultAutoLock(val millis: Long) { ON_LEAVE(0), MINUTE_1(60_000), MINUTES_5(300_000), MINUTES_15(900_000) }

enum class VaultAction { CREATED, EDITED, VIEWED, REVEALED, COPIED, DELETED, RESTORED, UNLOCKED, UNLOCK_FAILED, BIOMETRIC_UNLOCKED, PASSWORD_CHANGED, RECOVERED, EXPORTED, AUTOFILLED, SAVED_FROM_AUTOFILL, IMPORTED }

data class VaultLogEntry(val itemId: String?, val action: VaultAction, val at: Long)

sealed interface UnlockResult {
    data object Success : UnlockResult
    data class Wrong(val attemptsLeft: Int) : UnlockResult
    data class LockedOut(val untilMillis: Long) : UnlockResult
}

/** One encrypted item in a vault package. The server (or a file) only ever sees this ciphertext. */
@Serializable
data class PackedItem(val id: String, val ct: String, val createdAt: Long, val updatedAt: Long, val deletedAt: Long? = null)

/**
 * The end-to-end encrypted vault format, used for backup files now and for cloud sync later.
 * Items are encrypted with the vault key; the key itself is only stored wrapped by the master password
 * and the recovery code, so nobody without one of them can read anything.
 */
@Serializable
data class VaultPackage(
    val format: String = "lifora-vault",
    val version: Int = 1,
    val iterations: Int,
    val salt: String,
    val wrappedByPassword: String,
    val recoverySalt: String,
    val wrappedByRecovery: String,
    val exportedAt: Long,
    val items: List<PackedItem>,
    val vaultId: String? = null,
    /** Files kept in the vault (keystores…), still encrypted with the vault key. */
    val files: List<PackedFile> = emptyList(),
)

@Serializable
data class PackedFile(val id: String, val ct: String)

/** What happened when a package was merged in. */
data class ImportResult(val added: Int, val updated: Int, val unchanged: Int)

@Serializable
private data class VaultMeta(
    val version: Int = 1,
    val iterations: Int,
    val salt: String,
    val wrappedByPassword: String,
    val recoverySalt: String,
    val wrappedByRecovery: String,
    val wrappedByBiometric: String? = null,
    /** Identifies this vault across phones (the same vault key), so sync never mixes two different vaults. */
    val vaultId: String? = null,
)

/**
 * The Secrets Vault. Items are decrypted only in memory while the vault is unlocked; the vault key is
 * wiped on lock. The master password is never stored; only a key derived from it can open the vault.
 */
@Singleton
class SecretsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: SecretDao,
    private val biometricKey: BiometricVaultKey,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope private val scope: CoroutineScope,
    private val cipher: com.lifora.core.security.FileCipher,
) : TrashSource {
    private val json = Json { ignoreUnknownKeys = true }
    private val metaFile = File(context.noBackupFilesDir, "vault_meta.json")
    private val b64e = Base64.getEncoder()
    private val b64d = Base64.getDecoder()

    private val vaultKey = MutableStateFlow<ByteArray?>(null)
    private val setUp = MutableStateFlow(metaFile.exists())
    private var lockJob: Job? = null
    private var clipJob: Job? = null

    val state: StateFlow<VaultState> = combine(setUp, vaultKey) { s, k ->
        when {
            !s -> VaultState.NOT_SET_UP
            k == null -> VaultState.LOCKED
            else -> VaultState.UNLOCKED
        }
    }.stateIn(scope, SharingStarted.Eagerly, if (metaFile.exists()) VaultState.LOCKED else VaultState.NOT_SET_UP)

    /** Decrypted items while unlocked; empty while locked. */
    val items: Flow<List<SecretItem>> = combine(dao.observeActive(), vaultKey) { rows, key ->
        if (key == null) emptyList() else rows.mapNotNull { decryptOrNull(key, it) }
    }.flowOn(io)

    // ---------------------------------------------------------------- what the AI may know: names only

    private val outlineFile = File(context.noBackupFilesDir, "vault_names.bin")
    private var outline: VaultOutline? = null

    /** The names of the entries and their parts may be given to the AI, so it knows where something belongs. */
    val sharesNames: Flow<Boolean> get() = context.vaultPrefs.data.map { it[SHARE_NAMES] ?: true }

    suspend fun setSharesNames(on: Boolean) = withContext(io) {
        context.vaultPrefs.edit { it[SHARE_NAMES] = on }
        if (!on) forgetOutline()
    }

    /**
     * The names in the Vault as they were when it was last open; null when that is not known or not allowed. It has no
     * value in it, and is kept encrypted on this phone so that it can be used while the Vault is locked.
     */
    suspend fun outline(): VaultOutline? = withContext(io) {
        if (!sharesNames.first()) return@withContext null
        outline ?: runCatching { json.decodeFromString(VaultOutline.serializer(), String(cipher.decrypt(outlineFile.readBytes(), OUTLINE))) }.getOrNull()?.also { outline = it }
    }

    private fun keepOutline(o: VaultOutline) {
        if (o == outline) return
        outline = o
        runCatching { outlineFile.writeBytes(cipher.encrypt(json.encodeToString(VaultOutline.serializer(), o).toByteArray(), OUTLINE)) }
    }

    /** The Vault has something in it to know, may be known, and has not been read yet. */
    suspend fun namesWaiting(): Boolean = state.value != VaultState.NOT_SET_UP && sharesNames.first() && outline() == null

    /**
     * Reads only the names, right after a successful fingerprint: the Vault itself stays locked. The key is wiped at once.
     * False when fingerprints are not set up for the Vault (any more).
     */
    suspend fun readNamesWithBiometric(): Boolean = withContext(io) {
        val wrapped = readMeta()?.wrappedByBiometric ?: return@withContext false
        val key = runCatching { biometricKey.unwrap(b64d.decode(wrapped)) }.getOrNull() ?: return@withContext false
        readNames(key)
        key.fill(0)
        true
    }

    /** The same with the master password; wrong ones count as when unlocking. A Vault that was locked is locked again. */
    suspend fun readNamesWithPassword(password: CharArray): UnlockResult = withContext(io) {
        val open = vaultKey.value != null
        val r = unlock(password)
        if (r is UnlockResult.Success) {
            vaultKey.value?.let { readNames(it) }
            if (!open) lock()
        }
        r
    }

    private suspend fun readNames(key: ByteArray) = keepOutline(VaultOutline.of(dao.observeActive().first().mapNotNull { decryptOrNull(key, it) }))

    private fun forgetOutline() { outline = null; outlineFile.delete() }

    init {
        // While unlocked: keep the list of expiry dates (item id and date only, never a title or value), so the
        // daily check can remind about them while the vault is locked.
        scope.launch {
            combine(dao.observeActive(), vaultKey, sharesNames) { rows, key, on -> if (key == null || !on) null else {
                    // Locking wipes the key: what was read with a wiped one is not the Vault.
                    VaultOutline.of(rows.mapNotNull { decryptOrNull(key, it) }).takeIf { key.any { b -> b != 0.toByte() } }
                } }
                .flowOn(io).collect { o -> if (o != null) keepOutline(o) }
        }
        scope.launch { combine(items, vaultKey) { l, k -> l to k }.collect { (l, k) -> if (k != null) VaultExpiryIndex.update(context, l) } }
    }

    val autoLock: Flow<VaultAutoLock> = context.vaultPrefs.data.map { p ->
        VaultAutoLock.entries.firstOrNull { it.name == p[AUTO_LOCK] } ?: VaultAutoLock.MINUTE_1
    }

    val lockoutUntil: Flow<Long> = context.vaultPrefs.data.map { it[LOCKOUT_UNTIL] ?: 0L }

    val log: Flow<List<VaultLogEntry>> = dao.observeLog(300).map { l ->
        l.mapNotNull { e -> VaultAction.entries.firstOrNull { it.name == e.action }?.let { VaultLogEntry(e.itemId, it, e.at) } }
    }

    fun biometricEnabled(): Boolean = readMeta()?.wrappedByBiometric != null

    // ---------------------------------------------------------------- encrypted package (backup now, sync later)

    /** Every item (Trash included, so deletions travel too), still encrypted. Needs no unlock. */
    suspend fun exportPackage(): String = withContext(io) {
        syncHeader() // makes sure the vault has an id
        val meta = checkNotNull(readMeta()) { "No vault" }
        val pkg = VaultPackage(
            vaultId = meta.vaultId,
            iterations = meta.iterations, salt = meta.salt, wrappedByPassword = meta.wrappedByPassword,
            recoverySalt = meta.recoverySalt, wrappedByRecovery = meta.wrappedByRecovery, exportedAt = clock.millis(),
            items = dao.all().map { PackedItem(it.id, b64e.encodeToString(it.ciphertext), it.createdAt, it.updatedAt, it.deletedAt) },
            files = filesDir.listFiles().orEmpty().filter { it.name.endsWith(".bin") }.map { PackedFile(it.name.removeSuffix(".bin"), b64e.encodeToString(it.readBytes())) },
        )
        log(VaultAction.EXPORTED, null)
        json.encodeToString(VaultPackage.serializer(), pkg)
    }

    /**
     * Merges a package opened with its master [password]. On a phone without a vault, the package becomes the vault
     * (same password and recovery code). Otherwise the vault must be unlocked; newer versions win item by item.
     * Returns null when the password does not open the package.
     */
    suspend fun importPackage(text: String, password: CharArray): ImportResult? = withContext(io) {
        val pkg = runCatching { json.decodeFromString(VaultPackage.serializer(), text) }.getOrNull() ?: return@withContext null
        if (pkg.format != "lifora-vault") return@withContext null
        val kek = VaultCrypto.deriveKey(password, b64d.decode(pkg.salt), pkg.iterations)
        val theirKey = runCatching { VaultCrypto.decrypt(kek, b64d.decode(pkg.wrappedByPassword)) }.getOrNull()
        kek.fill(0)
        if (theirKey == null) return@withContext null
        if (readMeta() == null) {
            writeMeta(VaultMeta(1, pkg.iterations, pkg.salt, pkg.wrappedByPassword, pkg.recoverySalt, pkg.wrappedByRecovery, vaultId = pkg.vaultId))
            setUp.value = true
            vaultKey.value = theirKey
        }
        val myKey = checkNotNull(vaultKey.value) { "Vault is locked" }
        val mine = dao.all().associateBy { it.id }
        var added = 0
        var updated = 0
        var same = 0
        pkg.items.forEach { p ->
            val local = mine[p.id]
            if (local != null && local.updatedAt >= p.updatedAt) {
                same++
                return@forEach
            }
            val ct = if (theirKey.contentEquals(myKey)) {
                b64d.decode(p.ct)
            } else {
                val plain = runCatching { VaultCrypto.decrypt(theirKey, b64d.decode(p.ct), p.id.toByteArray()) }.getOrNull() ?: return@forEach
                VaultCrypto.encrypt(myKey, plain, p.id.toByteArray())
            }
            dao.upsert(SecretItemEntity(p.id, PERSONAL_SPACE_ID, ct, p.createdAt, p.updatedAt, p.deletedAt))
            if (local == null) added++ else updated++
        }
        // Files: copied as they are with the same key, otherwise opened with theirs and locked again with ours.
        pkg.files.forEach { pf ->
            val target = java.io.File(filesDir, "${pf.id}.bin")
            if (target.exists()) return@forEach
            val ct = if (theirKey.contentEquals(myKey)) b64d.decode(pf.ct) else {
                val plain = runCatching { VaultCrypto.decrypt(theirKey, b64d.decode(pf.ct), pf.id.toByteArray()) }.getOrNull() ?: return@forEach
                VaultCrypto.encrypt(myKey, plain, pf.id.toByteArray())
            }
            runCatching { target.writeBytes(ct) }
        }
        theirKey.takeIf { !it.contentEquals(myKey) }?.fill(0)
        ImportResult(added, updated, same)
    }

    /** Logins whose website or app matches, for Android autofill. Empty while locked. */
    suspend fun autofillMatches(packageName: String?, webDomain: String?): List<SecretItem> {
        val key = vaultKey.value ?: return emptyList()
        val all = dao.all().filter { it.deletedAt == null }.mapNotNull { decryptOrNull(key, it) }.filter { it.kind == ItemKind.ITEM }
        return AutofillMatch.rank(all, packageName, webDomain)
    }

    fun isUnlocked(): Boolean = vaultKey.value != null

    data class LoginImport(val added: Int, val updated: Int, val skipped: Int)

    /**
     * Adds logins exported from another password manager. A login with the same site/app and username is updated when
     * its password changed and skipped when it is the same, so importing twice does not create duplicates.
     */
    suspend fun importLogins(entries: List<com.lifora.core.model.secrets.PasswordImport.Entry>): LoginImport = withContext(io) {
        val key = checkNotNull(vaultKey.value) { "Vault is locked" }
        val existing = dao.all().filter { it.deletedAt == null }.mapNotNull { decryptOrNull(key, it) }.toMutableList()
        fun place(url: String): String {
            val u = com.lifora.core.model.secrets.PasswordImport.normalizeUrl(url)
            return if (u.startsWith("androidapp://")) u else AutofillMatch.host(u)?.let { AutofillMatch.baseDomain(it) } ?: u.lowercase()
        }
        var added = 0
        var updated = 0
        var skipped = 0
        entries.forEach { e ->
            val where = place(e.url)
            val match = existing.firstOrNull { item ->
                AutofillMatch.username(item).orEmpty().equals(e.username, ignoreCase = true) &&
                    item.fields.any { f -> f.type == com.lifora.core.model.secrets.FieldType.URL && f.value.isNotBlank() && place(f.value) == where }
            }
            if (match != null) {
                if (AutofillMatch.password(match) == e.password) {
                    skipped++
                } else {
                    val fields = match.fields.map { f -> if (f.type == com.lifora.core.model.secrets.FieldType.PASSWORD) f.copy(value = e.password) else f }
                    save(match.copy(fields = fields))
                    updated++
                }
                return@forEach
            }
            val url = com.lifora.core.model.secrets.PasswordImport.normalizeUrl(e.url)
            val fields = SecretTemplate.LOGIN.fields.map { (k, type) ->
                val v = when (k) {
                    "username" -> if ('@' in e.username) "" else e.username
                    "email" -> if ('@' in e.username) e.username else ""
                    "password" -> e.password
                    "website" -> url
                    else -> ""
                }
                com.lifora.core.model.secrets.SecretField(Ids.newId(clock.millis()), k, type = type, value = v)
            }
            val item = SecretItem(
                id = "", template = SecretTemplate.LOGIN.name, title = com.lifora.core.model.secrets.PasswordImport.title(e),
                fields = fields, notes = e.note, tags = listOf("imported"),
            )
            val id = save(item)
            existing += item.copy(id = id)
            added++
        }
        log(VaultAction.IMPORTED, null)
        LoginImport(added, updated, skipped)
    }

    // ---------------------------------------------------------------- cloud sync of the (password-wrapped) vault key

    /**
     * The vault header for sync: the key wrapped by the master password and by the recovery code, never the
     * fingerprint-wrapped copy (that one only works on this phone). Null when there is no vault yet.
     */
    fun syncHeader(): Pair<String, Long>? {
        var meta = readMeta() ?: return null
        if (meta.vaultId == null) {
            meta = meta.copy(vaultId = Ids.newId(clock.millis()))
            writeMeta(meta)
        }
        return json.encodeToString(VaultMeta.serializer(), meta.copy(wrappedByBiometric = null)) to metaFile.lastModified()
    }

    /** What happened with a vault header that came from the cloud. */
    enum class HeaderResult { ADOPTED, UPDATED, SAME, CONFLICT, IGNORED }

    /**
     * Takes the vault header from another phone. Without a vault here it becomes this phone's vault (locked; it opens
     * with the same master password). For the same vault, a newer header (e.g. a changed password) replaces ours.
     * A different vault is never mixed in: that is reported as a conflict.
     */
    fun adoptSyncHeader(text: String, updatedAt: Long): HeaderResult {
        val theirs = runCatching { json.decodeFromString(VaultMeta.serializer(), text) }.getOrNull() ?: return HeaderResult.IGNORED
        val mine = readMeta()
        if (mine == null) {
            writeMeta(theirs.copy(wrappedByBiometric = null))
            setUp.value = true
            return HeaderResult.ADOPTED
        }
        if (mine.vaultId != null && mine.vaultId != theirs.vaultId) return HeaderResult.CONFLICT
        if (mine.vaultId == null) return HeaderResult.CONFLICT
        if (updatedAt <= metaFile.lastModified() || theirs.copy(wrappedByBiometric = null) == mine.copy(wrappedByBiometric = null)) return HeaderResult.SAME
        // Same vault, newer wrapping (password or recovery code changed elsewhere). The fingerprint copy stays valid.
        writeMeta(theirs.copy(wrappedByBiometric = mine.wrappedByBiometric))
        return HeaderResult.UPDATED
    }

    /** Logs without waiting (for screens that are closing). */
    fun logAsync(action: VaultAction, itemId: String?) {
        scope.launch { runCatching { log(action, itemId) } }
    }

    // ---------------------------------------------------------------- setup / unlock

    /** Creates the vault and returns the recovery code, which is shown once. */
    suspend fun setUp(password: CharArray): String = withContext(io) {
        val key = VaultCrypto.newVaultKey()
        val salt = VaultCrypto.randomBytes(16)
        val kek = VaultCrypto.deriveKey(password, salt, VaultCrypto.PASSWORD_ITERATIONS)
        val code = VaultCrypto.newRecoveryCode()
        val rSalt = VaultCrypto.randomBytes(16)
        val rKek = VaultCrypto.deriveKey(code.toCharArray(), rSalt, VaultCrypto.RECOVERY_ITERATIONS)
        writeMeta(
            VaultMeta(
                iterations = VaultCrypto.PASSWORD_ITERATIONS,
                salt = b64e.encodeToString(salt),
                wrappedByPassword = b64e.encodeToString(VaultCrypto.encrypt(kek, key)),
                recoverySalt = b64e.encodeToString(rSalt),
                wrappedByRecovery = b64e.encodeToString(VaultCrypto.encrypt(rKek, key)),
                vaultId = Ids.newId(clock.millis()),
            ),
        )
        kek.fill(0)
        rKek.fill(0)
        setUp.value = true
        vaultKey.value = key
        code
    }

    suspend fun unlock(password: CharArray): UnlockResult = withContext(io) {
        val now = clock.millis()
        val prefs = context.vaultPrefs.data.first()
        val until = prefs[LOCKOUT_UNTIL] ?: 0L
        if (until > now) return@withContext UnlockResult.LockedOut(until)
        val meta = readMeta() ?: return@withContext UnlockResult.Wrong(0)
        val kek = VaultCrypto.deriveKey(password, b64d.decode(meta.salt), meta.iterations)
        val key = runCatching { VaultCrypto.decrypt(kek, b64d.decode(meta.wrappedByPassword)) }.getOrNull()
        kek.fill(0)
        if (key != null) {
            context.vaultPrefs.edit { it[FAILED] = 0; it[LOCKOUT_UNTIL] = 0L; it[ROUND] = 0 }
            vaultKey.value = key
            log(VaultAction.UNLOCKED, null)
            return@withContext UnlockResult.Success
        }
        log(VaultAction.UNLOCK_FAILED, null)
        var result: UnlockResult = UnlockResult.Wrong(0)
        context.vaultPrefs.edit {
            val failed = (it[FAILED] ?: 0) + 1
            if (failed >= MAX_ATTEMPTS) {
                val round = (it[ROUND] ?: 0) + 1
                val wait = (60_000L shl (round - 1).coerceIn(0, 6)).coerceAtMost(60 * 60_000L)
                it[FAILED] = 0
                it[ROUND] = round
                it[LOCKOUT_UNTIL] = now + wait
                result = UnlockResult.LockedOut(now + wait)
            } else {
                it[FAILED] = failed
                result = UnlockResult.Wrong(MAX_ATTEMPTS - failed)
            }
        }
        result
    }

    /** Opens the vault with the recovery code and sets a new master password. */
    suspend fun recover(code: String, newPassword: CharArray): Boolean = withContext(io) {
        val meta = readMeta() ?: return@withContext false
        val rKek = VaultCrypto.deriveKey(VaultCrypto.normalizeRecoveryCode(code).toCharArray(), b64d.decode(meta.recoverySalt), VaultCrypto.RECOVERY_ITERATIONS)
        val key = runCatching { VaultCrypto.decrypt(rKek, b64d.decode(meta.wrappedByRecovery)) }.getOrNull() ?: return@withContext false
        rewrapPassword(meta, key, newPassword)
        vaultKey.value = key
        context.vaultPrefs.edit { it[FAILED] = 0; it[LOCKOUT_UNTIL] = 0L; it[ROUND] = 0 }
        log(VaultAction.RECOVERED, null)
        true
    }

    suspend fun changePassword(current: CharArray, newPassword: CharArray): Boolean = withContext(io) {
        val meta = readMeta() ?: return@withContext false
        val kek = VaultCrypto.deriveKey(current, b64d.decode(meta.salt), meta.iterations)
        val key = runCatching { VaultCrypto.decrypt(kek, b64d.decode(meta.wrappedByPassword)) }.getOrNull() ?: return@withContext false
        rewrapPassword(meta, key, newPassword)
        log(VaultAction.PASSWORD_CHANGED, null)
        true
    }

    /** Makes a new recovery code (the old one stops working). Vault must be unlocked. */
    suspend fun newRecoveryCode(): String? = withContext(io) {
        val key = vaultKey.value ?: return@withContext null
        val meta = readMeta() ?: return@withContext null
        val code = VaultCrypto.newRecoveryCode()
        val rSalt = VaultCrypto.randomBytes(16)
        val rKek = VaultCrypto.deriveKey(code.toCharArray(), rSalt, VaultCrypto.RECOVERY_ITERATIONS)
        writeMeta(meta.copy(recoverySalt = b64e.encodeToString(rSalt), wrappedByRecovery = b64e.encodeToString(VaultCrypto.encrypt(rKek, key))))
        code
    }

    private fun rewrapPassword(meta: VaultMeta, key: ByteArray, newPassword: CharArray) {
        val salt = VaultCrypto.randomBytes(16)
        val kek = VaultCrypto.deriveKey(newPassword, salt, VaultCrypto.PASSWORD_ITERATIONS)
        writeMeta(
            meta.copy(
                iterations = VaultCrypto.PASSWORD_ITERATIONS,
                salt = b64e.encodeToString(salt),
                wrappedByPassword = b64e.encodeToString(VaultCrypto.encrypt(kek, key)),
            ),
        )
        kek.fill(0)
    }

    /** Call right after a successful biometric prompt while the vault is unlocked. */
    suspend fun enableBiometric(): Boolean = withContext(io) {
        val key = vaultKey.value ?: return@withContext false
        val meta = readMeta() ?: return@withContext false
        val wrapped = runCatching { biometricKey.wrap(key) }.getOrNull() ?: return@withContext false
        writeMeta(meta.copy(wrappedByBiometric = b64e.encodeToString(wrapped)))
        true
    }

    suspend fun disableBiometric() = withContext(io) {
        readMeta()?.let { writeMeta(it.copy(wrappedByBiometric = null)) }
        biometricKey.delete()
    }

    /** Call right after a successful biometric prompt. False if fingerprints changed: use the password. */
    suspend fun unlockWithBiometric(): Boolean = withContext(io) {
        val wrapped = readMeta()?.wrappedByBiometric ?: return@withContext false
        val key = runCatching { biometricKey.unwrap(b64d.decode(wrapped)) }.getOrNull()
        if (key == null) {
            disableBiometric()
            return@withContext false
        }
        vaultKey.value = key
        log(VaultAction.BIOMETRIC_UNLOCKED, null)
        true
    }

    /** Vault screens open now; when the last one closes (the user left the vault), it locks. */
    private var openScreens = 0

    /** A vault screen opened. */
    @Synchronized
    fun enterSection() { openScreens++ }

    /** A vault screen closed: leaving the vault locks it, so opening it again always asks. */
    @Synchronized
    fun leaveSection() {
        openScreens = (openScreens - 1).coerceAtLeast(0)
        if (openScreens == 0) lock()
    }

    fun lock() {
        lockJob?.cancel()
        vaultKey.value?.fill(0)
        vaultKey.value = null
    }

    // ---------------------------------------------------------------- auto-lock

    fun onAppBackgrounded() {
        if (vaultKey.value == null) return
        lockJob?.cancel()
        lockJob = scope.launch {
            val delayMs = autoLock.first().millis
            if (delayMs > 0) delay(delayMs)
            lock()
        }
    }

    fun onAppForegrounded() {
        lockJob?.cancel()
    }

    suspend fun setAutoLock(value: VaultAutoLock) {
        context.vaultPrefs.edit { it[AUTO_LOCK] = value.name }
    }

    // ---------------------------------------------------------------- staged draft (capture → vault)

    /**
     * Logins from a capture, held in memory only until the Vault takes them (and encrypts them on save) or a quarter of
     * an hour has passed. Never written to disk in the clear — the whole point of routing credentials to the Vault.
     */
    private var pending: Pair<Long, List<com.lifora.core.model.smart.SecretDraft>>? = null

    @Synchronized
    fun stageDrafts(drafts: List<com.lifora.core.model.smart.SecretDraft>) { if (drafts.isNotEmpty()) pending = clock.millis() to drafts }

    /** The staged logins, cleared as they are read so they are never reused or left in memory. */
    @Synchronized
    fun takeDrafts(): List<com.lifora.core.model.smart.SecretDraft> {
        val d = if (hasDrafts()) pending?.second.orEmpty() else emptyList()
        pending = null
        return d
    }

    @Synchronized
    fun hasDrafts(): Boolean {
        if (pending?.let { clock.millis() - it.first > 15 * 60_000 } == true) pending = null
        return pending != null
    }

    // ---------------------------------------------------------------- items

    suspend fun save(item: SecretItem): String = withContext(io) {
        val key = checkNotNull(vaultKey.value) { "Vault is locked" }
        val now = clock.millis()
        val id = item.id.ifEmpty { Ids.newId(now) }
        val created = if (item.createdAt == 0L) now else item.createdAt
        // Hidden fields that changed keep their earlier values (the last five), encrypted with the item.
        val before = if (item.id.isEmpty()) null else dao.all().firstOrNull { it.id == id }?.let { decryptOrNull(key, it) }
        val full = com.lifora.core.model.secrets.FieldHistory.carry(before, item, now).copy(id = id, createdAt = created, updatedAt = now)
        val ct = VaultCrypto.encrypt(key, full.encode().toByteArray(), id.toByteArray())
        dao.upsert(SecretItemEntity(id, PERSONAL_SPACE_ID, ct, created, now))
        log(if (item.id.isEmpty()) VaultAction.CREATED else VaultAction.EDITED, id)
        id
    }

    suspend fun moveToTrash(id: String) {
        dao.setDeleted(id, clock.millis(), clock.millis())
        log(VaultAction.DELETED, id)
    }

    /** Where saved vault filters (names and chip names only) are kept. */
    fun filterPrefs(): android.content.SharedPreferences = context.getSharedPreferences("vault_filters", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- files (keystores…)

    private val filesDir get() = java.io.File(context.filesDir, "vault_files").apply { mkdirs() }

    /**
     * Keeps a file in the vault: encrypted with the vault key (AES-GCM, its id as associated data) in the app's own
     * files. Returns its reference for a FILE field. Only on this phone: vault backups carry the fields, not files.
     */
    suspend fun saveFile(bytes: ByteArray, name: String): com.lifora.core.model.secrets.FileRef = withContext(io) {
        val key = checkNotNull(vaultKey.value) { "Vault is locked" }
        val id = java.util.UUID.randomUUID().toString()
        java.io.File(filesDir, "$id.bin").writeBytes(VaultCrypto.encrypt(key, bytes, id.toByteArray()))
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        com.lifora.core.model.secrets.FileRef(id, name.take(120), bytes.size.toLong(), sha)
    }

    /** The plain bytes of a vault file, or null when it is missing (another phone) or the vault is locked. */
    suspend fun readFile(ref: com.lifora.core.model.secrets.FileRef): ByteArray? = withContext(io) {
        val key = vaultKey.value ?: return@withContext null
        val f = java.io.File(filesDir, "${ref.fileId}.bin")
        if (!f.exists()) return@withContext null
        runCatching { VaultCrypto.decrypt(key, f.readBytes(), ref.fileId.toByteArray()) }.getOrNull()
    }

    /** Writes a vault file out (Save as…); every export is in the item's history. */
    suspend fun exportFile(ref: com.lifora.core.model.secrets.FileRef, itemId: String, to: android.net.Uri): Boolean = withContext(io) {
        val bytes = readFile(ref) ?: return@withContext false
        val ok = runCatching { context.contentResolver.openOutputStream(to)?.use { it.write(bytes) } != null }.getOrDefault(false)
        if (ok) log(VaultAction.EXPORTED, itemId)
        ok
    }

    suspend fun log(action: VaultAction, itemId: String?) {
        dao.log(SecretLogEntity(Ids.newId(clock.millis()), itemId, action.name, clock.millis()))
        dao.trimLog(clock.millis() - 180L * 24 * 60 * 60 * 1000)
    }

    /** Deletes the vault and every item in it. Used when both the password and recovery code are lost. */
    suspend fun resetVault() = withContext(io) {
        lock()
        dao.deleteAll()
        dao.clearLog()
        biometricKey.delete()
        metaFile.delete()
        forgetOutline()
        context.vaultPrefs.edit { it.clear() }
        setUp.value = false
    }

    /**
     * Copies [text] marked as sensitive (keyboards and clipboard previews hide it) and clears it
     * after [clearAfterMs] if it is still on the clipboard. Must be called on the main thread.
     */
    fun copyToClipboard(label: String, text: String, itemId: String?, clearAfterMs: Long = 30_000) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        // "lifora:" marks Lifora's own copy: the clipboard history and the copied-text question never take it.
        val clip = ClipData.newPlainText(com.lifora.core.data.capture.ClipboardHub.OWN + "secret", text)
        clip.description.extras = PersistableBundle().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            } else {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
        cm.setPrimaryClip(clip)
        scope.launch { log(VaultAction.COPIED, itemId) }
        clipJob?.cancel()
        clipJob = scope.launch(Dispatchers.Main) {
            delay(clearAfterMs)
            val current = runCatching { cm.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()
            if (current == text) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) cm.clearPrimaryClip() else cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }
    }

    private fun decryptOrNull(key: ByteArray, e: SecretItemEntity): SecretItem? = runCatching {
        SecretItem.decode(String(VaultCrypto.decrypt(key, e.ciphertext, e.id.toByteArray())))
    }.getOrNull()

    private fun readMeta(): VaultMeta? = runCatching { json.decodeFromString(VaultMeta.serializer(), metaFile.readText()) }.getOrNull()

    private fun writeMeta(meta: VaultMeta) {
        val tmp = File(metaFile.parentFile, metaFile.name + ".tmp")
        tmp.writeText(json.encodeToString(VaultMeta.serializer(), meta))
        check(tmp.renameTo(metaFile)) { "Could not save vault" }
    }

    // ---------------------------------------------------------------- Trash
    override val entityType: String = "secret"

    override fun observeTrashed(): Flow<List<TrashedItem>> = combine(dao.observeTrashed(), vaultKey) { rows, key ->
        rows.map { e ->
            val title = key?.let { decryptOrNull(it, e)?.title }.orEmpty()
            TrashedItem(entityType, e.id, title, e.deletedAt ?: e.updatedAt)
        }
    }.flowOn(io)

    override suspend fun restore(id: String) {
        dao.setDeleted(id, null, clock.millis())
        log(VaultAction.RESTORED, id)
    }

    override suspend fun deleteForever(id: String) = dao.deleteForever(id)

    override suspend fun purgeTrashedBefore(cutoff: Long): Int = dao.purge(cutoff)

    private companion object {
        const val MAX_ATTEMPTS = 5
        val AUTO_LOCK = stringPreferencesKey("auto_lock")
        val SHARE_NAMES = androidx.datastore.preferences.core.booleanPreferencesKey("share_names")
        const val OUTLINE = "vault_names"
        val FAILED = intPreferencesKey("failed")
        val ROUND = intPreferencesKey("round")
        val LOCKOUT_UNTIL = longPreferencesKey("lockout_until")
    }
}
