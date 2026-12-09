package dev.sk2andy.materialbrowser.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.sk2andy.materialbrowser.shared.ui.settings.SettingsRouter

@Composable
internal fun SettingsBackRouter(
    destination: SettingsDestination,
    onDestinationChanged: (SettingsDestination) -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    parentDestination: SettingsDestination = SettingsBackRules.parentDestination(destination),
    content: @Composable (SettingsDestination) -> Unit,
) {
    val backState = rememberNativeScreenBackState()
    var committedParent by remember { mutableStateOf<SettingsDestination?>(null) }
    LaunchedEffect(destination) {
        if (committedParent != destination) committedParent = null
    }
    NativeScreenBackHandler(
        state = backState,
        enabled = backEnabled && destination != SettingsDestination.Home,
        onBack = {
            // NativeScreenBackHandler completes animated gestures at 1 before calling onBack.
            committedParent = parentDestination.takeIf { backState.progress.value == 1f }
            onDestinationChanged(parentDestination)
        },
    )
    SettingsRouter(
        destination = destination,
        modifier = modifier,
        skipDestinationAnimation = destination == committedParent,
        backPreviewDestination = parentDestination.takeIf {
            destination != SettingsDestination.Home && backState.progress.value > 0f
        },
        destinationModifier = Modifier.predictiveBackSurface(
            progress = backState.progress.value,
            swipeEdgeSign = backState.swipeEdgeSign,
        ),
        content = content,
    )
}
