@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.ui.camp

import android.location.Location
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.data.camp.CAMP_MAP_DAILY
import io.github.seijikohara.femto.data.camp.CAMP_MAP_ON_OPEN
import io.github.seijikohara.femto.data.camp.CampBackup
import io.github.seijikohara.femto.data.camp.CampMapPlace
import io.github.seijikohara.femto.data.camp.CampMapSource
import io.github.seijikohara.femto.data.camp.CampMaps
import io.github.seijikohara.femto.data.camp.CampPreferences
import io.github.seijikohara.femto.data.camp.CampStore
import io.github.seijikohara.femto.data.camp.CampTicks
import io.github.seijikohara.femto.data.camp.targetOrNull
import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.WhileUiSubscribed
import io.github.seijikohara.femto.data.common.femtoUserAgent
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceSource
import io.github.seijikohara.femto.data.devices.CampDevices
import io.github.seijikohara.femto.data.devices.DeviceException
import io.github.seijikohara.femto.data.devices.DeviceProblem
import io.github.seijikohara.femto.data.devices.NearbyDevice
import io.github.seijikohara.femto.data.goodmiles.campBatteries
import io.github.seijikohara.femto.data.places.PlaceCategory
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.places.SavedPlacesPreferences
import io.github.seijikohara.femto.data.places.SavedPlacesStore
import io.github.seijikohara.femto.data.weather.AirQualityApi
import io.github.seijikohara.femto.data.weather.ForecastResult
import io.github.seijikohara.femto.data.weather.MetNorwayApi
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.data.weather.toSnapshot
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
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

// How far from where they were made the checklist's ticks still count. Beyond a parked receiver's drift, and well
// inside any move to another spot.
private const val SAME_SPOT_METERS = 200.0
private const val DUPLICATE_DEG = 1e-4
private const val MAX_IMPORT_PLACES = 200

private data class SpotWeatherState(
    val spotId: Long? = null,
    val weather: WeatherSnapshot? = null,
    val loading: Boolean = false,
)

/**
 * Backs the camp panel. The checklist's ticks belong to the spot they were made at: opened somewhere else, the panel
 * starts a fresh list, so a tick from the last camp never says the gas is off here. The position decides rather than
 * the motion, because the launcher hears no motion while a maps app is in front.
 */
internal class CampViewModel(
    private val store: CampStore,
    private val placesStore: SavedPlacesStore,
    private val maps: CampMapSource,
    private val devices: CampDeviceSource,
    goodmilesBatteries: Flow<List<CampBattery>> = flowOf(emptyList()),
    private val fetchWeather: suspend (latitude: Double, longitude: Double) -> WeatherSnapshot? = { _, _ -> null },
) : ViewModel() {
    private val editing = MutableStateFlow(false)
    private val search = MutableStateFlow<DeviceSearch?>(null)
    private val spotWeather = MutableStateFlow(SpotWeatherState())
    private var searching: Job? = null
    private var weatherJob: Job? = null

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
            combine(store.checklist, store.ticks, store.levelZero, ::Triple),
            combine(placesStore.places, devicesState, ::Pair),
            spotWeather,
            editing,
        ) { (links, maps), (checklist, ticks, levelZero), (places, devices), spot, edit ->
            CampUiState(
                links = links,
                maps = maps,
                spots = places.campSpots(),
                devices = devices,
                checklist = checklist,
                ticked = ticks.items,
                editing = edit,
                levelZero = levelZero,
                selectedWeatherSpotId = spot.spotId,
                spotWeather = spot.weather,
                spotWeatherLoading = spot.loading,
            )
        }.stateIn(viewModelScope, WhileUiSubscribed, CampUiState())

    fun onAction(action: CampAction) {
        when (action) {
            is CampAction.Opened -> {
                editing.value = false
                maps.refresh(CAMP_MAP_ON_OPEN)
                viewModelScope.launch {
                    store.updateTicks { if (it.madeAwayFrom(action.here)) CampTicks() else it }
                }
            }

            is CampAction.Tick -> {
                viewModelScope.launch {
                    store.updateTicks { current ->
                        val items =
                            if (action.item in current.items) {
                                current.items - action.item
                            } else {
                                current.items + action.item
                            }
                        CampTicks(
                            items = items,
                            latitude = action.here?.latitude ?: current.latitude,
                            longitude = action.here?.longitude ?: current.longitude,
                        )
                    }
                }
            }

            CampAction.ClearTicks -> {
                viewModelScope.launch { store.updateTicks { CampTicks() } }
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

            is CampAction.SetLevelZero -> {
                viewModelScope.launch { store.setLevelZero(action.zero) }
            }

            is CampAction.SelectWeatherSpot -> {
                selectWeatherSpot(action.placeId)
            }

            is CampAction.ImportPlaces -> {
                viewModelScope.launch { importPlaces(action.places) }
            }

            is CampAction.RestoreBackup -> {
                viewModelScope.launch { restoreBackup(action.backup) }
            }
        }
    }

    private fun selectWeatherSpot(placeId: Long?) {
        weatherJob?.cancel()
        if (placeId == null) {
            spotWeather.value = SpotWeatherState()
            return
        }
        weatherJob =
            viewModelScope.launch {
                val point =
                    placesStore.places
                        .first()
                        .firstOrNull { it.id == placeId }
                        ?.target as? PlaceTarget.Point
                if (point == null) {
                    spotWeather.value = SpotWeatherState()
                    return@launch
                }
                spotWeather.value = SpotWeatherState(spotId = placeId, loading = true)
                val forecast = fetchWeather(point.latitude, point.longitude)
                spotWeather.value = SpotWeatherState(spotId = placeId, weather = forecast, loading = false)
            }
    }

    private suspend fun importPlaces(places: List<CampMapPlace>) {
        val existing = placesStore.places.first().toMutableList()
        places.take(MAX_IMPORT_PLACES).forEach { imported ->
            val target = PlaceTarget.Point(imported.latitude, imported.longitude)
            if (existing.hasNear(target)) return@forEach
            val label = imported.name.ifBlank { "${imported.latitude}, ${imported.longitude}" }
            val id = placesStore.add(label, target) ?: return@forEach
            placesStore.updatePreset(
                id = id,
                name = imported.name.takeIf { it.isNotBlank() && it != label },
                category = PlaceCategory.CAMPSITE,
                icon = null,
                pinned = false,
            )
            existing += SavedPlace(id = id, label = label, target = target, category = PlaceCategory.CAMPSITE)
        }
    }

    private suspend fun restoreBackup(backup: CampBackup) {
        store.replaceLinks(backup.links)
        backup.checklist?.let { store.setChecklist(it) }
        store.replaceDevices(backup.devices)
        store.setLevelZero(backup.levelZero)
        val existing = placesStore.places.first().toMutableList()
        backup.spots.forEach { spot ->
            val target = spot.targetOrNull() ?: return@forEach
            if (target is PlaceTarget.Point && existing.hasNear(target)) return@forEach
            if (target is PlaceTarget.Query && existing.any { it.target == target }) return@forEach
            val id = placesStore.add(spot.label, target) ?: return@forEach
            placesStore.updatePreset(
                id = id,
                name = spot.name,
                category = spot.category,
                icon = spot.icon,
                pinned = false,
            )
            existing +=
                SavedPlace(
                    id = id,
                    label = spot.label,
                    target = target,
                    name = spot.name,
                    category = spot.category,
                    icon = spot.icon,
                )
        }
        maps.refresh(CAMP_MAP_DAILY)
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

private fun List<SavedPlace>.hasNear(point: PlaceTarget.Point): Boolean =
    any { place ->
        val other = place.target as? PlaceTarget.Point ?: return@any false
        abs(other.latitude - point.latitude) < DUPLICATE_DEG && abs(other.longitude - point.longitude) < DUPLICATE_DEG
    }

private fun String.capName(): String = take(CampDevice.NAME_LENGTH).trim()

private fun CampTicks.madeAwayFrom(here: PlaceTarget.Point?): Boolean =
    here != null &&
        latitude != null &&
        longitude != null &&
        here.distanceTo(PlaceTarget.Point(latitude, longitude)) > SAME_SPOT_METERS

internal val CampViewModelFactory =
    viewModelFactory {
        initializer {
            val application = application()
            val httpClient = HttpClients.cached(application)
            val weatherApi =
                MetNorwayApi(
                    client = httpClient,
                    baseUrl = BuildConfig.WEATHER_BASE_URL,
                    userAgent = femtoUserAgent,
                )
            val airQualityApi =
                AirQualityApi(
                    client = httpClient,
                    baseUrl = BuildConfig.AIR_QUALITY_BASE_URL,
                    userAgent = femtoUserAgent,
                )
            CampViewModel(
                store = CampPreferences(application),
                placesStore = SavedPlacesPreferences(application),
                maps = CampMaps.shared.get(application),
                devices = CampDevices.shared.get(application),
                goodmilesBatteries = campBatteries(application.contentResolver),
                fetchWeather = { latitude, longitude ->
                    when (val result = weatherApi.forecast(latitude, longitude)) {
                        is ForecastResult.Received -> {
                            val now = Instant.now()
                            val location =
                                Location("camp").apply {
                                    this.latitude = latitude
                                    this.longitude = longitude
                                }
                            val pm25 = airQualityApi.pm25(latitude, longitude)
                            runCatching {
                                result.forecast
                                    .toSnapshot(
                                        location = location,
                                        zone = ZoneId.systemDefault(),
                                        now = now,
                                        fetchedAt = result.cachedAtMs?.let(Instant::ofEpochMilli) ?: now,
                                    )?.copy(pm25UgM3 = pm25)
                            }.getOrNull()
                        }

                        else -> {
                            null
                        }
                    }
                },
            )
        }
    }
