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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.clerk.api.Clerk
import com.clerk.api.network.serialization.errorMessage
import com.clerk.api.network.serialization.onFailure
import com.clerk.api.user.User
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeError
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnPrimary
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieePrimary
import com.textiee.app.ui.theme.TextieeSuccess
import com.textiee.app.ui.theme.TextieeSurface
import com.textiee.app.ui.theme.TextieeSurfaceVariant
import kotlinx.coroutines.launch

@Composable
fun SignedInScreen(user: User) {
    val scope = rememberCoroutineScope()
    var signingOut by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val name = listOfNotNull(user.firstName, user.lastName)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .ifBlank { user.username?.takeIf { it.isNotBlank() } ?: "Textiee user" }
    val handle = user.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
        ?: user.primaryEmailAddress?.emailAddress.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TextieeBackground)
            .systemBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Textiee",
                style = MaterialTheme.typography.titleLarge,
                color = TextieeOnBackground,
            )
            Spacer(Modifier.weight(1f))
            Surface(
                color = TextieeSurface,
                shape = RoundedCornerShape(50),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(TextieeSuccess),
                    )
                    Text(
                        text = "Signed in",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextieeOnSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(64.dp))

        Box(
            modifier = Modifier
                .size(112.dp)
                .clip(CircleShape)
                .background(TextieeSurfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (!user.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = user.imageUrl,
                    contentDescription = "Profile photo",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    text = initials(name),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextieeOnBackground,
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.headlineMedium,
            color = TextieeOnBackground,
        )
        if (handle.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = handle,
                style = MaterialTheme.typography.bodyLarge,
                color = TextieeOnSurfaceVariant,
            )
        }

        Spacer(Modifier.height(32.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = TextieeSurface,
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "CLERK ACCOUNT",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextieeOnSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = user.primaryEmailAddress?.emailAddress ?: "No email address",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextieeOnBackground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "User ID  ${user.id}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextieeOnSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.weight(1f))

        Text(
            text = "Chat and calling arrive in the next builds.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextieeOnSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        if (error != null) {
            Text(
                text = error!!,
                style = MaterialTheme.typography.bodyMedium,
                color = TextieeError,
            )
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = {
                if (signingOut) return@Button
                signingOut = true
                error = null
                scope.launch {
                    Clerk.auth.signOut().onFailure { result ->
                        error = result.errorMessage
                    }
                    signingOut = false
                }
            },
            enabled = !signingOut,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = TextieePrimary,
                contentColor = TextieeOnPrimary,
            ),
        ) {
            if (signingOut) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = TextieeOnPrimary,
                )
            } else {
                Text(
                    text = "Sign out",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

private fun initials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "T"
        parts.size == 1 -> parts.first().take(2).uppercase()
        else -> (parts.first().take(1) + parts.last().take(1)).uppercase()
    }
}
