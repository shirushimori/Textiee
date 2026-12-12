package com.textiee.app.rtc

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.nio.ByteBuffer

object WebRtcCore {
    var factory: PeerConnectionFactory? = null
        private set

    fun init(context: Context) {
        if (factory != null) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .createInitializationOptions(),
        )
        factory = PeerConnectionFactory.builder().createPeerConnectionFactory()
    }

    fun iceServers(): List<PeerConnection.IceServer> = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:openrelay.metered.ca:80").createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
            .setUsername("openrelayproject")
            .setPassword("openrelayproject")
            .createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
            .setUsername("openrelayproject")
            .setPassword("openrelayproject")
            .createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
            .setUsername("openrelayproject")
            .setPassword("openrelayproject")
            .createIceServer(),
    )
}

interface ChatPeerListener {
    fun onDescription(type: String, sdp: String)
    fun onIce(candidate: IceCandidate)
    fun onOpen()
    fun onClosed()
    fun onEnvelope(raw: String)
    fun onAck(clientId: String)
}

/**
 * One PeerConnection + one ordered, reliable data channel per conversation.
 * Media (chunk 3) will reuse the same connection.
 */
class ChatPeer(
    private val listener: ChatPeerListener,
) {
    private var peerConnection: PeerConnection? = null
    private var dataChannel: DataChannel? = null
    private var remoteSet = false
    private val pendingIce = mutableListOf<IceCandidate>()

    val isOpen: Boolean
        get() = dataChannel?.state() == DataChannel.State.OPEN

    fun connectAsInitiator() {
        val pc = createPeer()
        val init = DataChannel.Init().apply {
            ordered = true
            maxRetransmits = -1
        }
        val dc = pc.createDataChannel(CHANNEL, init)
        wireDataChannel(dc)
        dataChannel = dc
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        listener.onDescription("offer", sdp.description)
                    }
                }, sdp)
            }
        }, MediaConstraints())
    }

    fun handleOffer(sdp: String) {
        val pc = peerConnection ?: createPeer()
        val offer = SessionDescription(SessionDescription.Type.OFFER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                remoteSet = true
                flushIce()
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(answer: SessionDescription) {
                        pc.setLocalDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                listener.onDescription("answer", answer.description)
                            }
                        }, answer)
                    }
                }, MediaConstraints())
            }
        }, offer)
    }

    fun handleAnswer(sdp: String) {
        val pc = peerConnection ?: return
        val answer = SessionDescription(SessionDescription.Type.ANSWER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                remoteSet = true
                flushIce()
            }
        }, answer)
    }

    fun handleIce(candidate: IceCandidate) {
        if (!remoteSet) {
            pendingIce.add(candidate)
            return
        }
        peerConnection?.addIceCandidate(candidate)
    }

    fun send(raw: String): Boolean {
        val dc = dataChannel ?: return false
        if (dc.state() != DataChannel.State.OPEN) return false
        val bytes = raw.toByteArray(Charsets.UTF_8)
        return dc.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))
    }

    fun close() {
        runCatching { dataChannel?.close() }
        runCatching { peerConnection?.close() }
        dataChannel = null
        peerConnection = null
    }

    private fun flushIce() {
        val pc = peerConnection ?: return
        pendingIce.forEach { pc.addIceCandidate(it) }
        pendingIce.clear()
    }

    private fun createPeer(): PeerConnection {
        val pc = WebRtcCore.factory!!.createPeerConnection(
            PeerConnection.RTCConfiguration(WebRtcCore.iceServers()).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                iceCandidatePoolSize = 2
            },
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate) {
                    listener.onIce(candidate)
                }

                override fun onDataChannel(channel: DataChannel) {
                    dataChannel = channel
                    wireDataChannel(channel)
                }

                override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
                    if (newState == PeerConnection.PeerConnectionState.CONNECTED) listener.onOpen()
                    if (newState == PeerConnection.PeerConnectionState.FAILED ||
                        newState == PeerConnection.PeerConnectionState.CLOSED ||
                        newState == PeerConnection.PeerConnectionState.DISCONNECTED
                    ) {
                        listener.onClosed()
                    }
                }

                override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
                override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
                override fun onAddStream(stream: org.webrtc.MediaStream) = Unit
                override fun onRemoveStream(stream: org.webrtc.MediaStream) = Unit
                override fun onRenegotiationNeeded() = Unit
            },
        ) ?: error("Could not create a PeerConnection")
        peerConnection = pc
        return pc
    }

    private fun wireDataChannel(channel: DataChannel) {
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) = Unit

            override fun onStateChange() {
                when (channel.state()) {
                    DataChannel.State.OPEN -> listener.onOpen()
                    DataChannel.State.CLOSED, DataChannel.State.CLOSING -> listener.onClosed()
                    else -> Unit
                }
            }

            override fun onMessage(buffer: DataChannel.Buffer) {
                val bytes = ByteArray(buffer.data.remaining())
                buffer.data.get(bytes)
                val raw = String(bytes, Charsets.UTF_8)
                val json = runCatching {
                    Json.parseToJsonElement(raw).jsonObject
                }.getOrNull() ?: return
                val ack = json["ack"]?.jsonPrimitive?.content
                if (ack != null) listener.onAck(ack) else listener.onEnvelope(raw)
            }
        })
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String) = Unit
        override fun onSetFailure(error: String) = Unit
    }

    private companion object {
        const val CHANNEL = "textiee"
    }
}
