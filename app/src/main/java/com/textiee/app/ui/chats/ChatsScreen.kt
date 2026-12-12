package com.textiee.app.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.textiee.app.chat.ChatEngine
import com.textiee.app.data.ChatSummary
import com.textiee.app.data.PendingRequest
import com.textiee.app.data.TextieeRepository
import com.textiee.app.ui.components.Avatar
import com.textiee.app.ui.components.EmptyState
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
import com.textiee.app.ui.theme.TextieeSurface
import com.textiee.app.ui.theme.TextieeSurfaceVariant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatsScreen(
    repository: TextieeRepository,
    onOpenChat: (ChatSummary) -> Unit,
    onAddFriend: () -> Unit,
    onNewGroup: () -> Unit,
    onSelectTab: (MainTab) -> Unit,
    onOpenProfile: (com.textiee.app.data.Profile) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var summaries by remember { mutableStateOf<List<ChatSummary>>(emptyList()) }
    var requests by remember { mutableStateOf<List<PendingRequest>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var busyRequest by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf(0) }

    suspend fun load() {
        try {
            summaries = repository.conversations()
            requests = repository.pendingRequests()
            error = null
        } catch (t: Throwable) {
            error = t.message ?: "Could not load chats"
        } finally {
            loading = false
            revision += 1
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            load()
            delay(5000)
        }
    }

    val visible = summaries.filter { summary ->
        val name = summary.peer?.name ?: summary.conversation.title.orEmpty()
        query.isBlank() || name.contains(query, ignoreCase = true)
    }.sortedWith(compareByDescending<com.textiee.app.data.ChatSummary> { com.textiee.app.Core.prefs.isPinned(it.conversation.id) }.thenByDescending { it.conversation.createdAt ?: "" })

    Scaffold(
        containerColor = TextieeBackground,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Textiee",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextieeOnBackground,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onNewGroup) {
                        Icon(
                            Icons.Filled.GroupAdd,
                            contentDescription = "New group",
                            tint = TextieeOnSurfaceVariant,
                        )
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    placeholder = { Text("Search chats", color = TextieeOnSurfaceVariant) },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = TextieeOnSurfaceVariant)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = fieldColors(),
                )
                Spacer(Modifier.height(8.dp))
            }
        },
        bottomBar = {
            TextieeBottomBar(MainTab.Chats, onSelect = onSelectTab)
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddFriend,
                containerColor = TextieePrimary,
                contentColor = TextieeOnPrimary,
                shape = CircleShape,
            ) {
                Icon(Icons.Filled.PersonAdd, contentDescription = "Add friend")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = TextieePrimary, strokeWidth = 2.dp)
                }
            }
            if (error != null) {
                Text(
                    text = error!!,
                    color = TextieeError,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 88.dp),
            ) {
                if (requests.isNotEmpty()) {
                    item {
                        Text(
                            text = "FRIEND REQUESTS",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextieeOnSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 6.dp),
                        )
                    }
                    items(requests, key = { it.request.id }) { pending ->
                        PendingRequestCard(
                            pending = pending,
                            busy = busyRequest == pending.request.id,
                            onAccept = {
                                busyRequest = pending.request.id
                                scope.launch {
                                    runCatching { repository.acceptRequest(pending.request.id) }
                                        .onFailure { error = it.message }
                                    busyRequest = null
                                    load()
                                }
                            },
                            onDecline = {
                                busyRequest = pending.request.id
                                scope.launch {
                                    runCatching { repository.declineRequest(pending.request.id) }
                                    busyRequest = null
                                    load()
                                }
                            },
                        )
                    }
                }

                if (visible.isEmpty() && !loading && error == null) {
                    item {
                        EmptyState(
                            icon = Icons.Filled.ChatBubble,
                            title = "No chats yet",
                            body = "Add a friend by @username and start an end-to-end encrypted chat.",
                        )
                    }
                }

                items(visible, key = { it.conversation.id }) { summary ->
                    ConversationRow(
                        summary = summary,
                        revision = revision,
                        pinned = com.textiee.app.Core.prefs.isPinned(summary.conversation.id),
                        onClick = { onOpenChat(summary) },
                        onPin = { com.textiee.app.Core.prefs.togglePin(summary.conversation.id); revision++ },
                        onInfo = { summary.peer?.let(onOpenProfile) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingRequestCard(
    pending: PendingRequest,
    busy: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(TextieeSurface)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(pending.from, size = 42.dp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = pending.from.name,
                style = MaterialTheme.typography.titleMedium,
                color = TextieeOnBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pending.from.handle.ifBlank { "wants to connect" },
                style = MaterialTheme.typography.bodyMedium,
                color = TextieeOnSurfaceVariant,
            )
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = TextieePrimary,
            )
        } else {
            TextButton(onClick = onDecline) {
                Text("Decline", color = TextieeOnSurfaceVariant)
            }
            Button(
                onClick = onAccept,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TextieePrimary,
                    contentColor = TextieeOnPrimary,
                ),
            ) {
                Text("Accept")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(summary: ChatSummary, revision: Int, pinned: Boolean, onClick: () -> Unit, onPin: () -> Unit, onInfo: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val name = summary.peer?.name
        ?: summary.conversation.title?.takeIf { it.isNotBlank() }
        ?: "Conversation"
    // `revision` changes on every refresh so the preview re-reads the engine.
    val last = remember(revision, summary.conversation.id) { ChatEngine.latest(summary.conversation.id) }
    val preview = when {
        last == null -> if (summary.conversation.kind == "group") {
            "${summary.members.size} members"
        } else "End-to-end encrypted"
        last.content.type == "text" -> last.content.body
        last.content.type == "image" -> "Photo"
        last.content.type == "video" -> "Video"
        else -> last.content.name ?: "File"
    }
    val time = last?.sentAt?.let { formatTime(it) }.orEmpty()

    Box {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(summary.peer, size = 52.dp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp, end = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (pinned) "📌 $name" else name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextieeOnBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (time.isNotEmpty()) {
                    Text(
                        text = time,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextieeOnSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (summary.peer != null) {
                    OnlineDot(summary.peer.isOnline)
                    Spacer(Modifier.size(6.dp))
                }
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextieeOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        androidx.compose.material3.DropdownMenuItem(text = { Text(if (pinned) "Unpin" else "Pin") }, onClick = { onPin(); menu = false })
        androidx.compose.material3.DropdownMenuItem(text = { Text("Info") }, onClick = { menu = false; onInfo() })
    }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = TextieeSurfaceVariant,
    unfocusedContainerColor = TextieeSurfaceVariant,
    focusedBorderColor = TextieeOutline,
    unfocusedBorderColor = TextieeOutline,
    focusedTextColor = TextieeOnBackground,
    unfocusedTextColor = TextieeOnBackground,
    cursorColor = TextieePrimary,
)

private fun formatTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))
