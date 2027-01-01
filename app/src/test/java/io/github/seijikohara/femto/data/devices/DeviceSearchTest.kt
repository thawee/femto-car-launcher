package io.github.seijikohara.femto.data.devices

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceSearchTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val adapter = application.getSystemService(BluetoothManager::class.java).adapter

    @Test
    fun `scan failure closes the flow and a new search registers a fresh callback`() =
        runTest {
            shadowOf(application).grantPermissions(*DeviceSearchPermissions.toTypedArray())
            shadowOf(adapter).setState(BluetoothAdapter.STATE_ON)
            val scanner = shadowOf(adapter.bluetoothLeScanner)
            val failed = async { assertFailsWith<DeviceException> { application.nearbyDevices().first() } }
            runCurrent()
            val first = scanner.scanCallbacks.single()
            first.onScanFailed(ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED)
            assertEquals(DeviceProblem.UNREACHABLE, failed.await().problem)
            assertTrue(scanner.scanCallbacks.isEmpty())

            val retry = async { application.nearbyDevices().first() }
            runCurrent()
            assertTrue(scanner.scanCallbacks.single() !== first)
            retry.cancel()
            runCurrent()
            assertTrue(scanner.scanCallbacks.isEmpty())
        }

    @Test
    fun `Bluetooth off fails immediately instead of leaving a search waiting`() =
        runTest {
            shadowOf(application).grantPermissions(*DeviceSearchPermissions.toTypedArray())
            shadowOf(adapter).setState(BluetoothAdapter.STATE_OFF)
            assertEquals(
                DeviceProblem.BLUETOOTH_OFF,
                assertFailsWith<DeviceException> { application.nearbyDevices().first() }.problem,
            )
        }

    @Test
    fun `a revoked permission fails before starting another scan`() =
        runTest {
            shadowOf(application).denyPermissions(*DeviceSearchPermissions.toTypedArray())
            assertEquals(
                DeviceProblem.NO_ACCESS,
                assertFailsWith<DeviceException> { application.nearbyDevices().first() }.problem,
            )
        }
}
