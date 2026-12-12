package com.textiee.app.call

import com.textiee.app.data.Profile

enum class CallMode { Audio, Video }
enum class CallStatus { Idle, Outgoing, Incoming, Connecting, Connected, Ended }

data class CallState(
    val callId: String = "",
    val conversationId: String = "",
    val peer: Profile? = null,
    val outgoing: Boolean = false,
    val mode: CallMode = CallMode.Audio,
    val status: CallStatus = CallStatus.Idle,
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val cameraEnabled: Boolean = false,
    val screenSharing: Boolean = false,
    val remoteVideo: Boolean = false,
    val statusText: String = "",
    val startedAt: Long? = null,
)
