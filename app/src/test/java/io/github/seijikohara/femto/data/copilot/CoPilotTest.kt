package io.github.seijikohara.femto.data.copilot

import io.github.seijikohara.femto.data.goodmiles.DtcCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoPilotTest {
    @Test
    fun speedVolumeBoostsAtHighwayAndRestoresWithHysteresis() {
        val ctrl = SpeedVolumeController()
        assertNull(ctrl.step(speedKmh = 40f, currentVolume = 10, maxVolume = 15))
        assertEquals(11, ctrl.step(speedKmh = 75f, currentVolume = 10, maxVolume = 15))
        // Staying between 45 and 70 keeps +1 without chatter
        assertNull(ctrl.step(speedKmh = 60f, currentVolume = 11, maxVolume = 15))
        assertEquals(12, ctrl.step(speedKmh = 105f, currentVolume = 11, maxVolume = 15))
        assertEquals(11, ctrl.step(speedKmh = 80f, currentVolume = 12, maxVolume = 15))
        assertEquals(10, ctrl.step(speedKmh = 30f, currentVolume = 11, maxVolume = 15))
    }

    @Test
    fun speedVolumeRespectsManualVolumeChange() {
        val ctrl = SpeedVolumeController()
        assertEquals(11, ctrl.step(speedKmh = 75f, currentVolume = 10, maxVolume = 15))
        // User turns volume down manually to 6; next cruise tick boosts relative to 6 instead of snapping back to 11
        assertEquals(7, ctrl.step(speedKmh = 75f, currentVolume = 6, maxVolume = 15))
    }

    @Test
    fun fatigueReminderTriggersAfterThresholdSnoozesAndResetsOnRest() {
        val tracker = FatigueReminderTracker(thresholdMs = 60_000L, restResetMs = 30_000L, snoozeMs = 20_000L)
        assertNull(tracker.tick(speedKmh = 80f, nowMs = 0L))
        assertNull(tracker.tick(speedKmh = 80f, nowMs = 30_000L))
        assertEquals(60_000L, tracker.tick(speedKmh = 80f, nowMs = 60_000L))

        tracker.snooze(nowMs = 60_000L)
        assertNull(tracker.tick(speedKmh = 80f, nowMs = 70_000L))
        assertEquals(90_000L, tracker.tick(speedKmh = 80f, nowMs = 90_000L))

        // 30s stop resets driving timer
        assertEquals(90_000L, tracker.tick(speedKmh = 0f, nowMs = 100_000L))
        assertNull(tracker.tick(speedKmh = 0f, nowMs = 130_000L))
        assertNull(tracker.tick(speedKmh = 80f, nowMs = 150_000L))
    }

    @Test
    fun autoParkDetectorFiresOnceAfterDriveThenStop() {
        val detector = AutoParkDetector(parkHoldMs = 30_000L)
        assertFalse(detector.shouldRecordPark(0f, 0L))
        assertFalse(detector.shouldRecordPark(50f, 10_000L))
        assertFalse(detector.shouldRecordPark(0f, 20_000L))
        assertFalse(detector.shouldRecordPark(0f, 40_000L))
        assertTrue(detector.shouldRecordPark(0f, 50_000L))
        // Does not fire twice until van drives again
        assertFalse(detector.shouldRecordPark(0f, 90_000L))
    }

    @Test
    fun parsesSpeedLimitsAndMatchesNearestRoad() {
        assertEquals(90, SpeedLimitApi.parseMaxSpeedKmh("90"))
        assertEquals(80, SpeedLimitApi.parseMaxSpeedKmh("50 mph"))
        assertNull(SpeedLimitApi.parseMaxSpeedKmh("none"))

        val json =
            """{"elements":[{"tags":{"maxspeed":"90"},"geometry":[{"lat":18.7883,"lon":98.9853}]}]}"""
        val roads = SpeedLimitApi.parseOverpassRoads(json)
        assertEquals(1, roads.size)
        assertEquals(90, SpeedLimitApi.nearestSpeedLimit(18.78835, 98.98535, roads))
        assertNull(SpeedLimitApi.nearestSpeedLimit(18.8000, 98.9853, roads))
    }

    @Test
    fun dtcCatalogExplainsKnownAndGenericCodes() {
        val p0299 = DtcCatalog.describe("p0299")
        assertEquals("P0299", p0299.code)
        assertTrue(p0299.title.contains("underboost", ignoreCase = true))

        val generic = DtcCatalog.describe("U0401")
        assertTrue(generic.title.contains("CAN", ignoreCase = true))
    }
}
