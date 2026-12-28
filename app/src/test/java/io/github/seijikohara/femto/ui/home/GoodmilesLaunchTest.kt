package io.github.seijikohara.femto.ui.home

import android.content.ComponentName
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.assertEvent
import io.github.seijikohara.femto.testfixtures.homeViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GoodmilesLaunchTest {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    private val app = ComponentName("goodmiles", "Main")

    @Test
    fun `the card asks for the strip and keeps the full app as the fallback`() =
        runTest {
            homeViewModel(resolveGoodmiles = { app })
                .assertEvent(HomeAction.LaunchGoodmiles(stripFirst = true), HomeEvent.LaunchGoodmilesStrip(app))
        }

    @Test
    fun `a battery read by Goodmiles opens the full app`() =
        runTest {
            homeViewModel(resolveGoodmiles = { app })
                .assertEvent(HomeAction.LaunchGoodmiles(stripFirst = false), HomeEvent.LaunchComponent(app))
        }
}
