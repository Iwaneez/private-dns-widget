package io.github.iwaneez.privatedns

import android.app.Application
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Everything the screens show that comes from the system or from saved preferences. */
data class UiState(
    val canWrite: Boolean,
    val mode: PrivateDns.Mode,
    /** The hostname in system settings, in use only while [mode] is HOSTNAME. */
    val systemHostname: String?,
    /** The hostname this app switches to. */
    val hostname: String?,
    val autoVpn: Boolean,
    /** The phone's colour palette instead of the app's own colours, in the app and on the widget. */
    val dynamicColors: Boolean,
    val developerOptions: Boolean,
    val wirelessDebugging: Boolean?,
    val onWifi: Boolean,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app get() = getApplication<Application>()
    private val handler = Handler(Looper.getMainLooper())

    private val mutableUi = MutableStateFlow(read())
    val ui: StateFlow<UiState> = mutableUi.asStateFlow()
    val setup: StateFlow<SetupState> = Setup.state

    private val settingObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshLater()
        override fun onLost(network: Network) = refreshLater()
    }

    init {
        val resolver = app.contentResolver
        listOf(
            PrivateDns.modeUri,
            PrivateDns.specifierUri,
            DeviceState.developerOptionsUri,
            DeviceState.wirelessDebuggingUri,
        ).forEach { resolver.registerContentObserver(it, false, settingObserver) }
        app.getSystemService(ConnectivityManager::class.java)
            .registerNetworkCallback(DeviceState.wifiRequest, networkCallback)
    }

    override fun onCleared() {
        app.contentResolver.unregisterContentObserver(settingObserver)
        app.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkCallback)
        handler.removeCallbacksAndMessages(null)
    }

    /** Re-reads the system state; also keeps the widget and the VPN watcher in step with it. */
    fun refresh(force: Boolean = false) {
        // Remember the hostname already configured in system settings so it survives later changes there.
        if (Prefs.hostname(app) == null) {
            PrivateDns.systemHostname(app)?.let { Prefs.setHostname(app, it) }
        }
        val before = mutableUi.value
        val now = read()
        mutableUi.value = now
        if (force || now.canWrite != before.canWrite || now.mode != before.mode || now.hostname != before.hostname) {
            VpnWatchService.sync(app)
            DnsController.notifyChanged(app)
        }
    }

    // Wi-Fi callbacks arrive on a binder thread.
    private fun refreshLater() {
        handler.post { refresh() }
    }

    fun toggle(): DnsController.Result = DnsController.toggle(app).also { refresh() }

    /** Saves [value] as the custom hostname; false if it is not a valid hostname. */
    fun saveHostname(value: String): Boolean {
        val hostname = value.trim()
        if (!PrivateDns.isValidHostname(hostname)) return false
        Prefs.setHostname(app, hostname)
        // If the custom DNS is active right now, apply the new hostname immediately.
        if (PrivateDns.mode(app) == PrivateDns.Mode.HOSTNAME && PrivateDns.canWrite(app)) {
            DnsController.enableCustom(app)
        }
        refresh()
        return true
    }

    fun setAutoVpn(enabled: Boolean) {
        Prefs.setAutoVpn(app, enabled)
        VpnWatchService.sync(app)
        refresh()
    }

    fun setDynamicColors(enabled: Boolean) {
        Prefs.setDynamicColors(app, enabled)
        DnsController.notifyChanged(app)
        refresh()
    }

    private fun read() = UiState(
        canWrite = PrivateDns.canWrite(app),
        mode = PrivateDns.mode(app),
        systemHostname = PrivateDns.systemHostname(app),
        hostname = DnsController.hostname(app),
        autoVpn = Prefs.autoVpn(app),
        dynamicColors = Prefs.dynamicColors(app),
        developerOptions = DeviceState.developerOptions(app),
        wirelessDebugging = DeviceState.wirelessDebugging(app),
        onWifi = DeviceState.onWifi(app),
    )
}
