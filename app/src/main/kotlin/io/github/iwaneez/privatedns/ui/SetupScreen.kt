package io.github.iwaneez.privatedns.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.iwaneez.privatedns.PairingService
import io.github.iwaneez.privatedns.R
import io.github.iwaneez.privatedns.SetupState
import io.github.iwaneez.privatedns.SetupStep
import io.github.iwaneez.privatedns.SystemActions
import io.github.iwaneez.privatedns.UiState
import io.github.iwaneez.privatedns.nextSetupStep
import io.github.iwaneez.privatedns.text
import io.github.iwaneez.privatedns.title

/** Shown until the app holds the permission it needs; never again afterwards. */
@Composable
fun SetupScreen(ui: UiState, setup: SetupState, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val step = nextSetupStep(
        developerOptions = ui.developerOptions,
        wirelessDebugging = ui.wirelessDebugging,
        onWifi = ui.onWifi,
        pairingDialogOpen = setup.stage != SetupState.Stage.WAITING,
    )
    var notificationsOff by rememberSaveable { mutableStateOf(false) }
    // The notification is both the guide and the place for the pairing code, so nothing starts without it.
    val start = {
        notificationsOff = !SystemActions.notificationsEnabled(context)
        if (!notificationsOff) {
            PairingService.start(context)
            SystemActions.openSetupSettings(context, step)
        }
    }
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start() }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .consumeWindowInsets(padding)
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_shield_on),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
            Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineMedium)
            if (setup.running) {
                SetupGuide(step = step, setup = setup)
            } else {
                SetupIntro(
                    ui = ui,
                    failure = setup.outcome?.takeIf {
                        it == SetupState.Outcome.GRANT_FAILED || it == SetupState.Outcome.TIMED_OUT
                    },
                    notificationsOff = notificationsOff,
                    onStart = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            start()
                        }
                    },
                )
            }
        }
    }
}

/** Before the setup starts: what it is, and what of it is still ahead on this phone. */
@Composable
private fun ColumnScope.SetupIntro(
    ui: UiState,
    failure: SetupState.Outcome?,
    notificationsOff: Boolean,
    onStart: () -> Unit,
) {
    val context = LocalContext.current
    var showComputer by rememberSaveable { mutableStateOf(false) }

    Text(
        stringResource(R.string.setup_text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        stringResource(
            when {
                !ui.developerOptions -> R.string.setup_remaining_all
                ui.wirelessDebugging == true -> R.string.setup_remaining_code
                else -> R.string.setup_remaining_wireless
            },
        ),
        style = MaterialTheme.typography.bodyLarge,
    )
    if (notificationsOff) {
        Notice(stringResource(R.string.setup_notifications_needed)) {
            TextButton(onClick = { SystemActions.openNotificationSettings(context) }) {
                Text(stringResource(R.string.setup_allow_notifications))
            }
        }
    } else if (failure != null) {
        Notice(stringResource(failure.text))
    }
    Spacer(Modifier.height(8.dp))
    Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.setup_start))
    }
    TextButton(onClick = { showComputer = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.setup_computer))
    }

    if (showComputer) ComputerDialog(onDismiss = { showComputer = false })
}

/**
 * While the setup runs: the one thing to do next, in the same words as the notification.
 * Things that are already in place are never mentioned.
 */
@Composable
private fun ColumnScope.SetupGuide(step: SetupStep, setup: SetupState) {
    val context = LocalContext.current
    val working = setup.stage == SetupState.Stage.WORKING

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (working) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.pairing_working), style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Text(
                    stringResource(R.string.setup_now),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(stringResource(step.title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(step.text), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    setup.problem?.takeIf { !working }?.let { Notice(stringResource(it.text)) }
    if (!working) {
        FilledTonalButton(
            onClick = { SystemActions.openSetupSettings(context, step) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.setup_open_settings))
        }
    }
    Text(
        stringResource(R.string.setup_follow_notification),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = { PairingService.cancel(context) }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(android.R.string.cancel))
    }
}

/** Something that went wrong, with an optional way out of it. */
@Composable
private fun Notice(text: String, action: (@Composable () -> Unit)? = null) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = if (action == null) 16.dp else 4.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            action?.invoke()
        }
    }
}

@Composable
private fun ComputerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.setup_computer)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.setup_computer_text))
                SelectionContainer {
                    Text(
                        SystemActions.adbCommand(context),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        },
        confirmButton = {
            // The system confirms the copy with its own clipboard preview.
            TextButton(onClick = { SystemActions.copyAdbCommand(context) }) {
                Text(stringResource(R.string.copy_command))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}
