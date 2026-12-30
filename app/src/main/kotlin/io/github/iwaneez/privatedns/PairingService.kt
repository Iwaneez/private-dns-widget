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
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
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
 * All of it happens in system settings, so the service's notification is the guide: it always
 * names the one thing to do next and follows along as the settings change.
 *
 * The pairing code is only valid while the system's pairing dialog is on screen, and Settings
 * closes that dialog as soon as anything else comes to the front. So the code is entered as a
 * reply in the notification, the one place that leaves Settings where it is. For the same
 * reason tapping the notification must not open anything while that dialog is showing.
 */
class PairingService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private var pairingMdns: AdbMdns? = null

    @Volatile private var pairingHost: String? = null
    @Volatile private var pairingPort = -1
    @Volatile private var busy = false
    private var dialogSeen = false
    private var attemptFailed = false
    @Volatile private var finished = false
    private var wirelessWasOff = false
    private var shownStep: SetupStep? = null
    private lateinit var current: Notification

    private val giveUp = Runnable { finish(SetupState.Outcome.TIMED_OUT) }

    private val deviceChanged = Runnable { onDeviceChanged() }

    private val settingObserver = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = onDeviceChanging()
    }

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = onDeviceChanging()
        override fun onLost(network: Network) = onDeviceChanging()
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, getString(R.string.channel_setup_name), NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        current = progress(SetupState.Stage.WAITING, null, null, alert = false)
        listOf(DeviceState.developerOptionsUri, DeviceState.wirelessDebuggingUri).forEach {
            contentResolver.registerContentObserver(it, false, settingObserver)
        }
        getSystemService(ConnectivityManager::class.java)
            .registerNetworkCallback(DeviceState.wifiRequest, wifiCallback)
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
            ACTION_REPLY -> onCode(RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString())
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

        if (!wirelessWasOff) grantIfAlreadyPaired()
    }

    /** Paired on an earlier occasion? Then Wireless debugging being on is enough, with no code at all. */
    private fun grantIfAlreadyPaired() {
        worker.execute {
            for (attempt in 1..SILENT_GRANT_ATTEMPTS) {
                if (finished || busy) return@execute
                val result = LocalAdb.get(this).grantSecureSettings(this)
                Log.i(TAG, "Grant attempt without pairing: $result")
                if (result == LocalAdb.GrantResult.GRANTED) main.post { finishGranted() }
                // Right after Wireless debugging is switched on, its service may not be up yet.
                if (result != LocalAdb.GrantResult.NOT_FOUND) return@execute
            }
        }
    }

    private fun step(): SetupStep = nextSetupStep(
        developerOptions = DeviceState.developerOptions(this),
        wirelessDebugging = DeviceState.wirelessDebugging(this),
        onWifi = DeviceState.onWifi(this),
        pairingDialogOpen = pairingPort > 0,
    )

    /**
     * Something the guidance depends on is changing. Settings flip back and forth while the
     * system asks for a confirmation, so the notification waits for them to settle.
     * May be called from any thread.
     */
    private fun onDeviceChanging() {
        main.removeCallbacks(deviceChanged)
        main.postDelayed(deviceChanged, SETTLE_MS)
    }

    /** The user got something done in Settings (or undid it): move the guidance along. */
    private fun onDeviceChanged() {
        if (finished || busy || pairingMdns == null) return
        if (Setup.state.value.stage != SetupState.Stage.WAITING) return
        val step = step()
        if (step == shownStep) return
        show(SetupState.Stage.WAITING, alert = true)
        if (step == SetupStep.OPEN_PAIRING) grantIfAlreadyPaired()
    }

    private fun onPairingPort(host: String?, port: Int) {
        if (finished) return
        if (port > 0) {
            pairingHost = host
            pairingPort = port
            dialogSeen = true
            attemptFailed = false
            if (!busy) show(SetupState.Stage.CODE, alert = true)
        } else {
            pairingPort = -1
            if (busy) return
            if (attemptFailed) {
                // The system closes its dialog after a wrong code; keep saying that the code was wrong.
                show(SetupState.Stage.WAITING, SetupState.Problem.PAIRING_FAILED)
            } else if (dialogSeen) {
                // Losing the dialog after it was found means Settings left the screen with the code unused.
                show(SetupState.Stage.WAITING, SetupState.Problem.DIALOG_CLOSED)
            } else {
                show(SetupState.Stage.WAITING)
            }
        }
    }

    /** A tap on the notification while the code is awaited: say what to do instead of leaving Settings. */
    private fun showHint() {
        if (finished) return
        val hint = when (Setup.state.value.stage) {
            SetupState.Stage.WORKING -> R.string.pairing_working
            else -> R.string.pairing_tap_hint
        }
        Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
    }

    private fun onCode(text: String?) {
        if (finished || busy) return
        Log.i(TAG, "Code received")
        val typed = PairingCode.parse(text)
        if (typed == null) {
            show(SetupState.Stage.CODE, SetupState.Problem.NOT_A_CODE, alert = true)
            return
        }

        busy = true
        show(SetupState.Stage.WORKING)
        worker.execute {
            val port = typed.port ?: pairingPort
            if (port <= 0) {
                main.post {
                    retry(SetupState.Stage.WAITING, SetupState.Problem.DIALOG_CLOSED, R.string.pairing_no_dialog)
                }
                return@execute
            }
            val adb = LocalAdb.get(this)
            try {
                adb.pair(pairingHost?.takeIf { typed.port == null } ?: "127.0.0.1", port, typed.code)
            } catch (e: Exception) {
                Log.w(TAG, "Pairing failed", e)
                main.post { retry(SetupState.Stage.CODE, SetupState.Problem.PAIRING_FAILED) }
                return@execute
            }
            Log.i(TAG, "Paired with adbd")
            main.post { show(SetupState.Stage.WORKING, message = R.string.pairing_granting) }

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

    private fun retry(stage: SetupState.Stage, problem: SetupState.Problem, message: Int? = null) {
        if (finished) return
        busy = false
        attemptFailed = problem == SetupState.Problem.PAIRING_FAILED
        // A failed attempt closes the system's dialog; whether a new one is open shows the port.
        val actual = if (stage == SetupState.Stage.CODE && pairingPort <= 0) SetupState.Stage.WAITING else stage
        show(actual, problem, alert = true, message = message)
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
                builder(getString(R.string.pairing_title), getString(outcome.text))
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
        contentResolver.unregisterContentObserver(settingObserver)
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifiCallback)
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

    /**
     * Puts the notification and the app's setup screen in the given state. The wording follows
     * from the state; [message] replaces it where the state alone does not say enough.
     */
    private fun show(
        stage: SetupState.Stage,
        problem: SetupState.Problem? = null,
        alert: Boolean = false,
        message: Int? = null,
    ) {
        restartTimeout()
        // Interrupt only when the notification is what the user needs: not while the app shows the same.
        current = progress(stage, problem, message, alert && !Setup.appVisible)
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

    /** [collapsed] is the single line that is left of [text] while the notification is not expanded. */
    private fun builder(title: String, text: String, collapsed: String = text): Notification.Builder =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_off)
            .setContentTitle(title)
            .setContentText(collapsed)
            .setStyle(Notification.BigTextStyle().bigText(text))

    private fun progress(
        stage: SetupState.Stage,
        problem: SetupState.Problem?,
        message: Int?,
        alert: Boolean,
    ): Notification {
        val working = stage == SetupState.Stage.WORKING
        val codeWanted = stage == SetupState.Stage.CODE
        val step = step().also { shownStep = it }
        // The title is all a collapsed pop-up shows, so it carries the instruction itself.
        val title = getString(if (working) R.string.pairing_title else step.title)
        val text = getString(
            message ?: problem?.text ?: if (working) R.string.pairing_working else step.text,
        )
        // A tap leads to the settings page the instruction is about. Not once the pairing dialog
        // is up, though: anything opening then would close it, so that tap only shows a hint.
        val tapIntent = if (working || codeWanted) {
            PendingIntent.getForegroundService(
                this, 3, Intent(this, PairingService::class.java).setAction(ACTION_HINT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            PendingIntent.getActivity(
                this, 10 + step.ordinal, SystemActions.setupSettingsIntent(step),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        // Collapsed, the instruction for the code would be cut off before it names the button.
        val collapsed = if (codeWanted && problem == null && message == null) getString(R.string.step_code_short) else text
        val builder = builder(title, text, collapsed)
            .setContentIntent(tapIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(!alert)
            // Shown at once rather than after the usual delay for service notifications: it is the guide.
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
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
        private const val ACTION_START = "io.github.iwaneez.privatedns.action.PAIRING_START"
        private const val ACTION_REPLY = "io.github.iwaneez.privatedns.action.PAIRING_REPLY"
        private const val ACTION_CANCEL = "io.github.iwaneez.privatedns.action.PAIRING_CANCEL"
        private const val ACTION_HINT = "io.github.iwaneez.privatedns.action.PAIRING_HINT"
        private const val TIMEOUT_MS = 10 * 60 * 1000L
        private const val GRANT_ATTEMPTS = 4
        private const val SILENT_GRANT_ATTEMPTS = 2
        private const val SETTLE_MS = 1000L

        fun start(context: Context) = send(context, Intent(context, PairingService::class.java).setAction(ACTION_START))

        fun cancel(context: Context) = send(context, Intent(context, PairingService::class.java).setAction(ACTION_CANCEL))

        private fun send(context: Context, intent: Intent) {
            context.startForegroundService(intent)
        }
    }
}
