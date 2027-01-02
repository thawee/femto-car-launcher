package io.github.seijikohara.femto.data.copilot

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.data.common.LenientJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TripPlanStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun initialize() {
        TripPlanStore.init(context)
        TripPlanStore.save(null)
    }

    @Test
    fun gps_progress_rejects_stale_upload_and_is_durable() {
        TripPlanStore.save(
            TripPlan(
                tripId = "loop",
                stops = listOf(
                    TripStop(1, "Camp", latitude = 18.8, longitude = 98.9, kind = "camp"),
                ),
            ),
        )
        val before = TripPlanStore.snapshot()
        assertTrue(TripPlanStore.onGpsFix(18.8, 98.9, 0f, 1000))
        assertNull(TripPlanStore.receive(before, before.revision))
        val after = TripPlanStore.snapshot()
        assertEquals(before.revision + 1, after.revision)
        val raw = context
            .getSharedPreferences("goodmiles_trip_plan", Context.MODE_PRIVATE)
            .getString("active_trip_plan_json", null)!!
        assertEquals(after, LenientJson.decodeFromString<TripPlan>(raw))
    }

    @Test
    fun switching_trips_with_reused_stop_id_does_not_copy_gps_arrival() {
        val local = TripPlan(tripId = "old", stops = listOf(TripStop(1, "Old", visitedAtMs = 99, visitedByGps = true)))
        val remote = TripPlan(tripId = "new", stops = listOf(TripStop(1, "New")))
        assertNull(
            TripProgressTracker
                .mergeIncomingPlan(local, remote)
                .stops
                .single()
                .visitedAtMs,
        )
    }

    @Test
    fun replace_packing_skip_and_clear_all_advance_server_revision() {
        val initial = TripPlanStore.snapshot()
        val incoming = TripPlan(tripId = "new", packing = listOf("Water"), stops = listOf(TripStop(1, "Fuel")))
        assertNotNull(TripPlanStore.receive(incoming, initial.revision))
        val synced = TripPlanStore.snapshot()
        TripPlanStore.togglePacked("Water")
        assertEquals(listOf("Water"), TripPlanStore.snapshot().packed)
        assertEquals(synced.revision + 1, TripPlanStore.snapshot().revision)
        TripPlanStore.updateStop(1, skipped = true)
        assertEquals(synced.revision + 2, TripPlanStore.snapshot().revision)
        TripPlanStore.save(null)
        assertEquals(synced.revision + 3, TripPlanStore.snapshot().revision)
        assertNull(TripPlanStore.receive(incoming, synced.revision))
    }

    @Test
    fun only_one_concurrent_replacement_can_use_a_revision() {
        val current = TripPlanStore.snapshot()
        val executor = java.util.concurrent.Executors
            .newFixedThreadPool(2)
        val gate = java.util.concurrent.CountDownLatch(1)
        try {
            val results = (1..2).map { index ->
                executor.submit<TripPlan?> {
                    gate.await()
                    TripPlanStore.receive(TripPlan(tripId = "trip-$index"), current.revision)
                }
            }
            gate.countDown()
            assertEquals(1, results.count { it.get(5, java.util.concurrent.TimeUnit.SECONDS) != null })
            assertEquals(current.revision + 1, TripPlanStore.snapshot().revision)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun legacy_payload_defaults_remain_compatible() {
        val plan = LenientJson.decodeFromString<TripPlan>("""{"title":"Loop","stops":[{"id":1,"name":"Camp"}]}""")
        assertEquals("", plan.tripId)
        assertEquals(0L, plan.revision)
        assertTrue(plan.packing.isEmpty())
        assertNull(plan.stops.single().kind)
    }
}
