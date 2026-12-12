package com.textiee.app.call

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.textiee.app.Core
import com.textiee.app.data.Profile
import com.textiee.app.data.SignalPayload
import com.textiee.app.data.SignalingRepository
import com.textiee.app.data.SignalingRow
import com.textiee.app.rtc.WebRtcCore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object CallManager {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var signaling = SignalingRepository(Core.api)
    private var signalJob: Job? = null
    private var cursor = 0L
    private var me = ""

    private val _state = MutableStateFlow(CallState())
    val state: StateFlow<CallState> = _state

    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var videoCapturer: VideoCapturer? = null
    private var screenCapturer: ScreenCapturerAndroid? = null
    private var screenSource: VideoSource? = null
    private var screenTrack: VideoTrack? = null
    private var localRenderer: SurfaceViewRenderer? = null
    private var remoteRenderer: SurfaceViewRenderer? = null
    private var eglBase: EglBase? = null
    private var pendingIce = mutableListOf<IceCandidate>()
    private var remoteDescSet = false
    private var pendingOfferSdp: String? = null
    private var pendingOfferFrom: String? = null
    private var accepted = CompletableDeferred<Boolean>()
    private val seenSignals = ConcurrentHashMap.newKeySet<Long>()

    fun start(userId: String) {
        if (me == userId && signalJob?.isActive == true) return
        me = userId
        signaling = SignalingRepository(Core.api)
        if (signalJob?.isActive == true) return
        scope.launch { cursor = runCatching { signaling.lastCursor() }.getOrDefault(0L) }
        signalJob = scope.launch {
            while (isActive) {
                runCatching { poll() }
                delay(1000)
            }
        }
    }

    fun stop() {
        signalJob?.cancel()
        signalJob = null
        endInternal(notifyPeer = false)
        seenSignals.clear()
        me = ""
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        localRenderer = renderer
        val track = screenTrack ?: videoTrack
        runCatching { track?.addSink(renderer) }
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        remoteRenderer = renderer
    }

    fun detachRenderers() {
        localRenderer = null
        remoteRenderer = null
    }

    fun egl(): EglBase {
        if (eglBase == null) eglBase = EglBase.create()
        return eglBase!!
    }

    suspend fun startOutgoing(conversationId: String, peer: Profile, mode: CallMode) {
        if (_state.value.status != CallStatus.Idle) return
        val callId = UUID.randomUUID().toString()
        accepted = CompletableDeferred()
        _state.value = CallState(
            callId = callId,
            conversationId = conversationId,
            peer = peer,
            outgoing = true,
            mode = mode,
            status = CallStatus.Outgoing,
            cameraEnabled = mode == CallMode.Video,
            statusText = "Calling…",
        )
        createPeer(peer.userId, callId)
        ensureAudio()
        if (mode == CallMode.Video) ensureCamera()
        makeOffer(peer.userId, callId)
        sendSignal(callId, peer.userId, "ringing", SignalPayload(type = mode.name.lowercase()))
        val wasAccepted = withTimeoutOrNull(45_000) { accepted.await() } == true
        if (!wasAccepted && _state.value.status == CallStatus.Outgoing) {
            updateStatus(CallStatus.Ended, "No answer")
            delay(1200)
            endInternal(notifyPeer = true)
        }
    }

    fun acceptIncoming(withVideo: Boolean) {
        com.textiee.app.notify.Notifier.cancelCall(Core.appContext)
        val current = _state.value
        if (current.status != CallStatus.Incoming) return
        scope.launch {
            _state.value = current.copy(status = CallStatus.Connecting, statusText = "Connecting…", cameraEnabled = withVideo)
            val peerId = current.peer?.userId ?: return@launch
            createPeer(peerId, current.callId)
            ensureAudio()
            if (withVideo) ensureCamera()
            val offer = pendingOfferSdp
            val from = pendingOfferFrom
            pendingOfferSdp = null
            pendingOfferFrom = null
            if (offer != null && from != null) {
                handleOffer(from, current.callId, offer)
            } else {
                // Offer not received yet; wait briefly for it.
                repeat(15) {
                    if (pendingOfferSdp != null) {
                        val o = pendingOfferSdp; val f = pendingOfferFrom
                        pendingOfferSdp = null; pendingOfferFrom = null
                        if (o != null && f != null) handleOffer(f, current.callId, o)
                        return@repeat
                    }
                    kotlinx.coroutines.delay(200)
                }
            }
            sendSignal(current.callId, peerId, "accept", SignalPayload())
            accepted.complete(true)
        }
    }

    fun rejectIncoming() {
        com.textiee.app.notify.Notifier.cancelCall(Core.appContext)
        val current = _state.value
        if (current.status != CallStatus.Incoming) return
        val peerId = current.peer?.userId ?: return
        scope.launch { sendSignal(current.callId, peerId, "reject", SignalPayload()) }
        endInternal(notifyPeer = false)
    }

    fun hangUp() {
        endInternal(notifyPeer = true)
    }

    fun toggleMute() {
        val current = _state.value
        val enabled = !current.muted
        audioTrack?.setEnabled(!enabled)
        _state.value = current.copy(muted = enabled)
    }

    fun toggleSpeaker() {
        val current = _state.value
        val enabled = !current.speaker
        val audio = Core.appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.isSpeakerphoneOn = enabled
        _state.value = current.copy(speaker = enabled)
    }

    fun toggleCamera() {
        val current = _state.value
        if (current.cameraEnabled) {
            runCatching { videoCapturer?.stopCapture() }
            videoTrack?.setEnabled(false)
            _state.value = current.copy(cameraEnabled = false)
        } else {
            ensureCamera()
            _state.value = current.copy(cameraEnabled = true)
        }
    }

    fun switchCamera() {
        (videoCapturer as? CameraVideoCapturer)?.switchCamera(null)
    }

    fun startScreenShare(resultCode: Int, data: Intent) {
        val pc = peerConnection ?: return
        val context = Core.appContext
        try {
            ScreenCaptureService.start(context)
            val capturer = ScreenCapturerAndroid(data, object : android.media.projection.MediaProjection.Callback() {
                override fun onStop() {
                    stopScreenShare()
                }
            })
            val factory = WebRtcCore.factory ?: return
            val source = factory.createVideoSource(capturer.isScreencast)
            val helper = SurfaceTextureHelper.create("screen_capture", egl().eglBaseContext)
            capturer.initialize(helper, context, source.capturerObserver)
            capturer.startCapture(1280, 720, 30)
            val track = factory.createVideoTrack("screen_${UUID.randomUUID()}", source)
            track.setEnabled(true)
            localRenderer?.let { runCatching { track.addSink(it) } }
            val sender = pc.senders.firstOrNull { it.track()?.kind() == "video" }
            if (sender != null) sender.setTrack(track, false) else pc.addTrack(track)
            runCatching { videoCapturer?.stopCapture() }
            screenCapturer = capturer
            screenSource = source
            screenTrack = track
            _state.value = _state.value.copy(screenSharing = true, cameraEnabled = false)
        } catch (t: Throwable) {
            runCatching { ScreenCaptureService.stop(context) }
            _state.value = _state.value.copy(statusText = "Screen share unavailable: ${t.message ?: "error"}")
        }
    }

    fun stopScreenShare() {
        val pc = peerConnection
        runCatching { screenCapturer?.stopCapture() }
        runCatching { screenCapturer?.dispose() }
        runCatching { screenTrack?.dispose() }
        runCatching { screenSource?.dispose() }
        screenCapturer = null
        screenTrack = null
        screenSource = null
        val sender = pc?.senders?.firstOrNull { it.track()?.kind() == "video" }
        val camTrack = videoTrack
        if (sender != null && camTrack != null) sender.setTrack(camTrack, false)
        localRenderer?.let { renderer -> camTrack?.let { runCatching { it.addSink(renderer) } } }
        runCatching { ScreenCaptureService.stop(Core.appContext) }
        _state.value = _state.value.copy(screenSharing = false)
    }

    // --------------------------------------------------------------------- internals

    private suspend fun poll() {
        val rows = signaling.poll(cursor)
        for (row in rows) {
            cursor = maxOf(cursor, row.id)
            if (!seenSignals.add(row.id)) continue
            val handled = handleSignal(row)
            if (handled) runCatching { signaling.delete(row.id) }
        }
    }

    private fun handleSignal(row: SignalingRow): Boolean {
        val current = _state.value
        val isCurrentCall = current.callId.isNotBlank() && row.callId == current.callId
        return when (row.kind) {
            "ringing" -> {
                if (current.status != CallStatus.Idle) {
                    scope.launch { sendSignal(row.callId, row.senderId, "busy", SignalPayload()) }
                    return true
                }
                val mode = if (row.payload.type == "video") CallMode.Video else CallMode.Audio
                _state.value = CallState(
                    callId = row.callId,
                    conversationId = row.callId,
                    peer = Profile(userId = row.senderId, displayName = "Incoming call"),
                    outgoing = false,
                    mode = mode,
                    status = CallStatus.Incoming,
                    statusText = "Incoming ${mode.name.lowercase()} call…",
                )
                com.textiee.app.notify.Notifier.showIncomingCall(Core.appContext, row.callId, "Incoming call", mode.name.lowercase())
                runCatching {
                    val i = android.content.Intent(Core.appContext, com.textiee.app.MainActivity::class.java).apply {
                        flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra("incoming_call", true)
                    }
                    Core.appContext.startActivity(i)
                }
                scope.launch {
                    hydratePeer(row.senderId)
                    val p = _state.value.peer
                    if (p != null) com.textiee.app.notify.Notifier.showIncomingCall(Core.appContext, row.callId, p.name, mode.name.lowercase())
                }
                true
            }
            "offer" -> {
                if (!isCurrentCall && current.status != CallStatus.Incoming) return false
                val sdp = row.payload.sdp ?: return false
                if (_state.value.status == CallStatus.Incoming || peerConnection == null) {
                    pendingOfferSdp = sdp
                    pendingOfferFrom = row.senderId
                } else {
                    scope.launch { handleOffer(row.senderId, row.callId, sdp) }
                }
                true
            }
            "answer" -> {
                if (!isCurrentCall) return false
                val sdp = row.payload.sdp ?: return false
                scope.launch { handleAnswer(sdp) }
                true
            }
            "ice" -> {
                if (!isCurrentCall) return false
                val candidate = row.payload.candidate ?: return false
                val ice = IceCandidate(row.payload.sdpMid ?: "", row.payload.sdpMlineIndex ?: 0, candidate)
                if (remoteDescSet) peerConnection?.addIceCandidate(ice) else pendingIce.add(ice)
                true
            }
            "accept" -> {
                if (!isCurrentCall) return false
                if (!accepted.isCompleted) accepted.complete(true)
                updateStatus(CallStatus.Connecting, "Connecting…")
                // Resend offer in case it was missed.
                val pc = peerConnection
                val local = pc?.localDescription
                if (pc != null && local != null) {
                    scope.launch { sendSignal(row.callId, row.senderId, "offer", SignalPayload(sdp = local.description, type = local.type.canonicalForm())) }
                }
                true
            }
            "reject", "bye", "busy" -> {
                if (!isCurrentCall) return false
                updateStatus(CallStatus.Ended, if (row.kind == "busy") "Busy" else "Call ended")
                scope.launch {
                    delay(900)
                    endInternal(notifyPeer = false)
                }
                true
            }
            else -> false
        }
    }

    private suspend fun hydratePeer(userId: String) {
        val row = runCatching { Core.api.select("profiles", "select=*&user_id=eq.${userId}&limit=1") }.getOrNull()
            ?: return
        val profile = runCatching {
            Core.api.json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Profile.serializer()), row).firstOrNull()
        }.getOrNull() ?: return
        val current = _state.value
        if (current.peer?.userId == userId) {
            _state.value = current.copy(peer = profile)
        }
    }

    private fun createPeer(peerId: String, callId: String) {
        remoteDescSet = false
        pendingIce.clear()
        val factory = WebRtcCore.factory ?: return
        val pc = factory.createPeerConnection(
            PeerConnection.RTCConfiguration(WebRtcCore.iceServers()).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            },
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate) {
                    scope.launch {
                        sendSignal(callId, peerId, "ice", SignalPayload(
                            candidate = candidate.sdp,
                            sdpMid = candidate.sdpMid,
                            sdpMlineIndex = candidate.sdpMLineIndex,
                        ))
                    }
                }
                override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                    val track = receiver?.track() as? VideoTrack ?: return
                    _state.value = _state.value.copy(remoteVideo = true)
                    scope.launch(Dispatchers.Main) {
                        remoteRenderer?.let { renderer ->
                            runCatching { track.addSink(renderer) }
                        }
                    }
                }
                override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
                    when (newState) {
                        PeerConnection.PeerConnectionState.CONNECTED -> {
                            _state.value = _state.value.copy(status = CallStatus.Connected, statusText = "Connected", startedAt = System.currentTimeMillis())
                        }
                        PeerConnection.PeerConnectionState.FAILED,
                        PeerConnection.PeerConnectionState.DISCONNECTED,
                        PeerConnection.PeerConnectionState.CLOSED -> {
                            if (_state.value.status == CallStatus.Connected || _state.value.status == CallStatus.Connecting) {
                                updateStatus(CallStatus.Ended, "Call ended")
                                scope.launch { delay(900); endInternal(notifyPeer = false) }
                            }
                        }
                        else -> Unit
                    }
                }
                override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) = Unit
                override fun onSignalingChange(newState: PeerConnection.SignalingState?) = Unit
                override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) = Unit
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
                override fun onRemoveStream(stream: MediaStream?) = Unit
                override fun onDataChannel(dc: DataChannel?) = Unit
                override fun onRenegotiationNeeded() = Unit
                override fun onAddStream(stream: MediaStream?) = Unit
            }
        ) ?: return
        peerConnection = pc
    }

    private fun ensureAudio() {
        val factory = WebRtcCore.factory ?: return
        if (audioTrack != null) return
        val source = factory.createAudioSource(MediaConstraints())
        val track = factory.createAudioTrack("audio_${UUID.randomUUID()}", source)
        track.setEnabled(true)
        peerConnection?.addTrack(track)
        audioSource = source
        audioTrack = track
    }

    private fun ensureCamera() {
        val factory = WebRtcCore.factory ?: return
        if (videoTrack != null) {
            runCatching { videoCapturer?.startCapture(720, 1280, 30) }
            videoTrack?.setEnabled(true)
            localRenderer?.let { renderer -> runCatching { videoTrack?.addSink(renderer) } }
            _state.value = _state.value.copy(cameraEnabled = true)
            return
        }
        val capturer = createCameraCapturer() ?: return
        try {
            val source = factory.createVideoSource(capturer.isScreencast)
            val helper = SurfaceTextureHelper.create("camera_capture", egl().eglBaseContext)
            capturer.initialize(helper, Core.appContext, source.capturerObserver)
            capturer.startCapture(720, 1280, 30)
            val track = factory.createVideoTrack("video_${UUID.randomUUID()}", source)
            track.setEnabled(true)
            val sender = peerConnection?.senders?.firstOrNull { it.track()?.kind() == "video" }
            if (sender != null) sender.setTrack(track, false) else peerConnection?.addTrack(track)
            localRenderer?.let { renderer -> runCatching { track.addSink(renderer) } }
            videoCapturer = capturer
            videoSource = source
            videoTrack = track
            _state.value = _state.value.copy(cameraEnabled = true)
        } catch (_: Throwable) {
            runCatching { capturer.dispose() }
            _state.value = _state.value.copy(statusText = "Camera unavailable")
        }
    }

    private fun createCameraCapturer(): VideoCapturer? {
        val enumerator = Camera2Enumerator(Core.appContext)
        for (name in enumerator.deviceNames) {
            if (enumerator.isFrontFacing(name)) return enumerator.createCapturer(name, null)
        }
        for (name in enumerator.deviceNames) return enumerator.createCapturer(name, null)
        return null
    }

    private fun makeOffer(peerId: String, callId: String) {
        val pc = peerConnection ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription) {
                pc.setLocalDescription(SimpleSdpObserver(), desc)
                scope.launch { sendSignal(callId, peerId, "offer", SignalPayload(sdp = desc.description, type = desc.type.canonicalForm())) }
            }
        }, constraints)
    }

    private fun handleOffer(peerId: String, callId: String, sdp: String) {
        val pc = peerConnection ?: return
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                remoteDescSet = true
                flushPendingIce()
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                }
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(desc: SessionDescription) {
                        pc.setLocalDescription(SimpleSdpObserver(), desc)
                        scope.launch {
                            sendSignal(callId, peerId, "answer", SignalPayload(sdp = desc.description, type = desc.type.canonicalForm()))
                        }
                    }
                }, constraints)
            }
        }, SessionDescription(SessionDescription.Type.OFFER, sdp))
    }

    private fun handleAnswer(sdp: String) {
        val pc = peerConnection ?: return
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                remoteDescSet = true
                flushPendingIce()
            }
        }, SessionDescription(SessionDescription.Type.ANSWER, sdp))
    }

    private fun flushPendingIce() {
        val pc = peerConnection ?: return
        pendingIce.forEach { pc.addIceCandidate(it) }
        pendingIce.clear()
    }

    private suspend fun sendSignal(callId: String, recipientId: String, kind: String, payload: SignalPayload) {
        runCatching { signaling.send(callId, recipientId, kind, payload) }
    }

    private fun updateStatus(status: CallStatus, text: String) {
        _state.value = _state.value.copy(status = status, statusText = text)
    }

    private fun endInternal(notifyPeer: Boolean) {
        com.textiee.app.notify.Notifier.cancelCall(Core.appContext)
        val current = _state.value
        if (current.status != CallStatus.Idle && current.peer != null) {
            runCatching {
                Core.prefs.addCall(
                    com.textiee.app.data.CallLogEntry(
                        id = current.callId.ifBlank { java.util.UUID.randomUUID().toString() },
                        peerId = current.peer.userId,
                        name = current.peer.name,
                        outgoing = current.outgoing,
                        mode = current.mode.name,
                        time = System.currentTimeMillis(),
                        status = current.status.name,
                    )
                )
            }
        }
        if (notifyPeer && current.callId.isNotBlank() && current.peer != null) {
            val peerId = current.peer.userId
            val callId = current.callId
            scope.launch { sendSignal(callId, peerId, "bye", SignalPayload()) }
        }
        runCatching { audioTrack?.setEnabled(false) }
        runCatching { videoTrack?.setEnabled(false) }
        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        runCatching { screenCapturer?.stopCapture() }
        runCatching { screenCapturer?.dispose() }
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        runCatching { audioSource?.dispose() }
        runCatching { videoSource?.dispose() }
        runCatching { screenSource?.dispose() }
        runCatching { ScreenCaptureService.stop(Core.appContext) }
        peerConnection = null
        audioTrack = null
        audioSource = null
        videoTrack = null
        videoSource = null
        videoCapturer = null
        screenTrack = null
        screenSource = null
        screenCapturer = null
        remoteDescSet = false
        pendingIce.clear()
        pendingOfferSdp = null
        pendingOfferFrom = null
        val audio = Core.appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.isSpeakerphoneOn = false
        _state.value = CallState()
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
