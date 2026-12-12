package com.textiee.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SocialLink(
    val platform: String = "",
    val handle: String = "",
)

@Serializable
data class Profile(
    @SerialName("user_id") val userId: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val bio: String? = null,
    val phone: String? = null,
    val socials: List<SocialLink> = emptyList(),
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("public_key") val publicKey: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
) {
    val name: String
        get() = displayName?.takeIf { it.isNotBlank() }
            ?: username?.takeIf { it.isNotBlank() }
            ?: "Textiee user"

    val handle: String
        get() = username?.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()

    val isOnline: Boolean
        get() = lastSeenAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }
            ?.isAfter(java.time.Instant.now().minusSeconds(90)) == true
}

@Serializable
data class FriendRequest(
    val id: String,
    @SerialName("from_user") val fromUser: String,
    @SerialName("to_user") val toUser: String,
    val status: String,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class Friendship(
    @SerialName("user_id") val userId: String = "",
    @SerialName("friend_id") val friendId: String,
)

@Serializable
data class Conversation(
    val id: String,
    val kind: String,
    val title: String? = null,
    @SerialName("created_by") val createdBy: String,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class ConversationMember(
    @SerialName("conversation_id") val conversationId: String = "",
    @SerialName("user_id") val userId: String = "",
)

@Serializable
data class TemporaryMessage(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("recipient_id") val recipientId: String,
    @SerialName("client_id") val clientId: String,
    val state: String,
    val envelope: Envelope,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class SignalingRow(
    val id: Long,
    @SerialName("call_id") val callId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("recipient_id") val recipientId: String,
    val kind: String,
    val payload: SignalPayload = SignalPayload(),
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class SignalPayload(
    val sdp: String? = null,
    val type: String? = null,
    val candidate: String? = null,
    @SerialName("sdp_mid") val sdpMid: String? = null,
    @SerialName("sdp_mline_index") val sdpMlineIndex: Int? = null,
)

/** What the sender encrypts. Supabase never sees this. */
@Serializable
data class MessageContent(
    val type: String = "text", // text | image | video | file
    val body: String = "",
    val path: String? = null,
    val name: String? = null,
    val mime: String? = null,
    val size: Long? = null,
    @SerialName("media_key") val mediaKey: String? = null,
)

/**
 * Ciphertext plus one wrapped content key per recipient. Each recipient can
 * open it with their private Tink key; nobody else, including Supabase, can.
 */
@Serializable
data class Envelope(
    val v: Int = 1,
    val id: String,
    val conv: String,
    val sender: String,
    @SerialName("sent_at") val sentAt: Long,
    val keys: Map<String, String>,
    val iv: String,
    val data: String,
)

@Serializable
data class LocalMessage(
    @SerialName("client_id") val clientId: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val outgoing: Boolean,
    val state: String, // sending | sent | delivered | failed
    val content: MessageContent,
    @SerialName("sent_at") val sentAt: Long = System.currentTimeMillis(),
    @SerialName("server_row_id") val serverRowId: String? = null,
    @SerialName("local_path") val localPath: String? = null,
    val pending: Int = 1,
)

@Serializable
data class AckMessage(val ack: String)

data class ChatSummary(
    val conversation: Conversation,
    val peer: Profile?,
    val members: List<Profile>,
    val lastMessage: LocalMessage?,
)

data class PendingRequest(
    val request: FriendRequest,
    val from: Profile,
)
