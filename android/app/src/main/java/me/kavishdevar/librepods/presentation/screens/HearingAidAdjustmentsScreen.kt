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

import android.annotation.SuppressLint
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import me.kavishdevar.librepods.bluetooth.AACPManager
import me.kavishdevar.librepods.data.HearingAidSettings
import me.kavishdevar.librepods.data.parseHearingAidSettingsResponse
import me.kavishdevar.librepods.data.sendHearingAidSettingsNow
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

private const val TAG = "HearingAidAdjustments"

@SuppressLint("DefaultLocale")
@ExperimentalHazeMaterialsApi
@OptIn(ExperimentalMaterial3Api::class, ExperimentalEncodingApi::class, FlowPreview::class)
@Composable
fun HearingAidAdjustmentsScreen(viewModel: AirPodsViewModel) {
    val verticalScrollState = rememberScrollState()
    val state by viewModel.uiState.collectAsState()

    val pendingSettings = remember { AtomicReference<HearingAidSettings?>(null) }
    val latestData = rememberUpdatedState(state.hearingAidData)

    val amplificationSliderValue = rememberSaveable { mutableFloatStateOf(0f) }
    val balanceSliderValue = rememberSaveable { mutableFloatStateOf(0f) }
    val toneSliderValue = rememberSaveable { mutableFloatStateOf(0f) }
    val ambientNoiseReductionSliderValue = rememberSaveable { mutableFloatStateOf(0f) }
    val conversationBoostEnabled = rememberSaveable { mutableStateOf(false) }
    val leftEQ = rememberSaveable(
        saver = androidx.compose.runtime.saveable.Saver(
            save = { it.value.toList() },
            restore = { mutableStateOf(it.toFloatArray()) }
        )
    ) { mutableStateOf(FloatArray(8)) }
    val rightEQ = rememberSaveable(
        saver = androidx.compose.runtime.saveable.Saver(
            save = { it.value.toList() },
            restore = { mutableStateOf(it.toFloatArray()) }
        )
    ) { mutableStateOf(FloatArray(8)) }
    val ownVoiceAmplification = rememberSaveable { mutableFloatStateOf(0.5f) }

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
    var lastSent by remember { mutableStateOf<HearingAidSettings?>(null) }

    fun markEdited() {
        userEdited = true
        lastEditAtMillis = System.currentTimeMillis()
        editGeneration++
    }

    LaunchedEffect(state.hearingAidData) {
        val parsed = parseHearingAidSettingsResponse(state.hearingAidData) ?: return@LaunchedEffect
        val generation = editGeneration
        when (val decision = DeviceEchoPolicy.decide(parsed, lastSent, lastEditAtMillis.takeIf { userEdited }, System.currentTimeMillis())) {
            DeviceEchoPolicy.Decision.Ignore -> return@LaunchedEffect
            is DeviceEchoPolicy.Decision.ApplyAfter -> delay(decision.delayMillis)
        }
        if (!DeviceEchoPolicy.canApply(generation, editGeneration)) return@LaunchedEffect
        if (lastSent == parsed) return@LaunchedEffect
        pendingSettings.set(null)
        userEdited = false
        val amplification = splitEarAmplifications(parsed.leftAmplification, parsed.rightAmplification)
        amplificationSliderValue.floatValue = amplification.netAmplification
        balanceSliderValue.floatValue = amplification.balance
        toneSliderValue.floatValue = parsed.leftTone
        ambientNoiseReductionSliderValue.floatValue = parsed.leftAmbientNoiseReduction
        conversationBoostEnabled.value = parsed.leftConversationBoost
        leftEQ.value = parsed.leftEQ.copyOf()
        rightEQ.value = parsed.rightEQ.copyOf()
        ownVoiceAmplification.floatValue = parsed.ownVoiceAmplification
        earToneSettings = EarToneSettings(
            leftTone = parsed.leftTone,
            rightTone = parsed.rightTone,
            leftConversationBoost = parsed.leftConversationBoost,
            rightConversationBoost = parsed.rightConversationBoost,
            leftAmbientNoiseReduction = parsed.leftAmbientNoiseReduction,
            rightAmbientNoiseReduction = parsed.rightAmbientNoiseReduction,
        )
    }
    LaunchedEffect(Unit) {
        snapshotFlow {
            if (!userEdited) {
                null
            } else {
                val amps = combineEarAmplifications(
                    amplificationSliderValue.floatValue,
                    balanceSliderValue.floatValue,
                )
                HearingAidSettings(
                    leftEQ = leftEQ.value,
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
                    ownVoiceAmplification = ownVoiceAmplification.floatValue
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
                if (sendHearingAidSettingsNow(latestData.value, settings, viewModel::setATTCharacteristicValue)) {
                    lastSent = settings
                }
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingSettings.getAndSet(null)?.let { pending ->
                Log.d(TAG, "Flushing pending settings on dispose: $pending")
                sendHearingAidSettingsNow(latestData.value, pending, viewModel::setATTCharacteristicValue)
            }
        }
    }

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
            independent = true,
        )

        StyledToggle(
            label = stringResource(R.string.swipe_to_control_amplification),
            checked = state.controlStates[AACPManager.Companion.ControlCommandIdentifiers.HPS_GAIN_SWIPE]?.getOrNull(0) == 0x01.toByte(),
            onCheckedChange = { viewModel.setControlCommandBoolean(AACPManager.Companion.ControlCommandIdentifiers.HPS_GAIN_SWIPE, it) },
            description = stringResource(R.string.swipe_amplification_description)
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
            onCheckedChange = {
                conversationBoostEnabled.value = it
                earToneSettings = earToneSettings.withLeftConversationBoost(it)
                markEdited()
            },
            description = stringResource(R.string.conversation_boost_description)
        )

        Spacer(modifier = Modifier.height(bottomPadding))
    }
}
