package io.github.iwaneez.privatedns

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Where the one-time setup stands. Written by [PairingService], shown by the app's setup screen. */
data class SetupState(
    val running: Boolean = false,
    val stage: Stage = Stage.WAITING,
    val problem: Problem? = null,
    /** How the last run ended, until the next one starts or the app has shown it. */
    val outcome: Outcome? = null,
) {
    enum class Stage {
        /** The system's pairing dialog is not open (yet). */
        WAITING,

        /** The pairing dialog is open and its code can be entered. */
        CODE,

        /** Pairing, or granting the permission. */
        WORKING,
    }

    enum class Problem { NOT_A_CODE, PAIRING_FAILED, DIALOG_CLOSED }

    enum class Outcome { DONE, DONE_WIRELESS_OFF, GRANT_FAILED, TIMED_OUT }
}

object Setup {
    private val mutableState = MutableStateFlow(SetupState())
    val state: StateFlow<SetupState> = mutableState.asStateFlow()

    /**
     * True while the app's own screen is on display. It shows the same guidance as the setup
     * notification, which then has no reason to interrupt.
     */
    @Volatile
    var appVisible = false

    fun update(change: (SetupState) -> SetupState) = mutableState.update(change)

    fun clearOutcome() = update { it.copy(outcome = null) }
}

/** The one thing the user has to do next in system settings. */
enum class SetupStep {
    CONNECT_WIFI,
    DEVELOPER_OPTIONS,
    WIRELESS_DEBUGGING,

    /** Wireless debugging is on; its pairing dialog is not open yet. */
    OPEN_PAIRING,

    /** The phone does not say whether Wireless debugging is on, so both of the above at once. */
    WIRELESS_AND_PAIRING,
    ENTER_CODE,
}

/**
 * What is left to do, skipping everything that is already in place. [wirelessDebugging] is null
 * on devices that do not let apps read that setting; an open pairing dialog proves it is on.
 */
fun nextSetupStep(
    developerOptions: Boolean,
    wirelessDebugging: Boolean?,
    onWifi: Boolean,
    pairingDialogOpen: Boolean,
): SetupStep = when {
    pairingDialogOpen -> SetupStep.ENTER_CODE
    !developerOptions -> SetupStep.DEVELOPER_OPTIONS
    wirelessDebugging == true -> SetupStep.OPEN_PAIRING
    // Wireless debugging cannot be switched on without Wi-Fi.
    !onWifi -> SetupStep.CONNECT_WIFI
    wirelessDebugging == null -> SetupStep.WIRELESS_AND_PAIRING
    else -> SetupStep.WIRELESS_DEBUGGING
}

/** A pairing code as typed or pasted by the user, optionally followed by the pairing port. */
data class PairingCode(val code: String, val port: Int?) {
    companion object {
        private const val CODE_LENGTH = 6
        private val PATTERN = Regex("""(\d{6})(?:\D+(\d{2,5}))?""")

        /** "123456", or "123456 37215" for phones where the port is not discovered automatically. */
        fun parse(text: String?): PairingCode? {
            val input = text?.trim().orEmpty()
            val match = PATTERN.matchEntire(input)
            if (match == null) {
                // A pasted code may come grouped, e.g. "123 456".
                val digits = input.filterNot { it.isWhitespace() || it == '-' }
                return if (digits.length == CODE_LENGTH && digits.all(Char::isDigit)) PairingCode(digits, null) else null
            }
            val port = match.groupValues[2].toIntOrNull()
            if (port != null && port !in 1..65535) return null
            return PairingCode(match.groupValues[1], port)
        }
    }
}
