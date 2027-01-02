package io.github.seijikohara.femto.data.diagnostics

import android.content.Context
import android.os.Build
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.data.camp.CompanionHealth
import io.github.seijikohara.femto.data.goodmiles.GoodmilesRepository
import io.github.seijikohara.femto.data.goodmiles.installedGoodmiles
import io.github.seijikohara.femto.data.music.library.PlaybackHealthListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object CabinStartup {
    @Volatile
    var readyMs: Long? = null
}

// This entire section can be copied independently. Keep it to fixed labels, enums and
// numeric samples. Raw exceptions, request headers and the log tail belong elsewhere.
internal suspend fun suiteHealth(
    context: Context,
    app: AppFactsCollector,
): SectionPayload.Facts =
    withContext(Dispatchers.IO) {
        val installed = context.installedGoodmiles()
        val drive = GoodmilesRepository(context.contentResolver, isInstalled = { installed != null }).readHealth()
        val exits =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    app.crashHistory().facts.count { it.health == FactHealth.WARNING }
                } catch (_: SecurityException) {
                    null
                }
            } else {
                null
            }
        val runtime = Runtime.getRuntime()
        val heap = (runtime.totalMemory() - runtime.freeMemory()) / 1_048_576
        val music = PlaybackHealthListener.counts
        val now = CompanionHealth.elapsedMs()
        val phone = CompanionHealth.fresh(now)
        val facts = mutableListOf<DiagnosticFact>()

        fun row(
            label: String,
            value: String,
        ) {
            facts.add(DiagnosticFact(label, FactValue.Text(value)))
        }

        fun failures(
            label: String,
            count: Int?,
        ) {
            if (count != null && count > 0) {
                facts.add(DiagnosticFact(label, FactValue.Status(count.toString(), FactHealth.WARNING)))
            } else {
                row(label, count?.toString() ?: "unavailable")
            }
        }

        row("Cabin", BuildConfig.VERSION_NAME)
        row("Cabin activity to splash ready", CabinStartup.readyMs?.let { "$it ms" } ?: "unavailable")
        row("Cabin Java heap", "$heap / ${runtime.maxMemory() / 1_048_576} MiB")
        row("Cabin abnormal exits (last 8)", exits?.toString() ?: "unavailable")
        row("MusicMate stalls (this process)", music.stalls.toString())
        failures("MusicMate errors (this process)", music.failures)
        music.recoveryMs?.let { row("MusicMate last recovery", "$it ms") }
        row("Goodmiles", installed?.let { "${it.name} (${it.code})" } ?: "not installed")
        row("Goodmiles connection", drive?.connection?.name ?: "unavailable")
        if (drive != null) {
            drive.engineAlert?.let {
                if (it) {
                    facts.add(DiagnosticFact("Engine alert reported", FactValue.Status("yes", FactHealth.WARNING)))
                } else {
                    row("Engine alert reported", "no")
                }
            }
            drive.faultCodeCount?.let { failures("OBD fault codes", it) }
            drive.firstDrawMs?.let { row("Goodmiles activity to first draw", "$it ms") }
            if (drive.heapUsedKb != null && drive.heapLimitKb != null) {
                row("Goodmiles Java heap", "${drive.heapUsedKb / 1024} / ${drive.heapLimitKb / 1024} MiB")
            }
            failures("Goodmiles crashes / ANRs (7 days)", drive.crashes)
            drive.reconnects?.let { row("OBD reconnects (session)", it.toString()) }
            drive.lastReconnectMs?.let { row("OBD last recovery", "$it ms") }
        }
        row("Roam report at refresh", phone?.let { "${(now - it.receivedMs) / 1000} s ago" } ?: "no recent report")
        if (phone != null) {
            row("Roam pending", phone.pending.toString())
            failures("Roam save failures", phone.saveFailures)
            failures("Roam crashes (7 days)", phone.crashes)
        }
        SectionPayload.Facts(facts)
    }
