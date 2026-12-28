package io.github.seijikohara.femto.data.devices

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SensorProtocolTest {
    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun reading(hex: String) = sensorReadingOrNull(bytes(hex))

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
        assertNull(sensorReadingOrNull(encrypted))
        assertTrue(isEncryptedSensor(encrypted))
        assertFalse(isEncryptedSensor(bytes("4001642E2D45FA00")))
    }

    @Test
    fun `gives nothing without a whole temperature or of another version`() {
        listOf("", "40", "400164", "4001642E2D45FA", "2001642E2D45FA00", "40FF45FA00").forEach {
            assertNull(reading(it), it)
        }
    }
}
