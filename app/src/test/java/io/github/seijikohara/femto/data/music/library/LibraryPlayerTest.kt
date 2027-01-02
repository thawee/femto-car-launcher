@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.data.music.library

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.testfixtures.FAKE_OWN_PACKAGE
import io.github.seijikohara.femto.testfixtures.FakeLastQueueStore
import io.github.seijikohara.femto.testfixtures.FakeMusicLibrary
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.RecordingPlayer
import io.github.seijikohara.femto.testfixtures.fakeLibraryTrack
import io.github.seijikohara.femto.testfixtures.fakeMusicServer
import io.github.seijikohara.femto.testfixtures.httpPlaybackError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.reflect.Proxy
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class LibraryPlayerTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val recorder = RecordingPlayer()
    private val source = FakeMusicLibrary(folders = mapOf("album" to listOf("1", "2", "3").map(::fakeLibraryTrack)))
    private val last =
        LastQueue("uuid:phone", "MusicMate", "album", trackId = "2", title = "Song 2", positionMs = 61_000)

    private fun TestScope.player(
        store: LastQueueStore,
        library: MusicLibrary = source.library,
    ) = LibraryPlayer(
        library = library,
        store = store,
        packageName = FAKE_OWN_PACKAGE,
        scope = backgroundScope,
        connect = { recorder.player },
        loadCover = { null },
    )

    @Test
    fun `remote playback starts at the requested position and leaves the saved folder available`() =
        runTest(main.dispatcher) {
            val library = player(FakeLastQueueStore(last))
            assertTrue(library.playRemote(listOf(fakeLibraryTrack("remote")), 5000L))
            val (items, index, position) = recorder.calls.first { it.first == "setMediaItems" }.second
            assertEquals("remote", ((items as List<*>).single() as MediaItem).mediaId)
            assertEquals(0 to 5000L, index to position)
            assertTrue("play" in recorder.callNames)
            assertTrue(library.resume())
            val resumed = recorder.calls.last { it.first == "setMediaItems" }.second
            assertEquals(61_000L, resumed[2])
        }

    @Test
    fun `the card offers the track it stopped at before anything is connected`() =
        runTest(main.dispatcher) {
            val state = player(FakeLastQueueStore(last)).cardState.first()

            assertEquals("Song 2", assertIs<MusicCardState.LastPlayed>(state).track.title)
            assertEquals(emptyList(), recorder.calls)
        }

    @Test
    fun `resume plays the same folder from the same track and place`() =
        runTest(main.dispatcher) {
            assertTrue(player(FakeLastQueueStore(last)).resume())

            val (items, index, position) = recorder.calls.first { it.first == "setMediaItems" }.second
            assertEquals(listOf("1", "2", "3"), (items as List<*>).map { (it as MediaItem).mediaId })
            assertEquals(1 to 61_000L, index to position)
            assertTrue("play" in recorder.callNames)
        }

    @Test
    fun `resume fails when the phone or the track is not there`() =
        runTest(main.dispatcher) {
            assertFalse(player(FakeLastQueueStore(last.copy(trackId = "gone"))).resume())
            source.servers = listOf(fakeMusicServer(id = "uuid:other"))
            assertFalse(player(FakeLastQueueStore(last)).resume())
            assertFalse(player(FakeLastQueueStore()).resume())
            assertFalse("play" in recorder.callNames)
        }

    @Test
    fun `offline wake preserves the saved queue and resumes when wifi returns`() =
        runTest(main.dispatcher) {
            val store = FakeLastQueueStore(last)
            val player = player(store)
            source.servers = emptyList()

            assertFalse(player.resume())
            assertEquals(last, store.last.value)
            assertFalse("play" in recorder.callNames)

            source.servers = listOf(fakeMusicServer())
            assertTrue(player.resume())
            val (_, index, position) = recorder.calls.single { it.first == "setMediaItems" }.second
            assertEquals(1 to last.positionMs, index to position)
        }

    @Test
    fun `switching source during wifi discovery prevents a late resume`() =
        runTest(main.dispatcher) {
            val searching = CompletableDeferred<Unit>()
            val found = CompletableDeferred<Unit>()
            val library =
                MusicLibrary(
                    discovery = ServerDiscovery {
                        flow {
                            searching.complete(Unit)
                            found.await()
                            emit(fakeMusicServer())
                        }
                    },
                    browse = { _, _, _, _ ->
                        Result.success(LibraryPage(listOf(fakeLibraryTrack("2")), returned = 1, total = 1))
                    },
                )
            val store = FakeLastQueueStore(last)
            val player = player(store, library)
            val resumed = async { player.resume() }
            searching.await()
            player.pauseForExternalPlayer()
            found.complete(Unit)

            assertTrue(resumed.await())
            assertFalse("setMediaItems" in recorder.callNames)
            assertFalse("play" in recorder.callNames)
            assertEquals(last, store.last.value)
        }

    @Test
    fun `a long folder is read page by page and its queue holds the picked track`() =
        runTest(main.dispatcher) {
            source.folders = mapOf("all" to List(2_400) { fakeLibraryTrack("$it") })
            val tracks = source.library.allTracks(fakeMusicServer(), "all")
            assertEquals(MAX_FOLDER_ENTRIES, tracks.size)
            assertEquals(10, source.asked.size)

            val request = LibraryPlayRequest(fakeMusicServer(), "all", tracks, startIndex = 1_990)
            listOf(false, true).forEach { shuffle ->
                val queue = queueOf(request.copy(shuffle = shuffle), Random(1))
                assertTrue(queue.tracks.size <= MAX_QUEUE)
                assertEquals("1990", queue.tracks[queue.startIndex].id)
            }
        }

    @Test
    fun `only an address of the local network is played`() {
        fun item(url: String) = fakeLibraryTrack("1").copy(url = url).toMediaItem()

        assertNotNull(playableItemOrNull(item("http://192.168.43.1:9000/music/1/file.flac")))
        listOf("http://example.com/a.mp3", "http://172.32.0.1/a.mp3", "http://10.0.0.1.example.com/a", "file:///a.mp3")
            .forEach { assertNull(playableItemOrNull(item(it)), it) }
    }

    @Test
    fun `an unreadable track is skipped and an unreachable phone is not`() {
        fun callsAfter(error: PlaybackException): List<String> {
            val player = NextItemPlayer()
            SkipUnplayable(player.player).onPlayerError(error)
            return player.names
        }

        val decode = PlaybackException(null, null, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)
        val offline = PlaybackException(null, null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        assertTrue("seekToNextMediaItem" in callsAfter(decode))
        assertFalse("seekToNextMediaItem" in callsAfter(offline))
        for (status in listOf(404, 410)) {
            assertTrue("seekToNextMediaItem" in callsAfter(httpPlaybackError(status)))
        }
        for (status in listOf(401, 403, 408, 429, 500, 502, 503, 504)) {
            assertFalse("seekToNextMediaItem" in callsAfter(httpPlaybackError(status)))
        }
    }

    @Test
    fun `a server that gives short pages loses no track`() =
        runTest(main.dispatcher) {
            source.folders = mapOf("all" to List(450) { fakeLibraryTrack("$it") })
            source.pageLimit = 100

            assertEquals(450, source.library.allTracks(fakeMusicServer(), "all").size)
        }

    @Test
    fun `a shuffle plays the picked track first and then every other one`() {
        val tracks = List(100) { fakeLibraryTrack("$it") }

        val order = tracks.inPlayingOrder(tracks[70], shuffle = true, random = Random(1))

        assertEquals(tracks[70], order.first())
        assertEquals(tracks.toSet(), order.toSet())
        assertEquals(tracks, tracks.inPlayingOrder(tracks[70], shuffle = false))
    }

    @Test
    fun `switching to another app pauses without toggling playback back on`() =
        runTest(main.dispatcher) {
            val player = player(FakeLastQueueStore(last))
            assertTrue(player.resume())
            player.pauseForExternalPlayer()
            player.pauseForExternalPlayer()
            assertEquals(listOf("play", "pause", "pause"), recorder.callNames.filter { it == "play" || it == "pause" })
        }

    @Test
    fun `a resume that finds its music late leaves a newer choice alone`() =
        runTest(main.dispatcher) {
            val asked = CompletableDeferred<Unit>()
            val found = CompletableDeferred<Unit>()
            val slow =
                MusicLibrary(
                    discovery = ServerDiscovery { flowOf(fakeMusicServer()) },
                    browse = { _, _, _, _ ->
                        asked.complete(Unit)
                        found.await()
                        Result.success(LibraryPage(listOf(fakeLibraryTrack("2")), returned = 1, total = 1))
                    },
                )
            val player = player(FakeLastQueueStore(last), slow)

            val resumed = async { player.resume() }
            asked.await()
            assertTrue(player.play(LibraryPlayRequest(fakeMusicServer(), "new", listOf(fakeLibraryTrack("9")), 0)))
            found.complete(Unit)

            assertTrue(resumed.await())
            val queues = recorder.calls.filter { it.first == "setMediaItems" }.map { it.second.first() as List<*> }
            assertEquals(listOf("9"), queues.single().map { (it as MediaItem).mediaId })
        }

    @Test
    fun `a folder that cannot be read is a failure`() =
        runTest(main.dispatcher) {
            assertTrue(
                source.library
                    .entries(fakeMusicServer(), "missing")
                    .toList()
                    .single()
                    .isFailure,
            )
        }
}

// A player in the middle of its queue; RecordingPlayer answers every question with false.
private class NextItemPlayer {
    val names = mutableListOf<String>()
    val player =
        Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, _ ->
            names += method.name
            if (method.name == "hasNextMediaItem") true else null
        } as Player
}
