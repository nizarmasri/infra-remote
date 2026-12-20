package app.infra.remote.ui.ac

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infra.remote.ui.kit.Glyph
import app.infra.remote.ui.kit.LocalScrollSafeKeys
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.KeyTextScale

/** One option of an [AcSegments] row. */
@Immutable
data class AcSeg(
    val label: String,
    val selected: Boolean,
    val enabled: Boolean,
    val tag: String,
    @DrawableRes val glyph: Int? = null,
)

/**
 * A selector group (DESIGN.md 4.12): `micro` label 4dp in from the left, 8dp above the control.
 * [controlInset] = the control's invisible touch padding above its visual (chips: 4dp), subtracted
 * from the 8dp gap so the visual spacing matches the mockup.
 */
@Composable
fun AcGroup(label: String, modifier: Modifier = Modifier, controlInset: Dp = 0.dp, labelGap: Dp = 8.dp, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        BasicText(
            label.uppercase(),
            style = InfraType.micro.copy(color = Infra.colors.ink3),
            modifier = Modifier.padding(start = 4.dp),
            maxLines = 1,
        )
        Spacer(Modifier.height(labelGap - controlInset))
        content()
    }
}

/**
 * Equal-width segments (radio semantics). 2-5 options: one row; 6-10: two rows of ceil(n/2) with the
 * same widths (a short second row leaves its last slot empty); more than 10: one horizontally
 * scrolling row of 48-tall chips (DESIGN.md 4.12). [stacked] = mode segments ([stackedHeight], 64 normally,
 * 22dp glyph above a 12sp label). Disabled options draw ink-dim and call [onDisabled] (REJECT haptic).
 * Labels shrink to 11sp, then ellipsize.
 */
@Composable
fun AcSegments(
    options: List<AcSeg>,
    onSelect: (Int) -> Unit,
    onDisabled: () -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
    rowGap: Dp = 6.dp,
    stackedHeight: Dp = 64.dp,
) {
    val n = options.size
    when {
        n > 10 -> Row(
            modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEachIndexed { i, o ->
                Segment(o, stacked = false, height = 48.dp, onClick = { if (o.enabled) onSelect(i) else onDisabled() }, Modifier.padding(horizontal = 0.dp), chip = true)
            }
        }
        n > 5 -> {
            val perRow = (n + 1) / 2
            Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(rowGap)) {
                for (r in 0 until 2) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (c in 0 until perRow) {
                            val i = r * perRow + c
                            if (i < n) {
                                val o = options[i]
                                Segment(o, stacked, if (stacked) stackedHeight else 48.dp, { if (o.enabled) onSelect(i) else onDisabled() }, Modifier.weight(1f))
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        else -> Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, o ->
                Segment(o, stacked, if (stacked) stackedHeight else 48.dp, { if (o.enabled) onSelect(i) else onDisabled() }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Segment(o: AcSeg, stacked: Boolean, height: Dp, onClick: () -> Unit, modifier: Modifier, chip: Boolean = false) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill = when {
        o.selected -> c.selected
        pressed && o.enabled -> c.keyPressed
        else -> c.key
    }
    val ink = when {
        o.selected -> c.onSelected
        o.enabled -> c.ink
        else -> c.inkDim
    }
    Box(
        modifier
            .height(height)
            .testTag(o.tag)
            .background(fill, CircleShape)
            .clickable(source, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics {
                selected = o.selected
                if (!o.enabled) disabled()
            }
            .then(if (chip) Modifier.padding(horizontal = 18.dp) else Modifier.padding(horizontal = 6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (stacked) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (o.glyph != null) Glyph(o.glyph, ink, size = 22.dp)
                Spacer(Modifier.height(4.dp))
                KeyTextScale {
                    BasicText(
                        o.label,
                        style = InfraType.key.copy(fontSize = 12.sp, lineHeight = 14.sp, color = ink, textAlign = TextAlign.Center),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
                    )
                }
            }
        } else {
            KeyTextScale {
                BasicText(
                    o.label,
                    style = InfraType.key.copy(color = ink, textAlign = TextAlign.Center),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = if (chip) null else TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = InfraType.key.fontSize, stepSize = 0.5.sp),
                )
            }
        }
    }
}

/**
 * Toggle chip (DESIGN.md 4.15): 40 tall in a 48dp touch target, padding 16, optional 18dp glyph,
 * inverted when on. Toggle semantics with an "On"/"Off" state description. Disabled = ink-dim,
 * [onDisabled] instead of [onToggle].
 */
@Composable
fun AcToggleChip(
    label: String,
    on: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onDisabled: () -> Unit,
    tag: String,
    stateOn: String,
    stateOff: String,
    modifier: Modifier = Modifier,
    @DrawableRes glyph: Int? = null,
) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill = when {
        on -> c.selected
        pressed && enabled -> c.keyPressed
        else -> c.key
    }
    val ink = when {
        on -> c.onSelected
        enabled -> c.ink
        else -> c.inkDim
    }
    Box(
        modifier
            .height(48.dp)
            .testTag(tag)
            .clickable(source, indication = null, role = Role.Switch) { if (enabled) onToggle() else onDisabled() }
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(on)
                stateDescription = if (on) stateOn else stateOff
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.height(40.dp).background(fill, CircleShape).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) {
                Glyph(glyph, ink, size = 18.dp)
                Spacer(Modifier.width(8.dp))
            }
            KeyTextScale { BasicText(label, style = InfraType.key.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** How much vertical room the AC page has: the selectors' gaps (and the readout) shrink on short screens. */
enum class AcFit { ROOMY, COMPACT, TIGHT }

/**
 * The AC page (DESIGN.md 5.9 / 5.10): the [bottom] row (power + TEMP, or "Turn off") is pinned to the bottom; above
 * it a [readout] block fills the height the [controls] (selectors / presets) leave. [controls] receives an [AcFit]:
 * from the page height (TIGHT below 580dp: smaller gaps) and, given [controlsHeight], tightened further while the
 * readout would get less than [roomyReadout]; and `scrolls` = true once its region really scrolls. While it scrolls the
 * region provides [LocalScrollSafeKeys] (kit keys send on release and a drag that turns into a scroll sends nothing;
 * the selector chips are clickables, which a scroll cancels anyway); when everything fits, keys behave as everywhere
 * else (send on DOWN). The pinned [bottom] row never scrolls. [readout] receives its own height.
 *
 * When readout + controls do not fit at [readoutMin]:
 * - [scrollControlsOnly] (stateful remote, QA M2): the readout stays at [readoutMin] and only the selectors scroll,
 *   with faded edges as the affordance; no selector is ever hidden behind a scrolling readout.
 * - otherwise (fixed-button presets): readout + presets scroll together; the readout is never shorter than its
 *   content (long explanation at large font scale, QA m15).
 */
@Composable
fun AcPage(
    modifier: Modifier,
    readoutMin: Dp,
    readout: @Composable (height: Dp) -> Unit,
    controls: @Composable (fit: AcFit, scrolls: Boolean) -> Unit,
    bottom: @Composable () -> Unit,
    scrollControlsOnly: Boolean = false,
    controlsHeight: ((AcFit) -> Dp)? = null,
    roomyReadout: Dp = 0.dp,
) {
    val scroll = rememberScrollState()
    // maxValue is Int.MAX_VALUE until the first measure.
    val scrolls by remember { derivedStateOf { acRegionScrolls(scroll.maxValue) } }
    BoxWithConstraints(modifier) {
        val pageFit = when {
            maxHeight >= 680.dp -> AcFit.ROOMY
            maxHeight >= 580.dp -> AcFit.COMPACT
            else -> AcFit.TIGHT
        }
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Tighter gaps before the readout drops below its roomy size (needs the controls' height estimate).
                val room = maxHeight
                val fit = if (controlsHeight == null) pageFit else {
                    AcFit.entries.drop(pageFit.ordinal).firstOrNull { room - controlsHeight(it) >= roomyReadout } ?: AcFit.TIGHT
                }
                val viewport = constraints.maxHeight
                val density = LocalDensity.current
                val minPx = with(density) { readoutMin.roundToPx() }
                if (scrollControlsOnly) {
                    // The selectors' region never gets less than this, even if the readout must then shrink below its minimum.
                    val floorPx = with(density) { 120.dp.roundToPx() }
                    Layout(
                        contents = listOf(
                            { ReadoutSlot(readout) },
                            {
                                Box(Modifier.fadingEdges(scroll).verticalScroll(scroll)) {
                                    CompositionLocalProvider(LocalScrollSafeKeys provides scrolls) { controls(fit, scrolls) }
                                }
                            },
                        ),
                        modifier = Modifier.fillMaxSize(),
                    ) { (readoutMs, controlMs), cs ->
                        val width = cs.maxWidth
                        val maxControls = maxOf(viewport - minPx, minOf(floorPx, viewport))
                        val controlP = controlMs.first().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = maxControls))
                        val readoutH = (viewport - controlP.height).coerceAtLeast(0)
                        val readoutP = readoutMs.first().measure(Constraints.fixed(width, readoutH))
                        layout(width, viewport) {
                            readoutP.place(0, 0)
                            controlP.place(0, readoutH)
                        }
                    }
                } else {
                    Layout(
                        contents = listOf(
                            { ReadoutSlot(readout) },
                            { CompositionLocalProvider(LocalScrollSafeKeys provides scrolls) { controls(fit, scrolls) } },
                        ),
                        modifier = Modifier.fillMaxWidth().verticalScroll(scroll),
                    ) { (readoutMs, controlMs), cs ->
                        val width = cs.maxWidth
                        val controlPs = controlMs.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
                        val controlsH = controlPs.sumOf { it.height }
                        val target = maxOf(viewport - controlsH, minPx)
                        val readoutPs = readoutMs.map { it.measure(Constraints(minWidth = width, maxWidth = width, minHeight = target)) }
                        val readoutH = readoutPs.maxOf { it.height }
                        layout(width, readoutH + controlsH) {
                            readoutPs.forEach { it.place(0, 0) }
                            var y = readoutH
                            controlPs.forEach { it.place(0, y); y += it.height }
                        }
                    }
                }
            }
            bottom()
        }
    }
}

/** A scroll region really scrolls: [maxValue] > 0 and measured (it is `Int.MAX_VALUE` before the first measure). */
internal fun acRegionScrolls(maxValue: Int): Boolean = maxValue in 1 until Int.MAX_VALUE

/** Gives the readout its height: the fixed height, or (unbounded, content-sized readouts) the minimum. */
@Composable
private fun ReadoutSlot(readout: @Composable (Dp) -> Unit) {
    BoxWithConstraints(propagateMinConstraints = true) {
        readout(if (constraints.hasBoundedHeight) maxHeight else minHeight)
    }
}

/** Fades the top / bottom 32dp of a scrolling region while there is more content that way (scroll affordance). */
private fun Modifier.fadingEdges(scroll: ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val edge = 32.dp.toPx().coerceAtMost(size.height / 3f)
        if (scroll.canScrollForward) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - edge, endY = size.height),
                topLeft = Offset(0f, size.height - edge), size = Size(size.width, edge), blendMode = BlendMode.DstIn,
            )
        }
        if (scroll.canScrollBackward) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = edge),
                size = Size(size.width, edge), blendMode = BlendMode.DstIn,
            )
        }
    }
