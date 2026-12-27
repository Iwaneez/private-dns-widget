package io.github.iwaneez.privatedns

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

/** Handles taps on the home screen widget. */
class ToggleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = DnsController.toggle(context)
        DnsController.errorMessage(context, result)?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
        }
        VpnWatchService.sync(context)
    }
}
