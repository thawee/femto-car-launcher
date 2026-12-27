package io.github.seijikohara.femto.ui.camp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seijikohara.femto.data.camp.CAMP_MAP_DAILY
import io.github.seijikohara.femto.data.camp.CAMP_MAP_ON_OPEN
import io.github.seijikohara.femto.data.camp.CampMapSource
import io.github.seijikohara.femto.data.camp.CampMaps
import io.github.seijikohara.femto.data.camp.CampPreferences
import io.github.seijikohara.femto.data.camp.CampStore
import io.github.seijikohara.femto.data.common.WhileUiSubscribed
import io.github.seijikohara.femto.data.goodmiles.CampBattery
import io.github.seijikohara.femto.data.goodmiles.campBatteries
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlacesPreferences
import io.github.seijikohara.femto.data.places.SavedPlacesStore
import io.github.seijikohara.femto.ui.common.application
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// How far from where they were made the checklist's ticks still count. Beyond a parked receiver's drift, and well
// inside any move to another spot.
private const val SAME_SPOT_METERS = 200.0

/**
 * Backs the camp panel. The checklist's ticks belong to the spot they were made at: opened somewhere else, the panel
 * starts a fresh list, so a tick from the last camp never says the gas is off here. The position decides rather than
 * the motion, because the launcher hears no motion while a maps app is in front.
 */
internal class CampViewModel(
    private val store: CampStore,
    placesStore: SavedPlacesStore,
    private val maps: CampMapSource,
    batteries: Flow<List<CampBattery>> = flowOf(emptyList()),
) : ViewModel() {
    private val ticks = MutableStateFlow(Ticks())
    private val editing = MutableStateFlow(false)

    val uiState: StateFlow<CampUiState> =
        combine(
            combine(store.links, maps.maps, ::Pair),
            store.checklist,
            combine(placesStore.places, batteries, ::Pair),
            ticks,
            editing,
        ) { (links, maps), checklist, (places, batteries), ticks, edit ->
            CampUiState(
                links = links,
                maps = maps,
                spots = places.campSpots(),
                batteries = batteries,
                checklist = checklist,
                ticked = ticks.items,
                editing = edit,
            )
        }.stateIn(viewModelScope, WhileUiSubscribed, CampUiState())

    fun onAction(action: CampAction) {
        when (action) {
            is CampAction.Opened -> {
                editing.value = false
                maps.refresh(CAMP_MAP_ON_OPEN)
                ticks.update { if (it.madeAwayFrom(action.here)) Ticks() else it }
            }

            is CampAction.Tick -> {
                ticks.update {
                    Ticks(
                        items = if (action.item in it.items) it.items - action.item else it.items + action.item,
                        at = action.here ?: it.at,
                    )
                }
            }

            CampAction.ClearTicks -> {
                ticks.value = Ticks()
            }

            is CampAction.SetEditing -> {
                editing.value = action.editing
            }

            is CampAction.SaveLink -> {
                viewModelScope.launch {
                    store.saveLink(action.id, action.name, action.url)
                    maps.refresh(CAMP_MAP_DAILY)
                }
            }

            is CampAction.DeleteLink -> {
                viewModelScope.launch {
                    store.deleteLink(action.id)
                    maps.refresh(CAMP_MAP_DAILY)
                }
            }

            is CampAction.SetChecklist -> {
                val items = action.items
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                viewModelScope.launch { store.setChecklist(items) }
            }
        }
    }
}

private data class Ticks(
    val items: Set<String> = emptySet(),
    val at: PlaceTarget.Point? = null,
) {
    fun madeAwayFrom(here: PlaceTarget.Point?): Boolean =
        here != null && at != null && here.distanceTo(at) > SAME_SPOT_METERS
}

internal val CampViewModelFactory =
    viewModelFactory {
        initializer {
            val application = application()
            CampViewModel(
                store = CampPreferences(application),
                placesStore = SavedPlacesPreferences(application),
                maps = CampMaps.shared.get(application),
                batteries = campBatteries(application.contentResolver),
            )
        }
    }
