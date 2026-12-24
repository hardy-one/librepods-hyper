package me.kavishdevar.librepods.presentation.settings

/** Decide how a device value should be reconciled with recent local edits. */
internal object DeviceEchoPolicy {
    const val GRACE_MILLIS = 1500L

    sealed interface Decision {
        data object Ignore : Decision
        data class ApplyAfter(val delayMillis: Long) : Decision
    }

    fun <T> decide(value: T, lastSent: T?, lastEditMillis: Long?, nowMillis: Long): Decision {
        if (lastSent != null && value == lastSent) return Decision.Ignore
        val elapsed = lastEditMillis?.let { (nowMillis - it).coerceAtLeast(0L) }
        return Decision.ApplyAfter(if (elapsed == null) 0L else (GRACE_MILLIS - elapsed).coerceAtLeast(0L))
    }

    fun canApply(editGeneration: Long, currentGeneration: Long): Boolean = editGeneration == currentGeneration
}
