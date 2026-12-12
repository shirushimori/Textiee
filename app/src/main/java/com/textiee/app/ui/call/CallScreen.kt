package com.textiee.app.ui.call

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.textiee.app.call.CallManager
import com.textiee.app.call.CallMode
import com.textiee.app.call.CallStatus
import com.textiee.app.ui.components.Avatar
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeError
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieePrimary
import com.textiee.app.ui.theme.TextieeSurface
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

@Composable
fun CallScreen() {
    val state by CallManager.state.collectAsState()
    if (state.status == CallStatus.Idle) return

    val context = LocalContext.current
    var hasMediaPerms by remember { mutableStateOf(hasCallPermissions(context)) }
    var pendingAcceptVideo by remember { mutableStateOf<Boolean?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasMediaPerms = result[Manifest.permission.RECORD_AUDIO] == true
        val acceptVideo = pendingAcceptVideo
        pendingAcceptVideo = null
        if (acceptVideo != null && hasMediaPerms) {
            CallManager.acceptIncoming(withVideo = acceptVideo && result[Manifest.permission.CAMERA] == true)
        }
    }
    val screenShareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            CallManager.startScreenShare(result.resultCode, data)
        }
    }

    LaunchedEffect(state.status) {
        if (state.status == CallStatus.Outgoing || state.status == CallStatus.Connected) {
            if (!hasCallPermissions(context)) {
                permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA))
            } else {
                hasMediaPerms = true
            }
        }
    }

    val egl = remember { CallManager.egl().eglBaseContext }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101014)),
    ) {
        // Remote video
        AndroidView(
            factory = { ctx ->
                SurfaceViewRenderer(ctx).apply {
                    init(egl, null)
                    setMirror(false)
                    setEnableHardwareScaler(true)
                    setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                    CallManager.attachRemoteRenderer(this)
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = {
                CallManager.detachRenderers()
                runCatching { it.release() }
            },
        )

        // No-remote-video placeholder
        if (!state.remoteVideo) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Avatar(state.peer, size = 120.dp)
                Spacer(Modifier.height(20.dp))
                Text(
                    text = state.peer?.name ?: "Call",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.statusText.ifBlank { state.status.name },
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color(0xFFCAC4D0),
                )
            }
        }

        // Local preview
        if (state.cameraEnabled || state.screenSharing) {
            AndroidView(
                factory = { ctx ->
                    SurfaceViewRenderer(ctx).apply {
                        init(egl, null)
                        setMirror(true)
                        setZOrderMediaOverlay(true)
                        setEnableHardwareScaler(true)
                        setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                        CallManager.attachLocalRenderer(this)
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 24.dp, end = 16.dp)
                    .size(width = 120.dp, height = 170.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF2B292D)),
            )
        }

        // Top-left camera switch
        FilledIconButton(
            onClick = { CallManager.switchCamera() },
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(16.dp)
                .size(48.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = Color(0xCC1A1A1A),
                contentColor = Color.White,
            ),
        ) {
            Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch camera")
        }

        // Top status for connected video call
        if (state.remoteVideo) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 76.dp, top = 20.dp, end = 20.dp, bottom = 20.dp),
            ) {
                Text(
                    text = state.peer?.name ?: "Call",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                Text(
                    text = state.statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFCAC4D0),
                )
            }
        }

        // Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.status == CallStatus.Incoming) {
                Text(
                    text = if (state.mode == CallMode.Video) "Incoming video call" else "Incoming voice call",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color(0xFFCAC4D0),
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    CallAction(
                        icon = Icons.Filled.CallEnd,
                        label = "Decline",
                        container = TextieeError,
                        content = Color.White,
                        onClick = { CallManager.rejectIncoming() },
                    )
                    CallAction(
                        icon = Icons.Filled.Call,
                        label = "Accept",
                        container = Color(0xFF4CAF7A),
                        content = Color.White,
                        onClick = {
                            val wantsVideo = state.mode == CallMode.Video
                            val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
                            if (wantsVideo) needed += Manifest.permission.CAMERA
                            val missing = needed.filter {
                                androidx.core.content.ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            }
                            if (missing.isEmpty()) {
                                CallManager.acceptIncoming(withVideo = wantsVideo)
                            } else {
                                pendingAcceptVideo = wantsVideo
                                permissionLauncher.launch(missing.toTypedArray())
                            }
                        },
                    )
                }
            } else {
                Surface(
                    color = Color(0xCC201F23),
                    shape = RoundedCornerShape(32.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SmallToggle(
                            icon = if (state.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            selected = state.muted,
                            onClick = { CallManager.toggleMute() },
                        )
                        SmallToggle(
                            icon = if (state.cameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            selected = state.cameraEnabled,
                            onClick = { CallManager.toggleCamera() },
                        )
                        SmallToggle(
                            icon = Icons.Filled.VolumeUp,
                            selected = state.speaker,
                            onClick = { CallManager.toggleSpeaker() },
                        )
                        SmallToggle(
                            icon = if (state.screenSharing) Icons.Filled.StopScreenShare else Icons.Filled.ScreenShare,
                            selected = state.screenSharing,
                            onClick = {
                                if (state.screenSharing) {
                                    CallManager.stopScreenShare()
                                } else {
                                    val mediaProjection = context.getSystemService(android.media.projection.MediaProjectionManager::class.java)
                                    screenShareLauncher.launch(mediaProjection.createScreenCaptureIntent())
                                }
                            },
                        )
                        FilledIconButton(
                            onClick = { CallManager.hangUp() },
                            modifier = Modifier.size(56.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color(0xFF3A1216),
                                contentColor = Color(0xFFFF6B6B),
                            ),
                        ) {
                            Icon(Icons.Filled.CallEnd, contentDescription = "End call")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, container: Color, content: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick,
            modifier = Modifier.size(68.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = content),
        ) {
            Icon(icon, contentDescription = label)
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SmallToggle(icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (selected) Color(0xFF111114) else Color(0xFF353438),
            contentColor = Color.White,
        ),
    ) {
        Icon(icon, contentDescription = null)
    }
}

private fun hasCallPermissions(context: android.content.Context): Boolean {
    val audio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val camera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    return audio && camera
}
