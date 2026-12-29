package io.github.seijikohara.femto.ui.camp.components

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.camp.CampLevelZero
import io.github.seijikohara.femto.ui.common.DialogButton
import io.github.seijikohara.femto.ui.common.DialogFullscreenEffect
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

private const val LEVEL_TOLERANCE_DEG = 1.5
private const val MAX_BUBBLE_DEG = 10.0

/** Pitch (front–back) and roll (side–side) tilt in degrees from a gravity vector `(x, y, z)`. */
internal fun tiltDegrees(
    x: Float,
    y: Float,
    z: Float,
): Pair<Double, Double> {
    val pitch = Math.toDegrees(atan2(y.toDouble(), sqrt((x * x + z * z).toDouble())))
    val roll = Math.toDegrees(atan2(x.toDouble(), sqrt((y * y + z * z).toDouble())))
    return pitch to roll
}

/** Subtract the saved flat-ground [zero] offset from [raw] pitch and roll degrees. */
internal fun adjustedTilt(
    raw: Pair<Double, Double>,
    zero: CampLevelZero,
): Pair<Double, Double> = (raw.first - zero.pitchDeg) to (raw.second - zero.rollDeg)

/** Live pitch and roll leveler using the head unit's gravity/accelerometer sensor while open. */
@Composable
internal fun CampLevelDialog(
    zero: CampLevelZero,
    onSetZero: (CampLevelZero) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sensorManager = remember(context) { context.getSystemService(SensorManager::class.java) }
    val sensor =
        remember(sensorManager) {
            sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        }
    var raw by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    DisposableEffect(sensorManager, sensor) {
        if (sensorManager == null || sensor == null) return@DisposableEffect onDispose {}
        val listener =
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (event.values.size >= 3) {
                        val next = tiltDegrees(event.values[0], event.values[1], event.values[2])
                        val prev = raw
                        // Light low-pass smoothing keeps the bubble steady without lagging when moving on ramps.
                        raw =
                            if (prev == null) {
                                next
                            } else {
                                (prev.first * 0.8 + next.first * 0.2) to (prev.second * 0.8 + next.second * 0.2)
                            }
                    }
                }

                override fun onAccuracyChanged(
                    sensor: Sensor?,
                    accuracy: Int,
                ) = Unit
            }
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sensorManager.unregisterListener(listener) }
    }
    val adjusted = raw?.let { adjustedTilt(it, zero) }
    val isLevel =
        adjusted != null &&
            abs(adjusted.first) <= LEVEL_TOLERANCE_DEG &&
            abs(adjusted.second) <= LEVEL_TOLERANCE_DEG

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.camp_level_title)) },
        text = {
            DialogFullscreenEffect()
            if (sensor == null) {
                Text(
                    text = stringResource(R.string.camp_level_no_sensor),
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
                ) {
                    val pitch = adjusted?.first ?: 0.0
                    val roll = adjusted?.second ?: 0.0
                    LevelBubble(pitch = pitch, roll = roll, isLevel = isLevel)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        TiltValue(
                            label = stringResource(R.string.camp_level_front_back),
                            degrees = pitch,
                        )
                        TiltValue(
                            label = stringResource(R.string.camp_level_left_right),
                            degrees = roll,
                        )
                    }
                    Text(
                        text =
                            stringResource(
                                if (isLevel) R.string.camp_level_flat else R.string.camp_level_hint,
                            ),
                        style = MaterialTheme.typography.bodyMedium,
                        color =
                            if (isLevel) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
        },
        dismissButton = {
            if (sensor != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (zero != CampLevelZero()) {
                        DialogButton(
                            label = stringResource(R.string.camp_level_reset),
                            onClick = { onSetZero(CampLevelZero()) },
                        )
                    }
                    DialogButton(
                        label = stringResource(R.string.camp_level_set),
                        enabled = raw != null,
                        onClick = { raw?.let { (p, r) -> onSetZero(CampLevelZero(p, r)) } },
                    )
                }
            }
        },
        confirmButton = {
            DialogButton(label = stringResource(R.string.edit_done), onClick = onDismiss)
        },
    )
}

@Composable
private fun TiltValue(
    label: String,
    degrees: Double,
) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
        text = String.format(Locale.ROOT, "%.1f°", abs(degrees)),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun LevelBubble(
    pitch: Double,
    roll: Double,
    isLevel: Boolean,
) {
    val ringColor = MaterialTheme.colorScheme.outlineVariant
    val targetColor = MaterialTheme.colorScheme.primary
    val bubbleColor = if (isLevel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Canvas(modifier = Modifier.size(160.dp)) {
        val radius = size.minDimension / 2f - 6.dp.toPx()
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(color = ringColor, radius = radius, center = center, style = Stroke(width = 2.dp.toPx()))
        drawCircle(color = targetColor, radius = radius * 0.2f, center = center, style = Stroke(width = 2.dp.toPx()))
        drawLine(
            color = ringColor,
            start = Offset(center.x - radius, center.y),
            end = Offset(center.x + radius, center.y),
            strokeWidth = 1.dp.toPx(),
        )
        drawLine(
            color = ringColor,
            start = Offset(center.x, center.y - radius),
            end = Offset(center.x, center.y + radius),
            strokeWidth = 1.dp.toPx(),
        )
        val dx = (roll / MAX_BUBBLE_DEG).coerceIn(-1.0, 1.0)
        val dy = (pitch / MAX_BUBBLE_DEG).coerceIn(-1.0, 1.0)
        val length = hypot(dx, dy)
        val scale = if (length > 1.0) 1.0 / length else 1.0
        val bubbleCenter =
            Offset(
                x = center.x + (dx * scale * (radius - 14.dp.toPx())).toFloat(),
                y = center.y + (dy * scale * (radius - 14.dp.toPx())).toFloat(),
            )
        drawCircle(color = bubbleColor, radius = 12.dp.toPx(), center = bubbleCenter)
    }
}
