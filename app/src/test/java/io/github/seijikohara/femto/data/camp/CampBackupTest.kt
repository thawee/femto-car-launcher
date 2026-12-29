package io.github.seijikohara.femto.data.camp

import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceKind
import io.github.seijikohara.femto.data.places.PlaceCategory
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CampBackupTest {
    @Test
    fun `round-trips camp links, checklist, devices, level zero and spots`() {
        val original =
            CampBackup(
                links = listOf(CampLink(1, "North", "https://example.com/north")),
                checklist = listOf("Gas off", "Roof closed"),
                devices = listOf(CampDevice("AA:BB:CC:DD:EE:FF", CampDeviceKind.BATTERY, "24V")),
                levelZero = CampLevelZero(pitchDeg = 1.2, rollDeg = -0.8),
                spots =
                    listOf(
                        CampBackupSpot(
                            label = "River camp",
                            category = PlaceCategory.CAMPSITE,
                            latitude = 18.7883,
                            longitude = 98.9817,
                        ),
                    ),
            )
        val encoded = encodeCampBackup(original)
        assertEquals(original, decodeCampBackup(encoded.inputStream()))
    }

    @Test
    fun `imports legacy femto camp backup format`() {
        val legacy =
            """{"format":"femto-camp-backup","version":1,"links":[{"id":1,"name":"Camp","url":"https://example.com/c"}]}"""
                .byteInputStream()
        val decoded = decodeCampBackup(legacy)
        assertEquals(1, decoded.links.size)
        assertEquals("Camp", decoded.links.first().name)
    }

    @Test
    fun `rejects bad version or invalid link`() {
        val badLink =
            CampBackup(links = listOf(CampLink(1, "Bad", "http://insecure.example")))
        assertFailsWith<IllegalArgumentException> { encodeCampBackup(badLink) }
        val badVersion = """{"format":"goodmiles-cabin-camp-backup","version":99}""".byteInputStream()
        assertFailsWith<IllegalArgumentException> { decodeCampBackup(badVersion) }
    }
}
