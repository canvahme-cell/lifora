package com.lifora.core.security

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides the random 32-byte passphrase of the encrypted local database.
 * The passphrase is stored on disk only in Keystore-encrypted form.
 */
@Singleton
class DatabasePassphrase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cipher: KeystoreCipher,
) {
    private val file: File get() = File(context.noBackupFilesDir, FILE_NAME)

    @Synchronized
    fun get(): ByteArray {
        val f = file
        if (f.exists()) {
            return cipher.decrypt(f.readBytes())
        }
        val passphrase = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val tmp = File(f.parentFile, "$FILE_NAME.tmp")
        tmp.writeBytes(cipher.encrypt(passphrase))
        check(tmp.renameTo(f)) { "Could not store database key" }
        return passphrase
    }

    companion object {
        const val FILE_NAME = "lifora_db.key"

        /** Stores [raw] as this phone's database key (used when restoring a backup, before the database opens). */
        fun install(context: Context, keystore: KeystoreCipher, raw: ByteArray) {
            val f = File(context.noBackupFilesDir, FILE_NAME)
            val tmp = File(f.parentFile, "$FILE_NAME.tmp")
            tmp.writeBytes(keystore.encrypt(raw))
            check(tmp.renameTo(f)) { "Could not store database key" }
        }
    }
}
