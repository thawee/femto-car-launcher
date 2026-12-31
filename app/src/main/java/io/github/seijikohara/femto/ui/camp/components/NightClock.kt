package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.ui.common.ImmersiveSheetEffect
import io.github.seijikohara.femto.ui.common.dialogWindowOrNull
import io.github.seijikohara.femto.ui.home.components.clockTimeFormatter
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.bidiIsolated
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.LocalTime

// The backlight's lowest step that is not off; some head units take 0 as off.
private const val NIGHT_BRIGHTNESS = 0.01f

// Red keeps eyes used to the dark. Dim on its own, for a head unit whose screen ignores an app's brightness.
private val NightInk = Color(0xFF8A2318)
private val NightAlertInk = Color(0xFFC93B2B)
private const val MINUTE_MS = 60_000L

/** A dim clock over the whole screen, which stays on. A tap anywhere closes it. */
@Composable
internal fun NightClock(
    is24Hour: Boolean,
    onClose: () -> Unit,
    devices: List<CampDeviceView> = emptyList(),
    temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    clock: Clock = Clock.systemDefaultZone(),
) = Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    ImmersiveSheetEffect(fullscreen = true)
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        view.dialogWindowOrNull()?.let { window ->
            window.attributes = window.attributes.apply { screenBrightness = NIGHT_BRIGHTNESS }
        }
        onDispose { view.keepScreenOn = false }
    }
    NightClockFace(
        is24Hour = is24Hour,
        onClose = onClose,
        clock = clock,
        devices = devices,
        temperatureUnit = temperatureUnit,
    )
}

@Composable
internal fun NightClockFace(
    is24Hour: Boolean,
    onClose: () -> Unit,
    clock: Clock,
    modifier: Modifier = Modifier,
    devices: List<CampDeviceView> = emptyList(),
    temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
) {
    val now = currentCampTime(clock)
    var blackout by rememberSaveable { mutableStateOf(false) }
    val closeLabel = stringResource(R.string.camp_night_close)
    val wakeLabel = stringResource(R.string.camp_night_wake)
    if (blackout) {
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = wakeLabel,
                        role = Role.Button,
                        onClick = { blackout = false },
                    ),
        )
        return
    }
    val readings = nightClockReadingsOrNull(devices, temperatureUnit)
    val hasWarning = devices.any { it.hasWarning }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClickLabel = closeLabel,
                    role = Role.Button,
                    onClick = onClose,
                ).padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = now.format(clockTimeFormatter(is24Hour, LocalLocale.current.platformLocale)),
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 160.sp, lineHeight = 180.sp),
            color = NightInk,
            maxLines = 1,
        )
        readings?.let { summary ->
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.headlineSmall,
                color = if (hasWarning) NightAlertInk else NightInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
        Text(text = closeLabel, style = MaterialTheme.typography.bodyLarge, color = NightInk)
        Spacer(modifier = Modifier.height(24.dp))
        OutlinedButton(
            onClick = { blackout = true },
            modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
            border = BorderStroke(1.dp, NightInk),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = NightInk),
        ) {
            Text(text = stringResource(R.string.camp_night_blackout), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** One dim status line for the night clock from live camp devices, or null when none have a reading. */
internal fun nightClockReadingsOrNull(
    devices: List<CampDeviceView>,
    temperatureUnit: TemperatureUnit,
): String? =
    devices
        .mapNotNull { view ->
            view.headline(temperatureUnit)?.let { value -> "${view.name.bidiIsolated()} $value" }
        }.takeIf { it.isNotEmpty() }
        ?.joinToString(" · ")

@Composable
internal fun currentCampTime(clock: Clock): LocalTime {
    val now by produceState(initialValue = LocalTime.now(clock), clock) {
        while (true) {
            value = LocalTime.now(clock)
            delay(MINUTE_MS - clock.millis() % MINUTE_MS)
        }
    }
    return now
}
