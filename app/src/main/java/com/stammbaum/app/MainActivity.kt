package com.stammbaum.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stammbaum.app.ui.StammbaumViewModel
import com.stammbaum.app.ui.screens.MainScreen
import com.stammbaum.app.ui.theme.StammbaumTheme

class MainActivity : ComponentActivity() {
    private val viewModel: StammbaumViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleAuthIntent(intent)
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            StammbaumTheme(
                themeMode = state.themeMode,
                dynamicColor = state.dynamicColor
            ) {
                MainScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAuthIntent(intent)
    }

    private fun handleAuthIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "stammbaum" && uri.host == "auth") {
            val idToken = uri.getQueryParameter("idToken")
            if (!idToken.isNullOrBlank()) {
                viewModel.completeCloudSignInWithIdToken(idToken)
            }
        }
    }
}
