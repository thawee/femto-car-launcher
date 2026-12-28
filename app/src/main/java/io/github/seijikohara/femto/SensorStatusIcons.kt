package io.github.seijikohara.femto

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import io.github.seijikohara.femto.data.common.ProcessSingleton
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.CampDevices
import io.github.seijikohara.femto.data.devices.CampSensor
import io.github.seijikohara.femto.data.devices.warningLabelOrNull
import io.github.seijikohara.femto.data.display.DisplayPreferences
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.bidiIsolated
import io.github.seijikohara.femto.ui.locale.degreesLabel
import io.github.seijikohara.femto.ui.locale.displayDegrees
import io.github.seijikohara.femto.ui.locale.resolved
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val CHANNEL_ID = "sensor_temperatures"
private const val NOTIFICATION_ID = 1002
private const val REFRESH_MS = 5 * 60_000L
private const val OUTSIDE_AGE_MS = 1_000L

/**
 * Keeps the temperature of each sensor the user chose in the status bar, as the icon of a silent notification, so it
 * shows over other apps as well. An icon goes when its sensor has no current reading.
 *
 * It lives at the app root, as [TripTrackingService] does, because it words temperatures with `ui/locale`.
 */
internal class SensorStatusIcons(
    private val context: Context,
    views: Flow<List<CampDeviceView>>,
    unit: Flow<TemperatureUnit>,
    scope: CoroutineScope,
) {
    private val notifications = NotificationManagerCompat.from(context)

    init {
        scope.launch {
            var shown = emptySet<String>()
            // The refresh keeps an icon from timing out, which only a process that ended leaves it to do.
            val refresh =
                flow {
                    while (true) {
                        emit(Unit)
                        delay(REFRESH_MS)
                    }
                }
            combine(views.map { it.statusSensors() }.distinctUntilChanged(), unit, refresh) { sensors, scale, _ ->
                sensors to scale
            }.collect { (sensors, scale) ->
                (shown - sensors.keys).forEach { notifications.cancel(it, NOTIFICATION_ID) }
                sensors.forEach { (address, sensor) -> show(address, sensor, scale) }
                shown = sensors.keys
            }
        }
    }

    private fun show(
        address: String,
        sensor: CampSensor,
        unit: TemperatureUnit,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        notifications.createNotificationChannel(
            NotificationChannelCompat
                // Ahead of other apps' silent icons, since only the first few show; it makes no sound all the same.
                .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setSound(null, null)
                .setName(context.getString(R.string.notification_sensor_channel_name))
                .setDescription(context.getString(R.string.notification_sensor_channel_desc))
                .setShowBadge(false)
                .build(),
        )
        notifications.notify(address, NOTIFICATION_ID, context.sensorNotification(address, sensor, unit))
    }

    companion object {
        val shared =
            ProcessSingleton { app ->
                SensorStatusIcons(
                    context = app,
                    views = CampDevices.shared.get(app).views,
                    unit =
                        DisplayPreferences(app)
                            .settings
                            .map { it.temperatureUnit.resolved() }
                            .distinctUntilChanged(),
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)),
                )
            }
    }
}

/** The sensors to show, by address. */
private fun List<CampDeviceView>.statusSensors(): Map<String, CampSensor> =
    filterIsInstance<CampSensor>()
        .filter { it.statusBar && it.reading != null }
        .mapNotNull { sensor -> sensor.address?.let { it to sensor } }
        .toMap()

private fun Context.sensorNotification(
    address: String,
    sensor: CampSensor,
    unit: TemperatureUnit,
): Notification {
    val celsius = sensor.reading?.temperatureC ?: 0.0
    val details =
        listOfNotNull(
            sensor.warningLabelOrNull()?.let(::getString),
            sensor.reading?.humidityPercent?.let { getString(R.string.camp_sensor_humidity, "$it%") },
        )
    return NotificationCompat
        .Builder(this, CHANNEL_ID)
        .setSmallIcon(IconCompat.createWithBitmap(degreesIcon(unit.displayDegrees(celsius), sensor.inside)))
        .setContentTitle("${sensor.name.bidiIsolated()} ${unit.degreesLabel(celsius)}")
        .setContentText(details.joinToString(" · "))
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        ).setOngoing(true)
        .setSilent(true)
        // The newest comes first, so this keeps the inside sensor ahead of the others.
        .setWhen(System.currentTimeMillis() - if (sensor.inside) 0 else OUTSIDE_AGE_MS)
        .setShowWhen(false)
        .setTimeoutAfter(REFRESH_MS * 2)
        // A group each: Android folds an app's ungrouped notifications into one icon once there are four.
        .setGroup(address)
        .build()
}

private const val ICON_PX = 96
private const val ROOF_PX = 26f
private const val ROOF_STROKE_PX = 9f
private const val NARROW = 0.8f

/** [degrees] as large as a square icon allows, under a roof for a sensor [inside]. Android colors it. */
internal fun degreesIcon(
    degrees: Int,
    inside: Boolean,
): Bitmap {
    val icon = createBitmap(ICON_PX, ICON_PX)
    val canvas = Canvas(icon)
    val top = if (inside) ROOF_PX + ROOF_STROKE_PX else 0f
    // Three figures leave no room for the degree sign.
    val text = "$degrees".replace('-', '\u2212').let { if (it.length < 3) "$it°" else it }
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            textSize = ICON_PX.toFloat()
            // Narrow figures come out taller, which reads better at the size of a status icon.
            textScaleX = NARROW
        }
    val bounds = Rect()
    paint.getTextBounds(text, 0, text.length, bounds)
    val scale = minOf(ICON_PX / bounds.width().toFloat(), (ICON_PX - top) / bounds.height())
    paint.textSize *= scale
    paint.getTextBounds(text, 0, text.length, bounds)
    canvas.drawText(
        text,
        (ICON_PX - bounds.width()) / 2f - bounds.left,
        top + (ICON_PX - top - bounds.height()) / 2f - bounds.top,
        paint,
    )
    if (inside) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = ROOF_STROKE_PX
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        val edge = ROOF_STROKE_PX / 2
        canvas.drawPath(
            Path().apply {
                moveTo(edge, ROOF_PX)
                lineTo(ICON_PX / 2f, edge)
                lineTo(ICON_PX - edge, ROOF_PX)
            },
            paint,
        )
    }
    return icon
}
