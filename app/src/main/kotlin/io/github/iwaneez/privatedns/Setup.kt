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
     * True while the app's own screen is on display. It can then take the pairing code itself,
     * so the setup notification has no reason to interrupt.
     */
    @Volatile
    var appVisible = false

    fun update(change: (SetupState) -> SetupState) = mutableState.update(change)

    fun clearOutcome() = update { it.copy(outcome = null) }
}

/** The steps the user goes through in system settings, in order. */
enum class SetupStep { DEVELOPER_OPTIONS, WIRELESS_DEBUGGING, PAIRING_CODE }

/**
 * The step that is up next. [wirelessDebugging] is null on devices that do not let apps read
 * that setting; an open pairing dialog proves it is on either way.
 */
fun currentSetupStep(developerOptions: Boolean, wirelessDebugging: Boolean?, pairingDialogOpen: Boolean): SetupStep =
    when {
        pairingDialogOpen -> SetupStep.PAIRING_CODE
        !developerOptions -> SetupStep.DEVELOPER_OPTIONS
        wirelessDebugging == true -> SetupStep.PAIRING_CODE
        else -> SetupStep.WIRELESS_DEBUGGING
    }

/** A pairing code as typed by the user, optionally followed by the pairing port. */
data class PairingCode(val code: String, val port: Int?) {
    companion object {
        private val PATTERN = Regex("""(\d{6})(?:\D+(\d{2,5}))?""")

        /** "123456", or "123456 37215" for phones where the port is not discovered automatically. */
        fun parse(text: String?): PairingCode? {
            val match = PATTERN.matchEntire(text?.trim().orEmpty()) ?: return null
            val port = match.groupValues[2].toIntOrNull()
            if (port != null && port !in 1..65535) return null
            return PairingCode(match.groupValues[1], port)
        }
    }
}
