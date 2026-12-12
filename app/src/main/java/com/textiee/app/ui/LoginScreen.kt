package com.textiee.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.clerk.api.ui.ClerkColors
import com.clerk.api.ui.ClerkDesign
import com.clerk.api.ui.ClerkTheme
import com.clerk.ui.auth.AuthView
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieeError
import com.textiee.app.ui.theme.TextieeOnBackground
import com.textiee.app.ui.theme.TextieeOnPrimary
import com.textiee.app.ui.theme.TextieeOnSurfaceVariant
import com.textiee.app.ui.theme.TextieeOutline
import com.textiee.app.ui.theme.TextieePrimary
import com.textiee.app.ui.theme.TextieeSecondaryContainer
import com.textiee.app.ui.theme.TextieeSuccess
import com.textiee.app.ui.theme.TextieeSurface
import com.textiee.app.ui.theme.TextieeSurfaceVariant

private val TextieeClerkTheme = ClerkTheme(
    colors = ClerkColors(
        primary = TextieePrimary,
        primaryForeground = TextieeOnPrimary,
        background = TextieeBackground,
        foreground = TextieeOnBackground,
        mutedForeground = TextieeOnSurfaceVariant,
        input = TextieeSurfaceVariant,
        inputForeground = TextieeOnBackground,
        border = TextieeOutline,
        ring = TextieeOnBackground,
        neutral = TextieeOutline,
        muted = TextieeSurface,
        danger = TextieeError,
        success = TextieeSuccess,
        warning = TextieeOnSurfaceVariant,
        secondaryButtonBackground = TextieeSecondaryContainer,
        secondaryButtonForeground = TextieeOnBackground,
    ),
    design = ClerkDesign(borderRadius = 22.dp, logoMaxHeight = 0.dp),
)

@Composable
fun LoginScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TextieeBackground)
            .systemBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(64.dp))
        Text(
            text = "Textiee",
            style = MaterialTheme.typography.displayLarge,
            color = TextieeOnBackground,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Chat, call and share with friends.",
            style = MaterialTheme.typography.bodyLarge,
            color = TextieeOnSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        AuthView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            clerkTheme = TextieeClerkTheme,
            logo = {},
            isDismissible = false,
        )
    }
}
