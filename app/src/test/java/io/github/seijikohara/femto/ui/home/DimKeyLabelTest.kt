package io.github.seijikohara.femto.ui.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.graphics.ColorUtils
import io.github.seijikohara.femto.data.display.AccentColor
import io.github.seijikohara.femto.ui.home.components.dimKeyColor
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import kotlin.test.assertTrue

@RunWith(ParameterizedRobolectricTestRunner::class)
class DimKeyLabelTest(
    private val dark: Boolean,
    private val accent: AccentColor,
) {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `metric labels retain readable contrast on dashboard surfaces`() {
        var ink = Color.Unspecified
        var surfaces = emptyList<Color>()
        rule.setContent {
            FemtoTheme(darkTheme = dark, accent = accent) {
                ink = dimKeyColor()
                surfaces = MaterialTheme.colorScheme.run { listOf(surface, surfaceContainer, surfaceContainerHigh) }
            }
        }
        rule.runOnIdle {
            surfaces.forEach { surface ->
                val contrast = ColorUtils.calculateContrast(ink.compositeOver(surface).toArgb(), surface.toArgb())
                assertTrue(contrast >= 4.5, "$accent dark=$dark metric label contrast was $contrast")
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}, accent={1}")
        fun cases(): List<Array<Any>> =
            listOf(false, true).flatMap { dark -> AccentColor.entries.map { accent -> arrayOf(dark, accent) } }
    }
}
