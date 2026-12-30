package io.github.iwaneez.privatedns

import androidx.annotation.StringRes

/** The wording of the setup guidance, shared by the app's screen and the setup notification. */

@get:StringRes
val SetupStep.title: Int
    get() = when (this) {
        SetupStep.CONNECT_WIFI -> R.string.step_wifi_title
        SetupStep.DEVELOPER_OPTIONS -> R.string.step_developer_title
        SetupStep.WIRELESS_DEBUGGING -> R.string.step_wireless_title
        SetupStep.OPEN_PAIRING -> R.string.step_pairing_title
        SetupStep.WIRELESS_AND_PAIRING -> R.string.step_wireless_pairing_title
        SetupStep.ENTER_CODE -> R.string.step_code_title
    }

@get:StringRes
val SetupStep.text: Int
    get() = when (this) {
        SetupStep.CONNECT_WIFI -> R.string.step_wifi_text
        SetupStep.DEVELOPER_OPTIONS -> R.string.step_developer_text
        SetupStep.WIRELESS_DEBUGGING -> R.string.step_wireless_text
        SetupStep.OPEN_PAIRING -> R.string.step_pairing_text
        SetupStep.WIRELESS_AND_PAIRING -> R.string.step_wireless_pairing_text
        SetupStep.ENTER_CODE -> R.string.step_code_text
    }

@get:StringRes
val SetupState.Problem.text: Int
    get() = when (this) {
        SetupState.Problem.NOT_A_CODE -> R.string.pairing_bad_code
        SetupState.Problem.PAIRING_FAILED -> R.string.pairing_failed
        SetupState.Problem.DIALOG_CLOSED -> R.string.pairing_dialog_closed
    }

@get:StringRes
val SetupState.Outcome.text: Int
    get() = when (this) {
        SetupState.Outcome.DONE -> R.string.pairing_done
        SetupState.Outcome.DONE_WIRELESS_OFF -> R.string.pairing_done_wireless_off
        SetupState.Outcome.GRANT_FAILED -> R.string.pairing_grant_failed
        SetupState.Outcome.TIMED_OUT -> R.string.pairing_timed_out
    }
