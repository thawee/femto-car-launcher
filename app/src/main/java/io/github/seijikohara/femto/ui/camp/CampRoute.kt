package io.github.seijikohara.femto.ui.camp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.ui.common.GlassConfig

/** Binds [CampViewModel] to [CampPanel]. The dashboard opens it only while the van stands, and closes it as it moves. */
@Composable
internal fun CampRoute(
    weather: WeatherSnapshot?,
    here: PlaceTarget.Point?,
    formats: CampFormats,
    links: CampLinks,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
) {
    val viewModel: CampViewModel = viewModel(factory = CampViewModelFactory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Again once the position is known, which the ticks are judged by.
    LaunchedEffect(here != null) { viewModel.onAction(CampAction.Opened(here)) }
    CampPanel(
        uiState = uiState,
        weather = weather,
        here = here,
        formats = formats,
        links = links,
        onAction = viewModel::onAction,
        onClose = onClose,
        modifier = modifier,
        hazeState = hazeState,
        glassConfig = glassConfig,
    )
}
