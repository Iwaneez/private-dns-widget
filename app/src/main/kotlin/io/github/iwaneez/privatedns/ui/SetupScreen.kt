package io.github.iwaneez.privatedns.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.iwaneez.privatedns.PairingService
import io.github.iwaneez.privatedns.R
import io.github.iwaneez.privatedns.SetupState
import io.github.iwaneez.privatedns.SetupStep
import io.github.iwaneez.privatedns.SystemActions
import io.github.iwaneez.privatedns.UiState
import io.github.iwaneez.privatedns.currentSetupStep

/** Shown until the app holds the permission it needs; never again afterwards. */
@Composable
fun SetupScreen(ui: UiState, setup: SetupState, multiWindow: Boolean, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val start = {
        PairingService.start(context)
        (context as? Activity)?.let { SystemActions.openSetupSettings(it, ui.developerOptions) }
        Unit
    }
    // Notifications are the fallback place for the code; the setup works without them too.
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start() }

    if (setup.running) {
        SetupProgress(ui = ui, setup = setup, multiWindow = multiWindow, snackbar = snackbar)
    } else {
        SetupIntro(
            failure = setup.outcome?.takeIf {
                it == SetupState.Outcome.GRANT_FAILED || it == SetupState.Outcome.TIMED_OUT
            },
            snackbar = snackbar,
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

@Composable
private fun SetupIntro(failure: SetupState.Outcome?, snackbar: SnackbarHostState, onStart: () -> Unit) {
    var showComputer by rememberSaveable { mutableStateOf(false) }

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
            Text(
                stringResource(R.string.setup_text),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (failure != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        stringResource(PairingService.outcomeMessage(failure)),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.setup_start))
            }
            TextButton(onClick = { showComputer = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.setup_computer))
            }
        }
    }

    if (showComputer) ComputerDialog(onDismiss = { showComputer = false })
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetupProgress(ui: UiState, setup: SetupState, multiWindow: Boolean, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val step = currentSetupStep(
        developerOptions = ui.developerOptions,
        wirelessDebugging = ui.wirelessDebugging,
        pairingDialogOpen = setup.stage != SetupState.Stage.WAITING,
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.setup_title)) },
                actions = {
                    TextButton(onClick = { PairingService.cancel(context) }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            StepRow(
                number = 1,
                title = stringResource(R.string.step_developer),
                text = stringResource(R.string.step_developer_text),
                step = SetupStep.DEVELOPER_OPTIONS,
                current = step,
            )
            StepRow(
                number = 2,
                title = stringResource(R.string.step_wireless),
                text = stringResource(if (ui.onWifi) R.string.step_wireless_text else R.string.step_wireless_no_wifi),
                step = SetupStep.WIRELESS_DEBUGGING,
                current = step,
            )
            StepRow(
                number = 3,
                title = stringResource(R.string.step_code),
                text = stringResource(
                    if (setup.stage == SetupState.Stage.WAITING) R.string.step_code_text else R.string.step_code_enter,
                ),
                step = SetupStep.PAIRING_CODE,
                current = step,
            )

            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (setup.stage != SetupState.Stage.WAITING) {
                    CodeEntry(setup = setup)
                } else {
                    problemText(setup.problem)?.let {
                        Text(
                            stringResource(it),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            (context as? Activity)?.let { SystemActions.openSetupSettings(it, ui.developerOptions) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                if (ui.developerOptions) R.string.setup_open_developer else R.string.setup_open_about,
                            ),
                        )
                    }
                }
                if (!multiWindow) {
                    Text(
                        stringResource(R.string.setup_notification_alternative),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepRow(number: Int, title: String, text: String, step: SetupStep, current: SetupStep) {
    val done = step.ordinal < current.ordinal
    val active = step == current
    ListItem(
        supportingContent = if (active) ({ Text(text) }) else null,
        leadingContent = {
            when {
                done -> Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.step_done),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                else -> StepNumber(number = number, active = active)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) {
        Text(
            title,
            color = if (done || active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StepNumber(number: Int, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(24.dp)
            .then(
                if (active) Modifier.background(colors.primary, CircleShape)
                else Modifier.border(1.dp, colors.outline, CircleShape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            number.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = if (active) colors.onPrimary else colors.onSurfaceVariant,
        )
    }
}

/** The field for the six digits; they are sent as soon as all of them are in. */
@Composable
private fun CodeEntry(setup: SetupState) {
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    val working = setup.stage == SetupState.Stage.WORKING
    val problem = problemText(setup.problem)

    // A rejected code is of no further use.
    LaunchedEffect(setup.problem, working) {
        if (setup.problem != null && !working) code = ""
    }

    OutlinedTextField(
        value = code,
        onValueChange = { typed ->
            val digits = typed.filter(Char::isDigit).take(CODE_LENGTH)
            val complete = digits.length == CODE_LENGTH && code.length < CODE_LENGTH
            code = digits
            if (complete) PairingService.submitCode(context, digits)
        },
        modifier = Modifier.fillMaxWidth(),
        enabled = setup.stage == SetupState.Stage.CODE,
        label = { Text(stringResource(R.string.pairing_code_hint)) },
        supportingText = problem?.let { { Text(stringResource(it)) } },
        isError = problem != null,
        trailingIcon = if (working) {
            { CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp) }
        } else {
            null
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.headlineSmall,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
}

private fun problemText(problem: SetupState.Problem?): Int? = when (problem) {
    SetupState.Problem.NOT_A_CODE -> R.string.pairing_bad_code
    SetupState.Problem.PAIRING_FAILED -> R.string.pairing_failed
    SetupState.Problem.DIALOG_CLOSED -> R.string.setup_problem_closed
    null -> null
}

private const val CODE_LENGTH = 6
