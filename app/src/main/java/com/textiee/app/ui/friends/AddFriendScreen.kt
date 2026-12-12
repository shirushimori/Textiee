package com.textiee.app.ui.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.textiee.app.ui.theme.TextieeSurfaceVariant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AddFriendScreen(
    repository: TextieeRepository,
    onBack: () -> Unit,
    onOpenProfile: (com.textiee.app.data.Profile) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var sent by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var incoming by remember { mutableStateOf<List<com.textiee.app.data.PendingRequest>>(emptyList()) }
    var tab by remember { mutableStateOf(0) } // 0 = To you, 1 = Find people

    LaunchedEffect(Unit) {
        runCatching { repository.suggestedUsers() }
            .onSuccess { suggestions = it }
            .onFailure { error = it.message }
        runCatching { repository.pendingRequests() }.onSuccess { incoming = it }
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(350)
        loading = true
        runCatching { repository.searchUsers(q) }
            .onSuccess { results = it; error = null }
            .onFailure { error = it.message }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TextieeBackground)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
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
            Text(
                text = "Add friend",
                style = MaterialTheme.typography.titleLarge,
                color = TextieeOnBackground,
            )
        }

        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Requests to you (${incoming.size})") })
            androidx.compose.material3.FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Find people") })
        }
        Spacer(Modifier.height(8.dp))

        if (tab == 0) {
            if (incoming.isEmpty()) {
                Text("No friend requests right now.", color = TextieeOnSurfaceVariant, modifier = Modifier.padding(20.dp))
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                    items(incoming, key = { it.request.id }) { pending ->
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(pending.from, size = 48.dp)
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(pending.from.name, color = TextieeOnBackground, style = MaterialTheme.typography.titleMedium)
                                Text(pending.from.handle.ifBlank { "wants to connect" }, color = TextieeOnSurfaceVariant)
                            }
                            Button(onClick = {
                                scope.launch {
                                    runCatching { repository.acceptRequest(pending.request.id) }
                                        .onSuccess { incoming = incoming.filterNot { it.request.id == pending.request.id }; status = "Accepted ${pending.from.name}" }
                                        .onFailure { status = it.message }
                                }
                            }) { Text("Accept") }
                        }
                    }
                }
            }
        } else {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            placeholder = { Text("Search by @username", color = TextieeOnSurfaceVariant) },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, tint = TextieeOnSurfaceVariant)
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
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

        if (loading) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = TextieePrimary,
                )
            }
        }

        error?.let {
            Text(
                text = it,
                color = TextieeError,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        status?.let {
            Text(
                text = it,
                color = TextieeOnSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        val list = if (query.trim().length >= 2) results else suggestions
        LazyColumn(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            item {
                Text(
                    text = if (query.trim().length >= 2) "RESULTS" else "PEOPLE ON TEXTIEE",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextieeOnSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp),
                )
            }
            if (list.isEmpty() && query.trim().length >= 2 && !loading) {
                item {
                    Text(
                        text = "No one found for “${query.trim()}”.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextieeOnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
            items(list, key = { it.userId }) { profile ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f).clickable { onOpenProfile(profile) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    Avatar(profile, size = 48.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                    ) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextieeOnBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OnlineDot(profile.isOnline)
                            Spacer(Modifier.size(5.dp))
                            Text(
                                text = profile.handle.ifBlank { "No username" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextieeOnSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    }
                    if (profile.userId in sent) {
                        Text(
                            text = "Requested",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextieeOnSurfaceVariant,
                        )
                    } else {
                        Button(
                            onClick = {
                                scope.launch {
                                    try {
                                        repository.sendFriendRequest(profile.userId)
                                        sent = sent + profile.userId
                                        status = "Request sent to ${profile.name}"
                                    } catch (t: Throwable) {
                                        status = t.message ?: "Could not send request"
                                    }
                                }
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TextieePrimary,
                                contentColor = TextieeOnPrimary,
                            ),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 18.dp,
                                vertical = 8.dp,
                            ),
                        ) {
                            Icon(
                                Icons.Filled.PersonAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("Add")
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
    }
}
