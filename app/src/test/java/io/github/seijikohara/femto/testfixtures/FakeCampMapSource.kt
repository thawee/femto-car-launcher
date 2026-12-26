package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.camp.CampMapSource
import io.github.seijikohara.femto.data.camp.CampMapStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration

/** In-memory [CampMapSource] that counts the reads asked for. */
internal class FakeCampMapSource : CampMapSource {
    override val maps = MutableStateFlow(emptyMap<String, CampMapStatus>())
    var refreshes = 0
        private set

    override fun refresh(maxAge: Duration) {
        refreshes++
    }
}
