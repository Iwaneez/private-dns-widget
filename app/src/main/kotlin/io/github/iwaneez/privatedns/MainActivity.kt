package io.github.iwaneez.privatedns

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var statusCard: View
    private lateinit var statusIcon: ImageView
    private lateinit var statusTitle: TextView
    private lateinit var statusSubtitle: TextView
    private lateinit var toggleButton: Button
    private lateinit var setupCard: View
    private lateinit var pairingPanel: View
    private lateinit var pairingStatus: TextView
    private lateinit var pairingCodeRow: View
    private lateinit var pairingCodeInput: EditText
    private lateinit var hostnameInput: EditText
    private lateinit var autoSwitch: Switch

    private val adbCommand: String
        get() = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"

    private val handler = Handler(Looper.getMainLooper())

    // Granting the permission over ADB sends no event, so poll for it while the setup card is showing.
    private val permissionPoll = object : Runnable {
        override fun run() {
            if (PrivateDns.canWrite(this@MainActivity)) {
                VpnWatchService.sync(this@MainActivity)
                DnsController.notifyChanged(this@MainActivity)
                render()
            } else {
                handler.postDelayed(this, PERMISSION_POLL_MS)
            }
        }
    }

    private val settingObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            render()
            DnsController.notifyChanged(this@MainActivity)
        }
    }

    private val autoSwitchListener = CompoundButton.OnCheckedChangeListener { _, checked ->
        onAutoSwitchChanged(checked)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Apps targeting Android 15+ draw edge to edge; keep content clear of bars and keyboard.
        findViewById<View>(R.id.scroll).setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsets.CONSUMED
        }

        statusCard = findViewById(R.id.status_card)
        statusIcon = findViewById(R.id.status_icon)
        statusTitle = findViewById(R.id.status_title)
        statusSubtitle = findViewById(R.id.status_subtitle)
        toggleButton = findViewById(R.id.toggle_button)
        setupCard = findViewById(R.id.setup_card)
        pairingPanel = findViewById(R.id.pairing_panel)
        pairingStatus = findViewById(R.id.pairing_status)
        pairingCodeRow = findViewById(R.id.pairing_code_row)
        pairingCodeInput = findViewById(R.id.pairing_code_input)
        hostnameInput = findViewById(R.id.hostname_input)
        autoSwitch = findViewById(R.id.auto_switch)

        findViewById<TextView>(R.id.adb_command).text = adbCommand
        findViewById<Button>(R.id.copy_command).setOnClickListener { copyAdbCommand() }
        findViewById<Button>(R.id.start_pairing).setOnClickListener { onStartPairing() }
        findViewById<Button>(R.id.pairing_code_submit).setOnClickListener { onSubmitPairingCode() }
        toggleButton.setOnClickListener { onToggle() }
        findViewById<Button>(R.id.save_hostname).setOnClickListener { onSaveHostname() }
        findViewById<Button>(R.id.add_widget).setOnClickListener { onAddWidget() }
        findViewById<Button>(R.id.add_tile).apply {
            visibility = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) View.VISIBLE else View.GONE
            setOnClickListener { onAddTile() }
        }

        hostnameInput.setText(DnsController.hostname(this).orEmpty())
    }

    override fun onResume() {
        super.onResume()
        // Remember the hostname already configured in system settings so it survives later changes there.
        if (Prefs.hostname(this) == null) {
            PrivateDns.systemHostname(this)?.let {
                Prefs.setHostname(this, it)
                if (hostnameInput.text.isEmpty()) hostnameInput.setText(it)
            }
        }
        contentResolver.registerContentObserver(PrivateDns.modeUri, false, settingObserver)
        contentResolver.registerContentObserver(PrivateDns.specifierUri, false, settingObserver)
        VpnWatchService.sync(this)
        DnsController.notifyChanged(this)
        PairingService.listener = { renderPairing() }
        render()
        if (!PrivateDns.canWrite(this)) handler.postDelayed(permissionPoll, PERMISSION_POLL_MS)
    }

    override fun onPause() {
        PairingService.listener = null
        handler.removeCallbacks(permissionPoll)
        contentResolver.unregisterContentObserver(settingObserver)
        super.onPause()
    }

    private fun render() {
        val canWrite = PrivateDns.canWrite(this)
        val mode = PrivateDns.mode(this)
        val custom = mode == PrivateDns.Mode.HOSTNAME

        setupCard.visibility = if (canWrite) View.GONE else View.VISIBLE
        renderPairing()

        statusCard.setBackgroundResource(if (custom) R.drawable.card_on else R.drawable.card)
        statusIcon.setImageResource(if (custom) R.drawable.ic_shield_on else R.drawable.ic_shield_off)
        val titleColor = getColor(if (custom) R.color.widget_on_text else R.color.widget_off_text)
        val subColor = getColor(if (custom) R.color.widget_on_subtext else R.color.widget_off_subtext)
        statusIcon.setColorFilter(titleColor)
        statusTitle.setTextColor(titleColor)
        statusSubtitle.setTextColor(subColor)

        statusTitle.setText(
            when (mode) {
                PrivateDns.Mode.HOSTNAME -> R.string.status_custom
                PrivateDns.Mode.AUTOMATIC -> R.string.status_automatic
                PrivateDns.Mode.OFF -> R.string.status_off
            },
        )
        statusSubtitle.text = if (custom) {
            PrivateDns.systemHostname(this).orEmpty()
        } else {
            getString(R.string.status_custom_inactive)
        }

        toggleButton.setText(if (custom) R.string.action_to_automatic else R.string.action_to_custom)
        toggleButton.isEnabled = canWrite
        toggleButton.alpha = if (canWrite) 1f else 0.5f

        autoSwitch.setOnCheckedChangeListener(null)
        autoSwitch.isChecked = Prefs.autoVpn(this) && canWrite
        autoSwitch.setOnCheckedChangeListener(autoSwitchListener)
    }

    private fun onToggle() {
        val result = DnsController.toggle(this)
        DnsController.errorMessage(this, result)?.let { toast(it) }
        render()
    }

    private fun onSaveHostname() {
        val hostname = hostnameInput.text.toString().trim()
        if (!PrivateDns.isValidHostname(hostname)) {
            hostnameInput.error = getString(R.string.error_invalid_hostname)
            return
        }
        hostnameInput.error = null
        hostnameInput.setText(hostname)
        Prefs.setHostname(this, hostname)
        // If the custom DNS is active right now, apply the new hostname immediately.
        if (PrivateDns.mode(this) == PrivateDns.Mode.HOSTNAME && PrivateDns.canWrite(this)) {
            DnsController.enableCustom(this)
        }
        toast(getString(R.string.hostname_saved))
        render()
    }

    private fun onAutoSwitchChanged(checked: Boolean) {
        if (checked && !PrivateDns.canWrite(this)) {
            toast(getString(R.string.error_no_permission))
            render()
            return
        }
        Prefs.setAutoVpn(this, checked)
        VpnWatchService.sync(this)
        if (checked) askToIgnoreBatteryOptimizations()
    }

    /** The watcher has to stay alive in the background, which aggressive battery saving prevents. */
    @SuppressLint("BatteryLife")
    private fun askToIgnoreBatteryOptimizations() {
        if (getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) return
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName"),
                ),
            )
        } catch (e: ActivityNotFoundException) {
            toast(getString(R.string.battery_hint))
        }
    }

    /** Mirrors the setup notification, so that coming back to the app mid-setup is not a dead end. */
    private fun renderPairing() {
        val phase = PairingService.phase
        val text = when (phase) {
            null -> PairingService.resultMessage
            PairingService.Phase.SEARCHING -> getString(R.string.pairing_app_searching)
            // Anything other than the plain "enter the code" prompt is an error worth repeating here.
            PairingService.Phase.CODE_NEEDED -> PairingService.statusText
                ?.takeIf { it != getString(R.string.pairing_enter_code) }
                ?: getString(R.string.pairing_app_code)
            PairingService.Phase.DIALOG_CLOSED -> getString(R.string.pairing_dialog_closed)
            PairingService.Phase.WORKING -> PairingService.statusText
        }
        pairingPanel.visibility = if (text == null) View.GONE else View.VISIBLE
        pairingStatus.text = text
        val codeNeeded = phase == PairingService.Phase.CODE_NEEDED
        if (!codeNeeded) pairingCodeInput.text.clear()
        pairingCodeRow.visibility = if (codeNeeded) View.VISIBLE else View.GONE
    }

    private fun onSubmitPairingCode() {
        val code = pairingCodeInput.text.toString().trim()
        if (!code.matches(Regex("""\d{6}"""))) {
            pairingCodeInput.error = getString(R.string.pairing_bad_code)
            return
        }
        pairingCodeInput.error = null
        PairingService.submitCode(this, code)
    }

    /** Setup without a computer: the pairing service does the work, the user finds the code in Settings. */
    private fun onStartPairing() {
        // The pairing code is typed into a notification, so notifications have to be allowed first.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            return
        }
        PairingService.start(this)
        openDeveloperOptions()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATIONS) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            onStartPairing()
        } else {
            toast(getString(R.string.pairing_needs_notifications))
        }
    }

    private fun openDeveloperOptions() {
        val enabled = Settings.Global.getInt(
            contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0,
        ) != 0
        val action = if (enabled) {
            Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
        } else {
            Settings.ACTION_DEVICE_INFO_SETTINGS
        }
        val intent = Intent(action)
        // In split screen keep this app visible and put Settings into the other half.
        if (isInMultiWindowMode) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        }
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
        toast(getString(if (enabled) R.string.pairing_hint_wireless else R.string.pairing_hint_developer))
    }

    private fun copyAdbCommand() {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("adb", adbCommand))
        // Android 13+ shows its own "copied" confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toast(getString(R.string.copied))
    }

    private fun onAddWidget() {
        val manager = getSystemService(AppWidgetManager::class.java)
        val requested = manager.isRequestPinAppWidgetSupported &&
            manager.requestPinAppWidget(ComponentName(this, DnsWidgetProvider::class.java), null, null)
        if (!requested) toast(getString(R.string.add_widget_manual))
    }

    private fun onAddTile() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, DnsTileService::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_shield_on),
            mainExecutor,
        ) { result ->
            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                toast(getString(R.string.tile_already_added))
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val PERMISSION_POLL_MS = 1000L
        const val REQUEST_NOTIFICATIONS = 1
    }
}
