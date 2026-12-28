package io.github.seijikohara.femto.data.devices

import android.bluetooth.BluetoothGattCharacteristic
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun only(bytes: ByteArray) = JkReader().add(bytes).single()

internal fun hex(text: String) = text.split(" ").map { it.toInt(16).toByte() }.toByteArray()

// Recorded by the BrassMonkeyFridgeMonitor project.
internal val FridgeReply = hex("fe fe 15 01 00 01 00 00 f1 14 ec 02 00 00 00 00 00 00 f3 64 0c 03 05 6c")

class DeviceProtocolsTest {
    @Test
    fun `a request is twenty bytes ending in their sum`() =
        assertContentEquals(
            hex("aa 55 90 eb 96 00 00 00 00 00 00 00 00 00 00 00 00 00 00 10"),
            JkRequest.STATUS.bytes(),
        )

    @Test
    fun `reads an old board`() {
        val status = only(JkRecordings.V10_24_CELLS)
        assertEquals(24, status.cellsMv.size)
        assertEquals(78_735L, status.voltageMv)
        assertEquals(85, status.chargePercent)
        assertEquals(6, status.cellGapMv)
        assertEquals(listOf(20.7, 20.7), status.temperaturesC)
        assertEquals(listOf(-3.1, -2.9), only(JkRecordings.V10_COLD).temperaturesC)
    }

    // The smallest number of cells, so the least to tell the layouts apart by.
    @Test
    fun `reads a twelve volt battery`() {
        val status = only(JkRecordings.FOUR_CELLS)
        assertEquals(4, status.cellsMv.size)
        assertEquals(13_296L, status.voltageMv)
        assertEquals(99, status.chargePercent)
        assertEquals(32_000L, status.fullMah)
        assertNull(status.fault)
    }

    @Test
    fun `names a fault`() = assertEquals(CampBatteryWarning.COLD, only(JkRecordings.FOUR_CELLS_TOO_COLD).fault)

    @Test
    fun `current is positive while charging and negative in use`() {
        assertEquals(31_881, only(JkRecordings.V15_CHARGING).currentMa)
        assertEquals(1_696, only(JkRecordings.V15_CHARGING).powerWatts.toInt())
        assertEquals(-727, only(JkRecordings.V19_IN_USE).currentMa)
    }

    // Bluetooth delivers 20 bytes at a time, with an acknowledgement in front and the next reply right behind.
    @Test
    fun `joins pieces of any size and skips what the board says about itself`() {
        val stream =
            JkRequest.STATUS.bytes() + JkRecordings.V14 + JkRecordings.ABOUT_V14 + JkRecordings.V19_IN_USE
        listOf(1, 3, 20, 299, 1_000).forEach { size ->
            val reader = JkReader()
            val charges = stream.asList().chunked(size).flatMap { reader.add(it.toByteArray()) }
            assertEquals(listOf(50, 100), charges.map { it.chargePercent }, "pieces of $size")
        }
    }

    @Test
    fun `drops a damaged reply and reads the next`() {
        val damaged = JkRecordings.V14.copyOf().also { it[150] = (it[150] + 1).toByte() }
        assertEquals(1, JkReader().add(damaged + JkRecordings.V14).size)
        assertTrue(JkReader().add(JkRecordings.V14.copyOf(180) + JkRecordings.V14 + JkRecordings.V14).isNotEmpty())
    }

    @Test
    fun `a layout whose cells do not add up is not read`() {
        val odd =
            JkRecordings.V14.copyOf().also {
                it[151] = 0
                it[299] = it.take(299).sumOf { byte -> byte.toInt() and 0xFF }.toByte()
            }
        assertEquals(
            DeviceProblem.UNSUPPORTED,
            assertFailsWith<DeviceException> { JkReader().add(odd) }.problem,
        )
    }

    @Test
    fun `reads a recorded fridge reply`() =
        assertEquals(
            FridgeReading(on = true, eco = false, targetC = -15.0, currentC = -13.0, volts = 12.3),
            fridgeReadingOrNull(FridgeReply),
        )

    @Test
    fun `turns a fridge that displays fahrenheit into celsius`() {
        val reply =
            FridgeReply.copyOf().also {
                it[4 + 4] = 41
                it[4 + 9] = 1
                it[4 + 14] = 50
                val sum = it.take(22).sumOf { byte -> byte.toInt() and 0xFF }
                it[22] = (sum shr 8).toByte()
                it[23] = sum.toByte()
            }
        val reading = fridgeReadingOrNull(reply)
        assertEquals(listOf(5.0, 10.0), listOf(reading?.targetC, reading?.currentC))
    }

    @Test
    fun `a damaged or short fridge reply gives no reading`() {
        assertNull(fridgeReadingOrNull(FridgeReply.copyOf().also { it[18] = 5 }))
        FridgeReply.indices.forEach { assertNull(fridgeReadingOrNull(FridgeReply.copyOf(it))) }
    }

    @Test
    fun `short numbers become the standard addresses`() =
        assertEquals("0000ffe0-0000-1000-8000-00805f9b34fb", bluetoothUuid(0xFFE0).toString())

    @Test
    fun `a new battery board writes and answers on two characteristics of one address`() {
        val write = GattCharacteristicInfo(bluetoothUuid(0xFFE1), BluetoothGattCharacteristic.PROPERTY_WRITE)
        val notify = GattCharacteristicInfo(bluetoothUuid(0xFFE1), BluetoothGattCharacteristic.PROPERTY_NOTIFY)
        val service = GattServiceInfo(bluetoothUuid(0xFFE0), listOf(write, notify))
        assertEquals(SerialPort(service.uuid, notify, write), jkPortOrNull(listOf(service)))
        assertNull(fridgePortOrNull(listOf(service)))
    }
}
