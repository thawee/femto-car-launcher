package io.github.seijikohara.femto.data.devices

import android.bluetooth.BluetoothGattCharacteristic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val FRIDGE = "fridge"

private fun service(
    id: Int,
    vararg characteristics: Pair<Int, Int>,
) = GattServiceInfo(
    bluetoothUuid(id),
    characteristics.map { (uuid, can) ->
        GattCharacteristicInfo(bluetoothUuid(uuid), can)
    },
)

private const val WRITE = BluetoothGattCharacteristic.PROPERTY_WRITE
private const val NOTIFY = BluetoothGattCharacteristic.PROPERTY_NOTIFY

private val FridgeServices = listOf(service(0x1234, 0x1235 to WRITE, 0x1236 to NOTIFY))
private val JkServices = listOf(service(0xFFE0, 0xFFE1 to (WRITE or NOTIFY)))

/** Bluetooth that holds at most [room] connections, with devices that answer as the real ones do. */
private class Radio(
    private val room: Int,
    private val answers: Boolean = true,
    private val unreachable: Set<String> = emptySet(),
) {
    val open = mutableSetOf<String>()
    var most = 0
    val sent = mutableListOf<List<Byte>>()
    val replies = mutableListOf<String>()
    val problems = mutableListOf<DeviceProblem>()

    fun link(
        address: String,
        ready: () -> Unit = {},
    ) = object : DeviceLink {
        private var waiting = 0
        private var repeats = false

        override suspend fun open() {
            delay(500)
            ready()
            if (address in unreachable || open.size >= room) throw IOException("too many connections")
            open += address
            most = maxOf(most, open.size)
        }

        override suspend fun write(bytes: ByteArray) {
            sent += bytes.toList()
            if (bytes.contentEquals(fridgeQuery())) waiting++
            if (bytes.contentEquals(JkRequest.STATUS.bytes())) repeats = true
        }

        override suspend fun read(): ByteArray =
            when {
                !answers -> {
                    awaitCancellation()
                }

                waiting > 0 -> {
                    waiting--
                    FridgeReply
                }

                repeats -> {
                    delay(1_000)
                    JkRecordings.V19_IN_USE
                }

                else -> {
                    awaitCancellation()
                }
            }

        override fun close() {
            open -= address
        }
    }

    fun follow(
        scope: TestScope,
        vararg addresses: String,
    ) = DeviceMonitor(
        devices = addresses.associateWith { if (it == FRIDGE) CampDeviceKind.FRIDGE else CampDeviceKind.BATTERY },
        connect = { address, _ -> link(address) },
        received = { address, _ -> replies += address },
        failed = { _, problem -> problems += problem },
    ).let { scope.backgroundScope.launch { it.run() } }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceMonitorTest {
    @Test
    fun `follows a battery and a fridge together`() =
        runTest {
            val radio = Radio(room = 2)
            radio.follow(this, "a", FRIDGE)
            advanceTimeBy(60_000)
            assertEquals(2, radio.most)
            assertTrue(radio.replies.count { it == "a" } > 50)
            assertEquals(6, radio.replies.count { it == FRIDGE })
            assertEquals(emptyList(), radio.problems)
        }

    @Test
    fun `reads them in turn when there is room for one`() =
        runTest {
            val radio = Radio(room = 1)
            radio.follow(this, "a", "b", FRIDGE)
            advanceTimeBy(180_000)
            radio.replies.clear()
            radio.problems.clear()
            advanceTimeBy(FRESH_MS)
            listOf("a", "b", FRIDGE).forEach { address ->
                assertTrue(radio.replies.count { it == address } >= 3, "$address stays fresh: ${radio.replies}")
            }
            assertEquals(emptyList(), radio.problems)
        }

    @Test
    fun `backs off from a device that is away`() =
        runTest {
            val radio = Radio(room = 0)
            radio.follow(this, "a")
            advanceTimeBy(60_000)
            assertTrue(radio.problems.size in 3..6, "${radio.problems.size} tries")
        }

    @Test
    fun `a device that is away does not keep a healthy device taking turns`() =
        runTest {
            val radio = Radio(room = 2, unreachable = setOf(FRIDGE))
            radio.follow(this, "a", FRIDGE)
            advanceTimeBy(120_000)
            radio.replies.clear()
            advanceTimeBy(60_000)
            // Continuous streaming gives ~1 reply per second; in-turn polling would drop to ~3 per minute.
            assertTrue(radio.replies.count { it == "a" } > 45, "got ${radio.replies.count { it == "a" }} replies")
        }

    @Test
    fun `a silent device is asked again and then dropped`() =
        runTest {
            val radio = Radio(room = 2, answers = false)
            radio.follow(this, FRIDGE)
            advanceTimeBy(27_000)
            assertEquals(listOf(DeviceProblem.UNREACHABLE), radio.problems)
            assertEquals(emptySet(), radio.open)
        }

    // The promise that the launcher never changes a device: nothing but the three read requests leaves the app.
    @Test
    fun `sends only read requests`() =
        runTest {
            val radio = Radio(room = 1)
            radio.follow(this, "a", FRIDGE)
            advanceTimeBy(300_000)
            assertEquals(
                setOf(JkRequest.ABOUT.bytes().toList(), JkRequest.STATUS.bytes().toList(), fridgeQuery().toList()),
                radio.sent.toSet(),
            )
        }

    private suspend fun Radio.identify(services: List<GattServiceInfo>) =
        identify { pick ->
            link("x", ready = { if (pick(services) == null) throw DeviceException(DeviceProblem.UNSUPPORTED) })
        }

    @Test
    fun `finds out what a device is by its answer`() =
        runTest {
            assertEquals(CampDeviceKind.FRIDGE, Radio(room = 1).identify(FridgeServices))
            assertEquals(CampDeviceKind.BATTERY, Radio(room = 1).identify(JkServices))
            assertNull(Radio(room = 1, answers = false).identify(JkServices))
        }

    @Test
    fun `sends nothing to a device of another kind`() =
        runTest {
            val radio = Radio(room = 1)
            assertNull(radio.identify(listOf(service(0xFFF0, 0xFFF1 to NOTIFY, 0xFFF2 to WRITE))))
            assertEquals(emptyList(), radio.sent)
        }

    @Test
    fun `a device out of reach is not called unsupported`() =
        runTest {
            assertFailsWith<IOException> { Radio(room = 0).identify(JkServices) }
        }
}
