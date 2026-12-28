package io.github.seijikohara.femto.data.devices

import io.github.seijikohara.femto.testfixtures.FakeCampDeviceStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.emptyFlow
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

    private fun TestScope.devices() =
        CampDevices(
            store = store,
            connect = { _, _ -> FridgeLink { connections++ } },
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
}
