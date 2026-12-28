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
import android.widget.Toast
import io.github.muntashirakon.adb.android.AdbMdns
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * One-time setup without a computer: pairs with the phone's own Wireless debugging and uses
 * that ADB connection to grant this app WRITE_SECURE_SETTINGS.
 *
 * The pairing code is only valid while the system's pairing dialog is on screen, and Settings
 * closes that dialog as soon as another app comes to the front. So the code is typed into this
 * service's notification; the app itself can only take it when it is shown side by side with
 * Settings. For the same reason tapping the notification must never open anything.
 */
class PairingService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private var pairingMdns: AdbMdns? = null

    @Volatile private var pairingHost: String? = null
    @Volatile private var pairingPort = -1
    private var busy = false
    private var dialogSeen = false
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
        current = progress(Phase.SEARCHING, getString(R.string.pairing_searching), alert = false)
        publish(Phase.SEARCHING)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start (including notification actions) must be answered with startForeground.
        enterForeground()
        val action = intent?.action
        // A reply or tap can reach a freshly created service; it then has to start looking as well.
        if (action == ACTION_START || (pairingMdns == null && (action == ACTION_REPLY || action == ACTION_HINT))) {
            start()
        }
        when (action) {
            ACTION_START -> Unit
            ACTION_REPLY -> onReply(
                RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString()
                    ?: intent.getStringExtra(EXTRA_CODE),
            )
            ACTION_HINT -> showHint()
            ACTION_CANCEL -> finish(null)
            else -> if (pairingMdns == null) finish(null)
        }
        return START_NOT_STICKY
    }

    private fun start() {
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, TIMEOUT_MS)
        resultMessage = null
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
            dialogSeen = true
            if (!busy) show(Phase.CODE_NEEDED, getString(R.string.pairing_enter_code), alert = true)
        } else {
            pairingPort = -1
            if (busy) return
            // Losing the dialog after it was found means the user left Settings with the code unused.
            if (dialogSeen) {
                show(Phase.DIALOG_CLOSED, getString(R.string.pairing_dialog_closed), alert = false)
            } else {
                show(Phase.SEARCHING, getString(R.string.pairing_searching), alert = false)
            }
        }
    }

    /** A tap on the notification itself: explain what to do instead of leaving Settings. */
    private fun showHint() {
        if (finished) return
        val hint = when (phase) {
            Phase.CODE_NEEDED -> R.string.pairing_tap_hint
            Phase.WORKING -> R.string.pairing_working
            else -> R.string.pairing_searching
        }
        Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
    }

    private fun onReply(text: String?) {
        if (finished || busy) return
        Log.i(TAG, "Code received")
        val match = text?.let { REPLY_REGEX.matchEntire(it.trim()) }
        if (match == null) {
            show(Phase.CODE_NEEDED, getString(R.string.pairing_bad_code), alert = false)
            return
        }
        val code = match.groupValues[1]
        // "123456 37215" also works, for phones where the port is not discovered automatically.
        val typedPort = match.groupValues[2].toIntOrNull()

        busy = true
        show(Phase.WORKING, getString(R.string.pairing_working), alert = false)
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
            main.post { show(Phase.WORKING, getString(R.string.pairing_granting), alert = false) }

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
        show(Phase.CODE_NEEDED, getString(message), alert = true)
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
            val openApp = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            getSystemService(NotificationManager::class.java).notify(
                RESULT_NOTIFICATION_ID,
                builder(getString(R.string.pairing_title), message)
                    .setContentIntent(openApp)
                    .setAutoCancel(true)
                    .build(),
            )
        }
        resultMessage = message
        publish(null)
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        pairingMdns?.stop()
        worker.shutdown()
        if (phase != null) publish(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun show(phase: Phase, text: String, alert: Boolean) {
        current = progress(phase, text, alert)
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, current)
        statusText = text
        publish(phase)
    }

    private fun publish(newPhase: Phase?) {
        phase = newPhase
        if (newPhase == null) statusText = null
        listener?.invoke()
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

    private fun builder(title: String, text: String): Notification.Builder =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_off)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))

    private fun progress(phase: Phase, text: String, alert: Boolean): Notification {
        // While the code is awaited the title itself says where it goes; it is all a collapsed pop-up shows.
        val title = getString(
            if (phase == Phase.CODE_NEEDED) R.string.pairing_title_code else R.string.pairing_title,
        )
        // Opening the app from here would close the pairing dialog, so a tap only shows a hint.
        val hintIntent = PendingIntent.getForegroundService(
            this, 3, Intent(this, PairingService::class.java).setAction(ACTION_HINT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = builder(title, text)
            .setContentIntent(hintIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(!alert)
        if (phase == Phase.CODE_NEEDED) {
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

    /** Where the setup currently stands, for the app's own screen. */
    enum class Phase { SEARCHING, CODE_NEEDED, DIALOG_CLOSED, WORKING }

    companion object {
        private const val TAG = "PairingService"
        private const val CHANNEL_ID = "setup"
        private const val NOTIFICATION_ID = 2
        private const val RESULT_NOTIFICATION_ID = 3
        private const val KEY_CODE = "code"
        private const val EXTRA_CODE = "code"
        private const val ACTION_START = "io.github.iwaneez.privatedns.action.PAIRING_START"
        private const val ACTION_REPLY = "io.github.iwaneez.privatedns.action.PAIRING_REPLY"
        private const val ACTION_CANCEL = "io.github.iwaneez.privatedns.action.PAIRING_CANCEL"
        private const val ACTION_HINT = "io.github.iwaneez.privatedns.action.PAIRING_HINT"
        private const val TIMEOUT_MS = 10 * 60 * 1000L
        private const val GRANT_ATTEMPTS = 4

        /** Six digit code, optionally followed by the pairing port. */
        private val REPLY_REGEX = Regex("""(\d{6})(?:\D+(\d{2,5}))?""")

        /** Null while the setup is not running. Changed on the main thread only. */
        @Volatile
        var phase: Phase? = null
            private set

        /** The text currently in the setup notification. */
        @Volatile
        var statusText: String? = null
            private set

        /** How the last run ended, until the next one starts. */
        @Volatile
        var resultMessage: String? = null
            private set

        /** Called on the main thread whenever [phase] or [statusText] changes. */
        var listener: (() -> Unit)? = null

        /** A code typed in the app, which only works while the app is shown next to Settings. */
        fun submitCode(context: Context, code: String) {
            context.startForegroundService(
                Intent(context, PairingService::class.java).setAction(ACTION_REPLY).putExtra(EXTRA_CODE, code),
            )
        }

        fun start(context: Context) {
            context.startForegroundService(
                Intent(context, PairingService::class.java).setAction(ACTION_START),
            )
        }
    }
}
