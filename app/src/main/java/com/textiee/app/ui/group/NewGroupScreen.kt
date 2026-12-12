package com.textiee.app.ui.group

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Group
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.textiee.app.data.Profile
import com.textiee.app.data.TextieeRepository
import com.textiee.app.ui.components.Avatar
import com.textiee.app.ui.components.EmptyState
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeError
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnPrimary
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieeOutline
import com.textiee.app.ui.theme.TextieePrimary
import com.textiee.app.ui.theme.TextieeSurfaceVariant
import kotlinx.coroutines.launch

@Composable
fun NewGroupScreen(
    repository: TextieeRepository,
    onBack: () -> Unit,
    onCreated: (String, String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var friends by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var title by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var creating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { repository.friendProfiles() }
            .onSuccess { friends = it }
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "New group",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextieeOnBackground,
                )
                Text(
                    text = "${selected.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextieeOnSurfaceVariant,
                )
            }
            Button(
                onClick = {
                    if (selected.isEmpty() || creating) return@Button
                    creating = true
                    error = null
                    scope.launch {
                        try {
                            val name = title.trim().ifBlank { "New group" }
                            val id = repository.createGroup(name, selected.toList())
                            onCreated(id, name)
                        } catch (t: Throwable) {
                            error = t.message ?: "Could not create the group"
                        }
                        creating = false
                    }
                },
                enabled = selected.isNotEmpty() && !creating,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TextieePrimary,
                    contentColor = TextieeOnPrimary,
                ),
            ) {
                if (creating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = TextieeOnPrimary,
                    )
                } else {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Create")
                }
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            placeholder = { Text("Group name", color = TextieeOnSurfaceVariant) },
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

        error?.let {
            Text(
                text = it,
                color = TextieeError,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        if (loading) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TextieePrimary, strokeWidth = 2.dp)
            }
        } else if (friends.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Group,
                title = "No friends yet",
                body = "Add friends first, then bring them into a group.",
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                item {
                    Text(
                        text = "ADD FRIENDS",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextieeOnSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp),
                    )
                }
                items(friends, key = { it.userId }) { profile ->
                    val checked = profile.userId in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = if (checked) {
                                    selected - profile.userId
                                } else {
                                    selected + profile.userId
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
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
                            Text(
                                text = profile.handle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextieeOnSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (checked) TextieePrimary else TextieeSurfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = TextieeOnPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
