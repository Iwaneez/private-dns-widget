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
 * closes that dialog as soon as it leaves the screen. So the code has to be entered while
 * Settings stays visible: in the app when it is shown next to Settings in split screen, or
 * else as a reply in this service's notification. For the same reason tapping the
 * notification must never open anything.
 */
class PairingService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private var pairingMdns: AdbMdns? = null

    @Volatile private var pairingHost: String? = null
    @Volatile private var pairingPort = -1
    private var busy = false
    private var dialogSeen = false
    private var attemptFailed = false
    private var finished = false
    private var wirelessWasOff = false
    private lateinit var current: Notification

    private val giveUp = Runnable { finish(SetupState.Outcome.TIMED_OUT) }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, getString(R.string.channel_setup_name), NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        current = progress(SetupState.Stage.WAITING, getString(R.string.pairing_searching), alert = false)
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
            ACTION_REPLY -> onCode(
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
        restartTimeout()
        if (pairingMdns != null) return

        // Wireless debugging the user switches on just for this is switched off again afterwards.
        wirelessWasOff = DeviceState.wirelessDebugging(this) == false
        Setup.update { SetupState(running = true) }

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
            attemptFailed = false
            if (!busy) show(SetupState.Stage.CODE, null, R.string.pairing_enter_code, alert = true)
        } else {
            pairingPort = -1
            if (busy) return
            if (attemptFailed) {
                // The system closes its dialog after a wrong code; keep saying that the code was wrong.
                show(SetupState.Stage.WAITING, SetupState.Problem.PAIRING_FAILED, R.string.pairing_failed)
            } else if (dialogSeen) {
                // Losing the dialog after it was found means Settings left the screen with the code unused.
                show(SetupState.Stage.WAITING, SetupState.Problem.DIALOG_CLOSED, R.string.pairing_dialog_closed)
            } else {
                show(SetupState.Stage.WAITING, null, R.string.pairing_searching)
            }
        }
    }

    /** A tap on the notification itself: explain what to do instead of leaving Settings. */
    private fun showHint() {
        if (finished) return
        val hint = when (Setup.state.value.stage) {
            SetupState.Stage.CODE -> R.string.pairing_tap_hint
            SetupState.Stage.WORKING -> R.string.pairing_working
            SetupState.Stage.WAITING -> R.string.pairing_searching
        }
        Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
    }

    private fun onCode(text: String?) {
        if (finished || busy) return
        Log.i(TAG, "Code received")
        val typed = PairingCode.parse(text)
        if (typed == null) {
            show(SetupState.Stage.CODE, SetupState.Problem.NOT_A_CODE, R.string.pairing_bad_code)
            return
        }

        busy = true
        show(SetupState.Stage.WORKING, null, R.string.pairing_working)
        worker.execute {
            val port = typed.port ?: pairingPort
            if (port <= 0) {
                main.post { retry(SetupState.Stage.WAITING, SetupState.Problem.DIALOG_CLOSED, R.string.pairing_no_dialog) }
                return@execute
            }
            val adb = LocalAdb.get(this)
            try {
                adb.pair(pairingHost?.takeIf { typed.port == null } ?: "127.0.0.1", port, typed.code)
            } catch (e: Exception) {
                Log.w(TAG, "Pairing failed", e)
                main.post { retry(SetupState.Stage.CODE, SetupState.Problem.PAIRING_FAILED, R.string.pairing_failed) }
                return@execute
            }
            Log.i(TAG, "Paired with adbd")
            main.post { show(SetupState.Stage.WORKING, null, R.string.pairing_granting) }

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
                else finish(SetupState.Outcome.GRANT_FAILED)
            }
        }
    }

    private fun retry(stage: SetupState.Stage, problem: SetupState.Problem, message: Int) {
        if (finished) return
        busy = false
        attemptFailed = problem == SetupState.Problem.PAIRING_FAILED
        // A failed attempt closes the system's dialog; whether a new one is open shows the port.
        val actual = if (stage == SetupState.Stage.CODE && pairingPort <= 0) SetupState.Stage.WAITING else stage
        show(actual, problem, message, alert = true)
    }

    private fun finishGranted() {
        if (finished) return
        DnsController.notifyChanged(this)
        VpnWatchService.sync(this)
        val turnedOff = wirelessWasOff && DeviceState.turnOffWirelessDebugging(this)
        finish(if (turnedOff) SetupState.Outcome.DONE_WIRELESS_OFF else SetupState.Outcome.DONE)
    }

    /** Stops the service; a null [outcome] means the user cancelled. */
    private fun finish(outcome: SetupState.Outcome?) {
        if (finished) return
        finished = true
        main.removeCallbacks(giveUp)
        pairingMdns?.stop()
        pairingMdns = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        // With the app on screen the result shows there; otherwise leave it behind as a notification.
        if (outcome != null && !Setup.appVisible) {
            val openApp = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            getSystemService(NotificationManager::class.java).notify(
                RESULT_NOTIFICATION_ID,
                builder(getString(R.string.pairing_title), getString(outcomeMessage(outcome)))
                    .setContentIntent(openApp)
                    .setAutoCancel(true)
                    .build(),
            )
        }
        Setup.update { SetupState(outcome = outcome) }
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        pairingMdns?.stop()
        worker.shutdown()
        if (!finished) Setup.update { SetupState() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** The setup gives up only after a stretch in which nothing at all happened. */
    private fun restartTimeout() {
        main.removeCallbacks(giveUp)
        main.postDelayed(giveUp, TIMEOUT_MS)
    }

    private fun show(stage: SetupState.Stage, problem: SetupState.Problem?, message: Int, alert: Boolean = false) {
        restartTimeout()
        // Interrupt only when the notification is the place to act: not while the app shows the same.
        current = progress(stage, getString(message), alert && !Setup.appVisible)
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, current)
        Setup.update { it.copy(running = true, stage = stage, problem = problem) }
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

    private fun progress(stage: SetupState.Stage, text: String, alert: Boolean): Notification {
        val codeWanted = stage == SetupState.Stage.CODE
        // While the code is awaited the title itself says where it goes; it is all a collapsed pop-up shows.
        val title = getString(if (codeWanted) R.string.pairing_title_code else R.string.pairing_title)
        // Opening the app from here would close the pairing dialog, so a tap only shows a hint.
        val hintIntent = PendingIntent.getForegroundService(
            this, 3, Intent(this, PairingService::class.java).setAction(ACTION_HINT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = builder(title, text)
            .setContentIntent(hintIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(!alert)
        if (codeWanted) {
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
        private const val EXTRA_CODE = "code"
        private const val ACTION_START = "io.github.iwaneez.privatedns.action.PAIRING_START"
        private const val ACTION_REPLY = "io.github.iwaneez.privatedns.action.PAIRING_REPLY"
        private const val ACTION_CANCEL = "io.github.iwaneez.privatedns.action.PAIRING_CANCEL"
        private const val ACTION_HINT = "io.github.iwaneez.privatedns.action.PAIRING_HINT"
        private const val TIMEOUT_MS = 10 * 60 * 1000L
        private const val GRANT_ATTEMPTS = 4

        fun outcomeMessage(outcome: SetupState.Outcome): Int = when (outcome) {
            SetupState.Outcome.DONE -> R.string.pairing_done
            SetupState.Outcome.DONE_WIRELESS_OFF -> R.string.pairing_done_wireless_off
            SetupState.Outcome.GRANT_FAILED -> R.string.pairing_grant_failed
            SetupState.Outcome.TIMED_OUT -> R.string.pairing_timed_out
        }

        fun start(context: Context) = send(context, Intent(context, PairingService::class.java).setAction(ACTION_START))

        fun cancel(context: Context) = send(context, Intent(context, PairingService::class.java).setAction(ACTION_CANCEL))

        /** A code typed in the app, which only works while the app is shown next to Settings. */
        fun submitCode(context: Context, code: String) = send(
            context,
            Intent(context, PairingService::class.java).setAction(ACTION_REPLY).putExtra(EXTRA_CODE, code),
        )

        private fun send(context: Context, intent: Intent) {
            context.startForegroundService(intent)
        }
    }
}
