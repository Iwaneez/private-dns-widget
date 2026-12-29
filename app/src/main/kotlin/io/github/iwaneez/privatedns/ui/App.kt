package io.github.iwaneez.privatedns.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.iwaneez.privatedns.MainViewModel
import io.github.iwaneez.privatedns.PairingService
import io.github.iwaneez.privatedns.Setup
import io.github.iwaneez.privatedns.SetupState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Material You: the colours follow the wallpaper, as in the system's own apps. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context),
        content = content,
    )
}

@Composable
fun App(viewModel: MainViewModel, multiWindow: Boolean) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val setup by viewModel.setup.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // The permission is granted from outside (over ADB) without any event, so look for it.
    LaunchedEffect(ui.canWrite) {
        if (ui.canWrite) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(PERMISSION_POLL_MS)
                viewModel.refresh()
            }
        }
    }

    // A finished setup is confirmed once, on whichever screen is showing by then.
    // The message outlives this effect: clearing the outcome restarts it, which would cancel the snackbar.
    val scope = rememberCoroutineScope()
    LaunchedEffect(setup.outcome) {
        val outcome = setup.outcome ?: return@LaunchedEffect
        if (outcome == SetupState.Outcome.DONE || outcome == SetupState.Outcome.DONE_WIRELESS_OFF) {
            viewModel.refresh()
            Setup.clearOutcome()
            scope.launch { snackbar.showSnackbar(resources.getString(PairingService.outcomeMessage(outcome))) }
        }
    }

    if (ui.canWrite) {
        HomeScreen(ui = ui, viewModel = viewModel, snackbar = snackbar)
    } else {
        SetupScreen(ui = ui, setup = setup, multiWindow = multiWindow, snackbar = snackbar)
    }
}

private const val PERMISSION_POLL_MS = 1000L
