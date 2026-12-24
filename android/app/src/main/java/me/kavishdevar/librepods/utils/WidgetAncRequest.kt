package me.kavishdevar.librepods.utils

/** TTL + MAC guard for a widget ANC click waiting for the L2CAP session to come up. */
object WidgetAncRequest {
    const val TTL_MS = 30_000L

    data class Pending(
        val mode: Int,
        val targetMac: String?,
        val createdAtMs: Long
    )

    fun isDeliverable(
        pending: Pending?,
        currentMac: String?,
        nowMs: Long
    ): Boolean {
        if (pending == null || pending.mode !in 1..4) return false
        if (nowMs - pending.createdAtMs !in 0..TTL_MS) return false
        if (pending.targetMac.isNullOrBlank() || currentMac.isNullOrBlank()) return false
        return pending.targetMac.equals(currentMac, ignoreCase = true)
    }

    /** Software fallback matching RemoteViews.setViewLayoutMargin on API 31+. */
    fun shouldAllowOffMode(
        reportedValue: ByteArray?,
        localPreference: Boolean
    ): Boolean {
        val reported = reportedValue?.firstOrNull()
        return when (reported) {
            0x01.toByte() -> true
            0x00.toByte() -> false
            else -> localPreference
        }
    }
}
