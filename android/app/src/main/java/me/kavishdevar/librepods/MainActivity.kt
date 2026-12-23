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

package me.kavishdevar.librepods

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Context.MODE_PRIVATE
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.android.play.core.review.ReviewManagerFactory
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import me.kavishdevar.librepods.data.AirPodsNotifications
import me.kavishdevar.librepods.data.ControlCommandRepository
import me.kavishdevar.librepods.presentation.navigation.NavigationRoot
import me.kavishdevar.librepods.presentation.theme.DESIGN_SYSTEM_PREF
import me.kavishdevar.librepods.presentation.theme.LibrePodsTheme
import me.kavishdevar.librepods.presentation.theme.readDesignSystem
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel
import me.kavishdevar.librepods.services.AirPodsService
import me.kavishdevar.librepods.utils.XposedState
import kotlin.io.encoding.ExperimentalEncodingApi

//@AndroidEntryPoint
@ExperimentalMaterial3Api
class MainActivity : ComponentActivity() {
    companion object {
        init {
            if (XposedState.isAvailable && XposedState.bluetoothScopeEnabled) {
                System.loadLibrary("l2c_fcr_hook")
            }
        }
    }

    private val airPodsViewModel: AirPodsViewModel by viewModels()
    private var serviceConnection: ServiceConnection? = null
    private var boundToService = false

    private fun bindAirPodsService() {
        if (boundToService) return
        val applicationContext = applicationContext
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (serviceConnection !== this) return
                val binder = service as? AirPodsService.LocalBinder ?: return
                val airPodsService = binder.getService()
                val preferences = applicationContext.getSharedPreferences("settings", MODE_PRIVATE)
                airPodsViewModel.init(
                    service = airPodsService,
                    controlRepo = ControlCommandRepository(airPodsService.aacpManager),
                    sharedPreferences = preferences,
                    appContext = applicationContext,
                )

                if (!preferences.contains("first_connection_successful_time")) {
                    preferences.edit {
                        putLong("first_connection_successful_time", System.currentTimeMillis())
                    }
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                Log.d("MainActivity", "Service disconnected")
            }
        }

        applicationContext.startForegroundService(Intent(applicationContext, AirPodsService::class.java))
        val requested = applicationContext.bindService(
            Intent(applicationContext, AirPodsService::class.java),
            connection,
            Context.BIND_AUTO_CREATE,
        )
        if (requested) {
            serviceConnection = connection
            boundToService = true
        } else {
            Log.e("MainActivity", "Failed to bind AirPodsService")
        }
    }

    private fun unbindAirPodsService() {
        val connection = serviceConnection ?: return
        serviceConnection = null
        if (boundToService) {
            boundToService = false
            try {
                applicationContext.unbindService(connection)
                Log.d("MainActivity", "Unbound service")
            } catch (e: Exception) {
                Log.e("MainActivity", "Error while unbinding service: $e")
            }
        }
    }

    private fun handleOnboardingComplete() {
        getSharedPreferences("settings", MODE_PRIVATE).edit {
            putBoolean("onboarding_complete", true)
        }
        bindAirPodsService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val sharedPreferences = LocalContext.current.getSharedPreferences("settings", MODE_PRIVATE)
            val designSystem = remember { mutableStateOf(readDesignSystem(sharedPreferences)) }

            val sharedPreferenceChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                when (key) {
                    DESIGN_SYSTEM_PREF, "m3e_enabled" -> designSystem.value = readDesignSystem(prefs)
                }
            }

            DisposableEffect(Unit) {
                sharedPreferences.registerOnSharedPreferenceChangeListener(sharedPreferenceChangeListener)
                onDispose {
                    sharedPreferences.unregisterOnSharedPreferenceChangeListener(sharedPreferenceChangeListener)
                }
            }
            LibrePodsTheme(
                designSystem = designSystem.value
            ) {
//                For demo screenshots
//                val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
//                windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
//                windowInsetsController.hide(WindowInsetsCompat.Type.statusBars())

                Main(
                    airPodsViewModel = airPodsViewModel,
                    onOnboardingComplete = ::handleOnboardingComplete,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val onboardingComplete = getSharedPreferences("settings", MODE_PRIVATE)
            .getBoolean("onboarding_complete", false)
        if (onboardingComplete) {
            bindAirPodsService()
        }
    }

    override fun onStop() {
        unbindAirPodsService()
        super.onStop()
    }

    override fun onDestroy() {
        unbindAirPodsService()
        sendBroadcast(Intent(AirPodsNotifications.DISCONNECT_RECEIVERS).setPackage(packageName))
        super.onDestroy()
    }
}

@ExperimentalHazeMaterialsApi
@SuppressLint("MissingPermission", "InlinedApi", "UnspecifiedRegisterReceiverFlag")
@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun Main(
    airPodsViewModel: AirPodsViewModel = viewModel(),
    onOnboardingComplete: () -> Unit = {},
) {
    val context = LocalContext.current
    val sharedPreferences = context.getSharedPreferences("settings", MODE_PRIVATE)

    LaunchedEffect(Unit) {
        if (BuildConfig.PLAY_BUILD) {
            val now = System.currentTimeMillis()
            val firstConn =
                sharedPreferences.getLong("first_connection_successful_time", 0L)

            val alreadyPrompted =
                sharedPreferences.getBoolean("review_prompted", false)

            val oneDay = 24 * 60 * 60 * 1000L

            if (
                firstConn != 0L &&
                !alreadyPrompted &&
                (now - firstConn) > oneDay
            ) {
                triggerReviewFlow(context as? Activity ?: return@LaunchedEffect)

                sharedPreferences.edit {
                    putBoolean("review_prompted", true)
                }
            }
        }
    }

    val onboardingComplete = sharedPreferences.getBoolean("onboarding_complete", false)

    NavigationRoot(
//        showReleaseNotes = !releaseNotesShown,
//        updatesShown = { sharedPreferences.edit { putBoolean(releaseNotesShownPrefKey, true) } },
        showOnboarding = !onboardingComplete,
        onboardingComplete = onOnboardingComplete,
        airPodsViewModel = airPodsViewModel
    )
}

private fun triggerReviewFlow(activity: Activity) {
    val manager = ReviewManagerFactory.create(activity)
    val request = manager.requestReviewFlow()
    request.addOnCompleteListener { task ->
        if (task.isSuccessful) {
            val reviewInfo = task.result
            manager.launchReviewFlow(activity, reviewInfo)
        }
    }
}
