package com.margycode.hush.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.margycode.hush.Destination
import com.margycode.hush.MainViewModel

private data class Tab(
    val destination: Destination,
    val label: String,
    val icon: ImageVector,
)

private val tabs = listOf(
    Tab(Destination.HOME, "Home", Icons.Rounded.Home),
    Tab(Destination.APPS, "Apps", Icons.Rounded.Apps),
    Tab(Destination.SETTINGS, "Settings", Icons.Rounded.Settings),
)

@Composable
fun HushRoot(viewModel: MainViewModel) {
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var setupSheet by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onResume()
                Lifecycle.Event.ON_PAUSE -> viewModel.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.clearMessage()
    }

    BackHandler(enabled = destination == Destination.DIAGNOSTICS) {
        viewModel.backFromDiagnostics()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (destination != Destination.DIAGNOSTICS) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = destination == tab.destination,
                            onClick = { viewModel.navigate(tab.destination) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (destination) {
                Destination.HOME -> HomeScreen(
                    viewModel = viewModel,
                    onOpenSetup = { setupSheet = true },
                )

                Destination.APPS -> AppsScreen(viewModel)
                Destination.SETTINGS -> SettingsScreen(
                    viewModel = viewModel,
                    onOpenSetup = { setupSheet = true },
                    onOpenDiagnostics = { viewModel.navigate(Destination.DIAGNOSTICS) },
                )

                Destination.DIAGNOSTICS -> DiagnosticsScreen(
                    viewModel = viewModel,
                    onBack = { viewModel.backFromDiagnostics() },
                    onOpenSetup = { setupSheet = true },
                )
            }
        }
    }

    if (setupSheet) {
        ServerSetupSheet(
            viewModel = viewModel,
            onDismiss = { setupSheet = false },
        )
    }
}
