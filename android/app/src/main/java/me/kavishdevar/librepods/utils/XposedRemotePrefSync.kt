package me.kavishdevar.librepods.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

object XposedRemotePrefSync {
    const val REMOTE_PREFS_NAME = "me.kavishdevar.librepods"
    const val PREF_MAC_ADDRESS = "mac_address"
    const val PREF_VENDOR_ID_HOOK = "vendor_id_hook"

    fun syncFromLocal(context: Context, preferences: SharedPreferences) {
        val service = XposedServiceHolder.service ?: return
        val remote = service.getRemotePreferences(REMOTE_PREFS_NAME)
        val macAddress = preferences.getString(PREF_MAC_ADDRESS, "") ?: ""
        val pending = pendingStore(context)
        val pendingHook = pending.takeIf { it.contains(PREF_VENDOR_ID_HOOK) }
            ?.getBoolean(PREF_VENDOR_ID_HOOK, false)
        val vendorIdHook = pendingHook ?: preferences.getBoolean(PREF_VENDOR_ID_HOOK, false)
        remote.edit {
            putString(PREF_MAC_ADDRESS, macAddress)
            putBoolean(PREF_VENDOR_ID_HOOK, vendorIdHook)
        }
        if (pendingHook != null) pending.edit { remove(PREF_VENDOR_ID_HOOK) }
    }

    fun syncMacAddress(macAddress: String) {
        val service = XposedServiceHolder.service ?: return
        runCatching {
            service.getRemotePreferences(REMOTE_PREFS_NAME)
                .edit { putString(PREF_MAC_ADDRESS, macAddress) }
        }
    }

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
    fun consumePendingBoolean(context: Context, key: String, fallback: Boolean): Boolean {
        val pending = pendingStore(context)
        if (!pending.contains(key)) return false
        val value = pending.getBoolean(key, fallback)
        XposedServiceHolder.service?.getRemotePreferences(REMOTE_PREFS_NAME)
            ?.edit { putBoolean(key, value) }
        pending.edit { remove(key) }
        return XposedServiceHolder.service != null
    }
}
