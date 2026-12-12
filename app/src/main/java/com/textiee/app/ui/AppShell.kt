package com.textiee.app.ui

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.clerk.api.user.User
import com.textiee.app.Core
import com.textiee.app.R
import com.textiee.app.call.CallManager
import com.textiee.app.call.CallNotificationService
import com.textiee.app.chat.ChatEngine
import com.textiee.app.data.ApiException
import com.textiee.app.data.ChatSummary
import com.textiee.app.data.Profile
import com.textiee.app.data.TextieeRepository
import com.textiee.app.data.TokenDiagnostics
import com.textiee.app.rtc.WebRtcCore
import com.textiee.app.ui.call.CallScreen
import com.textiee.app.ui.calls.CallsScreen
import com.textiee.app.ui.chat.ChatScreen
import com.textiee.app.ui.chats.ChatsScreen
import com.textiee.app.ui.components.MainTab
import com.textiee.app.ui.friends.AddFriendScreen
import com.textiee.app.ui.group.NewGroupScreen
import com.textiee.app.ui.profile.ProfileInfoScreen
import com.textiee.app.ui.profile.ProfileScreen
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeError
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnPrimary
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieePrimary

private sealed interface Route {
    data object Tabs : Route
    data class Chat(val summary: ChatSummary) : Route
    data object AddFriend : Route
    data object NewGroup : Route
    data class ProfileInfo(val profile: com.textiee.app.data.Profile, val addAction: Boolean = false) : Route
}

@Composable
fun AppShell(user: User) {
    val clipboard = LocalClipboardManager.current
    var repository by remember { mutableStateOf<TextieeRepository?>(null) }
    var myProfile by remember { mutableStateOf<Profile?>(null) }
    var tab by remember { mutableStateOf(MainTab.Chats) }
    var route by remember { mutableStateOf<Route>(Route.Tabs) }
    var bootError by remember { mutableStateOf<String?>(null) }
    var diagnostics by remember { mutableStateOf<String?>(null) }
    var bootAttempt by remember { mutableStateOf(0) }

    LaunchedEffect(user.id, bootAttempt) {
        diagnostics = null
        try {
            val repo = TextieeRepository(Core.api, Core.crypto)
            val profile = repo.ensureProfile(user)
            WebRtcCore.init(Core.appContext)
            ChatEngine.start(user.id, repo)
            CallManager.start(user.id)
            CallNotificationService.start(Core.appContext)
            repository = repo
            myProfile = profile
        } catch (t: Throwable) {
            bootError = t.message ?: "Could not connect to Textiee"
            if (t is ApiException && t.status == 401) {
                diagnostics = TokenDiagnostics.describe(
                    Core.appContext.getString(R.string.clerk_publishable_key),
                )
            }
        }
    }

    // Keep polling/call alive while signed in; explicit sign-out stops it.
    DisposableEffect(user.id) {
        onDispose { /* no-op: avoid ending active calls on recomposition */ }
    }

    val repo = repository
    val profile = myProfile
    val scope = rememberCoroutineScope()
    val permsLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        com.textiee.app.notify.Notifier.appInForeground = true
        val wanted = mutableListOf<String>()
        if (android.os.Build.VERSION.SDK_INT >= 33) wanted += android.Manifest.permission.POST_NOTIFICATIONS
        wanted += android.Manifest.permission.READ_PHONE_STATE
        if (android.os.Build.VERSION.SDK_INT >= 26) wanted += android.Manifest.permission.READ_PHONE_NUMBERS
        val missing = wanted.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(Core.appContext, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permsLauncher.launch(missing.toTypedArray())
    }
    DisposableEffect(Unit) {
        onDispose { com.textiee.app.notify.Notifier.appInForeground = false }
    }

    BackHandler(enabled = route !is Route.Tabs || tab != MainTab.Chats) {
        when {
            route !is Route.Tabs -> route = Route.Tabs
            tab != MainTab.Chats -> tab = MainTab.Chats
        }
    }

    if (repo == null || profile == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(TextieeBackground),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (bootError == null) {
                    CircularProgressIndicator(color = TextieePrimary, strokeWidth = 2.dp)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Setting up your encrypted identity…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextieeOnSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Text(
                        text = "Textiee could not start",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextieeOnBackground,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = bootError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextieeError,
                        textAlign = TextAlign.Center,
                    )
                    diagnostics?.let { info ->
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = info,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextieeOnSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                val details = buildString {
                                    append(bootError.orEmpty())
                                    diagnostics?.let { append("\n\n").append(it) }
                                }
                                clipboard.setText(AnnotatedString(details))
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = TextieeOnBackground,
                            ),
                        ) {
                            Text("Copy details")
                        }
                        Button(
                            onClick = {
                                bootError = null
                                repository = null
                                myProfile = null
                                bootAttempt += 1
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TextieePrimary,
                                contentColor = TextieeOnPrimary,
                            ),
                        ) {
                            Text("Try again")
                        }
                    }
                }
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(TextieeBackground)) {
    when (val current = route) {
        is Route.Chat -> ChatScreen(
            repository = repo,
            conversationId = current.summary.conversation.id,
            fallbackTitle = current.summary.peer?.name ?: current.summary.conversation.title.orEmpty(),
            onBack = { route = Route.Tabs },
        )

        Route.AddFriend -> AddFriendScreen(
            repository = repo,
            onBack = { route = Route.Tabs },
            onOpenProfile = { p -> route = Route.ProfileInfo(p, addAction = true) },
        )

        Route.NewGroup -> NewGroupScreen(
            repository = repo,
            onBack = { route = Route.Tabs },
            onCreated = { id, title ->
                route = Route.Chat(
                    ChatSummary(
                        conversation = com.textiee.app.data.Conversation(
                            id = id,
                            kind = "group",
                            title = title,
                            createdBy = user.id,
                        ),
                        peer = null,
                        members = emptyList(),
                        lastMessage = null,
                    ),
                )
            },
        )

        is Route.ProfileInfo -> ProfileInfoScreen(
            profile = current.profile,
            primaryActionLabel = if (current.addAction) "Add friend" else null,
            onPrimaryAction = if (current.addAction) {
                {
                    scope.launch {
                        runCatching { repo.sendFriendRequest(current.profile.userId) }
                        route = Route.AddFriend
                    }
                }
            } else null,
            onBack = { route = Route.Tabs },
        )

        Route.Tabs -> when (tab) {
            MainTab.Chats -> ChatsScreen(
                repository = repo,
                onOpenChat = { summary -> route = Route.Chat(summary) },
                onAddFriend = { route = Route.AddFriend },
                onNewGroup = { route = Route.NewGroup },
                onSelectTab = { tab = it },
                onOpenProfile = { p -> route = Route.ProfileInfo(p, addAction = false) },
            )

            MainTab.Calls -> CallsScreen(onSelectTab = { tab = it })

            MainTab.Profile -> ProfileScreen(
                repository = repo,
                profile = profile,
                onSelectTab = { tab = it },
                onProfileUpdated = { myProfile = it },
            )
        }
    }
    CallScreen()
    }
}
