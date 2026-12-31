package io.github.seijikohara.femto.data.music

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.seijikohara.femto.data.common.LegacyAndroidApis
import io.github.seijikohara.femto.data.common.catchIoAsDefaults
import io.github.seijikohara.femto.data.common.editOrLog
import io.github.seijikohara.femto.data.common.resetOnCorruption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private const val TAG = "MusicSources"
private val Context.sources by preferencesDataStore("music_source", corruptionHandler = resetOnCorruption(TAG))
private val selected = stringPreferencesKey("player")

internal data class MusicApp(
    val packageName: String,
    val label: String,
)

internal class MusicSources(
    private val context: Context,
) {
    val selection = context.sources.data
        .catchIoAsDefaults(TAG)
        .map { it[selected] }

    suspend fun read(): String? = selection.first()

    suspend fun save(app: MusicApp?) {
        context.sources.editOrLog(TAG) { prefs ->
            if (app == null) prefs.remove(selected) else prefs[selected] = app.packageName
        }
    }

    // Only offer apps with a launcher activity. Some players omit CATEGORY_APP_MUSIC.
    suspend fun installed(): List<MusicApp> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val players = pm
                .handlers(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC))
                .mapTo(
                    mutableSetOf("com.google.android.apps.youtube.music", "com.spotify.music"),
                ) { it.activityInfo.packageName }
            pm
                .handlers(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter {
                    it.packageName != context.packageName &&
                        (it.packageName in players || it.category == ApplicationInfo.CATEGORY_AUDIO)
                }.map { MusicApp(it.packageName, it.loadLabel(pm).toString()) }
                .sortedBy { it.label.lowercase() }
        }

    private fun PackageManager.handlers(intent: Intent) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            LegacyAndroidApis.queryActivities(this, intent, 0)
        }
}
