package me.kavishdevar.librepods.presentation.screens

import androidx.compose.foundation.background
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.bluetooth.AACPManager
import me.kavishdevar.librepods.presentation.components.StyledList
import me.kavishdevar.librepods.presentation.components.StyledListItem
import me.kavishdevar.librepods.presentation.theme.DesignSystem
import me.kavishdevar.librepods.presentation.theme.LocalDesignSystem
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel


/**
 * CALL_MANAGEMENT_CONFIG byte[1]: `0x03` => mute/unmute is single press, `0x02` => mute/unmute
 * is double press. [flipped] is true when byte[1] == 0x02.
 */
internal fun isSinglePressAction(actionIsMuteUnmute: Boolean, flipped: Boolean): Boolean =
    actionIsMuteUnmute == !flipped

/**
 * Callback argument expected by AppNavGraph: `true` writes byte[1]=0x02 (mute/unmute is press
 * twice), `false` writes byte[1]=0x03 (mute/unmute is press once). Depends only on the edited
 * action and the tapped gesture, never on a possibly stale echoed device state.
 */
internal fun callControlFlippedValue(actionIsMuteUnmute: Boolean, selectedIsPressOnce: Boolean): Boolean =
    actionIsMuteUnmute != selectedIsPressOnce
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallControlScreen(viewModel: AirPodsViewModel, action: String, onCallControlValueChanged: (Boolean) -> Unit) {
    val state by viewModel.uiState.collectAsState()

    val m3eEnabled = LocalDesignSystem.current != DesignSystem.Apple
    val topPadding = if (m3eEnabled) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 84.dp
    val bottomPadding = if (m3eEnabled) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 12.dp

    val scrollState = rememberScrollState()

    val bytes =
        state.controlStates[AACPManager.Companion.ControlCommandIdentifiers.CALL_MANAGEMENT_CONFIG]?.take(
            2
        )?.toByteArray() ?: byteArrayOf(0x00, 0x00)
    val flipped = try {
        bytes[1] == 0x02.toByte()
    } catch (e: Exception) {
        false
    }

    val pressOnceText = stringResource(R.string.press_once)
    val pressTwiceText = stringResource(R.string.press_twice)
    val muteUnmuteText = stringResource(R.string.mute_unmute)

    val actionIsMuteUnmute = action == muteUnmuteText
    val singlePressAction = if (isSinglePressAction(actionIsMuteUnmute, flipped)) pressOnceText else pressTwiceText

    // Derived directly from collected state on every recomposition: no keyless `remember`.
    val pressOnceIsAction = singlePressAction == pressOnceText
    // Semantic mapping: selecting "Press Once" assigns that gesture to the edited action.
    val pressOnceFlippedValue = callControlFlippedValue(actionIsMuteUnmute, selectedIsPressOnce = true)
    val pressTwiceFlippedValue = callControlFlippedValue(actionIsMuteUnmute, selectedIsPressOnce = false)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .verticalScroll(scrollState)
            .padding(top = 8.dp)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(topPadding))

        StyledList {
            StyledListItem(
                name = pressOnceText,
                selected = pressOnceIsAction,
                onClick = {
                    onCallControlValueChanged(pressOnceFlippedValue)
                }
            )

            StyledListItem(
                name = pressTwiceText,
                selected = !pressOnceIsAction,
                onClick = {
                    onCallControlValueChanged(pressTwiceFlippedValue)
                }
            )
        }

        Spacer(modifier = Modifier.height(bottomPadding))
    }
}
