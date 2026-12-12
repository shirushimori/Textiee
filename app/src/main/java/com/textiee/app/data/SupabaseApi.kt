package com.textiee.app.data

import com.clerk.api.Clerk
import com.clerk.api.network.serialization.ClerkResult
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.json.Json

class ApiException(val status: Int, val payload: String) :
    RuntimeException("Supabase ${status}: $payload")

/**
 * Thin PostgREST/Storage client. Every call carries the Clerk session token,
 * which Supabase validates as a third-party auth JWT; RLS does the rest.
 */
class SupabaseApi(private val baseUrl: String, private val publishableKey: String) {
    private val http = HttpClient(OkHttp) {
        expectSuccess = false
    }

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private suspend fun authHeaders(): Pair<String, String>? {
        val token = when (val result = Clerk.auth.getToken()) {
            is ClerkResult.Success<*> -> result.value as? String
            else -> null
        } ?: return null
        return "Authorization" to "Bearer $token"
    }

    private suspend fun request(
        method: String,
        table: String,
        query: String = "",
        body: String? = null,
        prefer: String? = null,
    ): String {
        val auth = authHeaders() ?: throw ApiException(401, "Not signed in to Clerk")
        val url = buildString {
            append(baseUrl.trimEnd('/'))
            append("/rest/v1/")
            append(table)
            if (query.isNotEmpty()) {
                append('?')
                append(query)
            }
        }
        val response = when (method) {
            "GET" -> http.get(url) {
                header("apikey", publishableKey)
                header("Authorization", auth.second)
            }
            "POST" -> http.post(url) {
                header("apikey", publishableKey)
                header("Authorization", auth.second)
                if (prefer != null) header("Prefer", prefer)
                contentType(ContentType.Application.Json)
                setBody(body ?: "{}")
            }
            "PATCH" -> http.patch(url) {
                header("apikey", publishableKey)
                header("Authorization", auth.second)
                if (prefer != null) header("Prefer", prefer)
                contentType(ContentType.Application.Json)
                setBody(body ?: "{}")
            }
            "DELETE" -> http.delete(url) {
                header("apikey", publishableKey)
                header("Authorization", auth.second)
                if (prefer != null) header("Prefer", prefer)
            }
            else -> error("Unsupported method $method")
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw ApiException(response.status.value, text)
        }
        return text
    }

    suspend fun select(table: String, query: String = ""): String =
        request("GET", table, query)

    suspend fun insert(
        table: String,
        body: String,
        query: String = "",
        prefer: String = "return=representation",
    ): String = request("POST", table, query, body = body, prefer = prefer)

    suspend fun update(table: String, query: String, body: String): String =
        request("PATCH", table, query, body, prefer = "return=representation")

    suspend fun delete(table: String, query: String): String =
        request("DELETE", table, query)

    suspend fun rpc(name: String, body: String = "{}"): String =
        request("POST", "rpc/$name", body = body)

    suspend fun uploadAttachment(path: String, bytes: ByteArray) {
        val auth = authHeaders() ?: throw ApiException(401, "Not signed in to Clerk")
        val url = "${baseUrl.trimEnd('/')}/storage/v1/object/attachments/$path"
        val response = http.post(url) {
            header("apikey", publishableKey)
            header("Authorization", auth.second)
            header("x-upsert", "true")
            contentType(ContentType.Application.OctetStream)
            setBody(bytes)
        }
        val text = response.bodyAsText()
        if (response.status != HttpStatusCode.OK && response.status.value !in 200..299) {
            throw ApiException(response.status.value, text)
        }
    }

    suspend fun downloadAttachment(path: String): ByteArray {
        val auth = authHeaders() ?: throw ApiException(401, "Not signed in to Clerk")
        val url = "${baseUrl.trimEnd('/')}/storage/v1/object/authenticated/attachments/$path"
        val response = http.get(url) {
            header("apikey", publishableKey)
            header("Authorization", auth.second)
        }
        if (response.status.value !in 200..299) {
            throw ApiException(response.status.value, response.bodyAsText())
        }
        return response.body()
    }

    suspend fun deleteAttachment(path: String) {
        val auth = authHeaders() ?: return
        val url = "${baseUrl.trimEnd('/')}/storage/v1/object/attachments/$path"
        runCatching {
            http.delete(url) {
                header("apikey", publishableKey)
                header("Authorization", auth.second)
            }
        }
    }

    companion object {
        fun encode(value: String): String =
            java.net.URLEncoder.encode(value, "UTF-8")

        fun quote(value: String): String = "\"${value.replace("\"", "\\\"")}\""
    }
}
