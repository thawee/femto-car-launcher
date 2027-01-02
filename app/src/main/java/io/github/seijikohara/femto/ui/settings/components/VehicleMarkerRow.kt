package io.github.seijikohara.femto.ui.settings.components

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.VehicleMarker
import io.github.seijikohara.femto.ui.common.ChoiceDialog
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun VehicleMarkerRow(
    marker: VehicleMarker,
    onSelect: (VehicleMarker) -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val photo = withContext(Dispatchers.IO) { VehicleMarker.importPhotoOrNull(context, uri) }
                importing = false
                failed = photo == null
                if (photo != null) onSelect(photo)
            }
        }
    }
    val title = stringResource(R.string.settings_vehicle_marker)
    val options = listOf(
        VehicleMarker.Campervan to stringResource(R.string.settings_vehicle_campervan),
        VehicleMarker.Car to stringResource(R.string.settings_vehicle_car),
        VehicleMarker.Arrow to stringResource(R.string.settings_vehicle_arrow),
        null to stringResource(R.string.settings_vehicle_pick),
    )
    val selected = marker.takeUnless { it is VehicleMarker.Photo }
    SettingsListItem(
        title = title,
        shapes = shapes,
        modifier = modifier,
        enabled = !importing,
        summary = when {
            failed -> stringResource(R.string.settings_vehicle_error)
            marker is VehicleMarker.Photo -> stringResource(R.string.settings_vehicle_photo)
            else -> options.first { it.first == marker }.second
        },
        summaryLiveRegion = true,
        onClick = { open = true },
    ) {
        if (marker != VehicleMarker.Arrow) {
            val preview by produceState<Bitmap?>(null, marker) {
                value = withContext(Dispatchers.Default) { marker.bitmapOrNull(context) }
            }
            preview?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .size(FemtoDimens.MinTouchTarget)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
        }
    }
    if (open) {
        ChoiceDialog(
            title = title,
            options = options,
            selected = selected,
            onSelect = { choice ->
                open = false
                failed = false
                if (choice != null) {
                    onSelect(choice)
                } else {
                    try {
                        picker.launch(arrayOf("image/*"))
                    } catch (_: SecurityException) {
                        failed = true
                    } catch (_: ActivityNotFoundException) {
                        failed = true
                    }
                }
            },
            onDismiss = { open = false },
        )
    }
}
