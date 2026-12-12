package com.textiee.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.clerk.api.Clerk
import com.textiee.app.ui.AppShell
import com.textiee.app.ui.LoginScreen
import com.textiee.app.ui.theme.TextieeBackground
import com.textiee.app.ui.theme.TextieePrimary
import com.textiee.app.ui.theme.TextieeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TextieeTheme {
                val isInitialized by Clerk.isInitialized.collectAsState()
                val isAuthFlowComplete by Clerk.isAuthFlowCompleteFlow.collectAsState()
                val user by Clerk.userFlow.collectAsState()

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(TextieeBackground),
                ) {
                    when {
                        !isInitialized -> CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = TextieePrimary,
                            strokeWidth = 3.dp,
                        )

                        !isAuthFlowComplete -> LoginScreen()
                        user != null -> AppShell(user!!)
                        else -> LoginScreen()
                    }
                }
            }
        }
    }
}
