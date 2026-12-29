package io.github.seijikohara.femto.data.goodmiles

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampBatteryWarning
import io.github.seijikohara.femto.data.devices.CampDeviceState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/** What Camp learns of the batteries from Goodmiles, and from a Goodmiles that reads none. */
@RunWith(RobolectricTestRunner::class)
class CampBatteriesTest {
    private fun answer(result: () -> Cursor?) {
        FakeBatteriesProvider.answer = result
        Robolectric.buildContentProvider(FakeBatteriesProvider::class.java).create(AUTHORITY)
    }

    private suspend fun first(): List<CampBattery> =
        campBatteries(ApplicationProvider.getApplicationContext<Application>().contentResolver).first()

    @Test
    fun `reads each battery with what it reports`() =
        runTest {
            answer {
                MatrixCursor(Columns).apply {
                    addRow(arrayOf<Any?>("Air con", "connected", 18, -606, 26_344L, 31.0, 6, 65, null, "low", null))
                    addRow(arrayOf<Any?>("Fridge", "lost", null, null, null, null, null, null, null, null, null))
                }
            }
            assertEquals(
                listOf(
                    CampBattery(
                        name = "Air con",
                        state = CampDeviceState.CONNECTED,
                        chargePercent = 18,
                        powerWatts = -606,
                        voltageMillivolts = 26_344,
                        temperatureC = 31.0,
                        minutesLeft = 65,
                        warning = CampBatteryWarning.LOW,
                    ),
                    CampBattery(name = "Fridge", state = CampDeviceState.LOST),
                ),
                first(),
            )
        }

    @Test
    fun `an older Goodmiles gives no batteries and stops polling`() =
        runTest {
            var queries = 0
            answer {
                queries++
                throw IllegalArgumentException("Unknown telemetry URI")
            }
            val emitted =
                campBatteries(
                    ApplicationProvider.getApplicationContext<Application>().contentResolver,
                ).toList()
            assertEquals(listOf(emptyList<CampBattery>()), emitted)
            assertEquals(1, queries)
        }

    @Test
    fun `a refusal gives no batteries`() =
        runTest {
            answer { throw SecurityException("Femto access only") }
            assertEquals(emptyList(), first())
        }

    @Test
    fun `no Goodmiles gives no batteries`() =
        runTest {
            assertEquals(emptyList(), first())
        }
}

private const val AUTHORITY = "apincer.android.dashboard.telemetry"

private val Columns =
    arrayOf(
        "name",
        "state",
        "charge_pct",
        "power_w",
        "voltage_mv",
        "temperature_c",
        "cell_gap_mv",
        "minutes_left",
        "minutes_to_full",
        "warning",
        "fault",
    )

class FakeBatteriesProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = answer()

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        var answer: () -> Cursor? = { null }
    }
}
