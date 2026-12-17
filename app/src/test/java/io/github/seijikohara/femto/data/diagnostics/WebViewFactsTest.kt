package io.github.seijikohara.femto.data.diagnostics

import org.junit.Test
import kotlin.test.assertEquals

class WebViewFactsTest {
    @Test
    fun `webViewFactsFrom flags a chromium major below the webmap floor as a warning`() {
        val facts =
            webViewFactsFrom(
                packageLabel = "com.android.webview 73.0.3683.90",
                versionName = "73.0.3683.90",
                userAgent = "Mozilla/5.0",
            )

        assertEquals(
            listOf(
                DiagnosticFact("Package", FactValue.Text("com.android.webview 73.0.3683.90")),
                DiagnosticFact("User agent", FactValue.Text("Mozilla/5.0")),
                DiagnosticFact("Chromium major", FactValue.Status("73 (webmap floor 74)", FactHealth.WARNING)),
            ),
            facts,
        )
    }

    @Test
    fun `webViewFactsFrom clears a chromium major at or above the webmap floor`() {
        val facts =
            webViewFactsFrom(
                packageLabel = "com.android.webview 74.0.3729.185",
                versionName = "74.0.3729.185",
                userAgent = "Mozilla/5.0",
            )

        assertEquals(
            DiagnosticFact("Chromium major", FactValue.Status("74 (webmap floor 74)", FactHealth.OK)),
            facts.last(),
        )
    }

    @Test
    fun `webViewFactsFrom reports an unknown chromium major for an unparsable version`() {
        val facts =
            webViewFactsFrom(
                packageLabel = "vendor webview garbage",
                versionName = "garbage",
                userAgent = "Mozilla/5.0",
            )

        assertEquals(DiagnosticFact("Chromium major", FactValue.Text("unknown")), facts.last())
    }

    @Test
    fun `webViewFactsFrom reports an unknown provider when the platform has no webview package`() {
        val facts = webViewFactsFrom(packageLabel = null, versionName = null, userAgent = "Mozilla/5.0")

        assertEquals(
            DiagnosticFact("Package", FactValue.Status("unknown provider", FactHealth.WARNING)),
            facts.first(),
        )
    }

    @Test
    fun `webViewFactsFrom reports the user agent as unavailable when the platform query fails`() {
        val facts = webViewFactsFrom(packageLabel = "pkg 1.0", versionName = "1.0", userAgent = null)

        assertEquals(DiagnosticFact("User agent", FactValue.Text("unavailable")), facts[1])
    }
}
