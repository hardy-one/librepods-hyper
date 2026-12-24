package me.kavishdevar.librepods.presentation.settings

import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.ControlCommandIdentifiers

/**
 * Shared hearing-aid enabled predicate.
 *
 * AACP `HEARING_AID` (0x2C): byte[0] = hearing-aid enrollment/availability flag, byte[1] =
 * hearing-aid on/off (0x01 enabled, 0x02 disabled). `HEARING_ASSIST_CONFIG` (0x33): byte[0] =
 * hearing-assist on/off (0x01 enabled, 0x02 disabled).
 *
 * Turning hearing aid on from the UI writes `HEARING_AID = [0x01, 0x01]` and
 * `HEARING_ASSIST_CONFIG = [0x01]`; turning it off writes `[0x01, 0x02]` and `[0x02]`.
 * Therefore "enabled" requires both the active flag in HEARING_AID[1] and the assist config
 * byte[0] to be 0x01. Checking HEARING_AID[0] as an on/off flag (as AccessibilitySettingsScreen
 * did) is wrong: byte[0] is the enrollment status and stays 0x01 while disabled.
 */
fun isHearingAidEnabled(
    controlStates: Map<ControlCommandIdentifiers, ByteArray>
): Boolean {
    val aidStatus = controlStates[ControlCommandIdentifiers.HEARING_AID]
    val assistStatus = controlStates[ControlCommandIdentifiers.HEARING_ASSIST_CONFIG]
    return aidStatus?.getOrNull(1) == 0x01.toByte() &&
        assistStatus?.getOrNull(0) == 0x01.toByte()
}
