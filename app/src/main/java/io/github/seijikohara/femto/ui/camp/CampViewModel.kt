@file:OptIn(ExperimentalCoroutinesApi::class)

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
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceSource
import io.github.seijikohara.femto.data.devices.CampDevices
import io.github.seijikohara.femto.data.devices.DeviceException
import io.github.seijikohara.femto.data.devices.DeviceProblem
import io.github.seijikohara.femto.data.devices.NearbyDevice
import io.github.seijikohara.femto.data.goodmiles.campBatteries
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlacesPreferences
import io.github.seijikohara.femto.data.places.SavedPlacesStore
import io.github.seijikohara.femto.ui.common.application
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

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
    private val devices: CampDeviceSource,
    goodmilesBatteries: Flow<List<CampBattery>> = flowOf(emptyList()),
) : ViewModel() {
    private val ticks = MutableStateFlow(Ticks())
    private val editing = MutableStateFlow(false)
    private val search = MutableStateFlow<DeviceSearch?>(null)
    private var searching: Job? = null

    // Goodmiles read the batteries before the launcher did. Only poll it while no device is added here.
    private val legacyBatteries: Flow<List<CampBattery>> =
        devices.devices
            .map { it.isEmpty() }
            .distinctUntilChanged()
            .flatMapLatest { empty -> if (empty) goodmilesBatteries else flowOf(emptyList()) }

    private val devicesState: Flow<CampDevicesUiState> =
        combine(devices.views, devices.devices, devices.paused, search, legacyBatteries) {
            views,
            added,
            paused,
            search,
            goodmiles,
            ->
            CampDevicesUiState(
                views = if (added.isEmpty()) goodmiles else views,
                added = added,
                paused = paused,
                search = search,
            )
        }

    val uiState: StateFlow<CampUiState> =
        combine(
            combine(store.links, maps.maps, ::Pair),
            store.checklist,
            combine(placesStore.places, devicesState, ::Pair),
            ticks,
            editing,
        ) { (links, maps), checklist, (places, devices), ticks, edit ->
            CampUiState(
                links = links,
                maps = maps,
                spots = places.campSpots(),
                devices = devices,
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

            CampAction.SearchDevices -> {
                searchDevices()
            }

            is CampAction.PickDevice -> {
                identify(action.device)
            }

            CampAction.CloseDeviceSearch -> {
                closeSearch()
            }

            is CampAction.SaveDevice -> {
                closeSearch()
                viewModelScope.launch { devices.saveDevice(action.device) }
            }

            is CampAction.DeleteDevice -> {
                viewModelScope.launch { devices.deleteDevice(action.address) }
            }

            is CampAction.PauseDevices -> {
                devices.setPaused(action.paused)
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

    private fun searchDevices() {
        searching?.cancel()
        val problem = devices.searchProblemOrNull()
        search.value = DeviceSearch(problem = problem)
        if (problem != null) return
        searching =
            viewModelScope.launch {
                try {
                    val added = devices.devices.first().map { it.address }
                    devices.nearby().collect { found ->
                        search.value = DeviceSearch(nearby = found.filterNot { it.address in added })
                    }
                } catch (e: DeviceException) {
                    search.value = DeviceSearch(problem = e.problem)
                }
            }
    }

    // The search ends first: Android connects poorly while it looks around.
    private fun identify(device: NearbyDevice) {
        searching?.cancel()
        if (device.kind != null) {
            search.value =
                when (device.problem) {
                    null -> DeviceSearch(identified = CampDevice(device.address, device.kind, device.name.capName()))
                    else -> DeviceSearch(problem = device.problem)
                }
            return
        }
        search.value = DeviceSearch(checking = device)
        searching =
            viewModelScope.launch {
                search.value =
                    try {
                        when (val kind = devices.identify(device.address)) {
                            null -> DeviceSearch(problem = DeviceProblem.UNSUPPORTED)
                            else -> DeviceSearch(identified = CampDevice(device.address, kind, device.name.capName()))
                        }
                    } catch (e: IOException) {
                        DeviceSearch(problem = (e as? DeviceException)?.problem ?: DeviceProblem.UNREACHABLE)
                    }
            }
    }

    private fun closeSearch() {
        searching?.cancel()
        search.value = null
    }
}

private fun String.capName(): String = take(CampDevice.NAME_LENGTH).trim()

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
                devices = CampDevices.shared.get(application),
                goodmilesBatteries = campBatteries(application.contentResolver),
            )
        }
    }
