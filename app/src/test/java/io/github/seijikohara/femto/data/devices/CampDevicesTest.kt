package io.github.seijikohara.femto.data.devices

import io.github.seijikohara.femto.testfixtures.FakeCampDeviceStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Answers every request like the recorded fridge, on its 12.3 V supply. */
private class FridgeLink(
    private val onOpen: () -> Unit,
) : DeviceLink {
    private var waiting = 0

    override suspend fun open() = onOpen()

    override suspend fun write(bytes: ByteArray) {
        waiting++
    }

    override suspend fun read(): ByteArray = if (waiting-- > 0) FridgeReply else awaitCancellation()

    override fun close() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CampDevicesTest {
    private val fridge = CampDevice("f", CampDeviceKind.FRIDGE, "Fridge")
    private val store = FakeCampDeviceStore()
    private val warned = mutableListOf<Pair<List<String>, Boolean>>()
    private var connections = 0
    private val sensor = CampDevice("s", CampDeviceKind.SENSOR, "Inside")
    private val listens = mutableListOf<Set<String>>()
    private var reports: () -> Flow<SensorReport> = { flow { awaitCancellation() } }

    private fun TestScope.devices() =
        CampDevices(
            store = store,
            connect = { _, _ -> FridgeLink { connections++ } },
            listen = { addresses ->
                listens += addresses
                reports()
            },
            search = ::emptyFlow,
            searchProblem = { null },
            onWarnings = { views, started -> warned += views.map { it.name } to started },
            scope = backgroundScope,
            now = { currentTime },
        )

    @Test
    fun `reads an added device and forgets a deleted one`() =
        runTest {
            val devices = devices()
            advanceTimeBy(5_000)
            assertEquals(0, connections)

            devices.saveDevice(fridge)
            advanceTimeBy(5_000)
            assertEquals(-13.0, assertIs<CampFridge>(devices.views.value.single()).reading?.currentC)

            devices.deleteDevice("f")
            advanceTimeBy(5_000)
            assertEquals(emptyList(), devices.views.value)
        }

    @Test
    fun `a new name keeps the connection`() =
        runTest {
            val devices = devices()
            devices.saveDevice(fridge)
            advanceTimeBy(5_000)
            devices.saveDevice(fridge.copy(name = "Cold box"))
            advanceTimeBy(5_000)
            assertEquals(
                "Cold box",
                devices.views.value
                    .single()
                    .name,
            )
            assertEquals(1, connections)
        }

    @Test
    fun `a pause ends by itself`() =
        runTest {
            val devices = devices()
            devices.saveDevice(fridge)
            advanceTimeBy(5_000)
            devices.setPaused(true)
            advanceTimeBy(5_000)
            assertEquals(
                CampDeviceState.PAUSED,
                devices.views.value
                    .single()
                    .state,
            )
            advanceTimeBy(CampDevices.PAUSE_MS + 5_000)
            assertEquals(
                CampDeviceState.CONNECTED,
                devices.views.value
                    .single()
                    .state,
            )
            assertEquals(2, connections)
        }

    @Test
    fun `a warning is told once and taken back`() =
        runTest {
            val devices = devices()
            devices.saveDevice(fridge.copy(supplyTenths = 125))
            advanceTimeBy(180_000)
            assertEquals(listOf(listOf("Fridge") to true), warned)
            devices.saveDevice(fridge.copy(warnSupply = false))
            advanceTimeBy(5_000)
            assertEquals(listOf<String>() to false, warned.last())
        }

    @Test
    fun `a sensor is listened to and never connected to, also during a pause`() =
        runTest {
            reports = {
                flow {
                    emit(SensorReport("s", SensorReading(27.0, 60, 90)))
                    awaitCancellation()
                }
            }
            val devices = devices()
            devices.saveDevice(sensor)
            devices.setPaused(true)
            advanceTimeBy(5_000)
            val view = assertIs<CampSensor>(devices.views.value.single())
            assertEquals(CampDeviceState.CONNECTED, view.state)
            assertEquals(27.0, view.reading?.temperatureC)
            assertEquals(0, connections)
            assertEquals(listOf(setOf("s")), listens)
        }

    @Test
    fun `listening starts again after Bluetooth was off`() =
        runTest {
            reports = { flow { throw DeviceException(DeviceProblem.BLUETOOTH_OFF) } }
            val devices = devices()
            devices.saveDevice(sensor)
            advanceTimeBy(5_000)
            assertEquals(
                DeviceProblem.BLUETOOTH_OFF,
                devices.views.value
                    .single()
                    .problem,
            )

            reports = { flowOf(SensorReport("s", SensorReading(27.0))) }
            advanceTimeBy(15_000)
            assertEquals(
                CampDeviceState.CONNECTED,
                devices.views.value
                    .single()
                    .state,
            )
        }

    @Test
    fun `an encrypted sensor says so`() =
        runTest {
            reports = { flowOf(SensorReport("s", null)) }
            val devices = devices()
            devices.saveDevice(sensor)
            advanceTimeBy(5_000)
            assertEquals(
                DeviceProblem.ENCRYPTED,
                devices.views.value
                    .single()
                    .problem,
            )
        }
}
