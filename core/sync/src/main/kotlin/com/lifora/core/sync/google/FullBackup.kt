package com.lifora.core.sync.google

import android.content.Context
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.security.BackupCrypto
import com.lifora.core.security.DatabasePassphrase
import com.lifora.core.security.FileCipher
import com.lifora.core.security.KeystoreCipher
import com.lifora.core.security.vault.VaultCrypto
import java.io.BufferedInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * One file with everything on this phone: the encrypted database, attachment files, settings and the keys to open
 * them, all locked with the backup password. Restoring puts it in a staging folder; it replaces the app's data the
 * next time Lifora starts, before anything opens the database.
 */
object FullBackup {
    const val FORMAT = 1

    /** Settings kept in a backup. Not sync_prefs (the cloud account signs in again) or reminders (rebuilt). */
    private val DATASTORES = listOf("settings", "security", "finance_prefs", "ai_prefs", "vault_prefs")
    private val SHARED_PREFS = listOf("prayer", "phone_mode", "zakat", "briefing", "money_capture")

    private fun staging(context: Context) = File(context.filesDir, "restore_staging")
    private fun marker(context: Context) = File(context.filesDir, "restore_ready")
    private fun sharedPrefsDir(context: Context) = File(context.applicationInfo.dataDir, "shared_prefs")

    /** Writes the encrypted backup to [out]. */
    fun create(context: Context, db: LiforaDatabase, dbKey: ByteArray, filesKey: ByteArray, key: BackupCrypto.Key, out: File) {
        val zip = File(context.cacheDir, "backup.zip")
        try {
            runCatching { db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() } }
            ZipOutputStream(zip.outputStream().buffered()).use { z ->
                fun put(name: String, bytes: ByteArray) {
                    z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry()
                }
                fun putFile(name: String, f: File) {
                    if (!f.isFile) return
                    z.putNextEntry(ZipEntry(name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
                }
                put("manifest.json", """{"format":$FORMAT,"createdAt":${System.currentTimeMillis()},"db":${db.openHelper.readableDatabase.version}}""".toByteArray())
                put("keys/db.key", dbKey)
                put("keys/files.key", filesKey)
                putFile("db/${LiforaDatabase.NAME}", context.getDatabasePath(LiforaDatabase.NAME))
                val att = File(context.filesDir, "attachments")
                att.walkTopDown().filter { it.isFile }.forEach { putFile("files/attachments/" + it.relativeTo(att).invariantSeparatorsPath, it) }
                val smart = File(context.filesDir, "smart")
                smart.walkTopDown().filter { it.isFile }.forEach { putFile("files/smart/" + it.relativeTo(smart).invariantSeparatorsPath, it) }
                DATASTORES.forEach { putFile("files/datastore/$it.preferences_pb", File(context.filesDir, "datastore/$it.preferences_pb")) }
                SHARED_PREFS.forEach { putFile("prefs/$it.xml", File(sharedPrefsDir(context), "$it.xml")) }
                putFile("nobackup/vault_meta.json", File(context.noBackupFilesDir, "vault_meta.json"))
            }
            zip.inputStream().buffered().use { input -> out.outputStream().buffered().use { BackupCrypto.encrypt(key, input, it) } }
        } finally {
            zip.delete()
        }
    }

    /** Checks the password, unpacks the backup to the staging folder and marks it ready. Throws WrongPasswordException. */
    fun stage(context: Context, encrypted: File, password: CharArray) {
        val zip = File(context.cacheDir, "restore.zip")
        val dir = staging(context)
        try {
            BufferedInputStream(encrypted.inputStream(), 1 shl 16).use { input ->
                val (salt, iterations) = BackupCrypto.header(input)
                val key = VaultCrypto.deriveKey(password, salt, iterations)
                zip.outputStream().buffered().use { BackupCrypto.decrypt(key, input, it) }
            }
            dir.deleteRecursively()
            dir.mkdirs()
            var hasDb = false
            ZipInputStream(zip.inputStream().buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val target = File(dir, e.name).canonicalFile
                    require(target.path.startsWith(dir.canonicalPath + File.separator)) { "bad entry" }
                    if (e.isDirectory) continue
                    target.parentFile?.mkdirs()
                    target.outputStream().use { z.copyTo(it) }
                    if (e.name == "db/${LiforaDatabase.NAME}") hasDb = true
                }
            }
            require(hasDb && File(dir, "keys/db.key").isFile) { "not a Lifora backup" }
            marker(context).writeText(System.currentTimeMillis().toString())
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        } finally {
            zip.delete()
        }
    }

    /** Call first thing in Application.onCreate. Returns true when a backup was restored. */
    fun applyIfReady(
        context: Context,
        installKeys: (db: ByteArray, files: ByteArray?) -> Unit = { d, f ->
            val keystore = KeystoreCipher()
            DatabasePassphrase.install(context, keystore, d)
            f?.let { FileCipher.install(context, keystore, it) }
        },
    ): Boolean {
        val mark = marker(context)
        val dir = staging(context)
        if (!mark.exists() || !dir.isDirectory) return false
        return try {
            installKeys(File(dir, "keys/db.key").readBytes(), File(dir, "keys/files.key").takeIf { it.isFile }?.readBytes())
            val dbFile = context.getDatabasePath(LiforaDatabase.NAME)
            listOf("", "-wal", "-shm", "-journal").forEach { File(dbFile.path + it).delete() }
            dbFile.parentFile?.mkdirs()
            File(dir, "db/${LiforaDatabase.NAME}").copyTo(dbFile, overwrite = true)
            val att = File(context.filesDir, "attachments")
            att.deleteRecursively()
            File(dir, "files/attachments").takeIf { it.isDirectory }?.copyRecursively(att, overwrite = true)
            File(dir, "files/smart").takeIf { it.isDirectory }?.copyRecursively(File(context.filesDir, "smart"), overwrite = true)
            File(dir, "files/datastore").listFiles()?.forEach { it.copyTo(File(context.filesDir, "datastore/${it.name}"), overwrite = true) }
            File(context.filesDir, "datastore/sync_prefs.preferences_pb").delete()
            File(dir, "prefs").listFiles()?.forEach { it.copyTo(File(sharedPrefsDir(context), it.name), overwrite = true) }
            File(sharedPrefsDir(context), "reminders.xml").delete()
            File(dir, "nobackup/vault_meta.json").takeIf { it.isFile }?.copyTo(File(context.noBackupFilesDir, "vault_meta.json"), overwrite = true)
            true
        } finally {
            dir.deleteRecursively()
            mark.delete()
        }
    }
}
