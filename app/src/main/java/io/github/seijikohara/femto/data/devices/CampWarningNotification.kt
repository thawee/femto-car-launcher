package io.github.seijikohara.femto.data.devices

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.seijikohara.femto.R

private const val CHANNEL_ID = "camp_warnings"
private const val NOTIFICATION_TAG = "camp_warning"
private const val NOTIFICATION_ID = 1

@StringRes
internal fun CampDeviceView.warningLabelOrNull(): Int? =
    when (this) {
        is CampBattery -> warning?.label
        is CampFridge -> warning?.label
        is CampSensor -> warning?.label
        is CampWater -> warning?.label
        is CampGreyTank -> R.string.camp_tank_full.takeIf { hasWarning }
    }

private val CampBatteryWarning.label: Int
    @StringRes get() =
        when (this) {
            CampBatteryWarning.LOW -> R.string.camp_battery_low
            CampBatteryWarning.HOT -> R.string.camp_battery_hot
            CampBatteryWarning.COLD -> R.string.camp_battery_cold
            CampBatteryWarning.HIGH_VOLTAGE -> R.string.camp_battery_high_voltage
            CampBatteryWarning.LOW_VOLTAGE -> R.string.camp_battery_low_voltage
            CampBatteryWarning.OVERLOAD -> R.string.camp_battery_overload
            CampBatteryWarning.FAULT -> R.string.camp_battery_fault
        }

private val CampFridgeWarning.label: Int
    @StringRes get() =
        when (this) {
            CampFridgeWarning.WARM -> R.string.camp_fridge_warm
            CampFridgeWarning.LOW_SUPPLY -> R.string.camp_fridge_low_supply
        }

private val CampSensorWarning.label: Int
    @StringRes get() =
        when (this) {
            CampSensorWarning.HOT -> R.string.camp_sensor_hot
            CampSensorWarning.COLD -> R.string.camp_sensor_cold
        }

private val CampWaterWarning.label: Int
    @StringRes get() =
        when (this) {
            CampWaterWarning.LOW -> R.string.camp_tank_low
            CampWaterWarning.PROBLEM -> R.string.camp_tank_problem
        }

/**
 * Show what is wrong with [warned] over whatever app is in front, or take the notification away once nothing is.
 * Only a warning that has just [started] makes itself heard.
 */
internal fun Context.notifyCampWarnings(
    warned: List<CampDeviceView>,
    started: Boolean,
) {
    val notifications = NotificationManagerCompat.from(this)
    if (warned.isEmpty()) {
        notifications.cancel(NOTIFICATION_TAG, NOTIFICATION_ID)
        return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return
    }
    notifications.createNotificationChannel(
        NotificationChannelCompat
            .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName(getString(R.string.notification_camp_channel_name))
            .setDescription(getString(R.string.notification_camp_channel_desc))
            .build(),
    )
    val text = warned.joinToString("\n") { view -> "${view.name}: ${view.warningLabelOrNull()?.let(::getString)}" }
    notifications.notify(
        NOTIFICATION_TAG,
        NOTIFICATION_ID,
        NotificationCompat
            .Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_camp_warning)
            .setContentTitle(getString(R.string.notification_camp_channel_name))
            .setContentText(text.replace("\n", " · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(!started)
            .setContentIntent(
                packageManager
                    .getLaunchIntentForPackage(packageName)
                    ?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) },
            ).build(),
    )
}
