package app.infra.remote.ui.ac

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infra.remote.ui.kit.Glyph
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.KeyTextScale
import app.infra.remote.ui.theme.LocalReduceMotion
import app.infra.remote.ui.theme.Motion
import app.infra.remote.ui.theme.lineBox

/** What the readout shows; [temp] null = the mode has no temperature choice (a dash). */
data class AcReadoutModel(
    val on: Boolean,
    @DrawableRes val glyph: Int,
    val stateWord: String,
    val temp: AcTemp?,
    val up: Boolean,
    val showHint: Boolean,
    val hint: String,
    val description: String,
)

/** Fixed parts of the readout block besides the digits (mode line, gaps, hint room, bottom padding). */
private const val FIXED_DP = 20f + 6f + 2f + 20f + 16f
private const val DIGITS_DP = 168f
private const val MIN_SCALE = 0.6f

/** Tight (short screens, QA M2): no hint room (the hint takes the mode line's place), 8dp bottom padding. */
private const val TIGHT_FIXED_DP = 20f + 6f + 2f + 8f
private const val TIGHT_MIN_SCALE = 0.25f

/** The smallest roomy readout block (digits at 60%, hint room): gaps tighten before the readout goes below it. */
val AcReadoutRoomy: Dp = (FIXED_DP + DIGITS_DP * MIN_SCALE).dp

/** The smallest readout block height before the selectors start to scroll (digits at 25%). */
val AcReadoutMin: Dp = (TIGHT_FIXED_DP + DIGITS_DP * TIGHT_MIN_SCALE).dp

/**
 * 4.11 AC readout block: fills [height], content vertically centred, left-aligned at margin + 2.
 * Mode line (20dp glyph + `label` text, ink-2, crossfade 150ms); temperature in `readout` type fixed
 * in dp (it never grows with font scale), shifted 6dp left; ".5" at 56, "°" at 104 in ink-3 (led-off
 * when off) 4dp after the digits, 10dp down. Each changed digit rolls 200ms (up on increase). Off:
 * digits ink-dim (200ms). Modes without temperature show a long dash. On short screens the digits
 * scale down to 60%, then (tight: no hint room, the off hint replaces the mode line's word) to 25% before the
 * selectors scroll. Polite live region "24 degrees, cooling".
 */
@Composable
fun AcReadout(m: AcReadoutModel, height: Dp, modifier: Modifier = Modifier) {
    val c = Infra.colors
    val reduce = LocalReduceMotion.current
    val roomy = height.value >= FIXED_DP + DIGITS_DP * MIN_SCALE
    val scale = if (roomy) {
        ((height.value - FIXED_DP) / DIGITS_DP).coerceIn(MIN_SCALE, 1f)
    } else {
        ((height.value - TIGHT_FIXED_DP) / DIGITS_DP).coerceIn(TIGHT_MIN_SCALE, MIN_SCALE)
    }
    val word = if (!roomy && m.showHint) m.hint else m.stateWord
    val digitColor by animateColorAsState(if (m.on) c.ink else c.inkDim, tween(200), label = "acDigits")
    val degColor by animateColorAsState(if (m.on) c.ink3 else c.ledOff, tween(200), label = "acDeg")
    val hintAlpha by animateFloatAsState(if (m.showHint) 1f else 0f, tween(Motion.fade), label = "acHint")

    Box(
        modifier
            .fillMaxSize()
            .padding(start = 2.dp, bottom = if (roomy) 16.dp else 8.dp)
            .testTag("ac_readout")
            .clearAndSetSemantics {
                contentDescription = m.description
                liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Column {
            AnimatedContent(
                targetState = m.glyph to word,
                transitionSpec = { fadeIn(tween(Motion.fade)) togetherWith fadeOut(tween(Motion.fade)) using SizeTransform(clip = false) },
                label = "acModeLine",
            ) { (glyph, word) ->
                Row(Modifier.heightIn(min = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(glyph, c.ink2, size = 20.dp)
                    Spacer(Modifier.width(8.dp))
                    KeyTextScale { BasicText(word, style = InfraType.label.copy(color = c.ink2), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            // Digits are fixed in dp: a density with font scale 1.
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 1f)) {
                Box(Modifier.padding(top = 6.dp, bottom = 2.dp).offset(x = (-6).dp)) {
                    if (m.temp == null) {
                        Dash(scale) { c.inkDim }
                    } else {
                        Temperature(m.temp, m.up, scale, reduce, { digitColor }, { degColor })
                    }
                }
            }
            // Hint below the number; zero layout height so it never moves the centred readout. Tight: in the mode line.
            if (roomy) BasicText(
                m.hint,
                style = InfraType.caption.copy(color = c.ink3),
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val p = measurable.measure(constraints)
                        layout(p.width, 0) { p.place(0, -8.dp.roundToPx()) }
                    }
                    .alpha(hintAlpha),
            )
        }
    }
}

/** Light (300) also under system "Bold text": the shared [InfraType.readout] pins family + synthesis (lead, 22:54). */
private fun readoutStyle(scale: Float) = InfraType.readout.copy(fontSize = (168f * scale).sp, lineHeight = (168f * scale).sp)

@Composable
private fun Dash(scale: Float, color: () -> Color) {
    BasicText("–", style = readoutStyle(scale), color = color, maxLines = 1, modifier = Modifier.lineBox((168f * scale).dp))
}

@Composable
private fun Temperature(t: AcTemp, up: Boolean, scale: Float, reduce: Boolean, digitColor: () -> Color, degColor: () -> Color) {
    val style = readoutStyle(scale)
    Row(verticalAlignment = Alignment.Top) {
        val chars = t.whole
        chars.forEachIndexed { i, ch ->
            key(chars.length - 1 - i) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = { roll(up, reduce) },
                    modifier = Modifier.clipToBounds(),
                    label = "acDigit",
                ) { c -> BasicText(c.toString(), style = style, color = digitColor, maxLines = 1, modifier = Modifier.lineBox((168f * scale).dp)) }
            }
        }
        AnimatedContent(
            targetState = t.half,
            transitionSpec = { roll(up, reduce) },
            modifier = Modifier.clipToBounds(),
            label = "acHalf",
        ) { half ->
            if (half) {
                BasicText(
                    ".5",
                    style = readoutStyle(scale).copy(fontSize = (56f * scale).sp, lineHeight = (56f * scale).sp, letterSpacing = 0.sp),
                    color = digitColor,
                    modifier = Modifier.padding(top = (15f * scale).dp).lineBox((56f * scale).dp),
                    maxLines = 1,
                )
            }
        }
        BasicText(
            "°",
            style = TextStyle(
                fontFamily = InfraType.readout.fontFamily,
                fontWeight = FontWeight.Light,
                fontSynthesis = InfraType.readout.fontSynthesis,
                fontSize = (104f * scale).sp,
                lineHeight = (104f * scale).sp,
                platformStyle = InfraType.readout.platformStyle,
                lineHeightStyle = InfraType.readout.lineHeightStyle,
            ),
            color = degColor,
            modifier = Modifier.padding(start = (4f * scale).dp, top = (10f * scale).dp).lineBox((104f * scale).dp),
            maxLines = 1,
        )
    }
}

private fun <S> androidx.compose.animation.AnimatedContentTransitionScope<S>.roll(up: Boolean, reduce: Boolean): ContentTransform {
    if (reduce) return (EnterTransition.None togetherWith ExitTransition.None) using SizeTransform(clip = true) { _, _ -> tween(0) }
    val spec = tween<androidx.compose.ui.unit.IntOffset>(Motion.digit, easing = Motion.emphasizedDecelerate)
    val enter = slideInVertically(spec) { h -> if (up) h else -h }
    val exit = slideOutVertically(spec) { h -> if (up) -h else h }
    return (enter togetherWith exit) using SizeTransform(clip = true) { _, _ -> tween(Motion.digit, easing = Motion.emphasizedDecelerate) }
}
