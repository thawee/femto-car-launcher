package io.github.seijikohara.femto.data.devices

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.location.LocationManager
import android.os.Build
import androidx.core.location.LocationManagerCompat
import io.github.seijikohara.femto.data.common.isGranted
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** A device nearby; [likely] ones look like a battery this app reads. */
internal data class NearbyDevice(
    val address: String,
    val name: String,
    val likely: Boolean,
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
        val found = linkedMapOf<String, NearbyDevice>()
        val callback =
            object : ScanCallback() {
                override fun onScanResult(
                    callbackType: Int,
                    result: ScanResult,
                ) {
                    val record = result.scanRecord
                    val name = record?.deviceName?.trim().orEmpty()
                    val battery =
                        record?.serviceUuids.orEmpty().any { it.uuid == JkService } ||
                            name.startsWith("JK", ignoreCase = true)
                    if (name.isEmpty() && !battery) return
                    val address = result.device.address
                    val device =
                        NearbyDevice(
                            address = address,
                            name = name.ifEmpty { found[address]?.name ?: "JK BMS" },
                            likely = battery || found[address]?.likely == true,
                        )
                    if (found.put(address, device) != device) trySend(found.values.sortedByDescending { it.likely })
                }
            }
        val scanner = getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
        try {
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            scanner?.startScan(null, settings, callback)
        } catch (_: SecurityException) {
            close(DeviceException(DeviceProblem.NO_ACCESS))
        }
        awaitClose {
            try {
                scanner?.stopScan(callback)
            } catch (_: SecurityException) {
                // The grant was taken back, which has already ended the search.
            } catch (_: IllegalStateException) {
                // Bluetooth was turned off, which has as well.
            }
        }
    }
