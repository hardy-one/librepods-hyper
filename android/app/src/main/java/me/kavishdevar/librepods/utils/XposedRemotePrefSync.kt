package me.kavishdevar.librepods.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit

object XposedRemotePrefSync {
    const val REMOTE_PREFS_NAME = "me.kavishdevar.librepods"
    const val PREF_MAC_ADDRESS = "mac_address"
    const val PREF_VENDOR_ID_HOOK = "vendor_id_hook"

    fun selectLocalBoolean(localValue: Boolean?, pendingValue: Boolean?): Boolean? =
        pendingValue ?: localValue

    /** Returns the local mirror value only when the key was explicitly written locally or is pending. */
    fun resolveLocalBoolean(
        localPreferences: SharedPreferences,
        pending: SharedPreferences,
        key: String,
        def: Boolean
    ): Boolean? = selectLocalBoolean(
        if (localPreferences.contains(key)) localPreferences.getBoolean(key, def) else null,
        if (pending.contains(key)) pending.getBoolean(key, def) else null
    )

    /** Returns the values to push to remote; null means "leave remote untouched". */
    fun localSyncSnapshot(
        localPreferences: SharedPreferences,
        pending: SharedPreferences
    ): LocalSyncSnapshot {
        val pendingHook = pending.takeIf { it.contains(PREF_VENDOR_ID_HOOK) }
            ?.getBoolean(PREF_VENDOR_ID_HOOK, false)
        val vendorIdHook = resolveLocalBoolean(localPreferences, pending, PREF_VENDOR_ID_HOOK, false)
        val macAddress = localPreferences.getString(PREF_MAC_ADDRESS, "")?.takeIf { it.isNotBlank() }
        return LocalSyncSnapshot(
            macAddress = macAddress,
            vendorIdHook = vendorIdHook,
            consumePendingHook = pendingHook != null
        )
    }

    data class LocalSyncSnapshot(
        val macAddress: String?,
        val vendorIdHook: Boolean?,
        val consumePendingHook: Boolean
    )

    fun syncFromLocal(context: Context, preferences: SharedPreferences) {
        val service = XposedServiceHolder.service ?: return
        val remote = service.getRemotePreferences(REMOTE_PREFS_NAME)
        val pending = pendingStore(context)
        val snapshot = localSyncSnapshot(preferences, pending)
        if (snapshot.macAddress == null && snapshot.vendorIdHook == null) return
        val success = runCatching {
            remote.edit {
                snapshot.macAddress?.let { putString(PREF_MAC_ADDRESS, it) }
                snapshot.vendorIdHook?.let { putBoolean(PREF_VENDOR_ID_HOOK, it) }
            }
        }.onFailure { Log.w(TAG, "Failed to sync local preferences to Xposed remote", it) }.isSuccess
        if (success && snapshot.consumePendingHook) pending.edit { remove(PREF_VENDOR_ID_HOOK) }
    }

    fun syncMacAddress(macAddress: String, localPreferences: SharedPreferences? = null) {
        if (macAddress.isBlank()) return
        localPreferences?.edit { putString(PREF_MAC_ADDRESS, macAddress) }
        val service = XposedServiceHolder.service ?: return
        runCatching {
            service.getRemotePreferences(REMOTE_PREFS_NAME)
                .edit { putString(PREF_MAC_ADDRESS, macAddress) }
        }.onFailure { Log.w(TAG, "Failed to sync MAC address to Xposed remote", it) }
    }

    private const val TAG = "XposedRemotePrefSync"

    private fun pendingStore(context: Context): SharedPreferences =
        context.getSharedPreferences("xposed_remote_pending", Context.MODE_PRIVATE)

    fun persistPendingBoolean(context: Context, key: String, value: Boolean) {
        pendingStore(context).edit { putBoolean(key, value) }
    }

    fun hasPendingBoolean(context: Context, key: String): Boolean =
        pendingStore(context).contains(key)

    fun readPendingBoolean(context: Context, key: String, def: Boolean): Boolean =
        pendingStore(context).getBoolean(key, def)

    /** Returns true when a pending offline write was consumed and sent to remote prefs. */
    fun clearPendingBoolean(context: Context, key: String) {
        pendingStore(context).edit { remove(key) }
    }

    fun consumePendingBoolean(context: Context, key: String, fallback: Boolean): Boolean {
        val pending = pendingStore(context)
        if (!pending.contains(key)) return false
        val value = pending.getBoolean(key, fallback)
        val service = XposedServiceHolder.service
        if (service != null) {
            runCatching {
                service.getRemotePreferences(REMOTE_PREFS_NAME)
                    .edit { putBoolean(key, value) }
            }.onFailure {
                Log.w(TAG, "Failed to flush pending Xposed preference $key", it)
                return false
            }
        }
        if (service == null) return false
        pending.edit { remove(key) }
        return true
    }
}
