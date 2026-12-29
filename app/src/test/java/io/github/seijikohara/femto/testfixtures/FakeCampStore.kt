package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.camp.CampLevelZero
import io.github.seijikohara.femto.data.camp.CampLink
import io.github.seijikohara.femto.data.camp.CampStore
import io.github.seijikohara.femto.data.camp.CampTicks
import io.github.seijikohara.femto.data.devices.CampDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [CampStore]. */
internal class FakeCampStore : CampStore {
    override val links = MutableStateFlow(emptyList<CampLink>())
    override val checklist = MutableStateFlow<List<String>?>(null)
    override val ticks = MutableStateFlow(CampTicks())
    override val levelZero = MutableStateFlow(CampLevelZero())
    val replacedDevices = MutableStateFlow<List<CampDevice>?>(null)

    override suspend fun saveLink(
        id: Long?,
        name: String,
        url: String,
    ) = links.update { it + CampLink(id ?: (it.size + 1L), name, url) }

    override suspend fun deleteLink(id: Long) = links.update { links -> links.filterNot { it.id == id } }

    override suspend fun replaceLinks(links: List<CampLink>) {
        this.links.value = links
    }

    override suspend fun setChecklist(items: List<String>) {
        checklist.value = items
    }

    override suspend fun updateTicks(change: (CampTicks) -> CampTicks) = ticks.update(change)

    override suspend fun setLevelZero(zero: CampLevelZero) {
        levelZero.value = zero
    }

    override suspend fun replaceDevices(devices: List<CampDevice>) {
        replacedDevices.value = devices
    }
}
