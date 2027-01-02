@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.ui.settings

import io.github.seijikohara.femto.data.goodmiles.GoodmilesVersion
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.fakeSettingsViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class SettingsViewModelGoodmilesTest {
    @get:Rule val mainRule = MainDispatcherRule()

    @Test
    fun `opening updates refreshes installed version without a network check`() =
        runTest {
            var calls = 0
            val vm = fakeSettingsViewModel(
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                installedGoodmiles = { GoodmilesVersion("1.0", 10) },
                latestGoodmiles = {
                    calls++
                    GoodmilesVersion("2.0", 20)
                },
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
            vm.onAction(SettingsAction.UpdatesShown)
            advanceUntilIdle()
            assertEquals(GoodmilesVersion("1.0", 10), vm.uiState.value.updates.goodmiles.installed)
            assertEquals(0, calls)
        }

    @Test
    fun `manual check compares numeric codes independently of version names`() =
        runTest {
            val vm = fakeSettingsViewModel(
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                installedGoodmiles = { GoodmilesVersion("9.0", 10) },
                latestGoodmiles = { GoodmilesVersion("1.0", 20) },
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
            vm.onAction(SettingsAction.CheckForUpdates)
            advanceUntilIdle()
            assertEquals(GoodmilesVersion("1.0", 20), vm.uiState.value.updates.goodmiles.available)
        }

    @Test
    fun `refresh cancels old check and clears offer after installed version changes`() =
        runTest {
            var installed = GoodmilesVersion("1.0", 10)
            val release = CompletableDeferred<GoodmilesVersion>()
            val vm = fakeSettingsViewModel(
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                installedGoodmiles = { installed },
                latestGoodmiles = { release.await() },
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
            vm.onAction(SettingsAction.CheckForUpdates)
            advanceUntilIdle()
            installed = GoodmilesVersion("2.0", 20)
            vm.onAction(SettingsAction.UpdatesShown)
            release.complete(GoodmilesVersion("2.0", 20))
            advanceUntilIdle()
            val state = vm.uiState.value.updates.goodmiles
            assertEquals(installed, state.installed)
            assertNull(state.available)
            assertFalse(state.checking)
        }

    @Test
    fun `manual check does not contact Goodmiles server when app is absent`() =
        runTest {
            var calls = 0
            val vm = fakeSettingsViewModel(
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                latestGoodmiles = {
                    calls++
                    GoodmilesVersion("2.0", 20)
                },
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
            vm.onAction(SettingsAction.CheckForUpdates)
            advanceUntilIdle()
            assertEquals(0, calls)
            assertNull(vm.uiState.value.updates.goodmiles.installed)
        }

    @Test
    fun `a failed check preserves the installed build and can be retried`() =
        runTest {
            var offline = true
            val vm = fakeSettingsViewModel(
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                installedGoodmiles = { GoodmilesVersion("1.0", 10) },
                latestGoodmiles = {
                    if (offline) throw java.io.IOException()
                    GoodmilesVersion("2.0", 20)
                },
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
            vm.onAction(SettingsAction.CheckForUpdates)
            advanceUntilIdle()
            val failed = vm.uiState.value.updates.goodmiles
            assertEquals(true, failed.failed)
            assertEquals("1.0", failed.installed?.name)
            assertEquals(false, failed.checked)
            offline = false
            vm.onAction(SettingsAction.CheckForUpdates)
            advanceUntilIdle()
            assertEquals(false, vm.uiState.value.updates.goodmiles.failed)
            assertEquals(
                "2.0",
                vm.uiState.value.updates.goodmiles.available
                    ?.name,
            )
        }

    @Test
    fun `equal version code produces no offer even when name changes`() =
        runTest {
            val vm = fakeSettingsViewModel(
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                installedGoodmiles = { GoodmilesVersion("1.0", 10) },
                latestGoodmiles = { GoodmilesVersion("2.0", 10) },
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
            vm.onAction(SettingsAction.CheckForUpdates)
            advanceUntilIdle()
            assertNull(vm.uiState.value.updates.goodmiles.available)
            assertEquals(true, vm.uiState.value.updates.goodmiles.checked)
        }
}
