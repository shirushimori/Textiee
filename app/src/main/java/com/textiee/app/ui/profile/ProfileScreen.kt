package com.textiee.app.ui.profile

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.clerk.api.Clerk
import com.clerk.api.network.serialization.errorMessage
import com.clerk.api.network.serialization.onFailure
import com.textiee.app.Core
import com.textiee.app.call.CallManager
import com.textiee.app.call.CallNotificationService
import com.textiee.app.chat.ChatEngine
import com.textiee.app.data.Profile
import com.textiee.app.data.SocialLink
import com.textiee.app.data.TextieeRepository
import com.textiee.app.ui.components.Avatar
import com.textiee.app.ui.components.MainTab
import com.textiee.app.ui.components.OnlineDot
import com.textiee.app.ui.components.TextieeBottomBar
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeError
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnPrimary
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieeOutline
import com.textiee.app.ui.theme.TextieePrimary
import com.textiee.app.ui.theme.TextieeSuccess
import com.textiee.app.ui.theme.TextieeSurface
import com.textiee.app.ui.theme.TextieeSurfaceVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
fun ProfileScreen(
    repository: TextieeRepository,
    profile: Profile?,
    onSelectTab: (MainTab) -> Unit,
    onProfileUpdated: (Profile) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var displayName by remember(profile) { mutableStateOf(profile?.displayName.orEmpty()) }
    var username by remember(profile) { mutableStateOf(profile?.username.orEmpty()) }
    var bio by remember(profile) { mutableStateOf(profile?.bio.orEmpty()) }
    var phone by remember(profile) { mutableStateOf(profile?.phone.orEmpty()) }
    var socials by remember(profile) { mutableStateOf(profile?.socials ?: emptyList()) }
    var avatarUrl by remember(profile) { mutableStateOf(profile?.avatarUrl) }
    var saving by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var friends by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var cropBytes by remember { mutableStateOf<ByteArray?>(null) }

    LaunchedEffect(Unit) {
        runCatching { repository.friendProfiles() }.onSuccess { friends = it }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            cropBytes = bytes
        }
    }

    if (cropBytes != null) {
        CropDialog(
            bytes = cropBytes!!,
            onDismiss = { cropBytes = null },
            onSave = { cropped ->
                cropBytes = null
                scope.launch {
                    saving = true
                    error = null
                    try {
                        val url = repository.uploadAvatar(profile?.userId ?: "", cropped)
                        avatarUrl = url
                        val updated = repository.updateProfile(displayName, username, bio, phone, socials, url)
                        onProfileUpdated(updated)
                        message = "Profile photo updated"
                    } catch (t: Throwable) {
                        error = (t.message ?: t.toString())
                    }
                    saving = false
                }
            }
        )
    }

    Scaffold(
        containerColor = TextieeBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { TextieeBottomBar(MainTab.Profile, onSelect = onSelectTab) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(TextieeBackground)
                .statusBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(12.dp))
                Text("Profile", style = MaterialTheme.typography.headlineMedium, color = TextieeOnBackground)

                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        Avatar(profile?.copy(avatarUrl = avatarUrl), size = 84.dp)
                    }
                    Column(modifier = Modifier.padding(start = 16.dp)) {
                        Text(profile?.name ?: "Textiee user", style = MaterialTheme.typography.titleLarge, color = TextieeOnBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(profile?.handle.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = TextieeOnSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { picker.launch("image/*") }, shape = RoundedCornerShape(50), colors = ButtonDefaults.buttonColors(containerColor = TextieePrimary, contentColor = TextieeOnPrimary)) {
                            Text("Change photo")
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Surface(color = TextieeSurface, shape = RoundedCornerShape(24.dp)) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text("EDIT PROFILE", style = MaterialTheme.typography.labelMedium, color = TextieeOnSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        ProfileField("Display name", displayName) { displayName = it }
                        Spacer(Modifier.height(10.dp))
                        ProfileField("Username", username) { username = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' } }
                        Spacer(Modifier.height(10.dp))
                        ProfileField("Bio", bio, singleLine = false) { bio = it }
                        Spacer(Modifier.height(10.dp))
                        ProfileField("Phone", phone) { phone = it }
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                if (saving) return@Button
                                saving = true; message = null; error = null
                                scope.launch {
                                    try {
                                        val updated = repository.updateProfile(displayName, username, bio, phone, socials, avatarUrl)
                                        onProfileUpdated(updated)
                                        message = "Profile saved"
                                    } catch (t: Throwable) {
                                        error = t.message ?: "Could not save profile"
                                    }
                                    saving = false
                                }
                            },
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TextieePrimary, contentColor = TextieeOnPrimary),
                        ) {
                            if (saving) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextieeOnPrimary) else Text("Save changes")
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Surface(color = TextieeSurface, shape = RoundedCornerShape(24.dp)) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("SOCIAL LINKS", style = MaterialTheme.typography.labelMedium, color = TextieeOnSurfaceVariant, modifier = Modifier.weight(1f))
                            IconButton(onClick = { socials = socials + SocialLink() }) {
                                Icon(Icons.Filled.Add, contentDescription = "Add link", tint = TextieeOnBackground)
                            }
                        }
                        if (socials.isEmpty()) {
                            Text("Add Instagram, X, YouTube, website or any handle/link.", style = MaterialTheme.typography.bodyMedium, color = TextieeOnSurfaceVariant)
                        }
                        socials.forEachIndexed { index, link ->
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    ProfileField("Platform (e.g. Instagram)", link.platform) { v -> socials = socials.toMutableList().also { it[index] = it[index].copy(platform = v) } }
                                    Spacer(Modifier.height(6.dp))
                                    ProfileField("Handle or URL", link.handle) { v -> socials = socials.toMutableList().also { it[index] = it[index].copy(handle = v) } }
                                }
                                IconButton(onClick = { socials = socials.toMutableList().also { it.removeAt(index) } }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = TextieeOnSurfaceVariant)
                                }
                            }
                        }
                        if (socials.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text("Saved links open in one tap from your profile.", style = MaterialTheme.typography.bodySmall, color = TextieeOnSurfaceVariant)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Surface(color = TextieeSurface, shape = RoundedCornerShape(24.dp)) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text("ENCRYPTION KEY", style = MaterialTheme.typography.labelMedium, color = TextieeOnSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Core.crypto.publicKeyBase64.take(36) + "…", style = MaterialTheme.typography.bodyMedium, color = TextieeOnBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            IconButton(onClick = { clipboard.setText(AnnotatedString(Core.crypto.publicKeyBase64)); message = "Public key copied" }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy public key", tint = TextieeOnSurfaceVariant)
                            }
                        }
                        Text("Your private key never leaves this device. Messages are encrypted before they reach Supabase.", style = MaterialTheme.typography.bodyMedium, color = TextieeOnSurfaceVariant)
                    }
                }

                Spacer(Modifier.height(16.dp))
                Surface(color = TextieeSurface, shape = RoundedCornerShape(24.dp)) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text("FRIENDS · ${friends.size}", style = MaterialTheme.typography.labelMedium, color = TextieeOnSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        if (friends.isEmpty()) {
                            Text("No friends yet. Use the add button on Chats.", style = MaterialTheme.typography.bodyMedium, color = TextieeOnSurfaceVariant)
                        } else {
                            friends.forEach { friend ->
                                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OnlineDot(friend.isOnline)
                                    Spacer(Modifier.size(8.dp))
                                    Text(friend.name, style = MaterialTheme.typography.bodyLarge, color = TextieeOnBackground, modifier = Modifier.weight(1f))
                                    Text(friend.handle, style = MaterialTheme.typography.bodyMedium, color = TextieeOnSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TextieeSuccess); Spacer(Modifier.height(8.dp)) }
                error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TextieeError); Spacer(Modifier.height(8.dp)) }

                Button(
                    onClick = {
                        if (signingOut) return@Button
                        signingOut = true
                        scope.launch {
                            ChatEngine.stop()
                            CallManager.stop()
                            CallNotificationService.stop(Core.appContext)
                            Clerk.auth.signOut().onFailure { error = it.errorMessage }
                            signingOut = false
                        }
                    },
                    enabled = !signingOut,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TextieeSurfaceVariant, contentColor = TextieeOnBackground),
                ) {
                    if (signingOut) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextieeOnBackground)
                    else { Icon(Icons.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.size(8.dp)); Text("Sign out") }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun CropDialog(bytes: ByteArray, onDismiss: () -> Unit, onSave: (ByteArray) -> Unit) {
    val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 4f)
        offsetX += pan.x
        offsetY += pan.y
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = TextieeSurface) {
            Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Adjust photo", style = MaterialTheme.typography.titleMedium, color = TextieeOnBackground)
                Spacer(Modifier.height(12.dp))
                Box(modifier = Modifier.size(260.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
                    if (bitmap != null) {
                        AsyncImage(
                            model = bitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offsetX, translationY = offsetY).transformable(state)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Pinch to zoom, drag to align.", style = MaterialTheme.typography.bodySmall, color = TextieeOnSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = {
                        val bmp = bitmap ?: return@Button
                        val size = minOf(bmp.width, bmp.height)
                        val cx = ((bmp.width - size) / 2f - offsetX / scale).toInt().coerceIn(0, (bmp.width - size).coerceAtLeast(0))
                        val cy = ((bmp.height - size) / 2f - offsetY / scale).toInt().coerceIn(0, (bmp.height - size).coerceAtLeast(0))
                        val cropSize = (size / scale).toInt().coerceIn(64, size)
                        val left = (bmp.width / 2f - cropSize / 2f - offsetX / scale).toInt().coerceIn(0, (bmp.width - cropSize).coerceAtLeast(0))
                        val top = (bmp.height / 2f - cropSize / 2f - offsetY / scale).toInt().coerceIn(0, (bmp.height - cropSize).coerceAtLeast(0))
                        val cropped = android.graphics.Bitmap.createBitmap(bmp, left, top, cropSize.coerceAtMost(bmp.width - left), cropSize.coerceAtMost(bmp.height - top))
                        val out = ByteArrayOutputStream()
                        cropped.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
                        onSave(out.toByteArray())
                    }) { Text("Save photo") }
                }
            }
        }
    }
}

@Composable
private fun ProfileField(
    label: String,
    value: String,
    singleLine: Boolean = true,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 3,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = TextieeSurfaceVariant,
            unfocusedContainerColor = TextieeSurfaceVariant,
            focusedBorderColor = TextieeOutline,
            unfocusedBorderColor = TextieeOutline,
            focusedTextColor = TextieeOnBackground,
            unfocusedTextColor = TextieeOnBackground,
            focusedLabelColor = TextieeOnSurfaceVariant,
            unfocusedLabelColor = TextieeOnSurfaceVariant,
            cursorColor = TextieePrimary,
        ),
    )
}
