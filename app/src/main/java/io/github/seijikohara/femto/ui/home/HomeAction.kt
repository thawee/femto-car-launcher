package io.github.seijikohara.femto.ui.home

import io.github.seijikohara.femto.data.dock.DockNavId
import io.github.seijikohara.femto.data.dock.DockStatusId
import io.github.seijikohara.femto.data.goodmiles.GoodmilesScreen
import io.github.seijikohara.femto.data.music.MusicCommand
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.volume.VolumeStep
import io.github.seijikohara.femto.ui.common.UNDO_WINDOW_MS
import io.github.seijikohara.femto.ui.home.components.AppsBarShortcut

internal sealed interface HomeAction {
    data class OpenGoodmilesScreen(
        val screen: GoodmilesScreen,
    ) : HomeAction

    data object OpenAppDrawer : HomeAction

    /**
     * Open the maps app at the current position: the map's own tap and the
     * destination panel's header link.
     */
    data object OpenMaps : HomeAction

    /**
     * The dock's Navigation button: open the destination panel. Handled at the
     * dashboard overlay layer (DashboardScaffold intercepts it, as it does
     * [OpenAppDrawer]); a no-op if it ever reaches the ViewModel.
     */
    data object OpenDestinations : HomeAction

    /** Open the camp panel, which shows only while the vehicle stands. */
    data object OpenCamp : HomeAction

    /** Open a web page the user keeps as a link. */
    data class OpenUrl(
        val url: String,
    ) : HomeAction

    /**
     * Hand [target] to the user's navigation app: the destination panel's
     * Open in maps app (a typed or dictated query) or a tap on a saved place. [label]
     * names the pin a saved point drops; a query ignores it.
     */
    data class Navigate(
        val target: PlaceTarget,
        val label: String = "",
    ) : HomeAction

    /**
     * The destination panel holds [place], a place another app sent
     * ([HomeViewModel.receivedPlace]): the inbox lets go of it, so it opens
     * the panel only once.
     */
    data class ReceivedPlaceHandled(
        val place: ReceivedPlace,
    ) : HomeAction

    data object ConnectMusicPlayer : HomeAction

    /** Open Goodmiles: the strip over the launcher first when [stripFirst], else the full app. */
    data class LaunchGoodmiles(
        val stripFirst: Boolean,
    ) : HomeAction

    /** Open the app behind the current media session (the music card's source icon). */
    data class LaunchMusicSource(
        val packageName: String,
    ) : HomeAction

    data class Shortcut(
        val target: AppsBarShortcut,
    ) : HomeAction

    data class Music(
        val command: MusicCommand,
    ) : HomeAction

    /**
     * The empty music card's Play affordance. The host best-effort resumes the
     * last session via a synthetic media key and unconditionally also launches
     * the user's default music app, so the tap always visibly responds — there
     * is no callback confirming whether any app resumed from the key alone.
     */
    data object PlayDefaultMusic : HomeAction

    /**
     * The music card's play button on the track that played last (`MusicCardState.LastPlayed`): ask the app
     * [packageName] to resume it. The button names the app the card shows, so a tap that lands after a live session
     * took the card starts nothing.
     */
    data class ResumeLastPlayed(
        val packageName: String,
    ) : HomeAction

    data object OpenBrowser : HomeAction

    data object OpenCalendar : HomeAction

    data object OpenWeather : HomeAction

    /** Step the persisted map zoom by [delta] (the on-map +/- buttons; clamped by the host). */
    data class AdjustMapZoom(
        val delta: Int,
    ) : HomeAction

    /** Flip the persisted north-up ⇄ heading-up camera orientation (the compass tap). */
    data object ToggleMapNorthUp : HomeAction

    data object OpenSettings : HomeAction

    /**
     * The update prompt's "Later" (or its dismissal) for build [versionCode]:
     * the prompt never asks about it again, while the dock's dot and Settings
     * keep offering it.
     */
    data class UpdateLater(
        val versionCode: Int,
    ) : HomeAction

    /**
     * The update prompt's "Update" for build [versionCode]: the prompt never
     * asks about it again, and Settings opens on Updates to start the one-tap
     * update there.
     */
    data class UpdateNow(
        val versionCode: Int,
    ) : HomeAction

    /** Open the licences and credits screen (a tap on the map or weather credit). */
    data object OpenLicenses : HomeAction

    data object OpenAssistant : HomeAction

    /** Reset the trip once [UNDO_WINDOW_MS] has passed without [Undo]. */
    data object ResetTrip : HomeAction

    /** Drop the reset or the clear that waits. */
    data object Undo : HomeAction

    /** The speed readout's clear button on the route row: the active route goes, from the map too, unless [Undo] comes first. */
    data object ClearRoute : HomeAction

    /**
     * A tap on the turn card: switch the spoken prompts on or off, writing the opposite of what the card shows. A
     * no-op where the card offers no control (no card, or a device that cannot speak).
     */
    data object ToggleSpokenPrompts : HomeAction

    /** A row of the route choice card: candidate [index] becomes the route followed. */
    data class SelectRouteCandidate(
        val index: Int,
    ) : HomeAction

    /** The route choice card's close button: the card goes, and the route chosen stays. */
    data object CloseRouteChoice : HomeAction

    /**
     * The dock's edit-mode drag-reorder commit: the new full nav order (hidden
     * ids kept at their slots by the caller), persisted wholesale via
     * `DockSettingsStore.setNavOrder`.
     */
    data class SetDockNavOrder(
        val order: List<DockNavId>,
    ) : HomeAction

    /** The dock edit mode's × on a nav button: drop the button from the visible order. */
    data class HideDockNav(
        val id: DockNavId,
    ) : HomeAction

    /** A press in the dock's volume panel. */
    data class StepVolume(
        val step: VolumeStep,
    ) : HomeAction

    /** The status cluster's long-press menu: swap an indicator one step within the visible order. */
    data class MoveDockStatus(
        val id: DockStatusId,
        val direction: Int,
    ) : HomeAction

    /** The status cluster's long-press menu: drop an indicator from the visible order. */
    data class HideDockStatus(
        val id: DockStatusId,
    ) : HomeAction

    /**
     * The dock edit mode's Reset dock and the status long-press menu's "Reset dock" entry — same recovery path as
     * Settings.
     */
    data object ResetDock : HomeAction
}

/** A dashboard tap that discards something, and so waits out [UNDO_WINDOW_MS] first. */
internal enum class UndoableAction { RESET_TRIP, CLEAR_ROUTE }
