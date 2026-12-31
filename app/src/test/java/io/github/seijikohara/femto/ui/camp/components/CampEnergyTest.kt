package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.UseWatch
import io.github.seijikohara.femto.ui.camp.CampFormats
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CampEnergyTest {
    @get:Rule val compose = createComposeRule()
    private val now = LocalTime.of(22, 30)
    private val sunrise = LocalTime.of(6, 15)
    private val ac =
        CampBattery(
            "JK",
            CampDeviceState.CONNECTED,
            chargePercent = 92,
            powerWatts = -590,
            voltageMillivolts = 26200,
            minutesLeft = 599,
            remainingMah = 287040,
            fullMah = 312000,
            currentMa = -22500,
            nominalVolts = 24,
        )

    @Test
    fun overnightForecastUsesAverageDuringCompressorPause() {
        assertEquals(36, sunriseChargeOrNull(ac.copy(powerWatts = 0), sunrise, now))
        assertEquals(R.string.camp_energy_comfort, ac.energyStatus(36))
        assertEquals(R.string.camp_energy_conserve, ac.energyStatus(30))
        assertEquals(R.string.camp_energy_low, ac.energyStatus(20))
        assertEquals(R.string.camp_energy_reserve_now, ac.copy(chargePercent = 19).energyStatus(null))
        assertEquals(R.string.camp_energy_charging, ac.copy(powerWatts = 120).energyStatus(null))
        assertNull(sunriseChargeOrNull(ac, null, now))
        assertNull(sunriseChargeOrNull(ac, sunrise, LocalTime.of(7, 0)))
        assertNull(sunriseChargeOrNull(ac.copy(state = CampDeviceState.LOST), sunrise, now))
        assertNull(UseWatch().next(-20000, 0).next(-20000, 180000).minutesLeft(200000.0, 312000.0))
    }

    @Test
    fun separateHouseAndAcWithLiveObdAndDone() {
        var closed = false
        compose.setContent {
            FemtoTheme {
                CampEnergyDashboard(
                    listOf(
                        ac,
                    ),
                    sunrise,
                    now,
                    CampFormats(true, SpeedUnit.KILOMETERS_PER_HOUR, TemperatureUnit.CELSIUS),
                    {
                        closed =
                            true
                    },
                    vehicleVolts = 13.8,
                )
            }
        }
        listOf("OBD · 13.8 V", "A/C · 24 V", "House · 12 V", "No monitor", "92%", "Above reserve at sunrise").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        compose.onNodeWithText("36%", substring = true).assertExists()
        compose.onNodeWithText("Done").performClick()
        assertTrue(closed)
    }

    @Test
    fun lostPackHidesStaleMeasurements() {
        compose.setContent {
            FemtoTheme {
                CampEnergyDashboard(
                    listOf(
                        ac.copy(state = CampDeviceState.LOST),
                    ),
                    sunrise,
                    now,
                    CampFormats(true, SpeedUnit.KILOMETERS_PER_HOUR, TemperatureUnit.CELSIUS),
                    {
                    },
                )
            }
        }
        compose.onNodeWithText("Not connected").assertExists()
        compose.onNodeWithText("92%").assertDoesNotExist()
        compose.onNodeWithText("590 W", substring = true).assertDoesNotExist()
        compose.onNodeWithText("OBD", substring = true).assertDoesNotExist()
    }
}
