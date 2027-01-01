package io.github.seijikohara.femto.data.camp

internal data class PhoneReport(
    val pending: Int,
    val saveFailures: Int,
    val crashes: Int?,
    val receivedMs: Long,
)

// Only accept aggregate counters on the existing authenticated status request.
// Store no request strings, addresses, session credentials or server references.
internal class CompanionHealth {
    private var closed = false

    fun receive(
        lines: List<String>,
        nowMs: Long = elapsedMs(),
    ) {
        val headers = lines.drop(1)

        fun count(name: String): Int? =
            headers
                .singleOrNull { it.startsWith("X-Goodmiles-Phone-$name:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.takeIf { it.length in 1..4 && it.all { digit -> digit in '0'..'9' } }
                ?.toIntOrNull()

        val report = PhoneReport(count("Pending") ?: return, count("Save-Failures") ?: return, count("Crashes"), nowMs)
        synchronized(Companion) {
            if (!closed) latest = this to report
        }
    }

    fun close() {
        synchronized(Companion) {
            closed = true
            if (latest?.first === this) latest = null
        }
    }

    companion object {
        private var latest: Pair<CompanionHealth, PhoneReport>? = null

        fun elapsedMs(): Long = System.nanoTime() / 1_000_000

        @Synchronized
        fun fresh(nowMs: Long = elapsedMs()): PhoneReport? =
            latest?.second?.takeIf {
                nowMs - it.receivedMs in
                    0L until 60_000L
            }
    }
}
