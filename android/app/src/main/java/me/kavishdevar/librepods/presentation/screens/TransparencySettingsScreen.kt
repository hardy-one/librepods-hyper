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

package me.kavishdevar.librepods.presentation.screens

// import me.kavishdevar.librepods.utils.RadareOffsetFinder
import android.annotation.SuppressLint
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.milliseconds
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.TransparencySettings
import me.kavishdevar.librepods.data.parseTransparencySettingsResponse
import me.kavishdevar.librepods.data.sendTransparencySettingsNow
import me.kavishdevar.librepods.presentation.settings.DeviceEchoPolicy
import me.kavishdevar.librepods.presentation.components.StyledSlider
import me.kavishdevar.librepods.presentation.components.StyledToggle
import me.kavishdevar.librepods.presentation.settings.EarToneSettings
import me.kavishdevar.librepods.presentation.settings.combineEarAmplifications
import me.kavishdevar.librepods.presentation.settings.splitEarAmplifications
import me.kavishdevar.librepods.presentation.theme.DesignSystem
import me.kavishdevar.librepods.presentation.theme.LocalDesignSystem
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel
import kotlin.io.encoding.ExperimentalEncodingApi

private const val TAG = "TransparencySettings"

@SuppressLint("DefaultLocale")
@ExperimentalHazeMaterialsApi
@OptIn(ExperimentalMaterial3Api::class, ExperimentalEncodingApi::class, FlowPreview::class)
@Composable
fun TransparencySettingsScreen(viewModel: AirPodsViewModel) {
    val isDarkTheme = isSystemInDarkTheme()
    val textColor = if (isDarkTheme) Color.White else Color.Black
    val verticalScrollState = rememberScrollState()

    val trackColor = if (isDarkTheme) Color(0xFFB3B3B3) else Color(0xFF929491)
    val activeTrackColor = if (isDarkTheme) Color(0xFF007AFF) else Color(0xFF3C6DF5)
    val thumbColor = if (isDarkTheme) Color(0xFFFFFFFF) else Color(0xFFFFFFFF)

    val state by viewModel.uiState.collectAsState()

    val m3eEnabled = LocalDesignSystem.current != DesignSystem.Apple
    val topPadding = if (m3eEnabled) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 84.dp
    val bottomPadding = if (m3eEnabled) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 12.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .verticalScroll(verticalScrollState)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(topPadding))
        val backgroundColor = if (isDarkTheme) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)

        val enabled = rememberSaveable { mutableStateOf(false) }
        val amplificationSliderValue = rememberSaveable { mutableFloatStateOf(0.5f) }
        val balanceSliderValue = rememberSaveable { mutableFloatStateOf(0.5f) }
        val toneSliderValue = rememberSaveable { mutableFloatStateOf(0.5f) }
        val ambientNoiseReductionSliderValue = rememberSaveable { mutableFloatStateOf(0.0f) }
        val conversationBoostEnabled = rememberSaveable { mutableStateOf(false) }
        val eq = rememberSaveable(
            saver = Saver(
                save = { it.value.toList() },
                restore = { mutableStateOf(it.toFloatArray()) }
            )
        ) { mutableStateOf(FloatArray(8)) }
        val rightEQ = rememberSaveable(
            saver = Saver(
                save = { it.value.toList() },
                restore = { mutableStateOf(it.toFloatArray()) }
            )
        ) { mutableStateOf(FloatArray(8)) }
        var ownVoiceAmplification by remember { mutableStateOf<Float?>(null) }
        var earToneSettings by remember {
            mutableStateOf(
                EarToneSettings(
                    leftTone = 0f,
                    rightTone = 0f,
                    leftConversationBoost = false,
                    rightConversationBoost = false,
                    leftAmbientNoiseReduction = 0f,
                    rightAmbientNoiseReduction = 0f,
                )
            )
        }
        var userEdited by remember { mutableStateOf(false) }
        var lastEditAtMillis by remember { mutableLongStateOf(0L) }
        var editGeneration by remember { mutableLongStateOf(0L) }
        var lastSent by remember { mutableStateOf<TransparencySettings?>(null) }
        val pendingSettings = remember { AtomicReference<TransparencySettings?>(null) }

        fun markEdited() {
            userEdited = true
            lastEditAtMillis = System.currentTimeMillis()
            editGeneration++
        }
        val phoneMediaEQ = rememberSaveable(
            saver = Saver(
                save = { it.value.toList() },
                restore = { mutableStateOf(it.toFloatArray()) }
            )
        ) { mutableStateOf(FloatArray(8) { 0.5f }) }

        LaunchedEffect(Unit) {
            snapshotFlow {
                if (!userEdited) {
                    null
                } else {
                    val amps = combineEarAmplifications(
                        amplificationSliderValue.floatValue,
                        balanceSliderValue.floatValue,
                    )
                    TransparencySettings(
                        enabled = enabled.value,
                        leftEQ = eq.value,
                        rightEQ = rightEQ.value,
                        leftAmplification = amps.left,
                        rightAmplification = amps.right,
                        leftTone = earToneSettings.leftTone,
                        rightTone = earToneSettings.rightTone,
                        leftConversationBoost = earToneSettings.leftConversationBoost,
                        rightConversationBoost = earToneSettings.rightConversationBoost,
                        leftAmbientNoiseReduction = earToneSettings.leftAmbientNoiseReduction,
                        rightAmbientNoiseReduction = earToneSettings.rightAmbientNoiseReduction,
                        netAmplification = amplificationSliderValue.floatValue,
                        balance = balanceSliderValue.floatValue,
                        ownVoiceAmplification = ownVoiceAmplification
                    )
                }
            }
                .distinctUntilChanged()
                .filterNotNull()
                .onEach { pendingSettings.set(it) }
                .debounce(100.milliseconds)
                .collect { settings ->
                    if (!pendingSettings.compareAndSet(settings, null)) return@collect
                    Log.d(TAG, "Updated settings: $settings")
                    lastSent = settings
                    sendTransparencySettingsNow(viewModel::setATTCharacteristicValue, settings)
                }
        }

        DisposableEffect(Unit) {
            onDispose {
                pendingSettings.getAndSet(null)?.let { pending ->
                    Log.d(TAG, "Flushing pending settings on dispose: $pending")
                    sendTransparencySettingsNow(viewModel::setATTCharacteristicValue, pending)
                }
            }
        }

        LaunchedEffect(state.transparencyData) {
            if (state.transparencyData.size < 100) return@LaunchedEffect
            val parsedSettings = parseTransparencySettingsResponse(data = state.transparencyData) ?: return@LaunchedEffect
            val generation = editGeneration
            when (val decision = DeviceEchoPolicy.decide(parsedSettings, lastSent, lastEditAtMillis.takeIf { userEdited }, System.currentTimeMillis())) {
                DeviceEchoPolicy.Decision.Ignore -> return@LaunchedEffect
                is DeviceEchoPolicy.Decision.ApplyAfter -> delay(decision.delayMillis)
            }
            if (!DeviceEchoPolicy.canApply(generation, editGeneration)) return@LaunchedEffect
            if (lastSent == parsedSettings) return@LaunchedEffect
            pendingSettings.set(null)
            Log.d(TAG, "Initial transparency settings: $parsedSettings")
            userEdited = false
            val amplification = splitEarAmplifications(
                parsedSettings.leftAmplification,
                parsedSettings.rightAmplification,
            )
            enabled.value = parsedSettings.enabled
            amplificationSliderValue.floatValue = amplification.netAmplification
            balanceSliderValue.floatValue = amplification.balance
            toneSliderValue.floatValue = parsedSettings.leftTone
            ambientNoiseReductionSliderValue.floatValue = parsedSettings.leftAmbientNoiseReduction
            conversationBoostEnabled.value = parsedSettings.leftConversationBoost
            eq.value = parsedSettings.leftEQ.copyOf()
            rightEQ.value = parsedSettings.rightEQ.copyOf()
            ownVoiceAmplification = parsedSettings.ownVoiceAmplification
            earToneSettings = EarToneSettings(
                leftTone = parsedSettings.leftTone,
                rightTone = parsedSettings.rightTone,
                leftConversationBoost = parsedSettings.leftConversationBoost,
                rightConversationBoost = parsedSettings.rightConversationBoost,
                leftAmbientNoiseReduction = parsedSettings.leftAmbientNoiseReduction,
                rightAmbientNoiseReduction = parsedSettings.rightAmbientNoiseReduction,
            )
        }

        if (state.vendorIdHook) {
            StyledToggle(
                label = stringResource(R.string.transparency_mode),
                checked = enabled.value,
                description = stringResource(R.string.customize_transparency_mode_description),
                onCheckedChange = {
                    enabled.value = it
                    markEdited()
                }
            )
            Spacer(modifier = Modifier.height(4.dp))
            StyledSlider(
                label = stringResource(R.string.amplification),
                valueRange = -1f..1f,
                value = amplificationSliderValue.floatValue,
                onValueChange = {
                    amplificationSliderValue.floatValue = it
                    markEdited()
                },
                startIcon = "􀊥",
                endIcon = "􀊩",
                independent = true
            )

            StyledSlider(
                label = stringResource(R.string.balance),
                valueRange = -2f..2f,
                value = balanceSliderValue.floatValue,
                onValueChange = {
                    balanceSliderValue.floatValue = it
                    markEdited()
                },
                snapPoints = listOf(-1f, 0f, 1f),
                startLabel = stringResource(R.string.left),
                endLabel = stringResource(R.string.right),
                independent = true,
            )

            StyledSlider(
                label = stringResource(R.string.tone),
                valueRange = -1f..1f,
                value = toneSliderValue.floatValue,
                onValueChange = {
                    toneSliderValue.floatValue = it
                    earToneSettings = earToneSettings.withLeftTone(it)
                    markEdited()
                },
                startLabel = stringResource(R.string.darker),
                endLabel = stringResource(R.string.brighter),
                independent = true,
            )

            StyledSlider(
                label = stringResource(R.string.ambient_noise_reduction),
                valueRange = 0f..1f,
                value = ambientNoiseReductionSliderValue.floatValue,
                onValueChange = {
                    ambientNoiseReductionSliderValue.floatValue = it
                    earToneSettings = earToneSettings.withLeftAmbientNoiseReduction(it)
                    markEdited()
                },
                startLabel = stringResource(R.string.less),
                endLabel = stringResource(R.string.more),
                independent = true,
            )

            StyledToggle(
                label = stringResource(R.string.conversation_boost),
                checked = conversationBoostEnabled.value,
                description = stringResource(R.string.conversation_boost_description),
                onCheckedChange = {
                    conversationBoostEnabled.value = it
                    earToneSettings = earToneSettings.withLeftConversationBoost(it)
                    markEdited()
                }
            )

            Text(
                text = stringResource(R.string.equalizer),
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor.copy(alpha = 0.6f),
                    fontFamily = FontFamily(Font(R.font.sf_pro))
                ),
                modifier = Modifier.padding(16.dp, bottom = 4.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(backgroundColor, RoundedCornerShape(28.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                for (i in 0 until 8) {
                    val eqValue = remember(eq.value[i]) { mutableFloatStateOf(eq.value[i]) }
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                    ) {
                        Text(
                            text = String.format("%.2f", eqValue.floatValue),
                            fontSize = 12.sp,
                            color = textColor,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )

                        Slider(
                            value = eqValue.floatValue,
                            onValueChange = { newVal ->
                                eqValue.floatValue = newVal
                                val newEQ = eq.value.copyOf()
                                newEQ[i] = eqValue.floatValue
                                eq.value = newEQ
                                markEdited()
                            },
                            valueRange = 0f..100f,
                            modifier = Modifier
                                .fillMaxWidth(0.9f)
                                .height(36.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = thumbColor,
                                activeTrackColor = activeTrackColor,
                                inactiveTrackColor = trackColor
                            ),
                            thumb = {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .shadow(4.dp, CircleShape)
                                        .background(thumbColor, CircleShape)
                                )
                            },
                            track = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(12.dp),
                                    contentAlignment = Alignment.CenterStart
                                )
                                {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .background(trackColor, RoundedCornerShape(4.dp))
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(eqValue.floatValue / 100f)
                                            .height(4.dp)
                                            .background(
                                                activeTrackColor,
                                                RoundedCornerShape(4.dp)
                                            )
                                    )
                                }
                            }
                        )

                        Text(
                            text = stringResource(R.string.band_label, i + 1),
                            fontSize = 12.sp,
                            color = textColor,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        Spacer(modifier = Modifier.height(bottomPadding))
    }
}
