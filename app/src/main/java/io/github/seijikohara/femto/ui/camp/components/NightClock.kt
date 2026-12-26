package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.common.ImmersiveSheetEffect
import io.github.seijikohara.femto.ui.common.dialogWindowOrNull
import io.github.seijikohara.femto.ui.home.components.clockTimeFormatter
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.LocalTime

// The backlight's lowest step that is not off; some head units take 0 as off.
private const val NIGHT_BRIGHTNESS = 0.01f

// Red keeps eyes used to the dark. Dim on its own, for a head unit whose screen ignores an app's brightness.
private val NightInk = Color(0xFF8A2318)
private const val MINUTE_MS = 60_000L

/** A dim clock over the whole screen, which stays on. A tap anywhere closes it. */
@Composable
internal fun NightClock(
    is24Hour: Boolean,
    onClose: () -> Unit,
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
    NightClockFace(is24Hour = is24Hour, onClose = onClose, clock = clock)
}

@Composable
internal fun NightClockFace(
    is24Hour: Boolean,
    onClose: () -> Unit,
    clock: Clock,
    modifier: Modifier = Modifier,
) {
    val now by produceState(initialValue = LocalTime.now(clock), clock) {
        while (true) {
            value = LocalTime.now(clock)
            delay(MINUTE_MS - clock.millis() % MINUTE_MS)
        }
    }
    val closeLabel = stringResource(R.string.camp_night_close)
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
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = now.format(clockTimeFormatter(is24Hour, LocalLocale.current.platformLocale)),
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 160.sp, lineHeight = 180.sp),
            color = NightInk,
            maxLines = 1,
        )
        Text(text = closeLabel, style = MaterialTheme.typography.bodyLarge, color = NightInk)
    }
}
