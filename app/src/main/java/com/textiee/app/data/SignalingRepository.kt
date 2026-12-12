package com.textiee.app.data

import com.textiee.app.crypto.JsonCodec
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

class SignalingRepository(private val api: SupabaseApi) {
    private val json = JsonCodec.json

    suspend fun lastCursor(): Long {
        val me = SupabaseApi.encode(myId())
        val body = api.select(
            "signaling",
            "select=id&recipient_id=eq.$me&order=id.desc&limit=1",
        )
        return json.decodeFromString(ListSerializer(SignalingRow.serializer()), body)
            .firstOrNull()?.id ?: 0L
    }

    suspend fun poll(cursor: Long): List<SignalingRow> {
        val me = SupabaseApi.encode(myId())
        val body = api.select(
            "signaling",
            "select=*&recipient_id=eq.$me&id=gt.$cursor&order=id.asc&limit=60",
        )
        return json.decodeFromString(ListSerializer(SignalingRow.serializer()), body)
    }

    suspend fun send(callId: String, recipientId: String, kind: String, payload: SignalPayload) {
        val body = buildJsonObject {
            put("call_id", callId)
            put("sender_id", myId())
            put("recipient_id", recipientId)
            put("kind", kind)
            put("payload", JsonCodec.json.encodeToJsonElement(SignalPayload.serializer(), payload))
        }
        api.insert(
            "signaling",
            JsonCodec.json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), body),
        )
    }

    suspend fun delete(rowId: Long) {
        api.delete("signaling", "id=eq.$rowId")
    }

    private fun myId(): String = com.clerk.api.Clerk.user?.id.orEmpty()
}
