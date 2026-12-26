package io.github.seijikohara.femto.data.places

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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private const val TAG = "SavedPlacesPreferences"

/**
 * A destination the user kept: a [label] and the [target] it hands off, and
 * optionally a [name] of the user's own. [label] is what the place was saved as
 * (the typed text, an address or coordinates) and never changes; [name] sits on
 * top of it and is null until the user gives one. Absent from the stored JSON
 * while null, so an older build reads the place unchanged.
 */
@Serializable
internal data class SavedPlace(
    val id: Long,
    val label: String,
    val target: PlaceTarget,
    val name: String? = null,
    val category: PlaceCategory = PlaceCategory.UNCATEGORIZED,
    val icon: PlaceIcon? = null,
    val dashboardOrder: Long? = null,
) {
    val displayIcon: PlaceIcon get() = icon ?: category.defaultIcon

    /** What the row, the screen-reader labels and a point's pin call the place: the name, else the label. */
    val title: String get() = name ?: label

    /**
     * The line under the [title], or null for none. A named place says what it was saved as (the typed text, else
     * the label); an unnamed one repeats nothing, except that a typed text differing from its label still shows, so
     * "Office" says where it goes.
     */
    val detail: String?
        get() {
            val text = (target as? PlaceTarget.Query)?.text
            return if (name != null) text ?: label else text?.takeIf { it != label }
        }
}

// A name is a row title and, for a point, the pin label inside a geo: URI, where
// each non-ASCII character costs up to nine characters once percent-encoded (three
// UTF-8 bytes). 60 characters keep even an all-CJK pin label near 540 characters,
// well short of what a maps app or an intent takes without trouble, and are more
// than a row shows before it ellipsizes.
internal const val MAX_PLACE_NAME_LENGTH = 60

/**
 * Cut [text] to [MAX_PLACE_NAME_LENGTH] without leaving half a surrogate pair at the end. The panel's field and
 * [placeNameOrNull] share it, so what the field lets through is what the store keeps.
 */
internal fun capPlaceName(text: String): String = text.takeWhole(MAX_PLACE_NAME_LENGTH)

/**
 * The name to store for a place saved as [label]: [name] trimmed and capped, or null when nothing is left or it
 * equals the label (the label already says it, so the row is as it was before).
 */
internal fun placeNameOrNull(
    name: String?,
    label: String,
): String? =
    name
        ?.trim()
        ?.let(::capPlaceName)
        ?.trim()
        ?.takeIf { it.isNotEmpty() && it != label }

/**
 * The DataStore file name. The data-extraction rules exclude
 * `datastore/<name>.preferences_pb`, so a rename must move those rules too.
 */
internal const val SAVED_PLACES_STORE_NAME = "saved_places"

// Internal (not private): SavedPlacesPreferencesTest seeds and clears the raw store.
internal val Context.savedPlacesDataStore: DataStore<Preferences> by
    preferencesDataStore(name = SAVED_PLACES_STORE_NAME, corruptionHandler = resetOnCorruption(TAG))

/**
 * The destination panel's saved places, in insertion order (newest last, so a
 * place keeps its position as others are added). Location data: the store
 * stays on the device and out of backup and device transfer, and nothing here
 * logs a label, a name, a query or a coordinate.
 */
internal interface SavedPlacesStore {
    val places: Flow<List<SavedPlace>>

    /** Append a place and return its id, or null when it could not be written. */
    suspend fun add(
        label: String,
        target: PlaceTarget,
    ): Long?

    suspend fun delete(id: Long)

    /** Commit the name, category, icon and dashboard position in a single edit. */
    suspend fun updatePreset(
        id: Long,
        name: String?,
        category: PlaceCategory,
        icon: PlaceIcon?,
        pinned: Boolean,
        moveToFirst: Boolean = false,
    )
}

/**
 * DataStore-backed [SavedPlacesStore]. The list is one JSON value: a handful
 * of places needs no table, and one key reads and writes the order whole.
 */
internal class SavedPlacesPreferences(
    private val context: Context,
) : SavedPlacesStore {
    override val places: Flow<List<SavedPlace>> =
        context.savedPlacesDataStore.data
            .catchIoAsDefaults(TAG)
            .map { prefs -> prefs.placesOrNull().orEmpty() }

    // The id comes from a counter kept beside the list rather than from the
    // list's largest id, so deleting the newest place never frees its id for
    // the next one: a tap on a row on its way out cannot hit a different place.
    // An unreadable list skips the write (see placesOrNull).
    override suspend fun add(
        label: String,
        target: PlaceTarget,
    ): Long? {
        var added: Long? = null
        val written = context.savedPlacesDataStore.editOrLog(TAG) { prefs ->
            prefs.placesOrNull()?.let { current ->
                val id = maxOf(prefs[NEXT_ID_KEY] ?: 1L, (current.maxOfOrNull { it.id } ?: 0L) + 1)
                prefs[PLACES_KEY] = LenientJson.encodeToString(current + SavedPlace(id, label, target))
                prefs[NEXT_ID_KEY] = id + 1
                added = id
            }
        }
        return added.takeIf { written }
    }

    override suspend fun delete(id: Long) {
        context.savedPlacesDataStore.editOrLog(TAG) { prefs ->
            prefs.placesOrNull()?.let { current ->
                prefs[PLACES_KEY] = LenientJson.encodeToString(current.filterNot { it.id == id })
            }
        }
    }

    override suspend fun updatePreset(
        id: Long,
        name: String?,
        category: PlaceCategory,
        icon: PlaceIcon?,
        pinned: Boolean,
        moveToFirst: Boolean,
    ) {
        context.savedPlacesDataStore.editOrLog(TAG) { prefs ->
            prefs.placesOrNull()?.let { current ->
                prefs[PLACES_KEY] =
                    LenientJson.encodeToString(current.withPreset(id, name, category, icon, pinned, moveToFirst))
            }
        }
    }

    // The stored list, empty when none is stored, or null when one is stored
    // that this build cannot read (damaged, or a place type from a newer
    // build). The panel then shows no places, and add and delete leave the
    // value alone rather than replace it: a downgrade must not wipe what a
    // newer build saved.
    private fun Preferences.placesOrNull(): List<SavedPlace>? =
        when (val json = this[PLACES_KEY]) {
            null -> emptyList()
            else -> storedPlacesOrNull(json)
        }

    private companion object {
        val PLACES_KEY = stringPreferencesKey("saved_places")
        val NEXT_ID_KEY = longPreferencesKey("saved_places_next_id")
    }
}

// The log names the failure class only: the stored text is location data.
private fun storedPlacesOrNull(json: String): List<SavedPlace>? =
    runCatching { LenientJson.decodeFromString<List<SavedPlace>>(json) }
        .onFailure { Log.w(TAG, "saved places unreadable: ${it.javaClass.simpleName}") }
        .getOrNull()
