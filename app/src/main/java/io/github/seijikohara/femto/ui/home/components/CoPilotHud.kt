package io.github.seijikohara.femto.ui.home.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.Coffee
import com.composables.icons.lucide.Lucide
import io.github.seijikohara.femto.data.common.femtoUserAgent
import io.github.seijikohara.femto.data.copilot.AutoParkDetector
import io.github.seijikohara.femto.data.copilot.CoPilotStore
import io.github.seijikohara.femto.data.copilot.FatigueReminderTracker
import io.github.seijikohara.femto.data.copilot.ParkedLocation
import io.github.seijikohara.femto.data.copilot.SpeedLimitApi
import io.github.seijikohara.femto.data.copilot.SpeedVolumeController
import io.github.seijikohara.femto.data.copilot.TripPlanStore
import io.github.seijikohara.femto.data.goodmiles.GoodmilesConnection
import io.github.seijikohara.femto.data.goodmiles.formatContinuousDrive
import io.github.seijikohara.femto.data.goodmiles.resetGoodmilesBreak
import io.github.seijikohara.femto.data.goodmiles.snoozeGoodmilesBreak
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Road-Trip Co-Pilot HUD & background controllers:
 * - Speed-sensitive media volume (highway boost + city restore)
 * - Auto "Where I Parked" GPS pin recorder (driving -> parked, or OBD disconnect)
 * - 2-hour continuous-driving fatigue / coffee-break reminder pill
 * - Cached OpenStreetMap road speed limit sign next to the cockpit
 */
@Composable
internal fun CoPilotHud(
    uiState: HomeUiState,
    speedUnit: SpeedUnit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settings by CoPilotStore.settings.collectAsStateWithLifecycle()
    val volumeController = remember { SpeedVolumeController() }
    val fatigueTracker = remember { FatigueReminderTracker() }
    val parkDetector = remember { AutoParkDetector() }
    val speedLimitApi = remember(context) { SpeedLimitApi(context.cacheDir, femtoUserAgent) }

    var speedLimitKmh by remember { mutableStateOf<Int?>(null) }
    var fatiguePromptMs by remember { mutableStateOf<Long?>(null) }
    var previousObdConnected by remember { mutableStateOf(false) }

    val speedKmh =
        (uiState.goodmiles?.speedKmh?.toFloat() ?: (uiState.tripState.currentSpeedMs.toFloat() * 3.6f))
            .coerceAtLeast(0f)

    // Reset volume controller when toggled off
    LaunchedEffect(settings.speedSensitiveVolume) {
        if (!settings.speedSensitiveVolume) volumeController.reset()
    }

    // Periodic 2-second Co-Pilot loop for speed volume, fatigue reminder, and auto-park detection
    LaunchedEffect(
        uiState.location,
        uiState.address,
        speedKmh,
        settings.speedSensitiveVolume,
        settings.fatigueReminder,
    ) {
        val now = System.currentTimeMillis()
        if (settings.speedSensitiveVolume) {
            val audio = context.getSystemService(AudioManager::class.java)
            if (audio != null) {
                val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val next = volumeController.step(speedKmh, cur, max)
                if (next != null) {
                    try {
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        fatiguePromptMs =
            if (settings.fatigueReminder) {
                fatigueTracker.tick(speedKmh, now)
            } else {
                null
            }
        val loc = uiState.location
        if (loc != null) {
            TripPlanStore.onGpsFix(loc.latitude, loc.longitude, speedKmh, now)
        }
        if (loc != null && parkDetector.shouldRecordPark(speedKmh, now)) {
            CoPilotStore.saveParked(
                ParkedLocation(
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    savedAtMs = now,
                    label = uiState.address?.displayString(),
                ),
            )
        }
    }

    // Also auto-save parked pin when Goodmiles OBD transitions CONNECTED -> LOST/INACTIVE (ignition off)
    LaunchedEffect(uiState.goodmiles?.connection) {
        val connected = uiState.goodmiles?.connection == GoodmilesConnection.CONNECTED
        if (previousObdConnected && !connected) {
            val loc = uiState.location
            if (loc != null) {
                CoPilotStore.saveParked(
                    ParkedLocation(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        savedAtMs = System.currentTimeMillis(),
                        label = uiState.address?.displayString(),
                    ),
                )
            }
        }
        previousObdConnected = connected
    }

    // Query cached OSM speed limit (max 1 lookup every 8s when opted in and fix exists)
    LaunchedEffect(settings.speedLimitBadge, uiState.location) {
        if (!settings.speedLimitBadge) {
            speedLimitKmh = null
            return@LaunchedEffect
        }
        val loc = uiState.location ?: return@LaunchedEffect
        speedLimitKmh = speedLimitApi.speedLimitAt(loc.latitude, loc.longitude)
        delay(8_000L)
    }

    val goodmiles = uiState.goodmiles
    val activeBreakText =
        when {
            settings.fatigueReminder && goodmiles != null && goodmiles.breakDue -> {
                val mins = (goodmiles.continuousDriveMin ?: 120).coerceAtLeast(1)
                "${formatContinuousDrive(mins)} driving — time for a break"
            }

            fatiguePromptMs != null -> {
                val hours = ((fatiguePromptMs ?: 0L) / 3_600_000L).coerceAtLeast(2L)
                "${hours}h driving — time for a break"
            }

            else -> {
                null
            }
        }

    if (speedLimitKmh == null && activeBreakText == null) return

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        speedLimitKmh?.let { limitKmh ->
            val shownLimit =
                if (speedUnit == SpeedUnit.MILES_PER_HOUR) {
                    (limitKmh * 0.621371).roundToInt()
                } else {
                    limitKmh
                }
            val speeding = speedKmh > limitKmh + 5f
            SpeedLimitSign(value = shownLimit, speeding = speeding)
        }

        activeBreakText?.let { promptText ->
            Row(
                modifier =
                    Modifier
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FemtoIcon(
                    imageVector = Lucide.Coffee,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = promptText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    text = "Cafés",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier =
                        Modifier.clickable {
                            val intent =
                                Intent(Intent.ACTION_VIEW, "geo:0,0?q=coffee+cafe".toUri())
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try {
                                context.startActivity(intent)
                            } catch (_: ActivityNotFoundException) {
                            }
                        },
                )
                Text(
                    text = "Snooze",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier =
                        Modifier.clickable {
                            fatigueTracker.snooze(System.currentTimeMillis())
                            fatiguePromptMs = null
                            snoozeGoodmilesBreak(context.contentResolver)
                        },
                )
                Text(
                    text = "OK",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier =
                        Modifier.clickable {
                            fatigueTracker.dismiss()
                            fatiguePromptMs = null
                            resetGoodmilesBreak(context.contentResolver)
                        },
                )
            }
        }
    }
}

@Composable
private fun SpeedLimitSign(
    value: Int,
    speeding: Boolean,
) = Box(
    modifier =
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (speeding) Color(0xFFDC2626) else Color.White)
            .border(5.dp, Color(0xFFDC2626), CircleShape),
    contentAlignment = Alignment.Center,
) {
    Text(
        text = value.toString(),
        color = if (speeding) Color.White else Color(0xFF111827),
        fontSize = 18.sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = 1,
    )
}
