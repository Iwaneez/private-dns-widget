package io.github.iwaneez.privatedns

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings

/** The system settings the one-time setup depends on. */
object DeviceState {
    // Hidden Settings.Global key behind Developer options > Wireless debugging.
    private const val KEY_WIRELESS_DEBUGGING = "adb_wifi_enabled"

    val developerOptionsUri: Uri get() = Settings.Global.getUriFor(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
    val wirelessDebuggingUri: Uri get() = Settings.Global.getUriFor(KEY_WIRELESS_DEBUGGING)

    fun developerOptions(context: Context): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0

    /** Null when the system does not let this app read the setting. */
    fun wirelessDebugging(context: Context): Boolean? = try {
        Settings.Global.getInt(context.contentResolver, KEY_WIRELESS_DEBUGGING, 0) != 0
    } catch (e: SecurityException) {
        null
    }

    /** Needs WRITE_SECURE_SETTINGS, so it only works once the setup has succeeded. */
    fun turnOffWirelessDebugging(context: Context): Boolean = try {
        Settings.Global.putInt(context.contentResolver, KEY_WIRELESS_DEBUGGING, 0)
    } catch (e: SecurityException) {
        false
    }

    /** Wireless debugging can only be switched on while the phone is on Wi-Fi. */
    fun onWifi(context: Context): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
