package com.lifora.core.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A signed-in Supabase session. */
@kotlinx.serialization.Serializable
data class Session(val accessToken: String, val refreshToken: String, val expiresAt: Long, val userId: String, val email: String)

class SyncException(val kind: Kind, message: String = "") : Exception(message) {
    enum class Kind { NETWORK, BAD_LOGIN, EMAIL_NOT_CONFIRMED, USER_EXISTS, WEAK_PASSWORD, RATE_LIMIT, SIGNED_OUT, SERVER, CONFIRM_SENT }
}

/** One synced row as stored on the server. */
data class RemoteRow(val tbl: String, val pk: String, val data: JsonObject?, val updatedAt: Long, val deleted: Boolean, val rev: Long = 0)

/** Supabase Auth (email + password) and the sync table, over plain HTTPS. */
class SupabaseApi(private val url: String, private val key: String) {
    private val json = Json { ignoreUnknownKeys = true }
    private val media = "application/json".toMediaType()
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    val configured: Boolean get() = url.isNotBlank() && key.isNotBlank()

    private fun call(path: String, body: JsonElement?, token: String? = null, method: String = "POST"): JsonElement {
        val b = Request.Builder().url(url.trimEnd('/') + path).header("apikey", key)
        token?.let { b.header("Authorization", "Bearer $it") }
        if (method == "GET") b.get() else b.post((body ?: JsonObject(emptyMap())).toString().toRequestBody(media))
        val res = try {
            http.newCall(b.build()).execute()
        } catch (e: IOException) {
            throw SyncException(SyncException.Kind.NETWORK, e.message.orEmpty())
        }
        res.use {
            val text = it.body?.string().orEmpty()
            if (it.isSuccessful) return if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text)
            val err = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            val code = listOf("error_code", "code", "error").firstNotNullOfOrNull { k -> err?.get(k)?.jsonPrimitive?.contentOrNull }.orEmpty()
            throw SyncException(
                when {
                    code == "email_not_confirmed" -> SyncException.Kind.EMAIL_NOT_CONFIRMED
                    code == "invalid_credentials" || code == "invalid_grant" -> SyncException.Kind.BAD_LOGIN
                    code == "user_already_exists" || code == "email_exists" -> SyncException.Kind.USER_EXISTS
                    code == "weak_password" -> SyncException.Kind.WEAK_PASSWORD
                    it.code == 429 -> SyncException.Kind.RATE_LIMIT
                    it.code == 401 || code == "PGRST301" || code == "bad_jwt" -> SyncException.Kind.SIGNED_OUT
                    else -> SyncException.Kind.SERVER
                },
                "HTTP ${it.code} $code ${text.take(200)}",
            )
        }
    }

    private fun session(o: JsonObject, fallbackEmail: String = ""): Session {
        val user = o["user"]?.jsonObject
        return Session(
            o["access_token"]!!.jsonPrimitive.content,
            o["refresh_token"]!!.jsonPrimitive.content,
            System.currentTimeMillis() + (o["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600) * 1000,
            user?.get("id")?.jsonPrimitive?.content.orEmpty(),
            user?.get("email")?.jsonPrimitive?.contentOrNull ?: fallbackEmail,
        )
    }

    fun signIn(email: String, password: String): Session =
        session(call("/auth/v1/token?grant_type=password", buildJsonObject { put("email", email); put("password", password) }).jsonObject, email)

    /** Signs in (or creates the account) with a Google ID token; [nonce] is the raw nonce whose SHA-256 went to Google. */
    fun signInWithGoogle(idToken: String, nonce: String): Session =
        session(call("/auth/v1/token?grant_type=id_token", buildJsonObject { put("provider", "google"); put("id_token", idToken); put("nonce", nonce) }).jsonObject)

    /** Creates the account. When the project asks for e-mail confirmation there is no session yet: CONFIRM_SENT. */
    fun signUp(email: String, password: String): Session {
        val o = call("/auth/v1/signup", buildJsonObject { put("email", email); put("password", password) }).jsonObject
        if (o["access_token"] == null) throw SyncException(SyncException.Kind.CONFIRM_SENT)
        return session(o, email)
    }

    fun refresh(s: Session): Session =
        session(call("/auth/v1/token?grant_type=refresh_token", buildJsonObject { put("refresh_token", s.refreshToken) }).jsonObject, s.email)

    fun resetPassword(email: String) {
        call("/auth/v1/recover", buildJsonObject { put("email", email) })
    }

    fun signOut(s: Session) {
        runCatching { call("/auth/v1/logout", null, s.accessToken) }
    }

    fun pull(s: Session, sinceRev: Long, limit: Int): List<RemoteRow> {
        val arr = call("/rest/v1/sync_row?select=tbl,pk,data,updated_at,deleted,rev&rev=gt.$sinceRev&order=rev.asc&limit=$limit", null, s.accessToken, "GET").jsonArray
        return arr.map { e ->
            val o = e.jsonObject
            RemoteRow(
                o["tbl"]!!.jsonPrimitive.content, o["pk"]!!.jsonPrimitive.content, o["data"] as? JsonObject,
                o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0, o["deleted"]?.jsonPrimitive?.content == "true", o["rev"]?.jsonPrimitive?.longOrNull ?: 0,
            )
        }
    }

    // ---------------------------------------------------------------- Family books (entries arrive already encrypted)

    fun createBook(s: Session, id: String, joinHash: String, nameEnc: String) {
        call("/rest/v1/rpc/create_book", buildJsonObject { put("p_id", id); put("p_join_hash", joinHash); put("p_name_enc", nameEnc) }, s.accessToken)
    }

    fun joinBook(s: Session, id: String, token: String, nameEnc: String): Boolean =
        call("/rest/v1/rpc/join_book", buildJsonObject { put("p_id", id); put("p_token", token); put("p_name_enc", nameEnc) }, s.accessToken).jsonPrimitive.content == "true"

    /** Members as (user id, encrypted name). */
    fun bookMembers(s: Session, id: String): List<Pair<String, String>> =
        call("/rest/v1/shared_member?select=user_id,name_enc&book_id=eq.$id", null, s.accessToken, "GET").jsonArray.map { e ->
            e.jsonObject["user_id"]!!.jsonPrimitive.content to e.jsonObject["name_enc"]!!.jsonPrimitive.content
        }

    /** Entries changed after [sinceRev]: (id, payload, updatedAt, deleted, rev). */
    fun bookEntries(s: Session, id: String, sinceRev: Long): List<RemoteRow> =
        call("/rest/v1/shared_entry?select=id,payload,updated_at,deleted,rev&book_id=eq.$id&rev=gt.$sinceRev&order=rev.asc&limit=500", null, s.accessToken, "GET").jsonArray.map { e ->
            val o = e.jsonObject
            RemoteRow(
                "shared_entry", o["id"]!!.jsonPrimitive.content, buildJsonObject { put("payload", o["payload"]!!.jsonPrimitive.content) },
                o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0, o["deleted"]?.jsonPrimitive?.content == "true", o["rev"]?.jsonPrimitive?.longOrNull ?: 0,
            )
        }

    fun pushBookEntries(s: Session, id: String, rows: List<Triple<String, String, Pair<Long, Boolean>>>): Int {
        val body = buildJsonObject {
            put("p_book", id)
            put("p_rows", JsonArray(rows.map { (eid, payload, meta) -> buildJsonObject { put("id", eid); put("payload", payload); put("updated_at", meta.first); put("deleted", meta.second) } }))
        }
        return call("/rest/v1/rpc/push_book_entries", body, s.accessToken).jsonPrimitive.content.toIntOrNull() ?: 0
    }

    fun push(s: Session, rows: List<RemoteRow>): Int {
        val body = buildJsonObject {
            put("rows", JsonArray(rows.map { r ->
                buildJsonObject {
                    put("tbl", r.tbl); put("pk", r.pk); put("updated_at", r.updatedAt); put("deleted", r.deleted)
                    put("data", r.data ?: JsonObject(emptyMap()))
                }
            }))
        }
        return call("/rest/v1/rpc/push_rows", body, s.accessToken).jsonPrimitive.content.toIntOrNull() ?: 0
    }
}
