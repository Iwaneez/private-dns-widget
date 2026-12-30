package io.github.iwaneez.privatedns

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

object Prefs {
    private const val KEY_HOSTNAME = "hostname"
    private const val KEY_AUTO_VPN = "auto_vpn"
    private const val KEY_DYNAMIC_COLORS = "dynamic_colors"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun hostname(context: Context): String? =
        prefs(context).getString(KEY_HOSTNAME, null)?.takeIf { it.isNotEmpty() }

    fun setHostname(context: Context, hostname: String) {
        prefs(context).edit { putString(KEY_HOSTNAME, hostname) }
    }

    fun autoVpn(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_VPN, false)

    fun setAutoVpn(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_AUTO_VPN, enabled) }
    }

    /** False for the app's own green, true for the phone's colour palette (Material You). */
    fun dynamicColors(context: Context): Boolean = prefs(context).getBoolean(KEY_DYNAMIC_COLORS, false)

    fun setDynamicColors(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_DYNAMIC_COLORS, enabled) }
    }
}
