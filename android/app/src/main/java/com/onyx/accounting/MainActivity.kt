package com.onyx.accounting

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import com.onyx.accounting.core.theme.OnyxTheme
import com.onyx.accounting.ui.screens.OnyxLoginScreen
import com.onyx.accounting.ui.screens.OnyxMainShell

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as OnyxApp
        setContent {
            OnyxTheme {
                var authenticated by remember { mutableStateOf(!app.prefs.accessToken.isNullOrBlank()) }
                if (!authenticated) {
                    OnyxLoginScreen(
                        prefs = app.prefs,
                        apiClient = app.apiClient,
                        onLoggedIn = { authenticated = true }
                    )
                } else {
                    OnyxMainShell(
                        prefs = app.prefs,
                        apiClient = app.apiClient,
                        db = app.database,
                        onLogout = { authenticated = false }
                    )
                }
            }
        }
    }
}
