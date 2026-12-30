package io.github.seijikohara.femto.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.seijikohara.femto.data.copilot.CoPilotStore
import io.github.seijikohara.femto.data.copilot.TripPlanStore
import io.github.seijikohara.femto.ui.video.VideoAction
import io.github.seijikohara.femto.ui.video.VideoHost
import io.github.seijikohara.femto.ui.video.VideoSurface
import io.github.seijikohara.femto.ui.video.VideoViewModel
import io.github.seijikohara.femto.ui.video.VideoViewModelFactory
import io.github.seijikohara.femto.ui.video.rememberVideoPicker

@Composable
internal fun HomeRoute(
    settings: DashboardSettings,
    onEvent: (HomeEvent) -> Unit,
    modifier: Modifier = Modifier,
    sheetOpen: Boolean = false,
    // Called once for each place another app sends, as the destination panel opens on it: the host's sheets are
    // windows above the dashboard and would hide the panel, so the host closes them here.
    onReceivePlace: () -> Unit = {},
) {
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModelFactory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val pinnedPlaces by viewModel.pinnedPlaces.collectAsStateWithLifecycle()
    val moving by viewModel.moving.collectAsStateWithLifecycle()
    val pendingUndo by viewModel.pendingUndo.collectAsStateWithLifecycle()
    val goodmiles by viewModel.goodmiles.collectAsStateWithLifecycle()
    val campDevices by viewModel.campDevices.collectAsStateWithLifecycle()
    val volume by viewModel.volume.collectAsStateWithLifecycle()
    val updatePrompt by viewModel.updatePrompt.collectAsStateWithLifecycle()
    val receivedPlace by viewModel.receivedPlace.collectAsStateWithLifecycle()
    val coPilot by CoPilotStore.settings.collectAsStateWithLifecycle()
    val tripPlan by TripPlanStore.plan.collectAsStateWithLifecycle()
    val currentOnReceivePlace by rememberUpdatedState(onReceivePlace)
    // Keyed on the value the dashboard opens the panel on, so the sheets close as the panel opens; once the panel
    // holds the place the inbox is empty, and a recreated dashboard closes nothing.
    LaunchedEffect(receivedPlace) {
        if (receivedPlace != null) currentOnReceivePlace()
    }
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event -> currentOnEvent(event) }
    }
    // The video window's player lives in its own ViewModel, so playback
    // outlives the composition while the launcher is off screen. Building it
    // builds no player: ExoPlayer comes with the first file the window loads.
    val videoViewModel: VideoViewModel = viewModel(factory = VideoViewModelFactory)
    val video by videoViewModel.uiState.collectAsStateWithLifecycle()
    val videoPictureVisible by videoViewModel.pictureVisible.collectAsStateWithLifecycle()
    val pickVideo = rememberVideoPicker { uri -> videoViewModel.onAction(VideoAction.FilePicked(uri)) }
    val onVideoAction: (VideoAction) -> Unit = { action ->
        if (action == VideoAction.PickFile) pickVideo() else videoViewModel.onAction(action)
    }
    val videoSurface: @Composable (Modifier) -> Unit =
        remember(videoViewModel) {
            { surfaceModifier -> VideoSurface(host = videoViewModel.surfaceHost, modifier = surfaceModifier) }
        }
    HomeScreen(
        uiState = uiState.copy(
            goodmiles = goodmiles,
            campDevices = campDevices,
            volume = volume,
            pinnedPlaces = pinnedPlaces,
            pendingUndo = pendingUndo,
            moving = moving,
        ),
        settings =
            settings.copy(
                panels =
                    settings.panels.copy(
                        goodmiles = goodmiles != null,
                        campDevices = campDevices.isNotEmpty(),
                        tonight = coPilot.showTonightCard && uiState.weather != null,
                        tripPlan = coPilot.showTripPlanCard && tripPlan?.stops?.isNotEmpty() == true,
                    ),
            ),
        onAction = viewModel::onAction,
        modifier = modifier,
        spectrum = viewModel.audioSpectrum,
        online = online,
        updatePrompt = updatePrompt,
        sheetOpen = sheetOpen,
        // Built each composition, not remembered: a data class of stable fields
        // compares by equals, so an unchanged host still lets the dashboard skip.
        video =
            VideoHost(
                state = video,
                pictureVisible = videoPictureVisible,
                onAction = onVideoAction,
                surface = videoSurface,
            ),
        receivedPlace = receivedPlace,
    )
}
