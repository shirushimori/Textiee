package com.textiee.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.textiee.app.data.Profile
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnPrimary
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieeOutline
import com.textiee.app.ui.theme.TextieePrimary
import com.textiee.app.ui.theme.TextieeSuccess
import com.textiee.app.ui.theme.TextieeSurfaceVariant

enum class MainTab { Chats, Calls, Profile }

@Composable
fun Avatar(
    profile: Profile?,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier,
) {
    val model = profile?.avatarUrl
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(TextieeSurfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (!model.isNullOrBlank()) {
            AsyncImage(
                model = model,
                contentDescription = profile?.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = initials(profile?.name ?: "Textiee"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextieeOnBackground,
            )
        }
        if (profile?.isOnline == true) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size / 4)
                    .clip(CircleShape)
                    .background(TextieeSuccess)
                    .padding(1.dp),
            )
        }
    }
}

@Composable
fun OnlineDot(online: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(if (online) TextieeSuccess else TextieeOutline),
    )
}

@Composable
fun TextieeBottomBar(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
) {
    Surface(
        color = com.textiee.app.ui.theme.TextieeSurface,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BottomItem(
                tab = MainTab.Chats,
                icon = Icons.Filled.ChatBubble,
                selected = selected == MainTab.Chats,
                onClick = { onSelect(MainTab.Chats) },
                modifier = Modifier.weight(1f),
            )
            BottomItem(
                tab = MainTab.Calls,
                icon = Icons.Filled.Call,
                selected = selected == MainTab.Calls,
                onClick = { onSelect(MainTab.Calls) },
                modifier = Modifier.weight(1f),
            )
            BottomItem(
                tab = MainTab.Profile,
                icon = Icons.Filled.Person,
                selected = selected == MainTab.Profile,
                onClick = { onSelect(MainTab.Profile) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BottomItem(
    tab: MainTab,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (selected) TextieeOnPrimary else TextieeOnSurfaceVariant
    val container = if (selected) TextieePrimary else androidx.compose.ui.graphics.Color.Transparent
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(container)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = tab.name, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            text = tab.name,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
fun ScreenTitle(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = TextieeOnBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextieeOnSurfaceVariant,
            )
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TextieeOnSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextieeOnBackground,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = TextieeOnSurfaceVariant,
        )
    }
}

fun initials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "T"
        parts.size == 1 -> parts.first().take(2).uppercase()
        else -> (parts.first().take(1) + parts.last().take(1)).uppercase()
    }
}
