package io.github.seijikohara.femto.data.camp

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.common.catchIoAsDefaults
import io.github.seijikohara.femto.data.common.editOrLog
import io.github.seijikohara.femto.data.common.resetOnCorruption
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private const val TAG = "CampPreferences"

/** A web page the user opens to look for places, such as a shared Google Maps list. */
@Serializable
internal data class CampLink(
    val id: Long,
    val name: String,
    val url: String,
)

/** Leaving-checklist ticks with the spot they were made at, so they survive a head-unit reboot until the van moves on. */
@Serializable
internal data class CampTicks(
    val items: Set<String> = emptySet(),
    val latitude: Double? = null,
    val longitude: Double? = null,
)

/** Saved tilt offset when the van is parked on level ground, in degrees. */
@Serializable
internal data class CampLevelZero(
    val pitchDeg: Double = 0.0,
    val rollDeg: Double = 0.0,
)

private val HttpsUrl = Regex("""https://[^\s/]+(/\S*)?""")

/**
 * Return the first https address in [text], or null for none. A maps app shares a list as a sentence with the address
 * in it, so the whole of what was copied can be pasted.
 */
internal fun campLinkUrlOrNull(text: String): String? = HttpsUrl.find(text)?.value

/**
 * The DataStore file name. The data-extraction rules exclude
 * `datastore/<name>.preferences_pb`, so a rename must move those rules too.
 */
internal const val CAMP_STORE_NAME = "camp"

private val Context.campDataStore: DataStore<Preferences> by
    preferencesDataStore(name = CAMP_STORE_NAME, corruptionHandler = resetOnCorruption(TAG))

/** What the user keeps on the camp panel. Links say where the user goes, so the store stays out of backup. */
internal interface CampStore {
    val links: Flow<List<CampLink>>

    /** The leaving checklist, or null while the user has not changed the built-in one. */
    val checklist: Flow<List<String>?>

    /** The ticked leaving-checklist items and where they were ticked. */
    val ticks: Flow<CampTicks>

    /** The van leveler's zero offset. */
    val levelZero: Flow<CampLevelZero>

    /** Store a link: a new one when [id] is null, otherwise in place of the link with that id. */
    suspend fun saveLink(
        id: Long?,
        name: String,
        url: String,
    )

    suspend fun deleteLink(id: Long)

    suspend fun replaceLinks(links: List<CampLink>)

    suspend fun setChecklist(items: List<String>)

    suspend fun updateTicks(change: (CampTicks) -> CampTicks)

    suspend fun setLevelZero(zero: CampLevelZero)

    suspend fun replaceDevices(devices: List<CampDevice>)
}

/** DataStore-backed [CampStore] and [CampDeviceStore], each list one JSON value. */
internal class CampPreferences(
    private val context: Context,
) : CampStore,
    CampDeviceStore {
    override val links: Flow<List<CampLink>> =
        context.campDataStore.data
            .catchIoAsDefaults(TAG)
            .map { it.linksOrNull().orEmpty() }

    override val checklist: Flow<List<String>?> =
        context.campDataStore.data
            .catchIoAsDefaults(TAG)
            .map { prefs -> prefs[CHECKLIST_KEY]?.let { decodeOrNull<List<String>>(it) } }

    override val ticks: Flow<CampTicks> =
        context.campDataStore.data
            .catchIoAsDefaults(TAG)
            .map { prefs -> prefs[TICKS_KEY]?.let { decodeOrNull<CampTicks>(it) } ?: CampTicks() }
            .distinctUntilChanged()

    override val levelZero: Flow<CampLevelZero> =
        context.campDataStore.data
            .catchIoAsDefaults(TAG)
            .map { prefs -> prefs[LEVEL_ZERO_KEY]?.let { decodeOrNull<CampLevelZero>(it) } ?: CampLevelZero() }
            .distinctUntilChanged()

    override val devices: Flow<List<CampDevice>> =
        context.campDataStore.data
            .catchIoAsDefaults(TAG)
            .map { it.devicesOrNull().orEmpty() }
            .distinctUntilChanged()

    override suspend fun saveLink(
        id: Long?,
        name: String,
        url: String,
    ) {
        context.campDataStore.editOrLog(TAG) { prefs ->
            // A list this build cannot read is left alone rather than replaced.
            val current = prefs.linksOrNull() ?: return@editOrLog
            val link = CampLink(id ?: prefs[NEXT_ID_KEY] ?: 1L, name, url)
            prefs[LINKS_KEY] =
                LenientJson.encodeToString(
                    if (id == null) current + link else current.map { if (it.id == id) link else it },
                )
            if (id == null) prefs[NEXT_ID_KEY] = link.id + 1
        }
    }

    override suspend fun deleteLink(id: Long) {
        context.campDataStore.editOrLog(TAG) { prefs ->
            prefs.linksOrNull()?.let { current ->
                prefs[LINKS_KEY] = LenientJson.encodeToString(current.filterNot { it.id == id })
            }
        }
    }

    override suspend fun replaceLinks(links: List<CampLink>) {
        context.campDataStore.editOrLog(TAG) { prefs ->
            prefs[LINKS_KEY] = LenientJson.encodeToString(links)
            val nextId = (links.maxOfOrNull { it.id } ?: 0L) + 1L
            if ((prefs[NEXT_ID_KEY] ?: 1L) < nextId) prefs[NEXT_ID_KEY] = nextId
        }
    }

    override suspend fun setChecklist(items: List<String>) {
        context.campDataStore.editOrLog(TAG) { prefs -> prefs[CHECKLIST_KEY] = LenientJson.encodeToString(items) }
    }

    override suspend fun updateTicks(change: (CampTicks) -> CampTicks) {
        context.campDataStore.editOrLog(TAG) { prefs ->
            val current = prefs[TICKS_KEY]?.let { decodeOrNull<CampTicks>(it) } ?: CampTicks()
            val next = change(current)
            if (next != current) prefs[TICKS_KEY] = LenientJson.encodeToString(next)
        }
    }

    override suspend fun setLevelZero(zero: CampLevelZero) {
        context.campDataStore.editOrLog(TAG) { prefs -> prefs[LEVEL_ZERO_KEY] = LenientJson.encodeToString(zero) }
    }

    override suspend fun replaceDevices(devices: List<CampDevice>) {
        context.campDataStore.editOrLog(TAG) { prefs -> prefs[DEVICES_KEY] = LenientJson.encodeToString(devices) }
    }

    override suspend fun saveDevice(device: CampDevice) =
        editDevices { current ->
            if (current.any { it.address == device.address }) {
                current.map { if (it.address == device.address) device else it }
            } else {
                current + device
            }
        }

    override suspend fun deleteDevice(address: String) =
        editDevices { current -> current.filterNot { it.address == address } }

    private suspend fun editDevices(change: (List<CampDevice>) -> List<CampDevice>) {
        context.campDataStore.editOrLog(TAG) { prefs ->
            prefs.devicesOrNull()?.let { prefs[DEVICES_KEY] = LenientJson.encodeToString(change(it)) }
        }
    }

    private fun Preferences.linksOrNull(): List<CampLink>? = listOrNull(LINKS_KEY)

    private fun Preferences.devicesOrNull(): List<CampDevice>? = listOrNull(DEVICES_KEY)

    private inline fun <reified T> Preferences.listOrNull(key: Preferences.Key<String>): List<T>? =
        when (val json = this[key]) {
            null -> emptyList()
            else -> decodeOrNull(json)
        }

    // The log names the failure class only: a link is the user's own.
    private inline fun <reified T> decodeOrNull(json: String): T? =
        runCatching { LenientJson.decodeFromString<T>(json) }
            .onFailure { Log.w(TAG, "camp data unreadable: ${it.javaClass.simpleName}") }
            .getOrNull()

    private companion object {
        val LINKS_KEY = stringPreferencesKey("links")
        val NEXT_ID_KEY = longPreferencesKey("next_link_id")
        val DEVICES_KEY = stringPreferencesKey("devices")
        val CHECKLIST_KEY = stringPreferencesKey("checklist")
        val TICKS_KEY = stringPreferencesKey("ticks")
        val LEVEL_ZERO_KEY = stringPreferencesKey("level_zero")
    }
}
