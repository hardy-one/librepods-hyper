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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import kotlinx.coroutines.Job
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.bluetooth.AACPManager
import me.kavishdevar.librepods.data.HearingAidSettings
import me.kavishdevar.librepods.data.parseHearingAidSettingsResponse
import me.kavishdevar.librepods.data.sendHearingAidSettings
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
@OptIn(ExperimentalMaterial3Api::class, ExperimentalEncodingApi::class)
@Composable
fun HearingAidAdjustmentsScreen(viewModel: AirPodsViewModel) {
    val verticalScrollState = rememberScrollState()
    val state by viewModel.uiState.collectAsState()

    val debounceJob = remember { mutableStateOf<Job?>(null) }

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

    LaunchedEffect(state.hearingAidData) {
        parseHearingAidSettingsResponse(state.hearingAidData)?.let { parsed ->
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
            userEdited = false
        }
    }

    LaunchedEffect(
        userEdited,
        amplificationSliderValue.floatValue,
        balanceSliderValue.floatValue,
        toneSliderValue.floatValue,
        conversationBoostEnabled.value,
        ambientNoiseReductionSliderValue.floatValue,
        ownVoiceAmplification.floatValue
    ) {
        if (!userEdited) return@LaunchedEffect
        val amps = combineEarAmplifications(
            amplificationSliderValue.floatValue,
            balanceSliderValue.floatValue,
        )
        val hearingAidSettings = HearingAidSettings(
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
        Log.d(TAG, "Updated settings: $hearingAidSettings")
        sendHearingAidSettings(state.hearingAidData, hearingAidSettings, debounceJob, viewModel::setATTCharacteristicValue)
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
                userEdited = true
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
                userEdited = true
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
                userEdited = true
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
                userEdited = true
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
                userEdited = true
            },
            description = stringResource(R.string.conversation_boost_description)
        )

        Spacer(modifier = Modifier.height(bottomPadding))
    }
}
