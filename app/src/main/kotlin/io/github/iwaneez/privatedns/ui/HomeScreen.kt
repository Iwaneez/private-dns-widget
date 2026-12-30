package io.github.iwaneez.privatedns.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.iwaneez.privatedns.BuildConfig
import io.github.iwaneez.privatedns.DnsController
import io.github.iwaneez.privatedns.MainViewModel
import io.github.iwaneez.privatedns.PrivateDns
import io.github.iwaneez.privatedns.R
import io.github.iwaneez.privatedns.StateColors
import io.github.iwaneez.privatedns.SystemActions
import io.github.iwaneez.privatedns.UiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(ui: UiState, viewModel: MainViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val say: (Int) -> Unit = { message -> scope.launch { snackbar.showSnackbar(resources.getString(message)) } }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }, scrollBehavior = scrollBehavior) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            StatusCard(
                ui = ui,
                onToggle = {
                    val result = viewModel.toggle()
                    DnsController.errorMessage(context, result)?.let { scope.launch { snackbar.showSnackbar(it) } }
                },
            )

            SectionHeader(stringResource(R.string.hostname_section))
            HostnameField(
                saved = ui.hostname.orEmpty(),
                onSave = { value -> viewModel.saveHostname(value).also { if (it) say(R.string.hostname_saved) } },
            )

            SectionHeader(stringResource(R.string.auto_label))
            ListItem(
                supportingContent = { Text(stringResource(R.string.auto_description)) },
                trailingContent = { Switch(checked = ui.autoVpn, onCheckedChange = null) },
                modifier = Modifier.toggleable(
                    value = ui.autoVpn,
                    role = Role.Switch,
                    onValueChange = { enabled ->
                        viewModel.setAutoVpn(enabled)
                        if (enabled && !SystemActions.requestIgnoreBatteryOptimizations(context)) {
                            say(R.string.battery_hint)
                        }
                    },
                ),
            ) {
                Text(stringResource(R.string.auto_switch))
            }

            SectionHeader(stringResource(R.string.colors_label))
            ColorChoice(dynamic = ui.dynamicColors, onChange = viewModel::setDynamicColors)

            SectionHeader(stringResource(R.string.shortcuts_label))
            ShortcutItem(stringResource(R.string.add_widget)) {
                if (!SystemActions.requestAddWidget(context)) say(R.string.add_widget_manual)
            }
            if (SystemActions.canRequestAddTile) {
                ShortcutItem(stringResource(R.string.add_tile)) {
                    SystemActions.requestAddTile(context) { say(R.string.tile_already_added) }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(top = 16.dp))
            Text(
                stringResource(R.string.version, BuildConfig.VERSION_NAME),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The current mode; the whole card is the switch between the custom DNS and Automatic. */
@Composable
private fun StatusCard(ui: UiState, onToggle: () -> Unit) {
    val custom = ui.mode == PrivateDns.Mode.HOSTNAME
    val colors = MaterialTheme.colorScheme
    // "On" is painted exactly as on the widget, in whichever colours the user picked.
    val on = StateColors.of(dynamic = ui.dynamicColors, on = true)
    val onBackground = colorResource(on.background)
    val onContent = colorResource(on.text)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (custom) onBackground else colors.surfaceContainerHighest,
            contentColor = if (custom) onContent else colors.onSurface,
        ),
    ) {
        Row(
            modifier = Modifier
                .toggleable(value = custom, role = Role.Switch, onValueChange = { onToggle() })
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                painter = painterResource(if (custom) R.drawable.ic_shield_on else R.drawable.ic_shield_off),
                contentDescription = null,
                modifier = Modifier.size(40.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(
                        when (ui.mode) {
                            PrivateDns.Mode.HOSTNAME -> R.string.status_custom
                            PrivateDns.Mode.AUTOMATIC -> R.string.status_automatic
                            PrivateDns.Mode.OFF -> R.string.status_off
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    if (custom) ui.systemHostname.orEmpty() else stringResource(R.string.status_custom_inactive),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Switch(
                checked = custom,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = onBackground,
                    checkedTrackColor = onContent,
                    checkedBorderColor = onContent,
                ),
            )
        }
    }
}

@Composable
private fun HostnameField(saved: String, onSave: (String) -> Boolean) {
    val focus = LocalFocusManager.current
    var text by rememberSaveable(saved) { mutableStateOf(saved) }
    var invalid by rememberSaveable(saved) { mutableStateOf(false) }
    val changed = text.trim() != saved
    val save = {
        if (onSave(text)) focus.clearFocus() else invalid = true
    }

    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            invalid = false
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        label = { Text(stringResource(R.string.hostname_label)) },
        supportingText = {
            Text(stringResource(if (invalid) R.string.error_invalid_hostname else R.string.hostname_help))
        },
        isError = invalid,
        trailingIcon = if (changed) {
            { TextButton(onClick = save) { Text(stringResource(R.string.save)) } }
        } else {
            null
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { if (changed) save() else focus.clearFocus() }),
    )
}

/** One choice for the whole app and the widget: the app's own colours or the phone's palette. */
@Composable
private fun ColorChoice(dynamic: Boolean, onChange: (Boolean) -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = !dynamic,
                onClick = { onChange(false) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            ) {
                Text(stringResource(R.string.colors_default))
            }
            SegmentedButton(
                selected = dynamic,
                onClick = { onChange(true) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            ) {
                Text(stringResource(R.string.colors_dynamic))
            }
        }
        Text(
            stringResource(R.string.colors_help),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ShortcutItem(title: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(Icons.Filled.Add, contentDescription = null) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    ) {
        Text(title)
    }
}
