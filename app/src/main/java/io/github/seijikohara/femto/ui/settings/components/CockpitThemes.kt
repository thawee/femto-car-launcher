package io.github.seijikohara.femto.ui.settings.components

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.AccentColor
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.data.display.ThemeMode

/**
 * Curated one-tap campervan cockpit presets combining theme mode, accent seed,
 * and matching map palette (inspired by OEM automotive cockpit themes).
 */
internal data class CockpitThemePreset(
    val id: String,
    @param:StringRes val labelRes: Int,
    val surfacePreview: Color,
    val accentPreview: Color,
    val themeMode: ThemeMode,
    val accentColor: AccentColor,
    val mapStyle: MapStyleSetting,
    val mapSchemeLight: MapColorScheme,
    val mapSchemeDark: MapColorScheme,
) {
    fun matches(display: DisplaySettings): Boolean =
        display.themeMode == themeMode &&
            display.accentColor == accentColor &&
            display.mapStyle == mapStyle &&
            (
                (themeMode == ThemeMode.DARK && display.mapSchemeDark == mapSchemeDark) ||
                    (themeMode == ThemeMode.LIGHT && display.mapSchemeLight == mapSchemeLight)
            )
}

internal val CockpitThemePresets: List<CockpitThemePreset> =
    listOf(
        CockpitThemePreset(
            id = "overland_emerald",
            labelRes = R.string.cockpit_theme_overland_emerald,
            surfacePreview = Color(0xFF0E1D1A),
            accentPreview = Color(0xFF00897B),
            themeMode = ThemeMode.DARK,
            accentColor = AccentColor.TEAL,
            mapStyle = MapStyleSetting.AUTO,
            mapSchemeLight = MapColorScheme.STANDARD,
            mapSchemeDark = MapColorScheme.ACCENT,
        ),
        CockpitThemePreset(
            id = "night_highway",
            labelRes = R.string.cockpit_theme_night_highway,
            surfacePreview = Color(0xFF0B1324),
            accentPreview = Color(0xFF2962FF),
            themeMode = ThemeMode.DARK,
            accentColor = AccentColor.BLUE,
            mapStyle = MapStyleSetting.AUTO,
            mapSchemeLight = MapColorScheme.STANDARD,
            mapSchemeDark = MapColorScheme.DARK_MATTER,
        ),
        CockpitThemePreset(
            id = "desert_sand",
            labelRes = R.string.cockpit_theme_desert_sand,
            surfacePreview = Color(0xFF1D170E),
            accentPreview = Color(0xFFFFB300),
            themeMode = ThemeMode.DARK,
            accentColor = AccentColor.AMBER,
            mapStyle = MapStyleSetting.AUTO,
            mapSchemeLight = MapColorScheme.STANDARD,
            mapSchemeDark = MapColorScheme.FIORD,
        ),
        CockpitThemePreset(
            id = "alpine_slate",
            labelRes = R.string.cockpit_theme_alpine_slate,
            surfacePreview = Color(0xFF161325),
            accentPreview = Color(0xFF7E57C2),
            themeMode = ThemeMode.DARK,
            accentColor = AccentColor.VIOLET,
            mapStyle = MapStyleSetting.AUTO,
            mapSchemeLight = MapColorScheme.STANDARD,
            mapSchemeDark = MapColorScheme.ACCENT,
        ),
        CockpitThemePreset(
            id = "tangerine_rally",
            labelRes = R.string.cockpit_theme_tangerine_rally,
            surfacePreview = Color(0xFF21130F),
            accentPreview = Color(0xFFF4511E),
            themeMode = ThemeMode.DARK,
            accentColor = AccentColor.ORANGE,
            mapStyle = MapStyleSetting.AUTO,
            mapSchemeLight = MapColorScheme.STANDARD,
            mapSchemeDark = MapColorScheme.ACCENT,
        ),
        CockpitThemePreset(
            id = "daylight_paper",
            labelRes = R.string.cockpit_theme_daylight_paper,
            surfacePreview = Color(0xFFF4F7FB),
            accentPreview = Color(0xFF2962FF),
            themeMode = ThemeMode.LIGHT,
            accentColor = AccentColor.BLUE,
            mapStyle = MapStyleSetting.AUTO,
            mapSchemeLight = MapColorScheme.POSITRON,
            mapSchemeDark = MapColorScheme.DARK_MATTER,
        ),
    )
