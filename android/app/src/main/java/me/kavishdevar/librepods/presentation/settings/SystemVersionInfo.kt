package me.kavishdevar.librepods.presentation.settings

import android.annotation.SuppressLint
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Formats an Android SDK version for display without touching API 36 fields on older devices.
 * [sdkInt] is the value of [Build.VERSION.SDK_INT] on the running device; [fullSdkInt] may be
 * supplied on API 36+ where `Build.VERSION.SDK_INT_FULL` exists.
 */
fun formatSystemVersionText(
    sdkInt: Int,
    fullSdkInt: Int? = null,
    buildId: String = Build.ID
): String {
    return "$buildId (SDK ${formatSdkVersionLabel(sdkInt, fullSdkInt)})"
}

fun formatSdkVersionLabel(sdkInt: Int, fullSdkInt: Int?): String =
    (if (sdkInt >= 36) fullSdkInt?.takeIf { it >= sdkInt } else null)?.toString() ?: sdkInt.toString()

/** Returns the display string for the running device's SDK level. */
fun currentSdkVersionLabel(): String = formatSdkVersionLabel(
    Build.VERSION.SDK_INT,
    if (Build.VERSION.SDK_INT >= 36) FullSdkIntProvider.read() else null
)

/** Kept in its own class so API < 36 never verifies or resolves the SDK_INT_FULL field. */
@RequiresApi(36)
private object FullSdkIntProvider {
    @SuppressLint("NewApi")
    fun read(): Int = Build.VERSION.SDK_INT_FULL
}
