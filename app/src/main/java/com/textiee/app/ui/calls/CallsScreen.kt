package com.textiee.app.ui.calls

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.textiee.app.Core
import com.textiee.app.ui.components.EmptyState
import com.textiee.app.ui.components.MainTab
import com.textiee.app.ui.components.TextieeBottomBar
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieeSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CallsScreen(onSelectTab: (MainTab) -> Unit) {
    val calls = remember { Core.prefs.calls() }
    Scaffold(
        containerColor = TextieeBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { TextieeBottomBar(MainTab.Calls, onSelect = onSelectTab) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(TextieeBackground)
                .statusBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text("Calls", style = MaterialTheme.typography.headlineMedium, color = TextieeOnBackground)
            Text("Call history", style = MaterialTheme.typography.bodyMedium, color = TextieeOnSurfaceVariant)
            Spacer(Modifier.height(16.dp))

            if (calls.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.Call,
                    title = "No calls yet",
                    body = "Your voice and video call history will appear here.",
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(calls) { call ->
                        Surface(
                            color = TextieeSurface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (call.mode == "Video") Icons.Filled.Videocam else if (call.outgoing) Icons.Filled.CallMade else Icons.Filled.CallReceived,
                                    contentDescription = null,
                                    tint = TextieeOnSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(call.name.ifBlank { "Unknown" }, color = TextieeOnBackground, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${if (call.outgoing) "Outgoing" else "Incoming"} ${call.mode.lowercase()} · ${call.status.lowercase()}",
                                        color = TextieeOnSurfaceVariant,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                Text(
                                    SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(call.time)),
                                    color = TextieeOnSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
