/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

@file:OptIn(ExperimentalEncodingApi::class)

package me.kavishdevar.librepods.presentation.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.bluetooth.AACPManager
import me.kavishdevar.librepods.services.AirPodsService
import me.kavishdevar.librepods.services.ServiceManager
import me.kavishdevar.librepods.services.ACTION_SET_ANC_MODE_FROM_WIDGET
import me.kavishdevar.librepods.utils.WidgetAncRequest
import kotlin.io.encoding.ExperimentalEncodingApi

class NoiseControlWidget : AppWidgetProvider() {
    companion object {
        private fun clickIntent(context: Context, mode: Int, requestCode: Int): PendingIntent {
            val intent = Intent(context, NoiseControlWidget::class.java).apply {
                action = "ACTION_SET_ANC_MODE"
                putExtra("ANC_MODE", mode)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /** Single source of truth for widget RemoteViews, shared with Service refreshes. */
        fun buildRemoteViews(
            context: Context,
            ancStatus: Int,
            allowOffMode: Boolean
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.listening_mode_widget)
            views.setOnClickPendingIntent(R.id.widget_off_button, clickIntent(context, 1, 0))
            views.setOnClickPendingIntent(R.id.widget_transparency_button, clickIntent(context, 3, 1))
            views.setOnClickPendingIntent(R.id.widget_adaptive_button, clickIntent(context, 4, 2))
            views.setOnClickPendingIntent(R.id.widget_anc_button, clickIntent(context, 2, 3))

            views.setInt(
                R.id.widget_off_button,
                "setBackgroundResource",
                if (ancStatus == 1) R.drawable.widget_button_checked_shape_start else R.drawable.widget_button_shape_start
            )
            views.setInt(
                R.id.widget_transparency_button,
                "setBackgroundResource",
                if (ancStatus == 3) (if (allowOffMode) R.drawable.widget_button_checked_shape_middle else R.drawable.widget_button_checked_shape_start) else (if (allowOffMode) R.drawable.widget_button_shape_middle else R.drawable.widget_button_shape_start)
            )
            views.setInt(
                R.id.widget_adaptive_button,
                "setBackgroundResource",
                if (ancStatus == 4) R.drawable.widget_button_checked_shape_middle else R.drawable.widget_button_shape_middle
            )
            views.setInt(
                R.id.widget_anc_button,
                "setBackgroundResource",
                if (ancStatus == 2) R.drawable.widget_button_checked_shape_end else R.drawable.widget_button_shape_end
            )
            views.setViewVisibility(
                R.id.widget_off_button, if (allowOffMode) View.VISIBLE else View.GONE
            )
            val density = context.resources.displayMetrics.density
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutMargin(
                    R.id.widget_transparency_button,
                    RemoteViews.MARGIN_START,
                    if (allowOffMode) 2f else 12f,
                    TypedValue.COMPLEX_UNIT_DIP
                )
            } else {
                views.setViewPadding(
                    R.id.widget_transparency_button,
                    ((if (allowOffMode) 2f else 12f) * density).toInt(),
                    (12f * density).toInt(),
                    (2f * density).toInt(),
                    (12f * density).toInt()
                )
            }
            return views
        }

        fun allowOffMode(
            reportedValue: ByteArray?,
            localPreference: Boolean
        ): Boolean = WidgetAncRequest.shouldAllowOffMode(reportedValue, localPreference)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val service = ServiceManager.getService()
        val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val ancStatus = service?.getANC() ?: 0
        val allowOffModeValue = service?.aacpManager?.controlCommandStatusList
            ?.find { it.identifier == AACPManager.Companion.ControlCommandIdentifiers.ALLOW_OFF_OPTION }
        val allowOffMode = allowOffMode(
            allowOffModeValue?.value,
            preferences.getBoolean("off_listening_mode", true)
        )
        val views = buildRemoteViews(context, ancStatus, allowOffMode)

        appWidgetManager.updateAppWidget(appWidgetIds, views)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "ACTION_SET_ANC_MODE") {
            val mode = intent.getIntExtra("ANC_MODE", 1)
            Log.d("NoiseControlWidget", "Setting ANC mode to $mode")
            val service = ServiceManager.getService()

            if (service == null) {
                Log.d("NoiseControlWidget", "Service unavailable, starting AirPodsService for ANC mode $mode")
                val serviceIntent = Intent(context, AirPodsService::class.java).apply {
                    action = ACTION_SET_ANC_MODE_FROM_WIDGET
                    putExtra("ANC_MODE", mode)
                }
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent)
                    } else {
                        context.startService(serviceIntent)
                    }
                }.onFailure {
                    Log.w("NoiseControlWidget", "Failed to start AirPodsService for ANC mode $mode", it)
                }
                return
            }

            service.aacpManager
                .sendControlCommand(
                    AACPManager.Companion.ControlCommandIdentifiers.LISTENING_MODE.value,
                    mode.toByte()
                )
        }
    }
}
