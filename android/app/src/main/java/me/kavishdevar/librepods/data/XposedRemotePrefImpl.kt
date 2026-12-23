package me.kavishdevar.librepods.data

import android.content.Context
import androidx.core.content.edit
import me.kavishdevar.librepods.utils.XposedRemotePrefSync
import me.kavishdevar.librepods.utils.XposedServiceHolder

class XposedRemotePrefImpl(
    private val context: Context? = null
) : XposedRemotePref {
    private val appContext: Context?
        get() = context ?: runCatching {
            Class.forName("android.app.ActivityThread")
                .getDeclaredMethod("currentApplication")
                .invoke(null) as? Context
        }.getOrNull()?.applicationContext

    override fun isAvailable(): Boolean {
        return XposedServiceHolder.service != null
    }

    override fun getBoolean(key: String, def: Boolean): Boolean {
        val s = XposedServiceHolder.service ?: return def
        val remoteValue = s.getRemotePreferences(XposedRemotePrefSync.REMOTE_PREFS_NAME)
            .getBoolean(key, def)
        val currentContext = appContext
        if (key == XposedRemotePrefSync.PREF_VENDOR_ID_HOOK && currentContext != null &&
            XposedRemotePrefSync.hasPendingBoolean(currentContext, key)
        ) {
            return XposedRemotePrefSync.readPendingBoolean(currentContext, key, def)
        }
        return remoteValue
    }

    override fun putBoolean(key: String, value: Boolean) {
        val currentContext = appContext
        if (XposedServiceHolder.service == null) {
            if (currentContext != null) {
                XposedRemotePrefSync.persistPendingBoolean(currentContext, key, value)
            }
            return
        }
        if (currentContext != null && XposedRemotePrefSync.consumePendingBoolean(currentContext, key, value)) {
            return
        }
        val remote = XposedServiceHolder.service?.getRemotePreferences(XposedRemotePrefSync.REMOTE_PREFS_NAME)
            ?: return
        remote.edit { putBoolean(key, value) }
    }
}
