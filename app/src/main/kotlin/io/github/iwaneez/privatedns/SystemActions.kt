package io.github.iwaneez.privatedns

import android.annotation.SuppressLint
import android.app.Activity
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri

/** Hand-offs to system screens and system dialogs. */
object SystemActions {
    // Settings scrolls to, and highlights, the preference with this key.
    private const val EXTRA_HIGHLIGHT = ":settings:fragment_args_key"

    fun adbCommand(context: Context): String =
        "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    fun copyAdbCommand(context: Context) {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("adb", adbCommand(context)))
    }

    /**
     * Opens the settings page the setup needs next, beside this app where the device supports
     * split screen: the pairing code is only valid while Settings stays on screen.
     */
    fun openSetupSettings(activity: Activity, developerOptions: Boolean) {
        val adjacent = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
        val intent = if (developerOptions) {
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(EXTRA_HIGHLIGHT, "toggle_adb_wireless")
        } else {
            Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).putExtra(EXTRA_HIGHLIGHT, "build_number")
        }
        try {
            activity.startActivity(intent.addFlags(adjacent))
        } catch (e: ActivityNotFoundException) {
            activity.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(adjacent))
        }
    }

    /** False if the launcher cannot pin widgets, in which case the user has to add it by hand. */
    fun requestAddWidget(context: Context): Boolean {
        val manager = context.getSystemService(AppWidgetManager::class.java)
        return manager.isRequestPinAppWidgetSupported &&
            manager.requestPinAppWidget(ComponentName(context, DnsWidgetProvider::class.java), null, null)
    }

    val canRequestAddTile: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun requestAddTile(context: Context, onAlreadyAdded: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        context.getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(context, DnsTileService::class.java),
            context.getString(R.string.tile_label),
            Icon.createWithResource(context, R.drawable.ic_shield_on),
            context.mainExecutor,
        ) { result ->
            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) onAlreadyAdded()
        }
    }

    /**
     * The VPN watcher has to stay alive in the background, which battery optimisation prevents.
     * False if the system offers no dialog for it and the user has to change it by hand.
     */
    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimizations(context: Context): Boolean {
        if (context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)) {
            return true
        }
        return try {
            context.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    "package:${context.packageName}".toUri(),
                ),
            )
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}
