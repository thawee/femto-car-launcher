package io.github.seijikohara.femto.data.devices

import kotlinx.serialization.Serializable

@Serializable
internal enum class CampDeviceKind(
    /** Whether it is only listened to, never connected to. */
    val broadcasts: Boolean = false,
) {
    BATTERY,
    FRIDGE,
    SENSOR(broadcasts = true),
    WATER(broadcasts = true),
    GREY_TANK(broadcasts = true),

    /** A battery without Bluetooth, measured by a current sensor that broadcasts. */
    METERED_BATTERY(broadcasts = true),
}

/** A camping battery, fridge, temperature sensor or water tank the user added, with its warnings. A limit is kept while its warning is off. */
@Serializable
internal data class CampDevice(
    val address: String,
    val kind: CampDeviceKind,
    val name: String,
    /** Low charge for a battery, staying warm for a fridge, low water, or a grey tank that is nearly full. */
    val warn: Boolean = true,
    val lowPercent: Int = 20,
    val warnSupply: Boolean = true,
    /** The fridge's lowest supply on 12 V, in tenths of a volt. */
    val supplyTenths: Int = 120,
    val warnHot: Boolean = false,
    /** A sensor's highest temperature, in °C. */
    val hotC: Int = 35,
    val warnCold: Boolean = false,
    /** A sensor's lowest temperature, in °C. */
    val coldC: Int = 5,
    /** Whether a sensor's temperature shows in the status bar. */
    val statusBar: Boolean = false,
    /** Marks a sensor's icon in the status bar as the one in the vehicle. */
    val inside: Boolean = true,
    /** The size of a fresh water tank. */
    val litres: Int = 40,
    /** The size of a battery whose sensor does not tell it. */
    val ampHours: Int = 100,
) {
    /** The supply limit; twice as high on a 24 V supply, which the fridge's own [volts] give away. */
    fun supplyLimit(volts: Double?): Double = supplyTenths / 10.0 * if (volts != null && volts >= SUPPLY_24V) 2 else 1

    companion object {
        const val NAME_LENGTH = 20
        val LowPercentRange = 10..60
        val SupplyRange = 105..130
        val HotRange = 25..50
        val ColdRange = -20..20
        val LitresRange = 5..300
        val AmpHoursRange = 10..1_000
        private const val SUPPLY_24V = 18.0
    }
}

internal enum class CampDeviceState { CONNECTING, CONNECTED, LOST, PAUSED }

/** What the panel shows of a device. The readings are null unless [state] is [CampDeviceState.CONNECTED]. */
internal sealed interface CampDeviceView {
    val address: String?
    val name: String
    val state: CampDeviceState
    val problem: DeviceProblem?
    val hasWarning: Boolean
}

internal enum class CampBatteryWarning { LOW, HOT, COLD, HIGH_VOLTAGE, LOW_VOLTAGE, OVERLOAD, FAULT }

internal data class CampBattery(
    override val name: String,
    override val state: CampDeviceState,
    override val address: String? = null,
    override val problem: DeviceProblem? = null,
    val chargePercent: Int? = null,
    /** Positive while charging, negative while in use. */
    val powerWatts: Int? = null,
    val voltageMillivolts: Int? = null,
    val temperatureC: Double? = null,
    val minutesLeft: Int? = null,
    val minutesToFull: Int? = null,
    val warning: CampBatteryWarning? = null,
    val remainingMah: Long? = null,
    val fullMah: Long? = null,
    val cellGapMillivolts: Int? = null,
    val cycles: Long? = null,
    /** Whether a current sensor broadcasts the readings, rather than the battery itself. */
    val metered: Boolean = false,
    val currentMa: Int? = null,
    // Retain the pack class, never a stale measurement, when a radio goes silent.
    val nominalVolts: Int? = null,
) : CampDeviceView {
    override val hasWarning: Boolean get() = warning != null
}

internal enum class CampFridgeWarning { WARM, LOW_SUPPLY }

internal data class CampFridge(
    override val name: String,
    override val state: CampDeviceState,
    override val address: String? = null,
    override val problem: DeviceProblem? = null,
    val reading: FridgeReading? = null,
    val warning: CampFridgeWarning? = null,
) : CampDeviceView {
    override val hasWarning: Boolean get() = warning != null
}

/** A device that is only listened to. */
internal sealed interface CampBroadcastView : CampDeviceView

internal enum class CampSensorWarning { HOT, COLD }

internal data class CampSensor(
    override val name: String,
    override val state: CampDeviceState,
    override val address: String? = null,
    override val problem: DeviceProblem? = null,
    val reading: SensorReading? = null,
    val warning: CampSensorWarning? = null,
    val statusBar: Boolean = false,
    val inside: Boolean = true,
) : CampBroadcastView {
    override val hasWarning: Boolean get() = warning != null
}

internal enum class CampWaterWarning { LOW, PROBLEM }

internal data class CampWater(
    override val name: String,
    override val state: CampDeviceState,
    override val address: String? = null,
    override val problem: DeviceProblem? = null,
    val litres: Double? = null,
    val percent: Int? = null,
    val warning: CampWaterWarning? = null,
) : CampBroadcastView {
    override val hasWarning: Boolean get() = warning != null
}

internal data class CampGreyTank(
    override val name: String,
    override val state: CampDeviceState,
    override val address: String? = null,
    override val problem: DeviceProblem? = null,
    val full: Boolean? = null,
    /** Whether the user is warned that it is nearly full. */
    override val hasWarning: Boolean = false,
) : CampBroadcastView
