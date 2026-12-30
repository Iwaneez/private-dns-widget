package io.github.iwaneez.privatedns

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/** Quick Settings tile: lit while the custom DNS hostname is active, tap to switch. */
class DnsTileService : TileService() {

    override fun onStartListening() {
        refresh()
    }

    override fun onClick() {
        if (!PrivateDns.canWrite(this)) {
            openApp()
            return
        }
        val result = DnsController.toggle(this)
        DnsController.errorMessage(this, result)?.let {
            Toast.makeText(this, it, Toast.LENGTH_LONG).show()
        }
        refresh()
        VpnWatchService.sync(this)
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val mode = PrivateDns.mode(this)
        val custom = mode == PrivateDns.Mode.HOSTNAME
        tile.state = if (custom) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.subtitle = when {
            custom -> PrivateDns.systemHostname(this) ?: getString(R.string.mode_custom)
            mode == PrivateDns.Mode.OFF -> getString(R.string.mode_off)
            else -> getString(R.string.mode_automatic)
        }
        tile.icon = Icon.createWithResource(
            this, if (custom) R.drawable.ic_shield_on else R.drawable.ic_shield_off,
        )
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
