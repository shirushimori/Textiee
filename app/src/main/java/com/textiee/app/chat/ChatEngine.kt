package com.textiee.app.chat

import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.textiee.app.Core
import com.textiee.app.data.ChatSummary
import com.textiee.app.data.Envelope
import com.textiee.app.data.LocalMessage
import com.textiee.app.data.LocalStore
import com.textiee.app.data.MessageContent
import com.textiee.app.data.Profile
import com.textiee.app.data.SignalPayload
import com.textiee.app.data.SignalingRow
import com.textiee.app.data.SignalingRepository
import com.textiee.app.data.SupabaseApi
import com.textiee.app.data.TemporaryMessage
import com.textiee.app.data.TextieeRepository
import com.textiee.app.crypto.JsonCodec
import com.textiee.app.rtc.ChatPeer
import com.textiee.app.rtc.ChatPeerListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.webrtc.IceCandidate
import java.io.File
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns encrypted messaging for the signed-in user:
 * online messages go over a WebRTC data channel, offline ones wait as
 * ciphertext rows in Supabase, and every delivery is confirmed before the
 * server copy is deleted.
 */
object ChatEngine {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: TextieeRepository
    private lateinit var store: LocalStore
    private lateinit var signaling: SignalingRepository

    private var me: String = ""
    private var cursor = 0L
    private var signalJob: Job? = null
    private var heartbeatJob: Job? = null
    private val localJobs = ConcurrentHashMap<String, Job>()
    private val chats = ConcurrentHashMap<String, OpenChat>()
    private val messages = ConcurrentHashMap<String, MutableStateFlow<List<LocalMessage>>>()
    private val pendingAcks = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val confirmedBy = ConcurrentHashMap<String, MutableSet<String>>()

    val lastError = MutableStateFlow<String?>(null)
    val connected = MutableStateFlow(true)

    private class OpenChat(
        val id: String,
        @Volatile var members: List<Profile>,
        val peers: ConcurrentHashMap<String, ChatPeer> = ConcurrentHashMap(),
        val openPeers: MutableSet<String> = ConcurrentHashMap.newKeySet(),
        val lastOfferAt: ConcurrentHashMap<String, Long> = ConcurrentHashMap(),
        val lastRingAt: ConcurrentHashMap<String, Long> = ConcurrentHashMap(),
    ) {
        val others: List<Profile> get() = members.filter { it.userId != me }
        val isDirect: Boolean get() = others.size == 1
    }

    fun start(userId: String, repo: TextieeRepository) {
        if (me == userId && signalJob?.isActive == true) return
        stop()
        me = userId
        repository = repo
        store = Core.storeFor(userId)
        signaling = SignalingRepository(Core.api)
        scope.launch { cursor = runCatching { signaling.lastCursor() }.getOrDefault(0L) }
        scope.launch { cleanupOldAttachments() }
        ensureSignalPolling()
        heartbeatJob = scope.launch {
            while (isActive) {
                runCatching { repository.touch() }
                delay(40_000)
            }
        }
        scope.launch {
            while (isActive) {
                runCatching { pollInbox() }
                delay(2500)
            }
        }
    }

    fun stop() {
        signalJob?.cancel()
        heartbeatJob?.cancel()
        localJobs.values.forEach { it.cancel() }
        localJobs.clear()
        chats.values.forEach { chat -> chat.peers.values.forEach { it.close() } }
        chats.clear()
        messages.clear()
        pendingAcks.clear()
        confirmedBy.clear()
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        signalJob = null
        heartbeatJob = null
        me = ""
        cursor = 0L
    }

    fun flowFor(conversationId: String): StateFlow<List<LocalMessage>> {
        return messages.getOrPut(conversationId) {
            MutableStateFlow(if (::store.isInitialized) store.messages(conversationId) else emptyList())
        }
    }

    fun latest(conversationId: String): LocalMessage? =
        if (::store.isInitialized) store.latest(conversationId) else null

    fun openChat(conversationId: String, members: List<Profile>) {
        if (me.isBlank()) return
        val existing = chats[conversationId]
        if (existing != null) {
            existing.members = members
            return
        }
        val chat = OpenChat(conversationId, members)
        chats[conversationId] = chat
        flowFor(conversationId)
        localJobs[conversationId] = scope.launch {
            var tick = 0
            while (isActive) {
                runCatching { pollIncoming(conversationId) }
                runCatching { pollConfirmations(conversationId) }
                if (tick % 6 == 0) {
                    runCatching { repository.members(conversationId) }
                        .onSuccess { fresh -> chat.members = fresh }
                    runCatching { maybeInitiate(chat) }
                    runCatching { pokePeers(chat) }
                }
                tick += 1
                delay(1800)
            }
        }
        scope.launch { maybeInitiate(chat) }
        scope.launch { pokePeers(chat) }
        scope.launch {
            delay(600)
            store.messages(conversationId)
                .filter { it.outgoing && it.state == "failed" }
                .forEach { retry(conversationId, it.clientId) }
        }
    }

    /**
     * When the answering side opens a chat, an earlier offer may already have
     * been consumed while this chat was closed. Ask the initiating side to
     * re-offer by sending a "ringing" signal.
     */
    private suspend fun pokePeers(chat: OpenChat) {
        val now = System.currentTimeMillis()
        for (peer in chat.others) {
            if (!peer.isOnline) continue
            if (me < peer.userId) continue
            if (chat.openPeers.contains(peer.userId)) continue
            if (now - (chat.lastRingAt[peer.userId] ?: 0L) < 10_000) continue
            chat.lastRingAt[peer.userId] = now
            runCatching {
                signaling.send(chat.id, peer.userId, "ringing", SignalPayload())
            }
        }
    }

    fun closeChat(conversationId: String) {
        localJobs.remove(conversationId)?.cancel()
        chats.remove(conversationId)?.let { chat ->
            chat.peers.values.forEach { it.close() }
        }
    }

    // ------------------------------------------------------------------ sending

    suspend fun sendText(conversationId: String, text: String) {
        val chat = chats[conversationId] ?: return
        if (text.isBlank()) return
        deliver(chat, MessageContent(body = text.trim()))
    }

    suspend fun sendPickedFile(conversationId: String, uri: Uri) {
        val chat = chats[conversationId] ?: return
        val clientId = UUID.randomUUID().toString()
        lastError.value = null
        val prepared = runCatching { prepareAttachment(conversationId, clientId, uri) }
            .onFailure { lastError.value = it.message ?: "Could not read that file" }
            .getOrNull() ?: return
        deliver(
            chat,
            prepared.content,
            clientId = clientId,
            localPath = prepared.localPath,
        )
    }

    suspend fun retry(conversationId: String, clientId: String) {
        val chat = chats[conversationId] ?: return
        val message = store.messages(conversationId).firstOrNull { it.clientId == clientId } ?: return
        deliver(
            chat,
            message.content,
            clientId = message.clientId,
            sentAt = message.sentAt,
            localPath = message.localPath,
        )
    }

    private data class Prepared(val content: MessageContent, val localPath: String?)

    private suspend fun prepareAttachment(
        conversationId: String,
        clientId: String,
        uri: Uri,
    ): Prepared {
        val resolver = Core.appContext.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val name = queryName(uri) ?: "attachment"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not open that file")
        if (bytes.size > MAX_FILE_BYTES) error("Files are limited to 20 MB")
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60)
        val mediaKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val encrypted = Core.crypto.encryptBytes(bytes, mediaKey)
        val path = "$conversationId/$clientId/$safe.enc"
        Core.api.uploadAttachment(path, encrypted)

        val localDir = File(Core.appContext.filesDir, "attachments").apply { mkdirs() }
        val localFile = File(localDir, "${clientId}_$safe")
        localFile.writeBytes(bytes)

        val type = when {
            mime.startsWith("image/") -> "image"
            mime.startsWith("video/") -> "video"
            else -> "file"
        }
        return Prepared(
            MessageContent(
                type = type,
                body = name,
                path = path,
                name = name,
                mime = mime,
                size = bytes.size.toLong(),
                mediaKey = Base64.encodeToString(mediaKey, Base64.NO_WRAP),
            ),
            localFile.absolutePath,
        )
    }

    private suspend fun deliver(
        chat: OpenChat,
        content: MessageContent,
        clientId: String = UUID.randomUUID().toString(),
        sentAt: Long = System.currentTimeMillis(),
        localPath: String? = null,
    ) {
        val recipients = chat.others
        if (recipients.isEmpty()) return

        val envelope = Core.crypto.encrypt(
            recipients = recipients.associate { it.userId to it.publicKey },
            content = content,
            clientId = clientId,
            conversationId = chat.id,
            senderId = me,
            sentAt = sentAt,
        )

        val existing = store.messages(chat.id).firstOrNull { it.clientId == clientId }
        store.upsert(
            LocalMessage(
                clientId = clientId,
                conversationId = chat.id,
                senderId = me,
                outgoing = true,
                state = "sending",
                content = content,
                sentAt = sentAt,
                localPath = localPath,
                pending = existing?.pending ?: recipients.size,
            ),
        )
        emit(chat.id)

        val payload = JsonCodec.json.encodeToString(Envelope.serializer(), envelope)
        val serverRecipients = mutableListOf<Profile>()

        // 1) Live data channels: one per online member, for direct and group chats.
        for (recipient in recipients) {
            val peer = chat.peers[recipient.userId]
            if (peer != null && chat.openPeers.contains(recipient.userId)) {
                val key = ackKey(clientId, recipient.userId)
                val ack = CompletableDeferred<Boolean>()
                pendingAcks[key] = ack
                val sent = peer.send(payload)
                if (sent && withTimeoutOrNull(2500) { ack.await() } == true) {
                    pendingAcks.remove(key)
                    continue
                }
                pendingAcks.remove(key)
            }
            serverRecipients += recipient
        }

        if (serverRecipients.isEmpty()) return

        // 2) Fall back to temporary ciphertext rows, one per member not reached live.
        try {
            val rows = serverRecipients.map { recipient ->
                buildJsonObject {
                    put("conversation_id", chat.id)
                    put("sender_id", me)
                    put("recipient_id", recipient.userId)
                    put("client_id", clientId)
                    put("state", "sent")
                    put(
                        "envelope",
                        JsonCodec.json.encodeToJsonElement(
                            Envelope.serializer(),
                            envelope.copy(
                                keys = mapOf(
                                    recipient.userId to (envelope.keys[recipient.userId] ?: ""),
                                ),
                            ),
                        ),
                    )
                }
            }
            val body = rows.joinToString(",", prefix = "[", postfix = "]")
            val response = Core.api.insert(
                table = "temporary_messages",
                body = body,
                query = "on_conflict=recipient_id,client_id",
                prefer = "resolution=ignore-duplicates,return=representation",
            )
            val stored = JsonCodec.json.decodeFromString(
                ListSerializer(TemporaryMessage.serializer()),
                response,
            )
            store.update(
                chat.id,
                clientId,
                state = "sent",
                serverRowId = stored.firstOrNull()?.id,
            )
            emit(chat.id)
        } catch (t: Throwable) {
            store.update(chat.id, clientId, state = "failed")
            emit(chat.id)
            lastError.value = t.message ?: "Message could not be sent"
        }
    }

    // ---------------------------------------------------------------- receiving

    private suspend fun pollInbox() {
        val body = Core.api.select(
            "temporary_messages",
            "select=*&recipient_id=eq.${SupabaseApi.encode(me)}&state=eq.sent&order=created_at.asc&limit=50",
        )
        val rows = JsonCodec.json.decodeFromString(
            ListSerializer(TemporaryMessage.serializer()),
            body,
        )
        for (row in rows) {
            val conversationId = row.conversationId
            val already = if (::store.isInitialized) store.messages(conversationId).any { it.clientId == row.clientId } else false
            if (!already) {
                val decrypted = Core.crypto.decrypt(row.envelope, me) ?: continue
                val localPath = decrypted.content.path?.let { p ->
                    runCatching { downloadAttachment(row.clientId, p, decrypted.content) }.getOrNull()
                }
                val sentAt = row.createdAt
                    ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                    ?: System.currentTimeMillis()
                store.upsert(
                    LocalMessage(
                        clientId = row.clientId,
                        conversationId = conversationId,
                        senderId = row.senderId,
                        outgoing = false,
                        state = "delivered",
                        content = decrypted.content,
                        sentAt = sentAt,
                        serverRowId = row.id,
                        localPath = localPath,
                    ),
                )
                emit(conversationId)
                val preview = when (decrypted.content.type) {
                    "image" -> "📷 Photo"
                    "video" -> "🎥 Video"
                    "audio" -> "🎵 Audio"
                    "file" -> "📎 File"
                    else -> decrypted.content.body.ifBlank { "New message" }
                }
                com.textiee.app.notify.Notifier.showMessage(Core.appContext, conversationId, "New message", preview)
            }
            markRowDelivered(row.id)
        }
    }

    private suspend fun pollIncoming(conversationId: String) {
        val body = Core.api.select(
            "temporary_messages",
            "select=*&recipient_id=eq.${SupabaseApi.encode(me)}" +
                "&conversation_id=eq.${SupabaseApi.encode(conversationId)}" +
                "&state=eq.sent&order=created_at.asc&limit=50",
        )
        val rows = JsonCodec.json.decodeFromString(
            ListSerializer(TemporaryMessage.serializer()),
            body,
        )
        for (row in rows) {
            val already = store.messages(conversationId).any { it.clientId == row.clientId }
            if (!already) {
                val decrypted = Core.crypto.decrypt(row.envelope, me) ?: continue
                val localPath = row.envelope.let {
                    decrypted.content.path?.let { p ->
                        runCatching { downloadAttachment(row.clientId, p, decrypted.content) }.getOrNull()
                    }
                }
                val sentAt = row.createdAt
                    ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
                    ?: System.currentTimeMillis()
                store.upsert(
                    LocalMessage(
                        clientId = row.clientId,
                        conversationId = conversationId,
                        senderId = row.senderId,
                        outgoing = false,
                        state = "delivered",
                        content = decrypted.content,
                        sentAt = sentAt,
                        serverRowId = row.id,
                        localPath = localPath,
                    ),
                )
                emit(conversationId)
                val preview = when (decrypted.content.type) {
                    "image" -> "📷 Photo"
                    "video" -> "🎥 Video"
                    "audio" -> "🎵 Audio"
                    "file" -> "📎 File"
                    else -> decrypted.content.body.ifBlank { "New message" }
                }
                com.textiee.app.notify.Notifier.showMessage(Core.appContext, conversationId, "New message", preview)
            }
            markRowDelivered(row.id)
            chats[conversationId]?.peers?.get(row.senderId)
                ?.send("""{"ack":"${row.clientId}"}""")
        }
    }

    private suspend fun downloadAttachment(
        clientId: String,
        path: String,
        content: MessageContent,
    ): String? {
        val key = content.mediaKey?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        val encrypted = Core.api.downloadAttachment(path)
        val bytes = Core.crypto.decryptBytes(encrypted, key) ?: return null
        val name = (content.name ?: "attachment")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(60)
        val dir = File(Core.appContext.filesDir, "attachments").apply { mkdirs() }
        val file = File(dir, "${clientId}_$name")
        file.writeBytes(bytes)
        return file.absolutePath
    }

    private suspend fun markRowDelivered(rowId: String) {
        runCatching {
            Core.api.update(
                "temporary_messages",
                "id=eq.${SupabaseApi.encode(rowId)}",
                """{"state":"delivered"}""",
            )
        }
    }

    private suspend fun pollConfirmations(conversationId: String) {
        val body = Core.api.select(
            "temporary_messages",
            "select=*&sender_id=eq.${SupabaseApi.encode(me)}" +
                "&conversation_id=eq.${SupabaseApi.encode(conversationId)}" +
                "&state=eq.delivered&order=created_at.asc&limit=50",
        )
        val rows = JsonCodec.json.decodeFromString(
            ListSerializer(TemporaryMessage.serializer()),
            body,
        )
        for (row in rows) {
            confirmRecipient(conversationId, row.clientId, row.recipientId)
            runCatching {
                Core.api.delete(
                    "temporary_messages",
                    "id=eq.${SupabaseApi.encode(row.id)}",
                )
            }
        }
    }

    /**
     * Marks one member's copy as delivered. Acks and server confirmations can
     * race, so each member only counts once per message.
     */
    private fun confirmRecipient(conversationId: String, clientId: String, recipientId: String) {
        val seen = confirmedBy.getOrPut(clientId) { ConcurrentHashMap.newKeySet() }
        if (!seen.add(recipientId)) return
        val local = store.messages(conversationId).firstOrNull { it.clientId == clientId } ?: return
        val remaining = (local.pending - 1).coerceAtLeast(0)
        if (remaining == 0) {
            deliverLocally(conversationId, clientId)
        } else {
            store.update(conversationId, clientId, pending = remaining)
            emit(conversationId)
        }
    }

    private fun deliverLocally(conversationId: String, clientId: String) {
        store.update(conversationId, clientId, state = "delivered")
        emit(conversationId)
        scope.launch {
            val path = store.messages(conversationId)
                .firstOrNull { it.clientId == clientId }
                ?.content?.path
            if (path != null) runCatching { Core.api.deleteAttachment(path) }
        }
    }

    // ---------------------------------------------------------------- signaling

    private fun ensureSignalPolling() {
        if (signalJob?.isActive == true) return
        signalJob = scope.launch {
            while (isActive) {
                try {
                    val rows = signaling.poll(cursor)
                    for (row in rows) {
                        cursor = maxOf(cursor, row.id)
                        if (handleSignal(row)) {
                            runCatching { signaling.delete(row.id) }
                        }
                    }
                    connected.value = true
                } catch (t: Throwable) {
                    connected.value = false
                }
                delay(1200)
            }
        }
    }

    private fun handleSignal(row: SignalingRow): Boolean {
        val chat = chats[row.callId] ?: return false
        when (row.kind) {
            "offer" -> {
                val sdp = row.payload.sdp ?: return false
                val peer = ensurePeer(chat, row.senderId) ?: return false
                peer.handleOffer(sdp)
                return true
            }
            "answer" -> {
                val sdp = row.payload.sdp ?: return false
                chat.peers[row.senderId]?.handleAnswer(sdp)
                return true
            }
            "ice" -> {
                val candidate = row.payload.candidate ?: return false
                val ice = IceCandidate(
                    row.payload.sdpMid ?: "",
                    row.payload.sdpMlineIndex ?: 0,
                    candidate,
                )
                chat.peers[row.senderId]?.handleIce(ice)
                return true
            }
            "ringing" -> {
                chat.peers.remove(row.senderId)?.close()
                chat.openPeers.remove(row.senderId)
                chat.lastOfferAt.remove(row.senderId)
                ensurePeer(chat, row.senderId)?.connectAsInitiator()
                return true
            }
        }
        return false
    }

    private fun maybeInitiate(chat: OpenChat) {
        val now = System.currentTimeMillis()
        for (peerProfile in chat.others) {
            // The lexicographically smaller id creates the offer; the other
            // side answers, so two peers never offer at the same time.
            if (me >= peerProfile.userId) continue
            if (!peerProfile.isOnline) continue
            if (chat.openPeers.contains(peerProfile.userId)) continue
            if (chat.peers.containsKey(peerProfile.userId)) continue
            if (now - (chat.lastOfferAt[peerProfile.userId] ?: 0L) < 8000) continue
            chat.lastOfferAt[peerProfile.userId] = now
            ensurePeer(chat, peerProfile.userId)?.connectAsInitiator()
        }
    }

    private fun ensurePeer(chat: OpenChat, peerUserId: String): ChatPeer? {
        chat.peers[peerUserId]?.let { return it }
        val peer = ChatPeer(object : ChatPeerListener {
            override fun onDescription(type: String, sdp: String) {
                scope.launch {
                    runCatching {
                        signaling.send(
                            chat.id,
                            peerUserId,
                            type,
                            SignalPayload(sdp = sdp, type = type),
                        )
                    }
                }
            }

            override fun onIce(candidate: IceCandidate) {
                scope.launch {
                    runCatching {
                        signaling.send(
                            chat.id,
                            peerUserId,
                            "ice",
                            SignalPayload(
                                candidate = candidate.sdp,
                                sdpMid = candidate.sdpMid,
                                sdpMlineIndex = candidate.sdpMLineIndex,
                            ),
                        )
                    }
                }
            }

            override fun onOpen() {
                chat.openPeers.add(peerUserId)
                connected.value = true
            }

            override fun onClosed() {
                chat.openPeers.remove(peerUserId)
                chat.peers.remove(peerUserId)?.close()
            }

            override fun onEnvelope(raw: String) {
                scope.launch { handlePeerEnvelope(chat.id, raw) }
            }

            override fun onAck(clientId: String) {
                handleAck(chat, clientId, peerUserId)
            }
        })
        chat.peers[peerUserId] = peer
        return peer
    }

    private fun handleAck(chat: OpenChat, clientId: String, recipientId: String) {
        pendingAcks.remove(ackKey(clientId, recipientId))?.complete(true)
        scope.launch {
            confirmRecipient(chat.id, clientId, recipientId)
            runCatching {
                Core.api.delete(
                    "temporary_messages",
                    "sender_id=eq.${SupabaseApi.encode(me)}" +
                        "&client_id=eq.${SupabaseApi.encode(clientId)}" +
                        "&recipient_id=eq.${SupabaseApi.encode(recipientId)}",
                )
            }
        }
    }

    private suspend fun handlePeerEnvelope(conversationId: String, raw: String) {
        val chat = chats[conversationId] ?: return
        val envelope = runCatching {
            JsonCodec.json.decodeFromString(Envelope.serializer(), raw)
        }.getOrNull() ?: return
        if (envelope.conv != conversationId) return
        if (chat.members.none { it.userId == envelope.sender }) return
        if (store.messages(conversationId).any { it.clientId == envelope.id }) {
            chat.peers[envelope.sender]?.send("""{"ack":"${envelope.id}"}""")
            return
        }
        val decrypted = Core.crypto.decrypt(envelope, me) ?: return
        val localPath = decrypted.content.path?.let { path ->
            runCatching { downloadAttachment(envelope.id, path, decrypted.content) }.getOrNull()
        }
        store.upsert(
            LocalMessage(
                clientId = envelope.id,
                conversationId = conversationId,
                senderId = envelope.sender,
                outgoing = false,
                state = "delivered",
                content = decrypted.content,
                sentAt = envelope.sentAt,
                localPath = localPath,
            ),
        )
        emit(conversationId)
        chat.peers[envelope.sender]?.send("""{"ack":"${envelope.id}"}""")
    }

    // ------------------------------------------------------------------- helpers

    private fun ackKey(clientId: String, recipientId: String) = "$clientId:$recipientId"

    private fun emit(conversationId: String) {
        val flow = messages.getOrPut(conversationId) {
            MutableStateFlow(store.messages(conversationId))
        }
        flow.value = store.messages(conversationId)
    }

    private fun queryName(uri: Uri): String? {
        val resolver = Core.appContext.contentResolver
        return resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else null
            }
    }

    private fun cleanupOldAttachments() {
        val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        val dir = File(Core.appContext.filesDir, "attachments")
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) runCatching { file.delete() }
        }
    }

    private const val MAX_FILE_BYTES = 20 * 1024 * 1024
}
