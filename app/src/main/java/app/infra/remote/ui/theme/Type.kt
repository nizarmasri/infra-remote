package app.infra.remote.ui.theme

import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.infra.remote.R

/**
 * Host Grotesk, four static instances (minSdk 24 < 26, so DESIGN.md 3.2 says static, not variable).
 * Only weights 300/400/500/600 exist; never use others, never italics.
 */
val HostGrotesk = FontFamily(
    Font(R.font.host_grotesk_light, FontWeight.Light),
    Font(R.font.host_grotesk_regular, FontWeight.Normal),
    Font(R.font.host_grotesk_medium, FontWeight.Medium),
    Font(R.font.host_grotesk_semibold, FontWeight.SemiBold),
)

/**
 * The large AC readout always uses the Light face. System "Bold text" adds +300 to every weight
 * (Light would become SemiBold); this family maps every weight to the Light file, so the readout stays
 * light while the rest of the app honours the setting (design QA, section 3).
 */
val HostGroteskLightOnly = FontFamily(
    (100..900 step 100).map { Font(R.font.host_grotesk_light, FontWeight(it)) },
)

/** The type scale of DESIGN.md section 3 (size / line height in sp, tracking in em). */
@Immutable
object InfraType {
    private fun style(size: TextUnit, line: TextUnit, weight: FontWeight, track: Float = 0f) = TextStyle(
        fontFamily = HostGrotesk,
        fontWeight = weight,
        fontSize = size,
        lineHeight = line,
        letterSpacing = track.em,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )

    val readout = style(168.sp, 168.sp, FontWeight.Light, -0.045f)
        .copy(fontFamily = HostGroteskLightOnly, fontSynthesis = FontSynthesis.None)

    // LineBreak.Heading balances lines, so titles don't strand one word on the last line (design QA L6).
    val display = style(34.sp, 40.sp, FontWeight.Medium, -0.02f).copy(lineBreak = LineBreak.Heading)
    val title = style(26.sp, 32.sp, FontWeight.SemiBold, -0.015f).copy(lineBreak = LineBreak.Heading)
    val heading = style(19.sp, 24.sp, FontWeight.SemiBold, -0.01f)
    val bodyLg = style(17.sp, 24.sp, FontWeight.Normal)
    val body = style(15.sp, 21.sp, FontWeight.Normal)
    val label = style(15.sp, 20.sp, FontWeight.SemiBold)
    val key = style(14.sp, 18.sp, FontWeight.SemiBold, 0.005f)
    val caption = style(13.sp, 18.sp, FontWeight.Normal)

    /** Always UPPERCASE (use [micro] with `text.uppercase()`), +0.09em tracking. */
    val micro = style(11.sp, 14.sp, FontWeight.SemiBold, 0.09f)
    val digit = style(30.sp, 34.sp, FontWeight.Normal)

    /** List row title: body-lg at weight 500 (DESIGN.md 4.13). */
    val rowTitle = bodyLg.copy(fontWeight = FontWeight.Medium)
}

/**
 * CSS-style line box for single-line text. Android never lays a line out shorter than the font's own
 * extent (fallback line spacing), so a `lineHeight` below ~1.33em (Host Grotesk) is ignored and text
 * renders taller than the tokens (heading 19/24 measures 25.5dp). This reports exactly [lineHeight]
 * (sp, so it follows the font scale) and centres the glyphs in it, like CSS half-leading.
 * Use only with maxLines = 1. Originally `ui/ac/AcReadout.kt` (AC engineer).
 */
fun Modifier.lineBox(lineHeight: TextUnit): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val h = lineHeight.roundToPx().coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(p.width, h) { p.place(0, (h - p.height) / 2) }
}

/** [lineBox] with a fixed height in dp (does not follow the font scale; e.g. the AC readout). */
fun Modifier.lineBox(height: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val h = height.roundToPx().coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(p.width, h) { p.place(0, (h - p.height) / 2) }
}
