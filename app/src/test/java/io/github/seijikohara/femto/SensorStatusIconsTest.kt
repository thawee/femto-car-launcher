package io.github.seijikohara.femto

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.CampSensor
import io.github.seijikohara.femto.data.devices.SensorReading
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29])
class SensorStatusIconsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val views = MutableStateFlow(emptyList<CampDeviceView>())
    private val unit = MutableStateFlow(TemperatureUnit.CELSIUS)

    private fun TestScope.start() = SensorStatusIcons(context, views, unit, backgroundScope)

    private fun sensor(
        address: String,
        celsius: Double?,
        statusBar: Boolean = true,
    ) = CampSensor(
        name = address,
        state = CampDeviceState.CONNECTED,
        address = address,
        reading = celsius?.let { SensorReading(it, humidityPercent = 61) },
        statusBar = statusBar,
    )

    private fun shown(): Map<String, Notification> =
        context
            .getSystemService(NotificationManager::class.java)
            .activeNotifications
            .associate { it.tag to it.notification }

    private fun title(address: String): String =
        shown()
            .getValue(address)
            .extras
            .getCharSequence(Notification.EXTRA_TITLE)
            .toString()

    @Test
    fun `shows only the chosen sensors, in the user's unit`() =
        runTest {
            start()
            views.value = listOf(sensor("in", 27.4), sensor("out", 19.0), sensor("box", 5.0, statusBar = false))
            runCurrent()
            assertEquals(setOf("in", "out"), shown().keys)
            assertTrue("27" in title("in"))
            assertEquals(
                stringRes(R.string.camp_sensor_humidity, "61%"),
                shown()
                    .getValue("in")
                    .extras
                    .getCharSequence(Notification.EXTRA_TEXT)
                    .toString(),
            )

            unit.value = TemperatureUnit.FAHRENHEIT
            runCurrent()
            assertTrue("81" in title("in"))
        }

    @Test
    fun `an icon goes with its reading or its sensor`() =
        runTest {
            start()
            views.value = listOf(sensor("in", 27.4), sensor("out", 19.0))
            runCurrent()
            views.value = listOf(sensor("in", null))
            runCurrent()
            assertEquals(emptySet(), shown().keys)
        }

    @Test
    fun `the number takes most of the width of the icon`() {
        listOf(7, 27, -12, 104).forEach { degrees ->
            listOf(true, false).forEach { inside ->
                val icon = degreesIcon(degrees, inside)
                val columns = (0 until icon.width).filter { x -> (0 until icon.height).any { icon.inkAt(x, it) } }
                assertTrue(columns.size > icon.width / 2, "$degrees $inside")
            }
        }
    }

    private fun Bitmap.inkAt(
        x: Int,
        y: Int,
    ): Boolean = getPixel(x, y) ushr 24 > 128
}
