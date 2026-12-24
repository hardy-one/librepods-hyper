package me.kavishdevar.librepods.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import me.kavishdevar.librepods.utils.XposedRemotePrefSync
import me.kavishdevar.librepods.utils.XposedServiceHolder

class XposedRemotePrefImpl(
    private val context: Context? = null
) : XposedRemotePref {
    companion object {
        const val LOCAL_PREFS_NAME = "settings"
        const val PREF_VENDOR_ID_HOOK = XposedRemotePrefSync.PREF_VENDOR_ID_HOOK

        /** Local settings are the authoritative mirror for vendor_id_hook. */
        fun resolveBoolean(
            localPreferences: SharedPreferences,
            pending: SharedPreferences,
            remotePreferences: SharedPreferences?,
            key: String,
            def: Boolean
        ): Boolean = XposedRemotePrefSync.resolveLocalBoolean(localPreferences, pending, key, def)
            ?: remotePreferences?.getBoolean(key, def) ?: def

        data class PutResult(
            val localPreferences: SharedPreferences?,
            val shouldWriteRemote: Boolean,
            val value: Boolean,
            val shouldPersistPending: Boolean
        )

        /** Every put writes the newest value locally, then to remote (if online) or pending. */
        fun planPut(
            localPreferences: SharedPreferences?,
            serviceOnline: Boolean,
            key: String,
            value: Boolean
        ): PutResult = PutResult(
            localPreferences = localPreferences,
            shouldWriteRemote = serviceOnline,
            value = value,
            shouldPersistPending = !serviceOnline
        )
    }

    private val appContext: Context?
        get() = context ?: runCatching {
            Class.forName("android.app.ActivityThread")
                .getDeclaredMethod("currentApplication")
                .invoke(null) as? Context
        }.getOrNull()?.applicationContext

    private fun localPreferences(): SharedPreferences? =
        appContext?.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE)

    override fun isAvailable(): Boolean {
        return XposedServiceHolder.service != null
    }

    override fun getBoolean(key: String, def: Boolean): Boolean {
        val currentContext = appContext
        val local = localPreferences()
        val pending = currentContext?.getSharedPreferences("xposed_remote_pending", Context.MODE_PRIVATE)
        if (key == PREF_VENDOR_ID_HOOK && local != null && pending != null) {
            val value = XposedRemotePrefSync.resolveLocalBoolean(local, pending, key, def)
            if (value != null) return value
        }
        val remote = XposedServiceHolder.service
            ?.getRemotePreferences(XposedRemotePrefSync.REMOTE_PREFS_NAME)
        return remote?.getBoolean(key, def) ?: def
    }

    override fun putBoolean(key: String, value: Boolean) {
        val currentContext = appContext
        val plan = planPut(localPreferences(), XposedServiceHolder.service != null, key, value)
        plan.localPreferences?.edit { putBoolean(key, plan.value) }
        if (plan.shouldPersistPending && currentContext != null) {
            XposedRemotePrefSync.persistPendingBoolean(currentContext, key, plan.value)
        }
        if (!plan.shouldWriteRemote) return
        val remote = XposedServiceHolder.service?.getRemotePreferences(XposedRemotePrefSync.REMOTE_PREFS_NAME)
            ?: return
        remote.edit { putBoolean(key, plan.value) }
        if (currentContext != null) {
            XposedRemotePrefSync.clearPendingBoolean(currentContext, key)
        }
    }
}
