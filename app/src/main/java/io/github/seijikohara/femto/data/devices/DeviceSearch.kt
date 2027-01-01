package io.github.seijikohara.femto.data.devices

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanRecord
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.location.LocationManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.location.LocationManagerCompat
import io.github.seijikohara.femto.data.common.isGranted
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * A device nearby; [likely] ones look like something this app reads. A sensor's broadcast says what it is, so its
 * [kind] is known without connecting, as is the [problem] of one that cannot be read.
 */
internal data class NearbyDevice(
    val address: String,
    val name: String,
    val likely: Boolean,
    val kind: CampDeviceKind? = null,
    val problem: DeviceProblem? = null,
)

/** What a search needs: Android 12 has Bluetooth permissions of its own, and earlier versions ask for location. */
internal val DeviceSearchPermissions: List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

/** Why a search would find nothing, or null when it can start. */
internal fun Context.deviceSearchProblemOrNull(): DeviceProblem? =
    when {
        !DeviceSearchPermissions.all(::isGranted) -> {
            DeviceProblem.NO_ACCESS
        }

        getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled != true -> {
            DeviceProblem.BLUETOOTH_OFF
        }

        Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            !LocationManagerCompat.isLocationEnabled(getSystemService(LocationManager::class.java)) -> {
            DeviceProblem.LOCATION_OFF
        }

        else -> {
            null
        }
    }

/** Search while collected, and give the named devices nearby each time another turns up. */
internal fun Context.nearbyDevices(): Flow<List<NearbyDevice>> =
    callbackFlow {
        deviceSearchProblemOrNull()?.let { throw DeviceException(it) }
        val found = linkedMapOf<String, NearbyDevice>()
        val callback =
            object : ScanCallback() {
                override fun onScanFailed(errorCode: Int) {
                    close(DeviceException(DeviceProblem.UNREACHABLE))
                }

                override fun onScanResult(
                    callbackType: Int,
                    result: ScanResult,
                ) {
                    val record = result.scanRecord
                    val address = result.device.address
                    val sensor = record?.sensorOrNull(address, known = found[address])
                    if (sensor != null) {
                        if (found.put(address, sensor) != sensor) trySend(found.values.sortedByDescending { it.likely })
                        return
                    }
                    // Its broadcasts without a reading do not make a sensor something else.
                    if (found[address]?.kind != null) return
                    val name = record?.deviceName?.trim().orEmpty()
                    val battery =
                        record?.serviceUuids.orEmpty().any { it.uuid == JkService } ||
                            name.startsWith("JK", ignoreCase = true)
                    if (name.isEmpty() && !battery) return
                    val device =
                        NearbyDevice(
                            address = address,
                            name = name.ifEmpty { found[address]?.name ?: "JK BMS" },
                            likely = battery || found[address]?.likely == true,
                        )
                    if (found.put(address, device) != device) trySend(found.values.sortedByDescending { it.likely })
                }
            }
        val scanner = deviceScanner()
        try {
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            scanner.startScan(null, settings, callback)
        } catch (_: SecurityException) {
            close(DeviceException(DeviceProblem.NO_ACCESS))
        } catch (_: IllegalStateException) {
            close(DeviceException(DeviceProblem.BLUETOOTH_OFF))
        }
        awaitClose { scanner.stop(callback) }
    }

private fun ScanRecord.sensorOrNull(
    address: String,
    known: NearbyDevice?,
): NearbyDevice? {
    val data = getServiceData(ParcelUuid(SensorService)) ?: return null
    val encrypted = isEncryptedSensor(data)
    // What an encrypted one measures is not known, and it is not added.
    val kind = if (encrypted) CampDeviceKind.SENSOR else broadcastKindOrNull(broadcastReadingOrNull(data))
    if (kind == null) return null
    // Not every broadcast carries the name. Two sensors of one model share it, so the end of the address follows.
    val name = deviceName?.trim().orEmpty()
    val end = address.takeLast(ADDRESS_END)
    return NearbyDevice(
        address = address,
        name = if (name.isEmpty()) known?.name ?: "BTHome $end" else "$name $end",
        likely = true,
        kind = kind,
        problem = DeviceProblem.ENCRYPTED.takeIf { encrypted },
    )
}

private const val ADDRESS_END = 5

/**
 * Listen while collected to the sensors at [addresses]. The search is a light one, so music and the connections to
 * the other devices keep most of the radio, and it names the addresses, since Android stops one that does not while
 * the screen is off.
 */
internal fun Context.sensorReports(addresses: Set<String>): Flow<SensorReport> =
    callbackFlow {
        deviceSearchProblemOrNull()?.let { throw DeviceException(it) }
        val callback =
            object : ScanCallback() {
                override fun onScanResult(
                    callbackType: Int,
                    result: ScanResult,
                ) {
                    val data = result.scanRecord?.getServiceData(ParcelUuid(SensorService)) ?: return
                    val reading = broadcastReadingOrNull(data)
                    if (reading != null || isEncryptedSensor(data)) {
                        trySend(SensorReport(result.device.address, reading))
                    }
                }

                override fun onScanFailed(errorCode: Int) {
                    close(DeviceException(DeviceProblem.UNREACHABLE))
                }
            }
        val scanner = deviceScanner()
        try {
            scanner.startScan(
                addresses.map { ScanFilter.Builder().setDeviceAddress(it).build() },
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build(),
                callback,
            )
        } catch (_: SecurityException) {
            close(DeviceException(DeviceProblem.NO_ACCESS))
        } catch (_: IllegalStateException) {
            close(DeviceException(DeviceProblem.BLUETOOTH_OFF))
        }
        awaitClose { scanner.stop(callback) }
    }

private fun Context.deviceScanner(): BluetoothLeScanner =
    try {
        getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
            ?: throw DeviceException(DeviceProblem.BLUETOOTH_OFF)
    } catch (_: SecurityException) {
        throw DeviceException(DeviceProblem.NO_ACCESS)
    } catch (_: IllegalStateException) {
        throw DeviceException(DeviceProblem.BLUETOOTH_OFF)
    }

private fun BluetoothLeScanner.stop(callback: ScanCallback) {
    try {
        stopScan(callback)
    } catch (_: SecurityException) {
        // The grant was taken back, which has already ended the search.
    } catch (_: IllegalStateException) {
        // Bluetooth was turned off, which has as well.
    }
}
