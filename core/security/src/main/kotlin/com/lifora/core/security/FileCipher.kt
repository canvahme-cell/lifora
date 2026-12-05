package com.lifora.core.security

import android.content.Context
import com.lifora.core.security.vault.VaultCrypto
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypts attachment files (e.g. Vault documents) with a random key that is itself
 * protected by the Android Keystore. Files are AES-256-GCM encrypted as a whole.
 */
@Singleton
class FileCipher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val keystore: KeystoreCipher,
) {
    private val keyFile get() = File(context.noBackupFilesDir, "lifora_files.key")

    @Synchronized
    private fun key(): ByteArray {
        val f = keyFile
        if (f.exists()) return keystore.decrypt(f.readBytes())
        val k = VaultCrypto.newVaultKey()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(keystore.encrypt(k))
        check(tmp.renameTo(f)) { "Could not store file key" }
        return k
    }

    /** The raw file key, only for the password-encrypted full backup. */
    fun exportKey(): ByteArray = key()

    fun encrypt(plain: ByteArray, aad: String): ByteArray = VaultCrypto.encrypt(key(), plain, aad.toByteArray())

    fun decrypt(data: ByteArray, aad: String): ByteArray = VaultCrypto.decrypt(key(), data, aad.toByteArray())

    companion object {
        const val KEY_FILE = "lifora_files.key"

        fun install(context: Context, keystore: KeystoreCipher, raw: ByteArray) {
            val f = File(context.noBackupFilesDir, KEY_FILE)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeBytes(keystore.encrypt(raw))
            check(tmp.renameTo(f)) { "Could not store file key" }
        }
    }
}
