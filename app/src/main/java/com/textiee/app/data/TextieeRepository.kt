package com.textiee.app.data

import com.clerk.api.user.User
import com.textiee.app.Core
import com.textiee.app.R
import com.textiee.app.crypto.CryptoManager
import com.textiee.app.crypto.JsonCodec
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

class TextieeRepository(
    private val api: SupabaseApi,
    private val crypto: CryptoManager,
) {
    private val json = JsonCodec.json

    // ------------------------------------------------------------------ profile

    suspend fun myProfile(userId: String): Profile? {
        val body = api.select(
            "profiles",
            "select=*&user_id=eq.${SupabaseApi.encode(userId)}&limit=1",
        )
        return json.decodeFromString(ListSerializer(Profile.serializer()), body).firstOrNull()
    }

    suspend fun ensureProfile(user: User): Profile {
        val existing = myProfile(user.id)
        val wantedKey = crypto.publicKeyBase64
        if (existing != null) {
            if (existing.publicKey != wantedKey) {
                val patch = buildJsonObject {
                    put("public_key", wantedKey)
                    put("last_seen_at", Instant.now().toString())
                }
                api.update(
                    "profiles",
                    "user_id=eq.${SupabaseApi.encode(user.id)}",
                    json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), patch),
                )
                return existing.copy(publicKey = wantedKey, lastSeenAt = Instant.now().toString())
            }
            touch()
            return existing
        }

        val baseName = usernameFrom(user)
        var attempt = baseName
        var suffix = 0
        repeat(6) {
            val payload = buildJsonObject {
                put("user_id", user.id)
                put("username", attempt)
                put("display_name", displayName(user))
                put("avatar_url", user.imageUrl)
                put("public_key", wantedKey)
                put("last_seen_at", Instant.now().toString())
            }
            try {
                val body = api.insert(
                    "profiles",
                    json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), payload),
                )
                return json.decodeFromString(ListSerializer(Profile.serializer()), body).first()
            } catch (e: ApiException) {
                if (e.status != 409) throw e
                suffix += 1
                attempt = "$baseName$suffix".take(32)
            }
        }
        throw ApiException(409, "Could not find a free username")
    }

    suspend fun updateProfile(
        displayName: String,
        username: String,
        bio: String,
        phone: String = "",
        socials: List<SocialLink> = emptyList(),
        avatarUrl: String? = null,
    ): Profile {
        val payload = buildJsonObject {
            put("display_name", displayName.ifBlank { null })
            put("username", username.lowercase().ifBlank { null })
            put("bio", bio.ifBlank { null })
            put("phone", phone.ifBlank { null })
            put("socials", JsonCodec.json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(SocialLink.serializer()), socials))
            if (avatarUrl != null) put("avatar_url", avatarUrl)
        }
        val body = api.update(
            "profiles",
            "user_id=eq.${SupabaseApi.encode(myId())}",
            json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), payload),
        )
        return json.decodeFromString(ListSerializer(Profile.serializer()), body).first()
    }

    suspend fun uploadAvatar(userId: String, bytes: ByteArray): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val path = "$userId/avatar_${System.currentTimeMillis()}.jpg"
        val base = Core.appContext.getString(R.string.supabase_url).trimEnd('/')
        val url = "$base/storage/v1/object/avatars/$path"
        val auth = com.clerk.api.Clerk.auth.getToken()
        val token = (auth as? com.clerk.api.network.serialization.ClerkResult.Success<*>)?.value as? String ?: error("Not signed in")
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("apikey", Core.appContext.getString(R.string.supabase_publishable_key))
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "image/jpeg")
            setRequestProperty("x-upsert", "true")
        }
        try {
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = runCatching { conn.errorStream?.readBytes()?.toString(Charsets.UTF_8) }.getOrNull()
                error("Avatar upload failed: $code $err")
            }
            "$base/storage/v1/object/public/avatars/$path"
        } finally {
            conn.disconnect()
        }
    }

    suspend fun touch() {
        val id = myId()
        if (id.isBlank()) return
        val payload = buildJsonObject { put("last_seen_at", Instant.now().toString()) }
        api.update(
            "profiles",
            "user_id=eq.${SupabaseApi.encode(id)}",
            json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), payload),
        )
    }

    suspend fun profile(userId: String): Profile? {
        val body = api.select(
            "profiles",
            "select=*&user_id=eq.${SupabaseApi.encode(userId)}&limit=1",
        )
        return json.decodeFromString(ListSerializer(Profile.serializer()), body).firstOrNull()
    }

    suspend fun searchUsers(query: String): List<Profile> {
        val q = query.trim().removePrefix("@").lowercase()
        if (q.length < 2) return emptyList()
        val body = api.select(
            "profiles",
            "select=*&username=ilike.*${SupabaseApi.encode(q)}*&limit=20",
        )
        return json.decodeFromString(ListSerializer(Profile.serializer()), body)
            .filter { it.userId != myId() }
    }

    // ------------------------------------------------------------------ friends

    suspend fun sendFriendRequest(toUserId: String) {
        val payload = buildJsonObject {
            put("from_user", myId())
            put("to_user", toUserId)
            put("status", "pending")
        }
        api.insert(
            "friend_requests",
            json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), payload),
        )
    }

    suspend fun pendingRequests(): List<PendingRequest> {
        val me = myId()
        if (me.isBlank()) return emptyList()
        val body = api.select(
            "friend_requests",
            "select=*&to_user=eq.${SupabaseApi.encode(me)}&status=eq.pending&order=created_at.desc",
        )
        val requests = json.decodeFromString(ListSerializer(FriendRequest.serializer()), body)
        if (requests.isEmpty()) return emptyList()
        val profiles = profilesByIds(requests.map { it.fromUser }.distinct())
        return requests.mapNotNull { req -> profiles[req.fromUser]?.let { PendingRequest(req, it) } }
    }

    suspend fun outgoingRequests(): List<FriendRequest> {
        val body = api.select(
            "friend_requests",
            "select=*&from_user=eq.${SupabaseApi.encode(myId())}&status=eq.pending",
        )
        return json.decodeFromString(ListSerializer(FriendRequest.serializer()), body)
    }

    suspend fun acceptRequest(requestId: String): String {
        val payload = buildJsonObject { put("request_id", requestId) }
        val body = api.rpc(
            "accept_friend_request",
            json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), payload),
        )
        return json.decodeFromString(JsonPrimitive.serializer(), body).content
    }

    suspend fun declineRequest(requestId: String) {
        val payload = buildJsonObject { put("status", "declined") }
        api.update(
            "friend_requests",
            "id=eq.${SupabaseApi.encode(requestId)}",
            json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), payload),
        )
    }

    suspend fun friendIds(): Set<String> {
        val body = api.select(
            "friends",
            "select=user_id,friend_id&user_id=eq.${SupabaseApi.encode(myId())}",
        )
        return json.decodeFromString(ListSerializer(Friendship.serializer()), body)
            .map { it.friendId }
            .toSet()
    }

    suspend fun friendProfiles(): List<Profile> {
        val ids = friendIds().toList()
        if (ids.isEmpty()) return emptyList()
        return profilesByIds(ids).values.sortedBy { it.name.lowercase() }
    }

    suspend fun suggestedUsers(): List<Profile> {
        val body = api.select(
            "profiles",
            "select=*&order=created_at.desc&limit=24",
        )
        val friendIds = friendIds()
        return json.decodeFromString(ListSerializer(Profile.serializer()), body)
            .filter { it.userId != myId() && it.userId !in friendIds }
    }

    // ------------------------------------------------------------- conversations

    suspend fun conversations(): List<ChatSummary> {
        val me = myId()
        if (me.isBlank()) return emptyList()
        val membershipBody = api.select(
            "conversation_members",
            "select=conversation_id,user_id&user_id=eq.${SupabaseApi.encode(me)}",
        )
        val ids = json.decodeFromString(ListSerializer(ConversationMember.serializer()), membershipBody)
            .map { it.conversationId }
            .distinct()
        if (ids.isEmpty()) return emptyList()

        val inList = ids.joinToString(",") { SupabaseApi.encode(it) }
        val conversationsBody = api.select(
            "conversations",
            "select=*&id=in.($inList)&order=created_at.desc",
        )
        val conversations = json.decodeFromString(ListSerializer(Conversation.serializer()), conversationsBody)
        if (conversations.isEmpty()) return emptyList()

        val memberBody = api.select(
            "conversation_members",
            "select=*&conversation_id=in.($inList)",
        )
        val members = json.decodeFromString(ListSerializer(ConversationMember.serializer()), memberBody)
        val profiles = profilesByIds(members.map { it.userId }.distinct())

        return conversations.map { conv ->
            val convMembers = members.filter { it.conversationId == conv.id }
                .mapNotNull { profiles[it.userId] }
            val peer = if (conv.kind == "direct") convMembers.firstOrNull { it.userId != me } else null
            ChatSummary(conv, peer, convMembers, null)
        }.sortedByDescending { it.conversation.createdAt ?: "" }
    }

    suspend fun members(conversationId: String): List<Profile> {
        val body = api.select(
            "conversation_members",
            "select=*&conversation_id=eq.${SupabaseApi.encode(conversationId)}",
        )
        val members = json.decodeFromString(ListSerializer(ConversationMember.serializer()), body)
        return profilesByIds(members.map { it.userId }).values.toList()
    }

    suspend fun createGroup(title: String, memberIds: List<String>): String {
        val payload = buildJsonObject {
            put("kind", "group")
            put("title", title)
            put("created_by", myId())
        }
        val body = api.insert(
            "conversations",
            json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), payload),
        )
        val conv = json.decodeFromString(ListSerializer(Conversation.serializer()), body).first()
        val memberJson = (memberIds + myId()).distinct().joinToString(",") { id ->
            buildJsonObject {
                put("conversation_id", conv.id)
                put("user_id", id)
            }.toString()
        }
        api.insert("conversation_members", "[$memberJson]")
        return conv.id
    }

    private suspend fun profilesByIds(ids: List<String>): Map<String, Profile> {
        if (ids.isEmpty()) return emptyMap()
        val inList = ids.joinToString(",") { SupabaseApi.encode(it) }
        val body = api.select("profiles", "select=*&user_id=in.($inList)")
        return json.decodeFromString(ListSerializer(Profile.serializer()), body)
            .associateBy { it.userId }
    }

    fun myId(): String = com.clerk.api.Clerk.user?.id.orEmpty()

    private fun displayName(user: User): String? =
        listOfNotNull(user.firstName, user.lastName)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifBlank { user.username ?: user.primaryEmailAddress?.emailAddress?.substringBefore("@") }

    private fun usernameFrom(user: User): String {
        val raw = user.username
            ?: user.primaryEmailAddress?.emailAddress?.substringBefore("@")
            ?: user.id
        val cleaned = raw.lowercase()
            .replace(Regex("[^a-z0-9_]"), "_")
            .trim('_')
            .take(24)
            .ifBlank { "textiee" }
        val padded = if (cleaned.length < 3) cleaned + "_" + user.id.takeLast(4).lowercase() else cleaned
        return padded
    }
}
