package io.github.seijikohara.femto.data.music.library

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaybackHealthTest {
    @Test
    fun `loading seeking and repeated buffering callbacks do not inflate stalls`() {
        val tracker = PlaybackHealth()
        var counts = tracker.buffering(PlaybackCounts())
        counts = tracker.playing(counts)
        tracker.reset()
        counts = tracker.buffering(counts)
        assertEquals(0, counts.stalls)
        counts = tracker.playing(counts)
        counts = tracker.buffering(counts)
        assertEquals(1, tracker.buffering(counts).stalls)
    }

    @Test
    fun `retries include all backoff and pause or skip cancels a pending recovery`() {
        var now = 100L
        val tracker = PlaybackHealth { now }
        var counts = tracker.failed(PlaybackCounts(), true)
        tracker.reset()
        assertNull(tracker.playing(counts).recoveryMs)
        counts = tracker.failed(counts, true)
        now += 1000
        counts = tracker.failed(counts, true)
        now += 2000
        assertEquals(3000L, tracker.playing(counts).recoveryMs)
        assertEquals(3, counts.failures)
    }
}
