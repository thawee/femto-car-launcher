package io.github.seijikohara.femto.ui.home

import android.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.core.graphics.createBitmap
import io.github.seijikohara.femto.data.apps.key
import io.github.seijikohara.femto.testfixtures.fakeAppEntry
import io.github.seijikohara.femto.ui.drawer.AppDrawerUiState
import io.github.seijikohara.femto.ui.drawer.AppsPanel
import io.github.seijikohara.femto.ui.drawer.AppsPanelUiState
import io.github.seijikohara.femto.ui.drawer.DrawerOptions

@Composable
internal fun AppsPagesSample(
    pins: Int,
    moving: Boolean = false,
) {
    val apps =
        PagedAppLabels.sorted().mapIndexed { index, label ->
            fakeAppEntry(packageName = "com.example.app$index", className = ".Main", label = label)
                .copy(
                    icon = createBitmap(
                        96,
                        96,
                    ).apply { eraseColor(Color.HSVToColor(floatArrayOf(index * 47f % 360f, 0.5f, 0.75f))) },
                )
        }
    AppsPanel(
        uiState =
            AppsPanelUiState(
                apps = AppDrawerUiState.Content(apps = apps),
                options = DrawerOptions.Default.copy(
                    pinned = apps
                        .filterIndexed {
                            index,
                            _,
                            ->
                            index % 5 == 0
                        }.take(pins)
                        .map { it.key },
                ),
                moving = moving,
            ),
        onAction = {},
        onClose = {},
        modifier = Modifier.fillMaxSize(),
    )
}

// Enough apps for several pages, as on a head unit in use.
private val PagedAppLabels =
    listOf(
        "Bluetooth",
        "Calculator",
        "Calendar",
        "Camera",
        "Chrome",
        "Clock",
        "Contacts",
        "Drive",
        "Files",
        "Gallery",
        "Goodmiles",
        "Grab",
        "Keep",
        "LINE",
        "Maps",
        "Messages",
        "Music",
        "Netflix",
        "Notes",
        "Phone",
        "Photos",
        "Play Store",
        "Podcasts",
        "Radio",
        "Recorder",
        "Settings",
        "Shazam",
        "Sound",
        "Spotify",
        "Telegram",
        "Translate",
        "Video",
        "VLC",
        "Waze",
        "Weather",
        "YouTube",
        "YT Music",
        "Zello",
    )
