package io.github.seijikohara.femto.ui.home.components

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Minus
import com.composables.icons.lucide.Plus
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.volume.MediaVolume
import io.github.seijikohara.femto.data.volume.VolumeStep
import io.github.seijikohara.femto.ui.locale.LtrLayout
import io.github.seijikohara.femto.ui.locale.asciiStringResource
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.MirroredIcons
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import kotlinx.coroutines.delay

private val VolumeButtonSize = 96.dp
private val VolumeButtonGap = 12.dp
private val VolumeGlyphSize = 40.dp
private val VolumeBarHeight = 10.dp

// The panel leaves by itself once the driver is done, so it never stays over the map.
private const val IDLE_CLOSE_MS = 5_000L

// Holding plus or minus: the first repeat waits long enough that a slow tap is one step, and the repeats are slow
// enough to let go at the volume wanted.
private const val HOLD_DELAY_MS = 500L
private const val HOLD_REPEAT_MS = 200L

// A tap on the Volume button is also a tap outside the panel, which closes it as the finger lands.
private const val SAME_TAP_MS = 400L

/** Whether the volume panel is open. A tap on its button closes an open panel instead of opening it again. */
internal class VolumePopupState(
    private val nowMs: () -> Long = SystemClock::uptimeMillis,
) {
    var expanded: Boolean by mutableStateOf(false)
        private set
    private var closedAtMs: Long? = null

    fun close() {
        if (expanded) closedAtMs = nowMs()
        expanded = false
    }

    fun toggle() {
        val closedByThisTap = closedAtMs?.let { nowMs() - it < SAME_TAP_MS } ?: false
        if (expanded) close() else expanded = !closedByThisTap
    }
}

/** The dock's volume panel, beside the button it opens from. A tap outside it, or no press for a while, closes it. */
@Composable
internal fun VolumePopup(
    expanded: Boolean,
    volume: MediaVolume,
    onStep: (VolumeStep) -> Unit,
    onDismiss: () -> Unit,
) = DropdownMenuPopup(
    expanded = expanded,
    onDismissRequest = onDismiss,
    // A popup that takes the focus brings the system bars back, and the dock then moves under the finger.
    properties = PopupProperties(focusable = false),
) {
    BackHandler { onDismiss() }
    var presses by remember { mutableIntStateOf(0) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    // Longer, or never, for a user whose accessibility settings ask for more time.
    val idleMs =
        LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
            originalTimeoutMillis = IDLE_CLOSE_MS,
            containsIcons = true,
            containsText = true,
            containsControls = true,
        ) ?: IDLE_CLOSE_MS
    LaunchedEffect(presses, idleMs) {
        delay(idleMs)
        currentOnDismiss()
    }
    VolumePanel(
        volume = volume,
        onStep = { step ->
            presses++
            onStep(step)
        },
    )
}

@Composable
private fun VolumePanel(
    volume: MediaVolume,
    onStep: (VolumeStep) -> Unit,
    modifier: Modifier = Modifier,
) = Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    Column(
        modifier = Modifier.padding(16.dp).width(VolumeButtonSize * 3 + VolumeButtonGap * 2),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (volume.adjustable) {
            VolumeLevel(volume)
            // Minus stays left of plus in every language, as on the media controls.
            LtrLayout {
                Row(horizontalArrangement = Arrangement.spacedBy(VolumeButtonGap)) {
                    VolumeButton(
                        icon = MirroredIcons.SoundOff,
                        label = stringResource(if (volume.muted) R.string.volume_unmute else R.string.volume_mute),
                        onPress = { onStep(VolumeStep.TOGGLE_MUTE) },
                        selected = volume.muted,
                    )
                    VolumeButton(
                        icon = Lucide.Minus,
                        label = stringResource(R.string.volume_down),
                        onPress = { onStep(VolumeStep.DOWN) },
                        repeats = true,
                    )
                    VolumeButton(
                        icon = Lucide.Plus,
                        label = stringResource(R.string.volume_up),
                        onPress = { onStep(VolumeStep.UP) },
                        repeats = true,
                    )
                }
            }
        } else {
            Text(text = stringResource(R.string.volume_fixed), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun VolumeLevel(volume: MediaVolume) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = stringResource(R.string.nav_volume), style = MaterialTheme.typography.titleLarge)
            Text(
                text =
                    if (volume.muted) {
                        stringResource(R.string.volume_muted)
                    } else {
                        asciiStringResource(R.string.battery_percent, volume.percent)
                    },
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        LtrLayout {
            LinearProgressIndicator(
                progress = { if (volume.muted) 0f else volume.percent / 100f },
                drawStopIndicator = {},
                // The number above already says it.
                modifier = Modifier.fillMaxWidth().height(VolumeBarHeight).clearAndSetSemantics {},
            )
        }
    }

@Composable
private fun VolumeButton(
    icon: ImageVector,
    label: String,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    // Whether holding the button keeps pressing it.
    repeats: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var held by remember { mutableStateOf(false) }
    val currentOnPress by rememberUpdatedState(onPress)
    if (repeats) {
        LaunchedEffect(pressed) {
            if (!pressed) return@LaunchedEffect
            held = false
            delay(HOLD_DELAY_MS)
            held = true
            while (true) {
                currentOnPress()
                delay(HOLD_REPEAT_MS)
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.primary else colors.surfaceContainerHighest,
        contentColor = if (selected) colors.onPrimary else colors.onSurface,
        modifier = modifier.size(VolumeButtonSize),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.clickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    role = Role.Button,
                    // Letting go after a hold is not one more step.
                    onClick = { if (!held) onPress() },
                ),
        ) {
            FemtoIcon(
                imageVector = icon,
                contentDescription = label,
                tint = LocalContentColor.current,
                modifier = Modifier.size(VolumeGlyphSize),
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun VolumePanelPreview() {
    FemtoTheme { VolumePanel(volume = MediaVolume(percent = 40, muted = false), onStep = {}) }
}

@PreviewLightDark
@Composable
private fun VolumePanelMutedPreview() {
    FemtoTheme { VolumePanel(volume = MediaVolume(percent = 40, muted = true), onStep = {}) }
}
