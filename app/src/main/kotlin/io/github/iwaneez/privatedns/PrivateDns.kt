package io.github.iwaneez.privatedns

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings

/** Reads and writes the system-wide Private DNS setting (Settings > Connections > Private DNS). */
object PrivateDns {
    // Hidden Settings.Global keys; stable since Android 9.
    private const val KEY_MODE = "private_dns_mode"
    private const val KEY_SPECIFIER = "private_dns_specifier"

    private const val VALUE_OFF = "off"
    private const val VALUE_AUTOMATIC = "opportunistic"
    private const val VALUE_HOSTNAME = "hostname"

    enum class Mode { OFF, AUTOMATIC, HOSTNAME }

    val modeUri: Uri get() = Settings.Global.getUriFor(KEY_MODE)
    val specifierUri: Uri get() = Settings.Global.getUriFor(KEY_SPECIFIER)

    fun mode(context: Context): Mode = when (read(context, KEY_MODE)) {
        VALUE_HOSTNAME -> Mode.HOSTNAME
        VALUE_OFF -> Mode.OFF
        // Unset means the platform default, which is Automatic.
        else -> Mode.AUTOMATIC
    }

    /** The hostname stored in system settings; the system keeps it even while the mode is Automatic. */
    fun systemHostname(context: Context): String? =
        read(context, KEY_SPECIFIER)?.trim()?.takeIf { it.isNotEmpty() }

    fun canWrite(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    fun setAutomatic(context: Context): Boolean = write(context, KEY_MODE to VALUE_AUTOMATIC)

    fun setHostname(context: Context, hostname: String): Boolean =
        write(context, KEY_SPECIFIER to hostname, KEY_MODE to VALUE_HOSTNAME)

    fun isValidHostname(value: String): Boolean = HOSTNAME_REGEX.matches(value)

    private val HOSTNAME_REGEX =
        Regex("^(?=.{1,253}$)([A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+[A-Za-z][A-Za-z0-9-]{0,61}[A-Za-z0-9]$")

    private fun read(context: Context, key: String): String? = try {
        Settings.Global.getString(context.contentResolver, key)
    } catch (e: SecurityException) {
        null
    }

    private fun write(context: Context, vararg values: Pair<String, String>): Boolean = try {
        values.all { (key, value) -> Settings.Global.putString(context.contentResolver, key, value) }
    } catch (e: SecurityException) {
        false
    }
}
