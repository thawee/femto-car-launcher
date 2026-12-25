package io.github.seijikohara.femto.data.places

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.util.Log
import androidx.core.net.toUri
import io.github.seijikohara.femto.data.common.LegacyAndroidApis

private const val TAG = "DestinationHandoff"

/**
 * Return the implicit intent that hands [target] to whichever app handles
 * `geo:` ([geoHandoffUri]). The launch ([geoLaunchIntentOrNull]) and
 * [hasDestinationHandler] share it, so the check asks with the action and
 * scheme the launch sends.
 */
internal fun destinationIntent(
    target: PlaceTarget,
    label: String = "",
): Intent = geoViewIntent(geoHandoffUri(target, label))

/** Return the implicit intent that views the `geo:` URI [uri]. */
internal fun geoViewIntent(uri: String): Intent = Intent(Intent.ACTION_VIEW, uri.toUri())

/** An activity by its package and class name: the hand-off rule's view of a component, free of Android types. */
internal data class AppActivity(
    val packageName: String,
    val className: String,
)

/**
 * The package manager's two answers the hand-off rule needs about one `geo:`
 * intent, both for default-category activities as `startActivity` matches them.
 */
internal interface GeoHandlerLookup {
    /** Every activity that takes the intent. */
    fun handlers(): List<AppActivity>

    /** What the intent resolves to: the user's default, the system's chooser, or null. */
    fun resolvedOrNull(): AppActivity?
}

/** How the launcher starts a `geo:` hand-off; see [geoHandoffChoice]. */
internal sealed interface GeoHandoffChoice {
    /** No app but the launcher itself takes it. */
    data object NoHandler : GeoHandoffChoice

    /** Start [activity] explicitly. */
    data class Direct(
        val activity: AppActivity,
    ) : GeoHandoffChoice

    /** Let the user pick, leaving out [excluded]: the launcher's own entrance and any app that just failed to open. */
    data class Chooser(
        val excluded: List<AppActivity>,
    ) : GeoHandoffChoice
}

/**
 * Decide how the launcher starts a `geo:` hand-off now that it takes `geo:`
 * itself (the destination entrance), so the hand-off never comes back to it.
 *
 * 1. The handlers, minus every activity of [ownPackage] and [excludedPackage]. None: [GeoHandoffChoice.NoHandler].
 * 2. An installed [preferredPackage] handler takes precedence over the system default.
 * 3. The resolved activity is the user's default only if it is among those
 *    handlers; that rules out the system's resolver and the launcher itself.
 *    A default is started explicitly, as an implicit start would reach it.
 * 4. Otherwise one handler is started explicitly, and several go through a
 *    chooser without the launcher. The chooser offers no "Always", which the
 *    system's resolver did; a default set in the system settings still
 *    applies through step 3.
 */
internal fun GeoHandlerLookup.geoHandoffChoice(
    ownPackage: String,
    preferredPackage: String? = null,
    excludedPackage: String? = null,
): GeoHandoffChoice {
    val (own, others) = handlers().partition { it.packageName == ownPackage || it.packageName == excludedPackage }
    val preferred = others.firstOrNull { it.packageName == preferredPackage }
    val resolved = resolvedOrNull()
    return when {
        others.isEmpty() -> GeoHandoffChoice.NoHandler
        preferred != null -> GeoHandoffChoice.Direct(preferred)
        resolved != null && resolved in others -> GeoHandoffChoice.Direct(resolved)
        others.size == 1 -> GeoHandoffChoice.Direct(others.single())
        else -> GeoHandoffChoice.Chooser(excluded = own)
    }
}

/**
 * Return the intent that starts the `geo:` hand-off [view] (an implicit
 * `ACTION_VIEW`, as [destinationIntent] or [geoViewIntent] builds it) by
 * [geoHandoffChoice], ready for a new task, or null when no other app takes it.
 * Every `geo:` start the launcher makes goes through here.
 */
internal fun Context.geoLaunchIntentOrNull(
    view: Intent,
    preferredPackage: String? = null,
    excludedPackage: String? = null,
): Intent? =
    when (
        val choice =
            PackageManagerGeoLookup(
                packageManager,
                view,
            ).geoHandoffChoice(packageName, preferredPackage, excludedPackage)
    ) {
        GeoHandoffChoice.NoHandler -> {
            null
        }

        is GeoHandoffChoice.Direct -> {
            Intent(view).setComponent(choice.activity.toComponentName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        is GeoHandoffChoice.Chooser -> {
            Intent
                .createChooser(view, null)
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, choice.excluded.map { it.toComponentName() }.toTypedArray())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

/**
 * Return whether an app other than the launcher takes a destination hand-off,
 * by the rule the launch follows ([geoHandoffChoice]).
 *
 * The manifest's `<queries>` entry for the `geo` scheme keeps such an app
 * visible on Android 11+ even when it has no launcher icon. A failed lookup
 * answers true: a wrong "no app" would block a hand-off that works, while a
 * wrong "yes" lets the launch report an unavailable handler when tapped.
 */
internal fun Context.hasDestinationHandler(): Boolean =
    runCatching {
        PackageManagerGeoLookup(packageManager, destinationIntent(PlaceTarget.Query("")))
            .geoHandoffChoice(packageName) != GeoHandoffChoice.NoHandler
    }.onFailure { Log.w(TAG, "geo handler lookup failed: ${it.javaClass.simpleName}") }
        .getOrDefault(true)

private class PackageManagerGeoLookup(
    private val packageManager: PackageManager,
    private val intent: Intent,
) : GeoHandlerLookup {
    override fun handlers(): List<AppActivity> =
        packageManager.geoHandlers(intent).map { AppActivity(it.activityInfo.packageName, it.activityInfo.name) }

    override fun resolvedOrNull(): AppActivity? =
        (
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                LegacyAndroidApis.resolveActivity(packageManager, intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        )?.activityInfo?.let { AppActivity(it.packageName, it.name) }
}

internal fun PackageManager.geoHandlers(intent: Intent): List<ResolveInfo> =
    (
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            )
        } else {
            LegacyAndroidApis.queryActivities(this, intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
    ).filter { it.activityInfo.exported && it.activityInfo.enabled && it.activityInfo.applicationInfo.enabled }

private fun AppActivity.toComponentName(): ComponentName = ComponentName(packageName, className)
