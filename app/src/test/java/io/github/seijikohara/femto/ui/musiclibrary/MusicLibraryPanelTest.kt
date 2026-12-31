@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.ui.musiclibrary

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.library.LIBRARY_ROOT_ID
import io.github.seijikohara.femto.data.music.library.LibraryEntry
import io.github.seijikohara.femto.data.music.library.LibraryPlayRequest
import io.github.seijikohara.femto.testfixtures.FakeMusicLibrary
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.fakeLibraryTrack
import io.github.seijikohara.femto.testfixtures.fakeMusicServer
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** The music library panel over its real ViewModel: walking the folders, and what each tap plays. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w853dp-h512dp-mdpi")
class MusicLibraryPanelTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val source =
        FakeMusicLibrary(
            folders =
                mapOf(
                    LIBRARY_ROOT_ID to listOf(LibraryEntry.Folder("playlists", "Playlists")),
                    "playlists" to
                        listOf(
                            fakeLibraryTrack("1", mimeType = "audio/x-dsd"),
                            fakeLibraryTrack("2"),
                            fakeLibraryTrack("3"),
                        ),
                ),
        )
    private val played = mutableListOf<LibraryPlayRequest>()

    private fun show() {
        val viewModel = MusicLibraryViewModel(source.library, play = { played.add(it) })
        viewModel.onAction(MusicLibraryAction.Opened)
        rule.setContent {
            val uiState by viewModel.uiState.collectAsState()
            FemtoTheme { MusicLibraryPanel(uiState = uiState, onAction = viewModel::onAction, onClose = {}) }
        }
    }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }

    @Test
    fun `the only server opens at once, and a track plays the rest of its folder`() {
        show()
        tap("Playlists")
        tap("Song 3")

        val request = played.single()
        assertEquals("playlists", request.folderId)
        // The track that cannot be played is left out of the queue.
        assertEquals(listOf("2", "3"), request.tracks.map { it.id })
        assertEquals(1, request.startIndex)
    }

    @Test
    fun `a track in a format that cannot be played says so and takes no tap`() {
        show()
        tap("Playlists")

        rule.onNodeWithText(stringRes(R.string.music_library_unplayable), useUnmergedTree = true).assertIsDisplayed()
        rule.onNode(hasText("Song 1") and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun `back returns to the folder above without asking the server again`() {
        show()
        tap("Playlists")
        val asked = source.asked.size
        rule.onNodeWithContentDescription(stringRes(R.string.settings_back)).performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Playlists").assertIsDisplayed().assertHeightIsAtLeast(FemtoDimens.MinTouchTarget)
        assertEquals(asked, source.asked.size)
    }

    @Test
    fun `with no server the panel says so, and a retry finds one that started since`() {
        source.servers = emptyList()
        show()
        rule.onNodeWithText(stringRes(R.string.music_library_none)).assertIsDisplayed()

        source.servers = listOf(fakeMusicServer())
        tap(stringRes(R.string.drawer_retry))

        rule.onNodeWithText("Playlists").assertIsDisplayed()
    }

    @Test
    fun `reopening finds the server at its new address`() {
        val viewModel = MusicLibraryViewModel(source.library, play = { played.add(it) })
        viewModel.onAction(MusicLibraryAction.Opened)
        val moved = fakeMusicServer().copy(controlUrl = "http://192.168.43.7:49152/control".toHttpUrl())
        source.servers = listOf(moved)
        viewModel.onAction(MusicLibraryAction.Opened)
        viewModel.onAction(MusicLibraryAction.OpenFolder(LibraryEntry.Folder("playlists", "Playlists")))
        viewModel.onAction(MusicLibraryAction.PlayAll(shuffle = false))

        assertEquals(moved, played.single().server)
    }

    @Test
    fun `several servers are listed to choose from`() {
        source.servers = listOf(fakeMusicServer(), fakeMusicServer(id = "uuid:nas", name = "Home server"))
        show()
        tap("Home server")

        rule.onNodeWithText("Playlists").assertIsDisplayed()
    }
}
