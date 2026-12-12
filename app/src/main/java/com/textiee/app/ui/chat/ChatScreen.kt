package com.textiee.app.ui.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.clerk.api.Clerk
import com.textiee.app.call.CallManager
import com.textiee.app.call.CallMode
import com.textiee.app.chat.ChatEngine
import com.textiee.app.data.LocalMessage
import com.textiee.app.data.Profile
import com.textiee.app.data.TextieeRepository
import com.textiee.app.ui.components.Avatar
import com.textiee.app.ui.components.OnlineDot
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeError
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnPrimary
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieeOutline
import com.textiee.app.ui.theme.TextieePrimary
import com.textiee.app.ui.theme.TextieeSurface
import com.textiee.app.ui.theme.TextieeSurfaceVariant
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    repository: TextieeRepository,
    conversationId: String,
    fallbackTitle: String,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val me = Clerk.user?.id.orEmpty()
    var members by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    val messages by ChatEngine.flowFor(conversationId).collectAsState()
    val listState = rememberLazyListState()

    DisposableEffect(conversationId) {
        com.textiee.app.notify.Notifier.setActiveConversation(conversationId)
        onDispose { com.textiee.app.notify.Notifier.setActiveConversation(null) }
    }

    LaunchedEffect(conversationId) {
        runCatching { repository.members(conversationId) }
            .onSuccess { members = it }
            .onFailure { snackbar.showSnackbar(it.message ?: "Could not load this chat") }
        if (members.isNotEmpty()) ChatEngine.openChat(conversationId, members)
        repository.touch()
    }

    DisposableEffect(conversationId) {
        onDispose { ChatEngine.closeChat(conversationId) }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(messages.lastIndex) }
        }
    }

    val peer = members.firstOrNull { it.userId != me }
    val title = peer?.name
        ?: members.size.takeIf { it > 1 }?.let { "$it members" }
        ?: fallbackTitle

    var showAttach by remember { mutableStateOf(false) }
    var deviceMedia by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    val selectedUris = remember { androidx.compose.runtime.mutableStateListOf<android.net.Uri>() }
    var hasMediaPermission by remember {
        mutableStateOf(
            if (android.os.Build.VERSION.SDK_INT >= 33)
                androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_MEDIA_IMAGES) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_MEDIA_VIDEO) == android.content.pm.PackageManager.PERMISSION_GRANTED
            else
                androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    fun loadDeviceMedia() {
        val uris = mutableListOf<android.net.Uri>()
        val collection = if (android.os.Build.VERSION.SDK_INT >= 29) android.provider.MediaStore.Files.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL) else android.provider.MediaStore.Files.getContentUri("external")
        val projection = arrayOf(android.provider.MediaStore.Files.FileColumns._ID, android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE)
        val selection = "${android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
        val args = arrayOf(android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(), android.provider.MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString())
        context.contentResolver.query(collection, projection, selection, args, "${android.provider.MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { c ->
            val idCol = c.getColumnIndexOrThrow(android.provider.MediaStore.Files.FileColumns._ID)
            while (c.moveToNext() && uris.size < 120) {
                val id = c.getLong(idCol)
                uris += android.content.ContentUris.withAppendedId(collection, id)
            }
        }
        deviceMedia = uris
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val ok = granted.values.any { it }
        hasMediaPermission = ok
        if (ok) loadDeviceMedia() else showAttach = false
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                ChatEngine.sendPickedFile(conversationId, uri)
                ChatEngine.lastError.value?.let { snackbar.showSnackbar(it) }
            }
        }
    }

    var pendingCallMode by remember { mutableStateOf<CallMode?>(null) }
    val callPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        val audioOk = granted[android.Manifest.permission.RECORD_AUDIO] == true
        val peer = members.firstOrNull { it.userId != me }
        val mode = pendingCallMode
        pendingCallMode = null
        if (!audioOk || peer == null || mode == null) {
            scope.launch { snackbar.showSnackbar("Microphone permission is needed for calls") }
        } else {
            scope.launch { CallManager.startOutgoing(conversationId, peer, mode) }
        }
    }

    fun startCall(mode: CallMode) {
        val peer = members.firstOrNull { it.userId != me }
        if (peer == null) {
            scope.launch { snackbar.showSnackbar("Calls are available in direct chats for now.") }
            return
        }
        val needed = mutableListOf(android.Manifest.permission.RECORD_AUDIO)
        if (mode == CallMode.Video) needed += android.Manifest.permission.CAMERA
        val missing = needed.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            scope.launch { CallManager.startOutgoing(conversationId, peer, mode) }
        } else {
            pendingCallMode = mode
            callPermissions.launch(missing.toTypedArray())
        }
    }

    Scaffold(
        containerColor = TextieeBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = TextieeOnBackground,
                    )
                }
                Avatar(peer, size = 38.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextieeOnBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (peer != null) {
                            OnlineDot(peer.isOnline)
                            Spacer(Modifier.size(5.dp))
                            Text(
                                text = if (peer.isOnline) "Online" else "Offline",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextieeOnSurfaceVariant,
                            )
                        } else {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                                tint = TextieeOnSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(Modifier.size(4.dp))
                            Text(
                                text = "End-to-end encrypted",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextieeOnSurfaceVariant,
                            )
                        }
                    }
                }
                IconButton(onClick = { startCall(CallMode.Audio) }) {
                    Icon(Icons.Filled.Call, contentDescription = "Voice call", tint = TextieeOnBackground)
                }
                IconButton(onClick = { startCall(CallMode.Video) }) {
                    Icon(Icons.Filled.Videocam, contentDescription = "Video call", tint = TextieeOnBackground)
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (showAttach) Modifier.clickable { showAttach = false; selectedUris.clear() } else Modifier),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 12.dp,
                    vertical = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (messages.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                                tint = TextieeOnSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Messages are encrypted on your device.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextieeOnSurfaceVariant,
                            )
                            Text(
                                text = "They disappear from the server after delivery.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextieeOnSurfaceVariant,
                            )
                        }
                    }
                }
                items(messages, key = { it.clientId }) { message ->
                    MessageBubble(
                        message = message,
                        onRetry = {
                            scope.launch { ChatEngine.retry(conversationId, message.clientId) }
                        },
                    )
                }
            }

            if (showAttach) {
                Surface(color = TextieeSurface, tonalElevation = 0.dp) {
                    Column(modifier = Modifier.fillMaxWidth().height(340.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (selectedUris.isEmpty()) "Photos & videos" else "${selectedUris.size}/12 selected",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextieeOnBackground
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.TextButton(onClick = { showAttach = false; selectedUris.clear(); picker.launch(arrayOf("*/*")) }) {
                                    Icon(Icons.Filled.InsertDriveFile, contentDescription = null)
                                    Spacer(Modifier.size(4.dp))
                                    Text("File")
                                }
                                if (selectedUris.isNotEmpty()) {
                                    Spacer(Modifier.size(4.dp))
                                    Button(onClick = {
                                        val toSend = selectedUris.toList()
                                        showAttach = false
                                        selectedUris.clear()
                                        scope.launch {
                                            toSend.forEach { uri ->
                                                ChatEngine.sendPickedFile(conversationId, uri)
                                                ChatEngine.lastError.value?.let { snackbar.showSnackbar(it) }
                                            }
                                        }
                                    }, shape = RoundedCornerShape(14.dp)) { Text("Send") }
                                }
                            }
                        }
                        if (!hasMediaPermission) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Allow photo & video access to show media.", color = TextieeOnSurfaceVariant)
                            }
                        } else if (deviceMedia.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No photos or videos found.", color = TextieeOnSurfaceVariant)
                            }
                        } else {
                            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                                columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(3),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                items(deviceMedia.size) { index ->
                                    val uri = deviceMedia[index]
                                    val selected = uri in selectedUris
                                    Box(modifier = Modifier.height(110.dp).fillMaxWidth().clickable {
                                        if (selected) selectedUris.remove(uri)
                                        else if (selectedUris.size < 12) selectedUris.add(uri)
                                    }) {
                                        AsyncImage(
                                            model = uri,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (selected) {
                                            Box(Modifier.fillMaxSize().background(Color(0x66000000)))
                                            Icon(
                                                Icons.Filled.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = com.textiee.app.ui.theme.TextieePrimary,
                                                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TextieeSurface)
                    .navigationBarsPadding()
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    if (showAttach) { showAttach = false; selectedUris.clear() } else {
                        val perms = if (android.os.Build.VERSION.SDK_INT >= 33)
                            arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO)
                        else arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                        val missing = perms.filter { androidx.core.content.ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
                        if (missing.isEmpty()) {
                            hasMediaPermission = true
                            loadDeviceMedia()
                            selectedUris.clear()
                            showAttach = true
                        } else {
                            mediaPermissionLauncher.launch(missing.toTypedArray())
                            selectedUris.clear()
                            showAttach = true
                        }
                    }
                }) {
                    Icon(
                        if (showAttach) Icons.Filled.Close else Icons.Filled.Add,
                        contentDescription = if (showAttach) "Close" else "Add",
                        tint = TextieeOnSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    placeholder = { Text("Message", color = TextieeOnSurfaceVariant) },
                    maxLines = 4,
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = TextieeSurfaceVariant,
                        unfocusedContainerColor = TextieeSurfaceVariant,
                        focusedBorderColor = TextieeOutline,
                        unfocusedBorderColor = TextieeOutline,
                        focusedTextColor = TextieeOnBackground,
                        unfocusedTextColor = TextieeOnBackground,
                        cursorColor = TextieePrimary,
                    ),
                )
                IconButton(
                    onClick = {
                        val text = draft
                        if (text.isBlank()) return@IconButton
                        if (members.isEmpty()) {
                            scope.launch { snackbar.showSnackbar("Still connecting — try again in a second.") }
                            return@IconButton
                        }
                        draft = ""
                        scope.launch {
                            ChatEngine.sendText(conversationId, text)
                            ChatEngine.lastError.value?.let { snackbar.showSnackbar(it) }
                        }
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(TextieePrimary),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        tint = TextieeOnPrimary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: LocalMessage,
    onRetry: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var showImage by remember { mutableStateOf(false) }
    var showVideo by remember { mutableStateOf(false) }
    var showAudio by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    fun openFile(path: String?, mime: String?) {
        if (path == null) return
        val file = File(path)
        if (!file.exists()) return
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime ?: "*/*")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent) }
    }
    fun saveMedia() {
        val path = message.localPath ?: return
        val src = File(path)
        if (!src.exists()) return
        val type = message.content.type
        val folder = when (type) { "image" -> "Images"; "video" -> "Videos"; "audio" -> "Audio"; else -> "Files" }
        val name = message.content.name?.ifBlank { null } ?: src.name
        val mime = message.content.mime ?: "*/*"
        val saved = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
                    put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/Textiee/$folder")
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("No storage")
                resolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
                values.clear(); values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                val base = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                val dir = File(base, "Textiee/$folder").apply { mkdirs() }
                src.copyTo(File(dir, name), overwrite = true)
            }
        }.isSuccess
        android.widget.Toast.makeText(context, if (saved) "Saved to Downloads/Textiee/$folder" else "Could not save file", android.widget.Toast.LENGTH_SHORT).show()
    }
    val outgoing = message.outgoing
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        Box {
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomStart = if (outgoing) 20.dp else 6.dp,
                        bottomEnd = if (outgoing) 6.dp else 20.dp,
                    ),
                )
                .background(if (outgoing) TextieePrimary else TextieeSurfaceVariant)
                .combinedClickable(
                    onClick = { if (outgoing && message.state == "failed") onRetry() },
                    onLongClick = { menu = true },
                )
                .padding(12.dp),
        ) {
            when (message.content.type) {
                "image" -> {
                    val path = message.localPath
                    if (path != null && File(path).exists()) {
                        AsyncImage(
                            model = File(path),
                            contentDescription = message.content.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .widthIn(max = 260.dp)
                                .height(180.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showImage = true },
                        )
                        if (showImage) {
                            androidx.compose.ui.window.Dialog(onDismissRequest = { showImage = false }) {
                                var scale by remember { mutableStateOf(1f) }
                                var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                                val transformState = androidx.compose.foundation.gestures.rememberTransformableState { zoom, pan, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 6f)
                                    offset += pan
                                }
                                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                                    AsyncImage(
                                        model = File(path),
                                        contentDescription = message.content.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
                                            .transformable(transformState)
                                            .clickable { if (scale <= 1.01f) showImage = false },
                                    )
                                    Row(
                                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        androidx.compose.material3.TextButton(onClick = { saveMedia() }) { Text("Save", color = Color.White) }
                                        androidx.compose.material3.TextButton(onClick = { openFile(path, message.content.mime ?: "image/*") }) { Text("Open", color = Color.White) }
                                        androidx.compose.material3.TextButton(onClick = { showImage = false }) { Text("Close", color = Color.White) }
                                    }
                                }
                            }
                        }
                    } else {
                        AttachmentLine(
                            icon = Icons.Filled.InsertDriveFile,
                            label = message.content.name ?: "Image",
                            outgoing = outgoing,
                        )
                    }
                }
                "video" -> {
                    Box(modifier = Modifier.clickable { showVideo = true }) {
                        AttachmentLine(
                            icon = Icons.Filled.PlayArrow,
                            label = message.content.name ?: "Video",
                            outgoing = outgoing,
                        )
                    }
                    if (showVideo && message.localPath != null) {
                        androidx.compose.ui.window.Dialog(onDismissRequest = { showVideo = false }) {
                            Column(modifier = Modifier.fillMaxWidth().background(Color.Black, RoundedCornerShape(16.dp)).padding(8.dp)) {
                                AndroidView(
                                    factory = { ctx ->
                                        android.widget.VideoView(ctx).apply {
                                            setVideoPath(message.localPath)
                                            val mc = android.widget.MediaController(ctx)
                                            mc.setAnchorView(this)
                                            setMediaController(mc)
                                            setOnPreparedListener { it.isLooping = false; start() }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(260.dp)
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    androidx.compose.material3.TextButton(onClick = { saveMedia() }) { Text("Save", color = Color.White) }
                                    androidx.compose.material3.TextButton(onClick = { openFile(message.localPath, message.content.mime ?: "video/*") }) { Text("Open external", color = Color.White) }
                                    androidx.compose.material3.TextButton(onClick = { showVideo = false }) { Text("Close", color = Color.White) }
                                }
                            }
                        }
                    }
                }
                "audio" -> {
                    Box(modifier = Modifier.clickable { showAudio = true }) {
                        AttachmentLine(
                            icon = Icons.Filled.PlayArrow,
                            label = message.content.name ?: "Audio",
                            outgoing = outgoing,
                        )
                    }
                    if (showAudio && message.localPath != null) {
                        AudioPlayerDialog(path = message.localPath!!, name = message.content.name ?: "Audio", onSave = { saveMedia() }, onDismiss = { showAudio = false })
                    }
                }
                "file" -> Box(modifier = Modifier.clickable { openFile(message.localPath, message.content.mime ?: "*/*") }) {
                    AttachmentLine(
                        icon = Icons.Filled.InsertDriveFile,
                        label = message.content.name ?: "File",
                        outgoing = outgoing,
                    )
                }
                else -> Text(
                    text = message.content.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (outgoing) TextieeOnPrimary else TextieeOnBackground,
                )
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = timeOf(message.sentAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (outgoing) TextieeOnPrimary.copy(alpha = 0.6f) else TextieeOnSurfaceVariant,
                )
                if (outgoing) {
                    Spacer(Modifier.size(4.dp))
                    when (message.state) {
                        "sending" -> Text(
                            "Sending…",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextieeOnPrimary.copy(alpha = 0.6f),
                        )
                        "sent" -> Icon(
                            Icons.Filled.Done,
                            contentDescription = "Sent",
                            tint = TextieeOnPrimary.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp),
                        )
                        "delivered" -> Icon(
                            Icons.Filled.DoneAll,
                            contentDescription = "Delivered",
                            tint = TextieeOnPrimary.copy(alpha = 0.8f),
                            modifier = Modifier.size(14.dp),
                        )
                        "failed" -> Text(
                            "Tap to retry",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextieeError,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Copy") }, onClick = {
                val text = message.content.body.ifBlank { message.content.name ?: "" }
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                menu = false
            })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Share / Forward") }, onClick = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = if (message.content.type == "text") "text/plain" else (message.content.mime ?: "*/*")
                    if (message.content.type == "text") putExtra(android.content.Intent.EXTRA_TEXT, message.content.body)
                    message.localPath?.let { path ->
                        val file = File(path)
                        if (file.exists()) {
                            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    }
                }
                runCatching { context.startActivity(android.content.Intent.createChooser(send, "Forward message")) }
                menu = false
            })
            if (message.localPath != null) {
                androidx.compose.material3.DropdownMenuItem(text = { Text("Save") }, onClick = { saveMedia(); menu = false })
                androidx.compose.material3.DropdownMenuItem(text = { Text("Open") }, onClick = { openFile(message.localPath, message.content.mime); menu = false })
            }
        }
        }
    }
}

@Composable
private fun AttachmentLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    outgoing: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (outgoing) TextieeOnPrimary else TextieeOnBackground,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (outgoing) TextieeOnPrimary else TextieeOnBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun timeOf(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))


@Composable
private fun AudioPlayerDialog(path: String, name: String, onSave: () -> Unit, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var duration by remember { mutableStateOf(1) }
    val player = remember {
        android.media.MediaPlayer().apply {
            runCatching {
                setDataSource(path)
                prepare()
            }
        }
    }
    DisposableEffect(Unit) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                duration = player.duration.coerceAtLeast(1)
                progress = (player.currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                if (playing) handler.postDelayed(this, 300)
            }
        }
        onDispose {
            handler.removeCallbacks(tick)
            runCatching { player.stop() }
            runCatching { player.release() }
        }
    }
    // simple polling
    LaunchedEffect(playing) {
        while (playing) {
            duration = player.duration.coerceAtLeast(1)
            progress = (player.currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            if (!player.isPlaying) { playing = false; break }
            kotlinx.coroutines.delay(300)
        }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = TextieeSurface) {
            Column(Modifier.padding(20.dp)) {
                Text(name, color = TextieeOnBackground, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (player.isPlaying) { player.pause(); playing = false }
                        else { runCatching { player.start() }; playing = true }
                    }) { Text(if (playing) "Pause" else "Play") }
                    androidx.compose.material3.TextButton(onClick = onSave) { Text("Save") }
                    androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}
