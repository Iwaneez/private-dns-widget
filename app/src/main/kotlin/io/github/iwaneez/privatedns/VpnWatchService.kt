package io.github.iwaneez.privatedns

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log

/**
 * Keeps Private DNS out of the way of VPNs: switches to Automatic as soon as any VPN network
 * comes up and back to the custom hostname once the last one is gone.
 */
class VpnWatchService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val vpnNetworks = HashSet<Network>()

    private val restoreCustomDns = Runnable {
        if (vpnNetworks.isEmpty() && Prefs.autoVpn(this) &&
            PrivateDns.mode(this) != PrivateDns.Mode.HOSTNAME
        ) {
            Log.i(TAG, "VPN gone, restoring custom DNS: ${DnsController.enableCustom(this)}")
        }
    }

    // Callbacks are delivered on the main thread (see registerNetworkCallback below).
    private val vpnCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handler.removeCallbacks(restoreCustomDns)
            vpnNetworks.add(network)
            if (Prefs.autoVpn(this@VpnWatchService) &&
                PrivateDns.mode(this@VpnWatchService) == PrivateDns.Mode.HOSTNAME
            ) {
                val result = DnsController.enableAutomatic(this@VpnWatchService)
                Log.i(TAG, "VPN up, switching to Automatic: $result")
            }
        }

        override fun onLost(network: Network) {
            vpnNetworks.remove(network)
            if (vpnNetworks.isEmpty()) {
                // VPN apps often drop and re-create the tunnel when the underlying network
                // changes; wait a moment so the setting does not flap.
                handler.removeCallbacks(restoreCustomDns)
                handler.postDelayed(restoreCustomDns, RESTORE_DELAY_MS)
            }
        }
    }

    // Keeps widgets in sync when the setting is changed elsewhere (e.g. in system Settings).
    private val settingObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            DnsController.notifyChanged(this@VpnWatchService)
        }
    }

    override fun onCreate() {
        super.onCreate()
        enterForeground()

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            // Requests exclude VPNs unless this default capability is removed.
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        getSystemService(ConnectivityManager::class.java)
            .registerNetworkCallback(request, vpnCallback, handler)

        contentResolver.registerContentObserver(PrivateDns.modeUri, false, settingObserver)
        contentResolver.registerContentObserver(PrivateDns.specifierUri, false, settingObserver)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        enterForeground()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(restoreCustomDns)
        contentResolver.unregisterContentObserver(settingObserver)
        try {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(vpnCallback)
        } catch (e: IllegalArgumentException) {
            // Was never registered.
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun enterForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, getString(R.string.channel_auto_name), NotificationManager.IMPORTANCE_MIN,
            ).apply { setShowBadge(false) },
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_on)
            .setContentTitle(getString(R.string.notification_auto_title))
            .setContentText(getString(R.string.notification_auto_text))
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: RuntimeException) {
            // The system can refuse foreground promotion when it restarts the service from the
            // background; keep watching as a plain service for as long as the process lives.
            Log.w(TAG, "Could not enter foreground", e)
        }
    }

    companion object {
        private const val TAG = "VpnWatchService"
        private const val CHANNEL_ID = "auto_switch"
        private const val NOTIFICATION_ID = 1
        private const val RESTORE_DELAY_MS = 1500L

        /** Starts or stops the watcher so that it matches the saved "automatic" preference. */
        fun sync(context: Context) {
            val intent = Intent(context, VpnWatchService::class.java)
            if (Prefs.autoVpn(context) && PrivateDns.canWrite(context)) {
                try {
                    context.startForegroundService(intent)
                } catch (e: RuntimeException) {
                    // Background start not allowed right now; the next app/boot event retries.
                    Log.w(TAG, "Could not start VPN watcher", e)
                }
            } else {
                context.stopService(intent)
            }
        }
    }
}
