package io.github.seijikohara.femto.data.places

import android.content.Context
import android.content.pm.LauncherApps
import android.util.Log
import io.github.seijikohara.femto.data.common.packageChanges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.text.Collator

private const val TAG = "NavigationApps"

internal data class NavigationApp(
    val packageName: String,
    val label: String,
)

/** Only apps that accept the same geo intent as destination hand-off, including apps without a launcher icon. */
internal fun Context.navigationApps(): List<NavigationApp> =
    packageManager
        .geoHandlers(destinationIntent(PlaceTarget.Query("")))
        .filter { it.activityInfo.packageName != packageName }
        .distinctBy { it.activityInfo.packageName }
        .map { NavigationApp(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
        .sortedWith(compareBy(Collator.getInstance(), NavigationApp::label))

/** Re-query on installation, removal, or an enabled-state change while Settings is collecting. */
internal fun Context.navigationAppsFlow(): Flow<List<NavigationApp>> =
    getSystemService(LauncherApps::class.java)
        .packageChanges()
        .onStart { emit(Unit) }
        .map {
            withContext(Dispatchers.IO) {
                runCatching { navigationApps() }
                    .onFailure { Log.w(TAG, "geo app lookup failed: ${it.javaClass.simpleName}") }
                    .getOrDefault(emptyList())
            }
        }
