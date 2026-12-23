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
import android.view.View
import android.widget.RemoteViews
import androidx.compose.material3.ExperimentalMaterial3Api
import me.kavishdevar.librepods.MainActivity
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.services.ServiceManager
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalMaterial3Api::class)
class BatteryWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val service = ServiceManager.getService()
        if (service != null) {
            service.updateBattery()
            return
        }

        // Service is not running: render a valid static fallback so the widget is never blank
        // and still opens the app when tapped.
        val views = RemoteViews(context.packageName, R.layout.battery_widget).apply {
            setOnClickPendingIntent(
                R.id.battery_widget,
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            setTextViewText(R.id.left_battery_widget, "--")
            setTextViewText(R.id.right_battery_widget, "--")
            setTextViewText(R.id.case_battery_widget, "--")
            setProgressBar(R.id.left_battery_progress, 100, 0, false)
            setProgressBar(R.id.right_battery_progress, 100, 0, false)
            setProgressBar(R.id.case_battery_progress, 100, 0, false)
            setViewVisibility(R.id.left_charging_icon, View.GONE)
            setViewVisibility(R.id.right_charging_icon, View.GONE)
            setViewVisibility(R.id.case_charging_icon, View.GONE)
            setViewVisibility(R.id.phone_battery_widget_container, View.GONE)
        }
        appWidgetManager.updateAppWidget(appWidgetIds, views)
    }
}
