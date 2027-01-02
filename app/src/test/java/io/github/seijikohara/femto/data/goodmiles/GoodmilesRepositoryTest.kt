package io.github.seijikohara.femto.data.goodmiles

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the card learns from Goodmiles, and from Goodmiles not answering. */
@RunWith(RobolectricTestRunner::class)
class GoodmilesRepositoryTest {
    private fun answer(
        connection: String,
        coolantC: Int?,
        continuousDriveMin: Int? = null,
        breakDue: Int? = null,
        mil: Int? = null,
        codes: String? = null,
    ) {
        FakeTelemetryProvider.row = arrayOf(connection, coolantC, null, continuousDriveMin, breakDue, mil, codes)
        FakeTelemetryProvider.lastCalledMethod = null
        Robolectric.buildContentProvider(FakeTelemetryProvider::class.java).create(AUTHORITY)
    }

    @Test
    fun `health only reports live engine alerts and counts nonempty codes`() {
        val resolver = ApplicationProvider.getApplicationContext<android.app.Application>().contentResolver
        val repo = GoodmilesRepository(resolver) { true }
        answer("connected", 88, mil = 1, codes = "P1234, , P0001,")
        val live = requireNotNull(repo.readHealth())
        assertEquals(true, live.engineAlert)
        assertEquals(2, live.faultCodeCount)
        answer("lost", 88, mil = 1, codes = "P1234")
        val lost = requireNotNull(repo.readHealth())
        assertNull(lost.engineAlert)
        assertNull(lost.faultCodeCount)
    }

    private suspend fun firstSnapshot(installed: Boolean = true): GoodmilesSnapshot? =
        GoodmilesRepository(
            resolver = ApplicationProvider.getApplicationContext<android.app.Application>().contentResolver,
            isInstalled = { installed },
        ).snapshots.first()

    @Test
    fun `a connected answer carries its temperature`() =
        runTest {
            answer("connected", coolantC = 88)
            assertEquals(GoodmilesSnapshot(GoodmilesConnection.CONNECTED, coolantC = 88, atfC = null), firstSnapshot())
        }

    @Test
    fun `a lost connection drops the last temperature`() =
        runTest {
            answer("lost", coolantC = 88)
            assertEquals(GoodmilesSnapshot(GoodmilesConnection.LOST, coolantC = null, atfC = null), firstSnapshot())
        }

    @Test
    fun `an unknown connection word gives no card`() =
        runTest {
            answer("asleep", coolantC = null)
            assertNull(firstSnapshot())
        }

    @Test
    fun `an installed Goodmiles that gives no answer reads as inactive`() =
        runTest {
            assertEquals(GoodmilesSnapshot(GoodmilesConnection.INACTIVE, coolantC = null, atfC = null), firstSnapshot())
        }

    @Test
    fun `no Goodmiles gives no card`() =
        runTest {
            assertNull(firstSnapshot(installed = false))
        }

    @Test
    fun `reads continuous drive time and forwards coffee break actions`() =
        runTest {
            answer("connected", coolantC = 90, continuousDriveMin = 135, breakDue = 1)
            val snapshot = firstSnapshot()
            assertEquals(135, snapshot?.continuousDriveMin)
            assertEquals(true, snapshot?.breakDue)
            assertEquals("2h 15m", formatContinuousDrive(135))

            val resolver = ApplicationProvider.getApplicationContext<android.app.Application>().contentResolver
            snoozeGoodmilesBreak(resolver)
            assertEquals("snooze_break", FakeTelemetryProvider.lastCalledMethod)

            resetGoodmilesBreak(resolver)
            assertEquals("reset_break", FakeTelemetryProvider.lastCalledMethod)
        }
}

private const val AUTHORITY = "apincer.android.dashboard.telemetry"

/** Goodmiles names its own columns, whatever the caller asks for, so MatrixContentProvider does not fit. */
class FakeTelemetryProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor =
        MatrixCursor(
            arrayOf("connection", "coolant_c", "atf_c", "continuous_drive_min", "break_due", "mil_on", "dtc_codes"),
        ).apply {
            addRow(row)
        }

    override fun call(
        method: String,
        arg: String?,
        extras: Bundle?,
    ): Bundle {
        lastCalledMethod = method
        return Bundle.EMPTY
    }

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
        var row: Array<Any?> = emptyArray()
        var lastCalledMethod: String? = null
    }
}
