package com.textiee.app.crypto

import android.content.Context
import android.util.Base64
import com.google.crypto.tink.Aead
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.AeadKeyTemplates
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.hybrid.HybridKeyTemplates
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.textiee.app.data.Envelope
import com.textiee.app.data.MessageContent
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class DecryptedMessage(val content: MessageContent, val contentKey: ByteArray)

/**
 * Device identity + message encryption.
 *
 * - One long-lived ECIES key pair per device, stored through Android Keystore.
 * - The public half is published in the user's profile.
 * - Each message gets a fresh random AES-256-GCM content key; that key is
 *   wrapped once per recipient with their public ECIES key, so any member can
 *   open a message (including offline deliveries) but Supabase cannot.
 */
class CryptoManager(context: Context) {
    private val keysetHandle: KeysetHandle
    private val localKeyset: KeysetHandle
    private val random = SecureRandom()

    val publicKeyBase64: String

    init {
        HybridConfig.register()
        AeadConfig.register()
        keysetHandle = openKeyset(context, KEYSET_PREFS, KEYSET_ALIAS, MASTER_KEY_ALIAS) {
            HybridKeyTemplates.ECIES_P256_HKDF_HMAC_SHA256_AES128_GCM
        }
        localKeyset = openKeyset(context, LOCAL_PREFS, LOCAL_ALIAS, LOCAL_MASTER_ALIAS) {
            AeadKeyTemplates.AES256_GCM
        }
        publicKeyBase64 = Base64.encodeToString(
            TinkProtoKeysetFormat.serializeKeysetWithoutSecret(keysetHandle.publicKeysetHandle),
            Base64.NO_WRAP,
        )
    }

    /**
     * Opens the Keystore-wrapped keyset, creating it if missing. If Keystore is
     * unavailable or was wiped (reinstall, restore), falls back to an
     * app-private keyset so the app still starts with a usable identity.
     */
    private fun openKeyset(
        context: Context,
        prefs: String,
        alias: String,
        masterAlias: String,
        template: () -> com.google.crypto.tink.proto.KeyTemplate,
    ): KeysetHandle {
        return try {
            AndroidKeysetManager.Builder()
                .withSharedPref(context, prefs, alias)
                .withMasterKeyUri("android-keystore://$masterAlias")
                .withKeyTemplate(template())
                .build()
                .keysetHandle
        } catch (t: Throwable) {
            // The stored keyset cannot be unwrapped anymore; start fresh.
            context.getSharedPreferences(prefs, Context.MODE_PRIVATE).edit().clear().commit()
            AndroidKeysetManager.Builder()
                .withSharedPref(context, prefs, alias)
                .doNotUseKeystore()
                .withKeyTemplate(template())
                .build()
                .keysetHandle
        }
    }

    fun encrypt(
        recipients: Map<String, String?>,
        content: MessageContent,
        clientId: String,
        conversationId: String,
        senderId: String,
        sentAt: Long,
    ): Envelope {
        val plaintext = JsonCodec.json.encodeToString(MessageContent.serializer(), content)
            .toByteArray(Charsets.UTF_8)
        val contentKey = ByteArray(32).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val ciphertext = aesGcmEncrypt(contentKey, iv, plaintext)

        val wrapped = mutableMapOf<String, String>()
        for ((userId, publicKey) in recipients) {
            if (publicKey.isNullOrBlank()) continue
            val keyset = TinkProtoKeysetFormat.parseKeysetWithoutSecret(
                Base64.decode(publicKey, Base64.NO_WRAP),
            )
            val encryptor = keyset.getPrimitive(HybridEncrypt::class.java)
            wrapped[userId] = Base64.encodeToString(
                encryptor.encrypt(contentKey, clientId.toByteArray(Charsets.UTF_8)),
                Base64.NO_WRAP,
            )
        }

        return Envelope(
            id = clientId,
            conv = conversationId,
            sender = senderId,
            sentAt = sentAt,
            keys = wrapped,
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
            data = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
        )
    }

    fun decrypt(envelope: Envelope, me: String): DecryptedMessage? {
        val wrapped = envelope.keys[me] ?: return null
        return try {
            val decryptor = keysetHandle.getPrimitive(HybridDecrypt::class.java)
            val contentKey = decryptor.decrypt(
                Base64.decode(wrapped, Base64.NO_WRAP),
                envelope.id.toByteArray(Charsets.UTF_8),
            )
            val plaintext = aesGcmDecrypt(
                contentKey,
                Base64.decode(envelope.iv, Base64.NO_WRAP),
                Base64.decode(envelope.data, Base64.NO_WRAP),
            )
            val content = JsonCodec.json.decodeFromString(
                MessageContent.serializer(),
                plaintext.toString(Charsets.UTF_8),
            )
            DecryptedMessage(content, contentKey)
        } catch (t: Throwable) {
            null
        }
    }

    /** Encrypts attachment bytes as iv || ciphertext. */
    fun encryptBytes(bytes: ByteArray, key: ByteArray): ByteArray {
        val iv = ByteArray(12).also(random::nextBytes)
        return iv + aesGcmEncrypt(key, iv, bytes)
    }

    fun decryptBytes(payload: ByteArray, key: ByteArray): ByteArray? = try {
        if (payload.size <= 12) null
        else aesGcmDecrypt(key, payload.copyOfRange(0, 12), payload.copyOfRange(12, payload.size))
    } catch (t: Throwable) {
        null
    }

    /** Encrypts app-private data (local message mirror) at rest. */
    fun sealLocal(plaintext: ByteArray): ByteArray =
        localKeyset.getPrimitive(Aead::class.java).encrypt(plaintext, LOCAL_CONTEXT)

    fun openLocal(ciphertext: ByteArray): ByteArray? = try {
        localKeyset.getPrimitive(Aead::class.java).decrypt(ciphertext, LOCAL_CONTEXT)
    } catch (t: Throwable) {
        null
    }

    private fun aesGcmEncrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(data)
    }

    private fun aesGcmDecrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(data)
    }

    private companion object {
        const val KEYSET_PREFS = "textiee_identity"
        const val KEYSET_ALIAS = "textiee_identity_keyset"
        const val MASTER_KEY_ALIAS = "textiee_identity_master"
        const val LOCAL_PREFS = "textiee_local_keys"
        const val LOCAL_ALIAS = "textiee_local_keyset"
        const val LOCAL_MASTER_ALIAS = "textiee_local_master"
        val LOCAL_CONTEXT = "textiee-local-v1".toByteArray(Charsets.UTF_8)
    }
}

object JsonCodec {
    val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
}
