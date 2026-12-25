package io.github.seijikohara.femto.data.places

import org.junit.Test
import kotlin.test.assertEquals

/**
 * Every branch of the rule that keeps the launcher's own `geo:` hand-off away
 * from the launcher, which takes `geo:` links itself: a resolved default counts
 * only when it is among the other apps' handlers, so neither the system's
 * resolver nor the launcher's own entrance is ever started as a default.
 */
class GeoHandoffChoiceTest {
    private fun choice(
        handlers: List<AppActivity>,
        resolved: AppActivity?,
        preferredPackage: String? = null,
        excludedPackage: String? = null,
    ): GeoHandoffChoice =
        object : GeoHandlerLookup {
            override fun handlers() = handlers

            override fun resolvedOrNull() = resolved
        }.geoHandoffChoice(
            ownPackage = OWN_PACKAGE,
            preferredPackage = preferredPackage,
            excludedPackage = excludedPackage,
        )

    @Test
    fun `a preferred installed app takes priority over the system default`() {
        assertEquals(
            GeoHandoffChoice.Direct(MAPS),
            choice(listOf(ENTRANCE, MAPS, NAVIGATION), NAVIGATION, preferredPackage = MAPS.packageName),
        )
    }

    @Test
    fun `an unavailable preferred app falls back to the system default`() {
        assertEquals(
            GeoHandoffChoice.Direct(NAVIGATION),
            choice(listOf(ENTRANCE, NAVIGATION), NAVIGATION, preferredPackage = MAPS.packageName),
        )
    }

    @Test
    fun `the launcher cannot be a preferred external app`() {
        assertEquals(
            GeoHandoffChoice.Direct(MAPS),
            choice(listOf(ENTRANCE, MAPS), ENTRANCE, preferredPackage = OWN_PACKAGE),
        )
    }

    @Test
    fun `a preferred app that failed to start is excluded from the fallback`() {
        assertEquals(
            GeoHandoffChoice.Direct(NAVIGATION),
            choice(listOf(ENTRANCE, MAPS, NAVIGATION), MAPS, excludedPackage = MAPS.packageName),
        )
    }

    @Test
    fun `no handler at all is no hand-off`() {
        assertEquals(GeoHandoffChoice.NoHandler, choice(handlers = emptyList(), resolved = null))
    }

    @Test
    fun `the launcher alone is no hand-off`() {
        assertEquals(GeoHandoffChoice.NoHandler, choice(handlers = listOf(ENTRANCE), resolved = ENTRANCE))
    }

    @Test
    fun `one other app is started directly though the system would ask`() {
        assertEquals(GeoHandoffChoice.Direct(MAPS), choice(handlers = listOf(ENTRANCE, MAPS), resolved = RESOLVER))
    }

    @Test
    fun `a default among several is started directly`() {
        assertEquals(
            GeoHandoffChoice.Direct(NAVIGATION),
            choice(handlers = listOf(ENTRANCE, MAPS, NAVIGATION), resolved = NAVIGATION),
        )
    }

    @Test
    fun `the system resolver among several becomes a chooser without the launcher`() {
        assertEquals(
            GeoHandoffChoice.Chooser(excluded = listOf(ENTRANCE)),
            choice(handlers = listOf(ENTRANCE, MAPS, NAVIGATION), resolved = RESOLVER),
        )
    }

    @Test
    fun `the launcher chosen as the default among several becomes a chooser without it`() {
        assertEquals(
            GeoHandoffChoice.Chooser(excluded = listOf(ENTRANCE)),
            choice(handlers = listOf(ENTRANCE, MAPS, NAVIGATION), resolved = ENTRANCE),
        )
    }

    @Test
    fun `the launcher chosen as the default beside one other app starts the other`() {
        assertEquals(GeoHandoffChoice.Direct(MAPS), choice(handlers = listOf(ENTRANCE, MAPS), resolved = ENTRANCE))
    }

    private companion object {
        const val OWN_PACKAGE = "io.github.seijikohara.femto"
        val ENTRANCE = AppActivity(OWN_PACKAGE, "$OWN_PACKAGE.ui.destination.ReceiveDestinationActivity")
        val MAPS = AppActivity("com.example.maps", "com.example.maps.MapActivity")
        val NAVIGATION = AppActivity("com.example.navigation", "com.example.navigation.RouteActivity")
        val RESOLVER = AppActivity("android", "com.android.internal.app.ResolverActivity")
    }
}
