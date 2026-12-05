package com.lifora.core.sync.google

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit

data class DriveFile(val id: String, val name: String, val size: Long, val modifiedAt: Long)

class DriveException(val code: Int, message: String) : Exception(message) {
    val unauthorized: Boolean get() = code == 401 || code == 403
}

/**
 * Google Drive REST v3, limited to the app's hidden folder (scope drive.appdata): Lifora can only see its own
 * backup files, never the user's other Drive files.
 */
class DriveApi(
    private val http: OkHttpClient = OkHttpClient.Builder().readTimeout(5, TimeUnit.MINUTES).writeTimeout(5, TimeUnit.MINUTES).build(),
    private val base: String = "https://www.googleapis.com",
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun Request.Builder.auth(token: String) = header("Authorization", "Bearer $token")

    private fun <T> exec(req: Request, read: (okhttp3.Response) -> T): T = http.newCall(req).execute().use { r ->
        if (!r.isSuccessful) throw DriveException(r.code, "Drive HTTP ${r.code} ${r.body?.string()?.take(300)}")
        read(r)
    }

    fun list(token: String): List<DriveFile> {
        val url = "$base/drive/v3/files?spaces=appDataFolder&pageSize=100&orderBy=modifiedTime%20desc&fields=files(id,name,size,modifiedTime)"
        val body = exec(Request.Builder().url(url).auth(token).get().build()) { it.body!!.string() }
        return json.parseToJsonElement(body).jsonObject["files"]?.jsonArray.orEmpty().map { e ->
            val o = e.jsonObject
            DriveFile(
                o["id"]!!.jsonPrimitive.content,
                o["name"]?.jsonPrimitive?.content.orEmpty(),
                o["size"]?.jsonPrimitive?.longOrNull ?: o["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                o["modifiedTime"]?.jsonPrimitive?.content?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0,
            )
        }
    }

    /** Resumable upload, streamed from [file]. */
    fun upload(token: String, file: File, name: String): String {
        val meta: JsonObject = buildJsonObject {
            put("name", name)
            put("parents", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("appDataFolder")) })
        }
        val start = Request.Builder()
            .url("$base/upload/drive/v3/files?uploadType=resumable&fields=id")
            .auth(token)
            .header("X-Upload-Content-Type", "application/octet-stream")
            .header("X-Upload-Content-Length", file.length().toString())
            .post(meta.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()
        val location = exec(start) { it.header("Location") } ?: throw DriveException(0, "no upload location")
        val put = Request.Builder().url(location).auth(token).put(file.asRequestBody("application/octet-stream".toMediaType())).build()
        val body = exec(put) { it.body!!.string() }
        return json.parseToJsonElement(body).jsonObject["id"]!!.jsonPrimitive.content
    }

    fun download(token: String, id: String, dest: File) {
        exec(Request.Builder().url("$base/drive/v3/files/$id?alt=media").auth(token).get().build()) { r ->
            dest.outputStream().use { out -> r.body!!.byteStream().copyTo(out) }
        }
    }

    fun delete(token: String, id: String) {
        exec(Request.Builder().url("$base/drive/v3/files/$id").auth(token).delete().build()) { }
    }
}
