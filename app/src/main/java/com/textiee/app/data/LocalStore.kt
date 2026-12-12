package com.textiee.app.data

import android.content.Context
import android.util.Base64
import com.textiee.app.crypto.CryptoManager
import com.textiee.app.crypto.JsonCodec
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Local-only message mirror. Conversations and undelivered ciphertext live on
 * Supabase; this is just what the device has shown, and it expires after 7 days.
 * The index is encrypted at rest with a Keystore-backed Tink key.
 */
class LocalStore(context: Context, userId: String, private val crypto: CryptoManager) {
    private val prefs = context.getSharedPreferences(
        "textiee_messages_$userId",
        Context.MODE_PRIVATE,
    )
    private val serializer = MapSerializer(
        String.serializer(),
        ListSerializer(LocalMessage.serializer()),
    )
    private val lock = Any()

    private fun readAll(): MutableMap<String, List<LocalMessage>> {
        val raw = prefs.getString(KEY, null) ?: return mutableMapOf()
        val plain = runCatching {
            Base64.decode(raw, Base64.NO_WRAP)
        }.getOrNull()?.let { crypto.openLocal(it) } ?: raw.toByteArray(Charsets.UTF_8)
        return runCatching {
            JsonCodec.json.decodeFromString(serializer, plain.toString(Charsets.UTF_8))
                .toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun writeAll(all: Map<String, List<LocalMessage>>) {
        val json = JsonCodec.json.encodeToString(serializer, all).toByteArray(Charsets.UTF_8)
        val sealed = Base64.encodeToString(crypto.sealLocal(json), Base64.NO_WRAP)
        prefs.edit().putString(KEY, sealed).apply()
    }

    fun messages(conversationId: String): List<LocalMessage> = synchronized(lock) {
        readAll()[conversationId].orEmpty().sortedBy { it.sentAt }
    }

    fun upsert(message: LocalMessage): List<LocalMessage> = synchronized(lock) {
        val all = readAll()
        val list = all[message.conversationId].orEmpty().toMutableList()
        val index = list.indexOfFirst { it.clientId == message.clientId }
        if (index >= 0) list[index] = message else list.add(message)
        val pruned = prune(list)
        all[message.conversationId] = pruned
        writeAll(all)
        pruned.sortedBy { it.sentAt }
    }

    fun update(
        conversationId: String,
        clientId: String,
        state: String? = null,
        serverRowId: String? = null,
        localPath: String? = null,
        pending: Int? = null,
    ): List<LocalMessage> = synchronized(lock) {
        val all = readAll()
        val list = all[conversationId].orEmpty().toMutableList()
        val index = list.indexOfFirst { it.clientId == clientId }
        if (index >= 0) {
            val old = list[index]
            list[index] = old.copy(
                state = state ?: old.state,
                serverRowId = serverRowId ?: old.serverRowId,
                localPath = localPath ?: old.localPath,
                pending = pending ?: old.pending,
            )
            all[conversationId] = list
            writeAll(all)
        }
        list.sortedBy { it.sentAt }
    }

    fun latest(conversationId: String): LocalMessage? {
        return messages(conversationId).maxByOrNull { it.sentAt }
    }

    private fun prune(list: List<LocalMessage>): List<LocalMessage> {
        val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        return list.filter { it.sentAt >= cutoff }.sortedBy { it.sentAt }.takeLast(300)
    }

    private companion object {
        const val KEY = "v1"
    }
}
