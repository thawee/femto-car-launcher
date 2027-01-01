package io.github.seijikohara.femto.data.camp

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CompanionHealthTest {
    private val headers =
        listOf(
            "GET /token/api/status HTTP/1.1",
            "x-goodmiles-phone-pending: 8",
            "X-Goodmiles-Phone-Save-Failures: 1",
        )

    @Test
    fun `browser or ambiguous headers cannot keep phone counts fresh`() {
        val session = CompanionHealth()
        session.receive(headers + "X-Goodmiles-Phone-Crashes: 2", 100)
        session.receive(headers.take(1), 200)
        session.receive(headers + "X-Goodmiles-Phone-Pending: 0", 300)
        session.receive(headers.dropLast(1) + "X-Goodmiles-Phone-Save-Failures: 10000", 400)
        assertEquals(PhoneReport(8, 1, 2, 100), CompanionHealth.fresh(60_099))
        assertNull(CompanionHealth.fresh(60_100))
        session.close()
    }

    @Test
    fun `closed session cannot replace the next report and unknown crashes are not zero`() {
        val old = CompanionHealth()
        val current = CompanionHealth()
        current.receive(headers, 300)
        old.close()
        old.receive(headers, 350)
        assertEquals(PhoneReport(8, 1, null, 300), CompanionHealth.fresh(400))
        current.close()
        assertNull(CompanionHealth.fresh(400))
    }
}
