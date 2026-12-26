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
import kotlinx.coroutines.flow.Flow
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

    /** Store a link: a new one when [id] is null, otherwise in place of the link with that id. */
    suspend fun saveLink(
        id: Long?,
        name: String,
        url: String,
    )

    suspend fun deleteLink(id: Long)

    suspend fun setChecklist(items: List<String>)
}

/** DataStore-backed [CampStore], each list one JSON value. */
internal class CampPreferences(
    private val context: Context,
) : CampStore {
    override val links: Flow<List<CampLink>> =
        context.campDataStore.data
            .catchIoAsDefaults(TAG)
            .map { it.linksOrNull().orEmpty() }

    override val checklist: Flow<List<String>?> =
        context.campDataStore.data
            .catchIoAsDefaults(TAG)
            .map { prefs -> prefs[CHECKLIST_KEY]?.let { decodeOrNull<List<String>>(it) } }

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

    override suspend fun setChecklist(items: List<String>) {
        context.campDataStore.editOrLog(TAG) { prefs -> prefs[CHECKLIST_KEY] = LenientJson.encodeToString(items) }
    }

    private fun Preferences.linksOrNull(): List<CampLink>? =
        when (val json = this[LINKS_KEY]) {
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
        val CHECKLIST_KEY = stringPreferencesKey("checklist")
    }
}
