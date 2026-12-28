package io.github.seijikohara.femto.data.devices

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SensorProtocolTest {
    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun reading(hex: String) = broadcastReadingOrNull(bytes(hex))

    @Test
    fun `reads battery, humidity and temperature`() {
        assertEquals(SensorReading(25.0, 45, 100), reading("4001642E2D45FA00"))
    }

    @Test
    fun `reads below zero`() {
        assertEquals(SensorReading(-5.5, 80, 9), reading("4001092E5045C9FF"))
    }

    @Test
    fun `passes a packet number, a button press and the device's own details`() {
        assertEquals(SensorReading(25.0, 45, 100), reading("44000701642E2D3A0145FA00F01100F100020001"))
    }

    @Test
    fun `reads the finer values of the format's own example`() {
        assertEquals(SensorReading(25.0, 50), reading("4002C40903BF13"))
    }

    @Test
    fun `an encrypted broadcast gives no reading and says why`() {
        val encrypted = bytes("4101642E2D45FA00")
        assertNull(broadcastReadingOrNull(encrypted))
        assertTrue(isEncryptedSensor(encrypted))
        assertFalse(isEncryptedSensor(bytes("4001642E2D45FA00")))
    }

    @Test
    fun `gives nothing without a whole temperature or of another version`() {
        listOf("", "40", "400164", "4001642E2D45FA", "2001642E2D45FA00", "40FF45FA00").forEach {
            assertNull(reading(it), it)
        }
    }

    @Test
    fun `reads the broadcasts of the two water tanks`() {
        assertEquals(WaterReading(litres = 24.0), reading("400001260055C05D0000"))
        assertEquals(WaterReading(litres = 4.0, problem = true), reading("400001260155A00F0000"))
        assertEquals(GreyTankReading(full = true), reading("4000012001"))
        assertEquals(GreyTankReading(full = false), reading("4000012000"))
    }

    @Test
    fun `a broadcast says what kind of device sent it`() {
        assertEquals(CampDeviceKind.SENSOR, broadcastKindOrNull(SensorReading(20.0)))
        assertEquals(CampDeviceKind.WATER, broadcastKindOrNull(WaterReading(20.0)))
        assertEquals(CampDeviceKind.GREY_TANK, broadcastKindOrNull(GreyTankReading(full = false)))
        assertNull(broadcastKindOrNull(null))
    }

    @Test
    fun `reads the broadcast of a current sensor on a battery`() {
        val inUse = BatteryReading(chargePercent = 80, voltageMv = 13_250, powerWatts = -60.5)
        assertEquals(inUse, reading("40000101500CC2335C5EE8FFFF"))
        assertEquals(-4_566, inUse.currentMa)
        assertEquals(inUse.copy(chargePercent = null), reading("4000010CC2335C5EE8FFFF"))
        assertEquals(CampDeviceKind.METERED_BATTERY, broadcastKindOrNull(inUse))
    }
}
