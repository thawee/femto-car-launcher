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

    @Test
    fun tripProgressTrackerMarksArrivalOnSlowApproachOrDirectPassAndPreservesGpsVisits() {
        val plan =
            TripPlan(
                title = "Chiang Mai Loop",
                updatedAtMs = 1_000L,
                stops =
                    listOf(
                        TripStop(id = 1L, name = "Doi Suthep", latitude = 18.8048, longitude = 98.9216),
                        TripStop(id = 2L, name = "Doi Inthanon", latitude = 18.5880, longitude = 98.4871),
                    ),
            )
        // Driving past at 80 km/h ~250 m away must NOT mark visited
        assertNull(
            TripProgressTracker.onLocationUpdate(
                plan = plan,
                latitude = 18.8068,
                longitude = 98.9216,
                speedKmh = 80f,
                nowMs = 2_000L,
            ),
        )
        // Slowing down (10 km/h) ~220 m from Doi Suthep marks Stop 1 visited and advances nextStop to Doi Inthanon
        val arrived1 =
            TripProgressTracker.onLocationUpdate(
                plan = plan,
                latitude = 18.8068,
                longitude = 98.9216,
                speedKmh = 10f,
                nowMs = 3_000L,
            )!!
        assertTrue(arrived1.stops[0].isVisited)
        assertTrue(arrived1.stops[0].visitedByGps)
        assertEquals("Doi Inthanon", arrived1.nextStop?.name)

        // Direct pass within 120 m marks Stop 2 visited even at 50 km/h
        val arrived2 =
            TripProgressTracker.onLocationUpdate(
                plan = arrived1,
                latitude = 18.5885,
                longitude = 98.4871,
                speedKmh = 50f,
                nowMs = 5_000L,
            )!!
        assertEquals(2, arrived2.visitedStops.size)
        assertNull(arrived2.nextStop)

        // Re-syncing an older phone edit preserves Cabin's newer GPS visit timestamp
        val olderPhoneEdit =
            TripPlan(
                title = "Chiang Mai Loop",
                updatedAtMs = 2_500L,
                stops = plan.stops + TripStop(id = 3L, name = "Mae Kampong", latitude = 18.8654, longitude = 99.3512),
            )
        val merged = TripProgressTracker.mergeIncomingPlan(local = arrived1, remote = olderPhoneEdit, nowMs = 6_000L)
        assertEquals(3_000L, merged.stops[0].visitedAtMs)
        assertEquals(3, merged.stops.size)
        assertEquals("Doi Inthanon", merged.nextStop?.name)
    }
}
