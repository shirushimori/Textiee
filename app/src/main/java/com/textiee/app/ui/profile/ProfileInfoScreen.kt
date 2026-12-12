package com.textiee.app.ui.profile

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.textiee.app.data.Profile
import com.textiee.app.ui.components.Avatar
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnPrimary
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieePrimary
import com.textiee.app.ui.theme.TextieeSurface
import com.textiee.app.ui.theme.TextieeSurfaceVariant

@Composable
fun ProfileInfoScreen(
    profile: Profile,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    Scaffold(containerColor = TextieeBackground) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(TextieeBackground)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextieeOnBackground)
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(profile, size = 110.dp)
                Spacer(Modifier.height(16.dp))
                Text(profile.name, style = MaterialTheme.typography.headlineSmall, color = TextieeOnBackground)
                Text(profile.handle.ifBlank { profile.userId.take(10) }, style = MaterialTheme.typography.bodyLarge, color = TextieeOnSurfaceVariant)
                if (!profile.bio.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(profile.bio!!, style = MaterialTheme.typography.bodyMedium, color = TextieeOnBackground)
                }
            }

            if (primaryActionLabel != null && onPrimaryAction != null) {
                Spacer(Modifier.height(18.dp))
                Button(onClick = onPrimaryAction, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(18.dp)) {
                    Text(primaryActionLabel)
                }
            }

            Spacer(Modifier.height(24.dp))
            Surface(color = TextieeSurface, shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("PROFILE INFO", style = MaterialTheme.typography.labelMedium, color = TextieeOnSurfaceVariant)
                    InfoRow("User ID", profile.userId)
                    InfoRow("Phone", profile.phone?.ifBlank { "—" } ?: "—")
                    InfoRow("Username", profile.username?.ifBlank { "—" } ?: "—")
                }
            }

            Spacer(Modifier.height(16.dp))
            Surface(color = TextieeSurface, shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SOCIALS", style = MaterialTheme.typography.labelMedium, color = TextieeOnSurfaceVariant)
                    if (profile.socials.isEmpty()) {
                        Text("No socials added.", style = MaterialTheme.typography.bodyMedium, color = TextieeOnSurfaceVariant)
                    } else {
                        profile.socials.forEach { link ->
                            val url = normalizeLink(link.handle)
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable(enabled = url != null) {
                                    url?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } }
                                }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Link, contentDescription = null, tint = TextieePrimary, modifier = Modifier.size(18.dp))
                                Column(Modifier.padding(start = 10.dp)) {
                                    Text(link.platform.ifBlank { "Link" }, color = TextieeOnBackground, style = MaterialTheme.typography.titleSmall)
                                    Text(link.handle, color = TextieeOnSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextieeOnSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = TextieeOnBackground)
    }
}

private fun normalizeLink(raw: String): String? {
    val v = raw.trim()
    if (v.isBlank()) return null
    if (v.startsWith("http://") || v.startsWith("https://")) return v
    if (v.startsWith("@")) return null // handle only, no URL
    return if (v.contains(".")) "https://$v" else null
}
