package me.kavishdevar.librepods.utils

import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.StemPressType
import me.kavishdevar.librepods.data.StemAction

/** Whether an App-side stem action command must be sent for the reported press. */
object StemActionPolicy {
    fun shouldHandlePlayPauseLocally(
        stemPressType: StemPressType?,
        action: StemAction
    ): Boolean {
        if (action != StemAction.PLAY_PAUSE) return true
        // Single press PLAY_PAUSE is already executed natively by the earbuds.
        return stemPressType != StemPressType.SINGLE_PRESS
    }
}
