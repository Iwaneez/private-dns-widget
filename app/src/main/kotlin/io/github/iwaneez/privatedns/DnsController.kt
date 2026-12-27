package io.github.iwaneez.privatedns

import android.content.Context

/** Switching logic shared by the app screen, the widget, the Quick Settings tile and the VPN watcher. */
object DnsController {
    enum class Result { CUSTOM_ON, AUTOMATIC_ON, NO_PERMISSION, NO_HOSTNAME, FAILED }

    /** The custom hostname to switch to: the one saved in the app, else the one already in system settings. */
    fun hostname(context: Context): String? =
        Prefs.hostname(context) ?: PrivateDns.systemHostname(context)

    fun toggle(context: Context): Result =
        if (PrivateDns.mode(context) == PrivateDns.Mode.HOSTNAME) enableAutomatic(context)
        else enableCustom(context)

    fun enableCustom(context: Context): Result {
        if (!PrivateDns.canWrite(context)) return Result.NO_PERMISSION
        val hostname = hostname(context) ?: return Result.NO_HOSTNAME
        val result = if (PrivateDns.setHostname(context, hostname)) Result.CUSTOM_ON else Result.FAILED
        notifyChanged(context)
        return result
    }

    fun enableAutomatic(context: Context): Result {
        if (!PrivateDns.canWrite(context)) return Result.NO_PERMISSION
        val result = if (PrivateDns.setAutomatic(context)) Result.AUTOMATIC_ON else Result.FAILED
        notifyChanged(context)
        return result
    }

    fun notifyChanged(context: Context) {
        DnsWidgetProvider.updateAll(context)
    }

    /** A message worth showing for [result], or null when the switch simply worked. */
    fun errorMessage(context: Context, result: Result): String? = when (result) {
        Result.CUSTOM_ON, Result.AUTOMATIC_ON -> null
        Result.NO_PERMISSION -> context.getString(R.string.error_no_permission)
        Result.NO_HOSTNAME -> context.getString(R.string.error_no_hostname)
        Result.FAILED -> context.getString(R.string.error_failed)
    }
}
