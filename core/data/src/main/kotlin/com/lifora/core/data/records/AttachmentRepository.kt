package com.lifora.core.data.records

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.lifora.core.common.Ids
import com.lifora.core.common.IoDispatcher
import com.lifora.core.database.dao.AttachmentDao
import com.lifora.core.database.entity.AttachmentEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.model.records.Attachment
import com.lifora.core.security.FileCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Photos and files attached to records. Stored privately on the phone (Google Drive upload comes with 1E).
 * Vault documents are encrypted before they touch the disk.
 */
@Singleton
class AttachmentRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: AttachmentDao,
    private val cipher: FileCipher,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val search: javax.inject.Provider<SearchRepository>,
) {
    /** Saves text read from a photo (never for encrypted vault files) and makes it searchable. */
    suspend fun saveOcr(id: String, text: String) = withContext(io) {
        val a = dao.get(id) ?: return@withContext
        if (a.encrypted || text.isBlank()) return@withContext
        dao.setOcr(id, text.take(20_000))
        runCatching { search.get().indexAttachment(a.copy(ocrText = text.take(20_000))) }
    }

    suspend fun mime(id: String): String? = dao.get(id)?.mime

    private val dir get() = File(context.filesDir, "attachments").apply { mkdirs() }
    private val openDir get() = File(context.cacheDir, "open").apply { mkdirs() }
    private val cameraDir get() = File(context.cacheDir, "camera").apply { mkdirs() }
    private val shareDir get() = File(context.cacheDir, "share").apply { mkdirs() }
    val authority: String get() = "${context.packageName}.files"

    fun observe(ownerType: String, ownerId: String): Flow<List<Attachment>> = dao.observeFor(ownerType, ownerId).map { l ->
        l.map { Attachment(it.id, it.ownerType, it.ownerId, it.name, it.mime, it.size, it.encrypted, it.createdAt) }
    }

    /** Bytes behind a content Uri (e.g. a scanned page), at most the attachment limit. */
    suspend fun readUri(uri: Uri): ByteArray? = withContext(io) {
        runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()?.takeIf { it.size <= MAX_BYTES }
    }

    fun observeAllOf(ownerType: String): Flow<List<Attachment>> = dao.observeByType(ownerType).map { l ->
        l.map { Attachment(it.id, it.ownerType, it.ownerId, it.name, it.mime, it.size, it.encrypted, it.createdAt) }
    }

    /** A fresh content Uri the camera app can write a photo into. */
    fun newCameraUri(): Uri {
        val f = File(cameraDir, "photo_${clock.millis()}.jpg")
        return FileProvider.getUriForFile(context, authority, f)
    }

    /** Copies the picked file into Lifora's private storage. Returns null if it is too big or unreadable. */
    suspend fun import(uri: Uri, ownerType: String, ownerId: String, encrypt: Boolean): String? = withContext(io) {
        val cr = context.contentResolver
        var name = "file"
        var size = -1L
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0) ?: name
                    size = c.getLong(1)
                }
            }
        }
        // A picture made in Lifora (a drawing) comes as a file of our own.
        if (uri.scheme == "file") uri.lastPathSegment?.let { name = it }
        if (size > MAX_BYTES) return@withContext null
        val bytes = runCatching { cr.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return@withContext null
        if (bytes.size > MAX_BYTES) return@withContext null
        val mime = cr.getType(uri) ?: guessMime(name)
        if (name == "file") name = uri.lastPathSegment ?: name
        val now = clock.millis()
        val id = Ids.newId(now)
        val out = File(dir, id)
        out.writeBytes(if (encrypt) cipher.encrypt(bytes, id) else bytes)
        dao.upsert(AttachmentEntity(id, PERSONAL_SPACE_ID, ownerType, ownerId, name, mime, bytes.size.toLong(), "attachments/$id", encrypt, null, createdAt = now))
        id
    }

    /** Plain bytes of an attachment (decrypted if needed), e.g. to show an image. */
    suspend fun bytes(id: String): ByteArray? = withContext(io) {
        val a = dao.get(id) ?: return@withContext null
        val raw = File(context.filesDir, a.localPath).takeIf { it.exists() }?.readBytes() ?: return@withContext null
        if (a.encrypted) runCatching { cipher.decrypt(raw, a.id) }.getOrNull() else raw
    }

    /**
     * A content Uri other apps can open (PDF viewers, galleries). Encrypted files are decrypted into
     * a private cache folder that is cleared every time the app starts.
     */
    suspend fun shareableUri(id: String): Pair<Uri, String>? = withContext(io) {
        val a = dao.get(id) ?: return@withContext null
        val file = if (a.encrypted) {
            val plain = bytes(id) ?: return@withContext null
            File(openDir, safeName(a.name)).apply { writeBytes(plain) }
        } else {
            File(context.filesDir, a.localPath).takeIf { it.exists() } ?: return@withContext null
        }
        FileProvider.getUriForFile(context, authority, file) to a.mime
    }

    /** Info about one file (name, type, whether it is encrypted). */
    suspend fun info(id: String): Attachment? = withContext(io) { dao.get(id)?.let { Attachment(it.id, it.ownerType, it.ownerId, it.name, it.mime, it.size, it.encrypted, it.createdAt) } }

    /**
     * A file made to be shared (e.g. a document as one PDF), written to the share folder (emptied at the next
     * start) and offered through the app's file provider.
     */
    suspend fun shareBytes(name: String, bytes: ByteArray): Uri = withContext(io) {
        val f = File(shareDir, safeName(name)).apply { writeBytes(bytes) }
        FileProvider.getUriForFile(context, authority, f)
    }

    suspend fun delete(id: String) = withContext(io) {
        dao.get(id)?.let { File(context.filesDir, it.localPath).delete() }
        dao.delete(id)
    }

    /** Removes decrypted copies left from the last session. */
    fun clearOpenCache() {
        openDir.listFiles()?.forEach { it.delete() }
        cameraDir.listFiles()?.forEach { it.delete() }
        shareDir.listFiles()?.forEach { it.delete() }
    }

    private fun safeName(n: String) = n.replace(Regex("[^\\p{L}\\p{N}._-]"), "_").take(80).ifEmpty { "file" }

    private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "pdf" -> "application/pdf"
        else -> "application/octet-stream"
    }

    companion object {
        const val MAX_BYTES = 25L * 1024 * 1024
    }
}
