package io.github.seijikohara.femto.data.goodmiles

/** Compact offline OBD2 & diesel fault-code guide shown inside the in-launcher Engine panel. */
internal data class DtcMeaning(
    val code: String,
    val title: String,
    val advice: String,
)

internal object DtcCatalog {
    private val known: Map<String, DtcMeaning> =
        listOf(
            DtcMeaning(
                "P0087",
                "Fuel rail pressure too low",
                "Check diesel fuel filter and supply pump; avoid steep climbs.",
            ),
            DtcMeaning("P0088", "Fuel rail pressure too high", "Inspect rail pressure regulator and sensor connector."),
            DtcMeaning(
                "P0101",
                "MAF airflow sensor range",
                "Check air filter, intake hoses, and MAF sensor cleanliness.",
            ),
            DtcMeaning("P0118", "Coolant sensor circuit high", "Check coolant level and ECT sensor wiring."),
            DtcMeaning("P0193", "Fuel rail pressure sensor high", "Check rail pressure sensor harness for loose plug."),
            DtcMeaning(
                "P0234",
                "Turbocharger overboost",
                "Inspect VGT actuator and boost solenoid; ease off throttle.",
            ),
            DtcMeaning("P0299", "Turbocharger underboost", "Check intercooler/boost hoses for splits or loose clamps."),
            DtcMeaning(
                "P0340",
                "Camshaft position sensor",
                "Inspect sensor connector; engine may crank slowly or stall.",
            ),
            DtcMeaning(
                "P0401",
                "EGR flow insufficient",
                "Common carbon buildup in EGR valve/cooler; schedule cleaning.",
            ),
            DtcMeaning("P0404", "EGR valve stuck/range", "Inspect EGR valve movement and connector."),
            DtcMeaning("P0562", "System voltage low", "Check alternator charging voltage and starter battery."),
            DtcMeaning("P0670", "Glow plug control circuit", "Check glow plug relay and fuse before cold starts."),
            DtcMeaning(
                "P1186",
                "Fuel pressure too low (CRDi)",
                "Check clogged diesel filter, air leak, or suction control valve.",
            ),
            DtcMeaning(
                "P2002",
                "DPF efficiency below threshold",
                "Check differential pressure hoses; avoid short stop-start trips.",
            ),
            DtcMeaning(
                "P2263",
                "Turbo boost system performance",
                "Check vacuum lines, VGT vane linkage, and boost hoses.",
            ),
            DtcMeaning("U0100", "Lost communication with ECU", "Check OBD adapter seating and battery voltage."),
        ).associateBy { it.code }

    fun describe(code: String): DtcMeaning {
        val normalized = code.trim().uppercase()
        return known[normalized] ?: DtcMeaning(
            code = normalized,
            title =
                when {
                    normalized.startsWith("P0") || normalized.startsWith("P2") -> "Powertrain fault code"
                    normalized.startsWith("P1") -> "Manufacturer powertrain code"
                    normalized.startsWith("C") -> "Chassis / ABS fault code"
                    normalized.startsWith("B") -> "Body / cabin electrical code"
                    normalized.startsWith("U") -> "CAN bus communication code"
                    else -> "Diagnostic trouble code"
                },
            advice = "Open Goodmiles for full live freeze-frame inspection and service lookup.",
        )
    }
}
