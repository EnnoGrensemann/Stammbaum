package com.stammbaum.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stammbaum.app.ui.StammbaumViewModel
import com.stammbaum.app.ui.screens.MainScreen
import com.stammbaum.app.ui.theme.StammbaumTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: StammbaumViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            StammbaumTheme(
                themeMode = state.themeMode,
                dynamicColor = state.dynamicColor
            ) {
                MainScreen(viewModel = viewModel)
            }
        }
    }
}
