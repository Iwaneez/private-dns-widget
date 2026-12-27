package io.github.iwaneez.privatedns

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import io.github.muntashirakon.adb.android.AdbMdns
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * One-time setup without a computer: pairs with the phone's own Wireless debugging and uses
 * that ADB connection to grant this app WRITE_SECURE_SETTINGS.
 *
 * The pairing code is only valid while the system's pairing dialog is on screen, so it is
 * typed into this service's notification rather than into the app.
 */
class PairingService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private var pairingMdns: AdbMdns? = null

    @Volatile private var pairingHost: String? = null
    @Volatile private var pairingPort = -1
    private var busy = false
    private var finished = false
    private lateinit var current: Notification

    private val giveUp = Runnable { finish(getString(R.string.pairing_timed_out)) }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, getString(R.string.channel_setup_name), NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        current = progress(getString(R.string.pairing_searching), reply = false, alert = false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start (including notification actions) must be answered with startForeground.
        enterForeground()
        when (intent?.action) {
            ACTION_START -> start()
            ACTION_REPLY -> onReply(RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString())
            ACTION_CANCEL -> finish(null)
            else -> if (pairingMdns == null) finish(null)
        }
        return START_NOT_STICKY
    }

    private fun start() {
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, TIMEOUT_MS)
        if (pairingMdns != null) return

        // The pairing dialog announces its port over mDNS for as long as it is open.
        pairingMdns = AdbMdns(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { host, port ->
            main.post { onPairingPort(host?.hostAddress, port) }
        }.also { it.start() }

        // Already paired earlier (e.g. after reinstalling)? Then no code is needed at all.
        worker.execute {
            val result = LocalAdb.get(this).grantSecureSettings(this)
            Log.i(TAG, "Initial grant attempt: $result")
            if (result == LocalAdb.GrantResult.GRANTED) main.post { finishGranted() }
        }
    }

    private fun onPairingPort(host: String?, port: Int) {
        if (finished) return
        if (port > 0) {
            pairingHost = host
            pairingPort = port
            if (!busy) show(progress(getString(R.string.pairing_enter_code), reply = true, alert = true))
        } else {
            pairingPort = -1
            if (!busy) show(progress(getString(R.string.pairing_searching), reply = false, alert = false))
        }
    }

    private fun onReply(text: String?) {
        if (finished || busy) return
        val match = text?.let { REPLY_REGEX.matchEntire(it.trim()) }
        if (match == null) {
            show(progress(getString(R.string.pairing_bad_code), reply = true, alert = false))
            return
        }
        val code = match.groupValues[1]
        // "123456 37215" also works, for phones where the port is not discovered automatically.
        val typedPort = match.groupValues[2].toIntOrNull()

        busy = true
        show(progress(getString(R.string.pairing_working), reply = false, alert = false))
        worker.execute {
            val port = typedPort ?: pairingPort
            if (port <= 0) {
                main.post { retry(R.string.pairing_no_dialog) }
                return@execute
            }
            val adb = LocalAdb.get(this)
            try {
                adb.pair(pairingHost?.takeIf { typedPort == null } ?: "127.0.0.1", port, code)
            } catch (e: Exception) {
                Log.w(TAG, "Pairing failed", e)
                main.post { retry(R.string.pairing_failed) }
                return@execute
            }
            Log.i(TAG, "Paired with adbd")
            main.post { show(progress(getString(R.string.pairing_granting), reply = false, alert = false)) }

            // adbd needs a moment after pairing before it accepts the new key.
            var result = LocalAdb.GrantResult.FAILED
            for (attempt in 1..GRANT_ATTEMPTS) {
                result = adb.grantSecureSettings(this)
                Log.i(TAG, "Grant attempt $attempt: $result")
                if (result == LocalAdb.GrantResult.GRANTED) break
                Thread.sleep(1500)
            }
            main.post {
                if (result == LocalAdb.GrantResult.GRANTED) finishGranted()
                else finish(getString(R.string.pairing_grant_failed))
            }
        }
    }

    private fun retry(message: Int) {
        if (finished) return
        busy = false
        show(progress(getString(message), reply = true, alert = true))
    }

    private fun finishGranted() {
        if (finished) return
        DnsController.notifyChanged(this)
        finish(getString(R.string.pairing_done))
    }

    /** Stops the service, leaving [message] behind as an ordinary notification if there is one. */
    private fun finish(message: String?) {
        if (finished) return
        finished = true
        main.removeCallbacks(giveUp)
        pairingMdns?.stop()
        pairingMdns = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (message != null) {
            getSystemService(NotificationManager::class.java).notify(
                RESULT_NOTIFICATION_ID,
                builder(message).setAutoCancel(true).build(),
            )
        }
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        pairingMdns?.stop()
        worker.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun show(notification: Notification) {
        current = notification
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun enterForeground() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, current, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, current)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not enter foreground", e)
        }
    }

    private fun builder(text: String): Notification.Builder =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_off)
            .setContentTitle(getString(R.string.pairing_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )

    private fun progress(text: String, reply: Boolean, alert: Boolean): Notification {
        val builder = builder(text).setOngoing(true).setOnlyAlertOnce(!alert)
        if (reply) {
            val replyIntent = PendingIntent.getForegroundService(
                this, 1, Intent(this, PairingService::class.java).setAction(ACTION_REPLY),
                // Mutable so that the system can attach the typed code.
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            builder.addAction(
                Notification.Action.Builder(null, getString(R.string.pairing_enter_code_action), replyIntent)
                    .addRemoteInput(
                        RemoteInput.Builder(KEY_CODE).setLabel(getString(R.string.pairing_code_hint)).build(),
                    )
                    .build(),
            )
        }
        val cancelIntent = PendingIntent.getForegroundService(
            this, 2, Intent(this, PairingService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        builder.addAction(
            Notification.Action.Builder(null, getString(android.R.string.cancel), cancelIntent).build(),
        )
        return builder.build()
    }

    companion object {
        private const val TAG = "PairingService"
        private const val CHANNEL_ID = "setup"
        private const val NOTIFICATION_ID = 2
        private const val RESULT_NOTIFICATION_ID = 3
        private const val KEY_CODE = "code"
        private const val ACTION_START = "io.github.iwaneez.privatedns.action.PAIRING_START"
        private const val ACTION_REPLY = "io.github.iwaneez.privatedns.action.PAIRING_REPLY"
        private const val ACTION_CANCEL = "io.github.iwaneez.privatedns.action.PAIRING_CANCEL"
        private const val TIMEOUT_MS = 10 * 60 * 1000L
        private const val GRANT_ATTEMPTS = 4

        /** Six digit code, optionally followed by the pairing port. */
        private val REPLY_REGEX = Regex("""(\d{6})(?:\D+(\d{2,5}))?""")

        fun start(context: Context) {
            context.startForegroundService(
                Intent(context, PairingService::class.java).setAction(ACTION_START),
            )
        }
    }
}
