package io.github.seijikohara.femto.ui.common

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.common.isGranted
import io.github.seijikohara.femto.data.common.survivingActivityStart
import io.github.seijikohara.femto.data.system.SystemPermissionSignals

/** Ask only on a feature action, and refresh readers even when the result is a denial. */
@Composable
internal fun rememberRuntimePermissionRequest(): (List<String>) -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var offerSettings by remember { mutableStateOf(false) }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        SystemPermissionSignals.refreshes.tryEmit(Unit)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // Android silently declines later requests after repeated denials. A partial
        // grant (e.g. approximate location) should still let the feature start.
        offerSettings = result.isNotEmpty() && result.values.none { it } &&
            result.keys.all { activity?.shouldShowRequestPermissionRationale(it) == false }
        SystemPermissionSignals.refreshes.tryEmit(Unit)
    }
    if (offerSettings) {
        MessageDialog(
            title = stringResource(R.string.camp_device_allow),
            text = stringResource(R.string.app_name) + " → " + stringResource(R.string.diagnostics_section_permissions),
            confirmLabel = stringResource(R.string.settings_open_system_settings),
            dismissLabel = stringResource(android.R.string.cancel),
            onDismiss = { offerSettings = false },
            onConfirm = {
                offerSettings = false
                val details =
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    )
                survivingActivityStart(log = { Log.w("Permissions", "Cannot open app settings", it) }) {
                    settings.launch(details)
                }
            },
        )
    }
    return { permissions ->
        val missing = permissions.filterNot(context::isGranted)
        if (missing.isNotEmpty()) launcher.launch(missing.toTypedArray())
    }
}
