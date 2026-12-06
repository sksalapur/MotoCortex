package com.motocortex.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/**
 * Orthogonal HUD layout selector (independent of color palette).
 */
enum class HudLayout(val id: String, val displayName: String, val subtitle: String) {
    NEO("neo", "MotoCortex Neo", "Segmented RPM grid"),
    APEX_TACH("apex", "Apex Tach", "Supersport curved tach"),
    FIGHTER_COCKPIT("fighter", "Fighter Cockpit", "Avionics horizon & bars"),
    TRACK_GFORCE("track", "Track & G-Force", "Friction circle & lean wing");

    companion object {
        fun fromId(id: String?): HudLayout? = entries.firstOrNull {
            it.id.equals(id?.trim(), ignoreCase = true) ||
                it.name.equals(id?.trim(), ignoreCase = true)
        }
    }
}

/**
 * Orthogonal cockpit color palettes covering OLED Night riding modes and
 * Daylight High-Contrast sunlight visibility.
 */
enum class HudPalette(val id: String, val displayName: String, val isDaylight: Boolean) {
    OLED_CYAN("oled_cyan", "OLED Cyan", false),
    RACING_AMBER("racing_amber", "Racing Amber", false),
    AVIONICS_GREEN("avionics_green", "Avionics", false),
    DAYLIGHT("daylight", "Daylight", true);

    companion object {
        fun fromId(id: String?): HudPalette? = entries.firstOrNull {
            it.id.equals(id?.trim(), ignoreCase = true) ||
                it.name.equals(id?.trim(), ignoreCase = true)
        }
    }
}

/**
 * Semantic motorsport UI color tokens used across HUD themes and secondary app screens.
 */
@Immutable
data class CockpitColors(
    val canvas: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val hairlineBorder: Color,
    val accent: Color,
    val accentDim: Color,
    val secondary: Color,
    val warn: Color,
    val danger: Color,
    val coldIce: Color,
    val ink: Color,
    val subInk: Color,
    val dimInk: Color,
    val rpmOptimal: Color,
    val rpmHigh: Color,
    val rpmRedline: Color,
    val isDaylight: Boolean
)

fun paletteColorsFor(palette: HudPalette): CockpitColors = when (palette) {
    HudPalette.OLED_CYAN -> CockpitColors(
        canvas = Color(0xFF050608),
        surface = Color(0xFF101318),
        surfaceVariant = Color(0xFF171C24),
        hairlineBorder = Color(0xFF252D3A),
        accent = Color(0xFF00E5FF),
        accentDim = Color(0xFF006D7D),
        secondary = Color(0xFF34D399),
        warn = Color(0xFFFFAB00),
        danger = Color(0xFFFF3B4A),
        coldIce = Color(0xFF38BDF8),
        ink = Color(0xFFF3F7FA),
        subInk = Color(0xFF9BA9B8),
        dimInk = Color(0xFF5D6C7D),
        rpmOptimal = Color(0xFF34D399),
        rpmHigh = Color(0xFFFFAB00),
        rpmRedline = Color(0xFFFF3B4A),
        isDaylight = false
    )

    HudPalette.RACING_AMBER -> CockpitColors(
        canvas = Color(0xFF050608),
        surface = Color(0xFF12100D),
        surfaceVariant = Color(0xFF1D1913),
        hairlineBorder = Color(0xFF362D1F),
        accent = Color(0xFFFFBD54),
        accentDim = Color(0xFF7D581B),
        secondary = Color(0xFF34D399),
        warn = Color(0xFFFF8C00),
        danger = Color(0xFFFF3B4A),
        coldIce = Color(0xFF38BDF8),
        ink = Color(0xFFFFF8EE),
        subInk = Color(0xFFB8A994),
        dimInk = Color(0xFF756856),
        rpmOptimal = Color(0xFF34D399),
        rpmHigh = Color(0xFFFFBD54),
        rpmRedline = Color(0xFFFF3B4A),
        isDaylight = false
    )

    HudPalette.AVIONICS_GREEN -> CockpitColors(
        canvas = Color(0xFF04070B),
        surface = Color(0xFF0B1312),
        surfaceVariant = Color(0xFF13201E),
        hairlineBorder = Color(0xFF1D3530),
        accent = Color(0xFF34D399),
        accentDim = Color(0xFF136348),
        secondary = Color(0xFF22D3EE),
        warn = Color(0xFFFFBD54),
        danger = Color(0xFFFF3B4A),
        coldIce = Color(0xFF22D3EE),
        ink = Color(0xFFE6F0F5),
        subInk = Color(0xFF8AA8A2),
        dimInk = Color(0xFF4D6B65),
        rpmOptimal = Color(0xFF34D399),
        rpmHigh = Color(0xFFFFBD54),
        rpmRedline = Color(0xFFFF3B4A),
        isDaylight = false
    )

    HudPalette.DAYLIGHT -> CockpitColors(
        canvas = Color(0xFFDCE7ED),
        surface = Color(0xFFEEF4F7),
        surfaceVariant = Color(0xFFC9DAE3),
        hairlineBorder = Color(0xFF9AB4C4),
        accent = Color(0xFF00687F),
        accentDim = Color(0xFF7CA7B3),
        secondary = Color(0xFF0A7A50),
        warn = Color(0xFF9A5900),
        danger = Color(0xFFC0283A),
        coldIce = Color(0xFF0369A1),
        ink = Color(0xFF0D212D),
        subInk = Color(0xFF3B596B),
        dimInk = Color(0xFF607C8E),
        rpmOptimal = Color(0xFF0A7A50),
        rpmHigh = Color(0xFF9A5900),
        rpmRedline = Color(0xFFC0283A),
        isDaylight = true
    )
}

val LocalCockpitColors = staticCompositionLocalOf { paletteColorsFor(HudPalette.OLED_CYAN) }

/** Apply OpenType tabular numerals (`tnum`) to any TextStyle so telemetry digits never jitter. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
