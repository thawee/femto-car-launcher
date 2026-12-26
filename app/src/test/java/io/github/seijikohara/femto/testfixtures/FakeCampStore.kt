package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.camp.CampLink
import io.github.seijikohara.femto.data.camp.CampStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [CampStore]. */
internal class FakeCampStore : CampStore {
    override val links = MutableStateFlow(emptyList<CampLink>())
    override val checklist = MutableStateFlow<List<String>?>(null)

    override suspend fun saveLink(
        id: Long?,
        name: String,
        url: String,
    ) = links.update { it + CampLink(id ?: (it.size + 1L), name, url) }

    override suspend fun deleteLink(id: Long) = links.update { links -> links.filterNot { it.id == id } }

    override suspend fun setChecklist(items: List<String>) {
        checklist.value = items
    }
}
