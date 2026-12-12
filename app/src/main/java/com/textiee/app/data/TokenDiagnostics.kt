package com.textiee.app.data

import android.util.Base64
import com.clerk.api.Clerk
import com.clerk.api.network.serialization.ClerkResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.HttpURLConnection
import java.net.URL

/**
 * Summarizes the Clerk session token without ever printing the token itself:
 * the header algorithm/key id, the claims Supabase uses to verify it, and
 * whether Supabase would actually be able to fetch the signing keys.
 */
object TokenDiagnostics {
    suspend fun describe(clerkPublishableKey: String?): String = withContext(Dispatchers.IO) {
        val result = Clerk.auth.getToken()
        val token = (result as? ClerkResult.Success<*>)?.value as? String
            ?: return@withContext "No Clerk session token available"
        val parts = token.split('.')
        if (parts.size < 2) return@withContext "Clerk token is not a JWT"
        val header = decode(parts[0])
        val claims = decode(parts[1])
        val iss = claims.string("iss")
        val expectedHost = clerkPublishableKey?.let { keyHost(it) }
        val exp = claims.string("exp")
        val expired = exp?.toLongOrNull()?.let { it * 1000 < System.currentTimeMillis() } == true
        val jwks = iss?.let { fetchStatus("$it/.well-known/jwks.json") }

        buildString {
            append("alg=").append(header.string("alg") ?: "-")
            append(" kid=").append(header.string("kid") ?: "-")
            append("\niss=").append(iss ?: "-")
            if (expectedHost != null) {
                append("\nclerk key host=").append(expectedHost)
                append(" match=").append(if (iss == "https://$expectedHost") "yes" else "NO")
            }
            append("\naud=").append(claims.string("aud") ?: "-")
            append("\nrole=").append(claims.string("role") ?: "(missing)")
            append("\nsub=").append(claims.string("sub")?.take(10)?.plus("…") ?: "-")
            append("\nexp=").append(exp ?: "-").append(if (expired) " (EXPIRED)" else "")
            append("\njwks=").append(jwks ?: "-")
        }
    }

    /** Clerk frontend API host encoded in a publishable key (base64, trailing $). */
    private fun keyHost(publishableKey: String): String? = runCatching {
        val raw = publishableKey
            .removePrefix("pk_test_")
            .removePrefix("pk_live_")
        val decoded = String(
            Base64.decode(raw, Base64.DEFAULT),
            Charsets.UTF_8,
        ).dropLast(1)
        decoded.ifBlank { null }
    }.getOrNull()

    private fun fetchStatus(url: String): String = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "Textiee/1.0")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }?.take(140)
                ?.replace(Regex("\\s+"), " ") ?: ""
            "$code $body"
        } finally {
            conn.disconnect()
        }
    }.getOrElse { "fetch failed: ${it.message}" }

    private fun decode(part: String): JsonElement? = runCatching {
        val padded = part + "=".repeat((4 - part.length % 4) % 4)
        val bytes = Base64.decode(padded, Base64.URL_SAFE or Base64.NO_WRAP)
        Json.parseToJsonElement(String(bytes, Charsets.UTF_8))
    }.getOrNull()

    private fun JsonElement?.string(name: String): String? {
        val obj = this as? JsonObject ?: return null
        return when (val value = obj[name]) {
            is JsonPrimitive -> value.contentOrNull
            else -> null
        }
    }
}
