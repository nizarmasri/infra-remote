package app.infra.remote.ui.kit

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.em
import app.infra.remote.R
import app.infra.remote.ui.theme.Dp as D
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.KeyTextScale
import app.infra.remote.ui.theme.LocalReduceMotion
import app.infra.remote.ui.theme.Shapes
import kotlinx.coroutines.coroutineScope
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * 4.4 Vertical rocker: [width]×[height] stadium (64×176, 60×160 compact). Two halves, each its own
 * button; glyphs 18dp from the ends; centre label in micro type, ink-3, decorative. Only the pressed
 * half takes key-pressed (no scale). Hold repeats per the actions.
 */
@Composable
fun Rocker(
    @DrawableRes upGlyph: Int,
    @DrawableRes downGlyph: Int,
    label: String,
    upAction: KeyAction,
    downAction: KeyAction,
    upDescription: String,
    downDescription: String,
    modifier: Modifier = Modifier,
    width: Dp = D.rockerW,
    height: Dp = D.rockerH,
    upTag: String? = null,
    downTag: String? = null,
) {
    val c = Infra.colors
    Box(modifier.size(width, height).clip(Shapes.round).background(c.key)) {
        Column(Modifier.fillMaxSize()) {
            RockerHalf(upAction, upDescription, upGlyph, top = true, tag = upTag, modifier = Modifier.weight(1f).fillMaxWidth())
            RockerHalf(downAction, downDescription, downGlyph, top = false, tag = downTag, modifier = Modifier.weight(1f).fillMaxWidth())
        }
        KeyTextScale {
            BasicText(
                label.uppercase(),
                style = InfraType.micro.copy(color = c.ink3, textAlign = TextAlign.Center),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 4.dp),
                maxLines = 1,
                softWrap = false,
                // Custom pairs can bring a long word ("STRENGTH", "TV VOLUME"): shrink, never clip.
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = InfraType.micro.fontSize, stepSize = 0.5.sp),
            )
        }
    }
}

@Composable
private fun RockerHalf(
    action: KeyAction,
    description: String,
    @DrawableRes glyph: Int,
    top: Boolean,
    tag: String?,
    modifier: Modifier,
) {
    val c = Infra.colors
    val press = rememberPressState()
    val color by animatePressColor(press.pressed, Color.Transparent, c.keyPressed)
    Box(
        modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .drawBehind { drawRect(color) }
            .keyPress(action, press, description)
            .padding(top = if (top) 18.dp else 0.dp, bottom = if (top) 0.dp else 18.dp),
        contentAlignment = if (top) Alignment.TopCenter else Alignment.BottomCenter,
    ) {
        Glyph(glyph, if (action.enabled) c.ink else c.inkDim)
    }
}

/**
 * 4.5 Horizontal rocker (AC temperature): [height] 72, fills the width it is given. Left half
 * "−", right half "+" (28dp glyphs, 26dp from the ends), centre label micro ink-3. A disabled half
 * (`KeyAction.enabled = false`) draws ink-dim and calls `onDisabledPress` (REJECT haptic).
 */
@Composable
fun HorizontalRocker(
    minusAction: KeyAction,
    plusAction: KeyAction,
    label: String,
    minusDescription: String,
    plusDescription: String,
    modifier: Modifier = Modifier,
    height: Dp = D.keyLg,
    minusTag: String? = null,
    plusTag: String? = null,
    @DrawableRes minusGlyph: Int = R.drawable.ic_minus,
    @DrawableRes plusGlyph: Int = R.drawable.ic_plus,
) {
    val c = Infra.colors
    Box(modifier.height(height).clip(Shapes.round).background(c.key)) {
        Row(Modifier.fillMaxSize()) {
            for (i in 0..1) {
                val action = if (i == 0) minusAction else plusAction
                val press = rememberPressState()
                val color by animatePressColor(press.pressed, Color.Transparent, c.keyPressed)
                val tag = if (i == 0) minusTag else plusTag
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                        .drawBehind { drawRect(color) }
                        .keyPress(action, press, if (i == 0) minusDescription else plusDescription)
                        .padding(start = if (i == 0) 26.dp else 0.dp, end = if (i == 1) 26.dp else 0.dp),
                    contentAlignment = if (i == 0) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    Glyph(
                        if (i == 0) minusGlyph else plusGlyph,
                        if (action.enabled) c.ink else c.inkDim,
                        size = D.glyphLg,
                    )
                }
            }
        }
        if (label.isNotEmpty()) KeyTextScale {
            BasicText(label.uppercase(), style = InfraType.micro.copy(color = c.ink3), modifier = Modifier.align(Alignment.Center))
        }
    }
}

/** One d-pad region. [action] null = missing (wedge drawn, no chevron, inert). */
@Immutable
data class DPadKey(val action: KeyAction?, val description: String, val tag: String)

/**
 * 4.6 D-pad: circle of [size] (clamp(200, width − 172, 256)); OK disc 92 separated by a 5dp body
 * ring; four 90° wedges are the arrows (28dp chevrons centred 36dp from the edge). Pressed wedge
 * fills key-pressed; OK fills key-pressed and scales 0.96. Missing OK: a solid centre (no disc).
 */
@Composable
fun DPad(
    size: Dp,
    up: DPadKey,
    down: DPadKey,
    left: DPadKey,
    right: DPadKey,
    ok: DPadKey,
    modifier: Modifier = Modifier,
) {
    val c = Infra.colors
    val keys = listOf(up, right, down, left) // clockwise from the top
    var pressedRegion by remember { mutableStateOf(-1) } // 0..3 wedges, 4 = OK
    val reduce = LocalReduceMotion.current
    val wedgeColors = (0..3).map { i ->
        animatePressColor(pressedRegion == i, Color.Transparent, c.keyPressed)
    }
    val okColor by animatePressColor(pressedRegion == 4, c.key, c.keyPressed)
    val okScale by animatePressScale(pressedRegion == 4 && !reduce, 0.96f)
    val density = LocalDensity.current
    val scrollSafe = LocalScrollSafeKeys.current
    // Small pads (short screens, QA M2) scale the OK disc so the chevrons keep clear of it.
    val okSize = if (size >= 184.dp) D.dpadOk else size / 2
    val okRadiusPx = with(density) { (okSize / 2).toPx() }
    val gapRadiusPx = with(density) { (okSize / 2 + 5.dp).toPx() }
    Box(
        modifier
            .size(size)
            .pointerInput(up.action, down.action, left.action, right.action, ok.action, scrollSafe) {
                coroutineScope {
                    val gestureScope = this
                    awaitEachGesture {
                        val first = awaitFirstDown(requireUnconsumed = false)
                        val cx = this.size.width / 2f
                        val cy = this.size.height / 2f
                        val dx = first.position.x - cx
                        val dy = first.position.y - cy
                        val r = hypot(dx, dy)
                        if (r > cx) return@awaitEachGesture // outside the circle
                        val region = if (r <= gapRadiusPx) 4 else {
                            val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) // 0 = right, 90 = down
                            when {
                                deg >= -135 && deg < -45 -> 0
                                deg >= -45 && deg < 45 -> 1
                                deg >= 45 && deg < 135 -> 2
                                else -> 3
                            }
                        }
                        val action = (if (region == 4) ok else keys[region]).action ?: return@awaitEachGesture
                        val setPressed: (Boolean) -> Unit = { p -> pressedRegion = if (p) region else -1 }
                        val outside: (Offset) -> Boolean = { p -> hypot(p.x - cx, p.y - cy) > cx + 48f }
                        if (scrollSafe) {
                            trackScrollSafeGesture(action, first, gestureScope, setPressed, outside)
                        } else if (!first.isConsumed) { // consumed DOWN: never a key (R3-K1/R3-A3)
                            first.consume()
                            trackKeyGesture(action, first.id, gestureScope, setPressed, outside)
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2
            drawCircle(c.key, radius)
            for (i in 0..3) {
                val col = wedgeColors[i].value
                if (col.alpha > 0f) {
                    drawArc(col, startAngle = -135f + 90f * i, sweepAngle = 90f, useCenter = true, topLeft = Offset.Zero, size = Size(this.size.width, this.size.height))
                }
            }
            // No OK (and no Enter): a solid pad, not an inert disc that looks like a button (design QA D7).
            if (ok.action != null) {
                drawCircle(c.bg, gapRadiusPx)
                scale(okScale) { drawCircle(okColor, okRadiusPx) }
            }
        }
        val chevrons = listOf(R.drawable.ic_chevron_up, R.drawable.ic_chevron_right, R.drawable.ic_chevron_down, R.drawable.ic_chevron_left)
        val edge = if (size >= 184.dp) 36.dp else 30.dp // glyph centre from the circle edge
        val half = size / 2
        val offsets = listOf(
            Pair(0.dp, -(half - edge)), Pair(half - edge, 0.dp), Pair(0.dp, half - edge), Pair(-(half - edge), 0.dp),
        )
        keys.forEachIndexed { i, key ->
            if (key.action == null) return@forEachIndexed
            val (ox, oy) = offsets[i]
            Box(Modifier.align(Alignment.Center).offset(ox, oy).size(56.dp), contentAlignment = Alignment.Center) {
                Glyph(chevrons[i], c.ink, size = D.glyphLg)
            }
        }
        if (ok.action != null) Box(
            Modifier
                .align(Alignment.Center)
                .size(okSize)
                .testTag(ok.tag)
                .semantics {
                    role = Role.Button
                    contentDescription = ok.description
                    if (ok.action == null) disabled()
                    ok.action?.let { a -> onClick { a.onDown(); a.onUp(false); true } }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (ok.action != null) {
                KeyTextScale {
                    BasicText("OK", style = InfraType.label.copy(color = c.ink, letterSpacing = 0.02.em))
                }
            }
        }
        // Wedge nodes for TalkBack and tests: the bounding box of each touch sector (the ring between the
        // OK gap and the edge, 90° wide), so even the 168dp pad reports at least 48x48dp per wedge (QA
        // regression N4). Placed after OK so OK's node keeps its centre and each wedge keeps its own box.
        // A missing wedge is plain pad: no node (QA p11).
        val across = size * 0.7071f // chord of a 90° sector at the edge
        val deep = size / 2 - (okSize / 2 + 5.dp) * 0.7071f // from the edge to the sector's inner corner
        keys.forEachIndexed { i, key ->
            val action = key.action ?: return@forEachIndexed
            val (align, w, h) = when (i) {
                0 -> Triple(Alignment.TopCenter, across, deep)
                1 -> Triple(Alignment.CenterEnd, deep, across)
                2 -> Triple(Alignment.BottomCenter, across, deep)
                else -> Triple(Alignment.CenterStart, deep, across)
            }
            Box(
                Modifier
                    .align(align)
                    .size(w, h)
                    .testTag(key.tag)
                    .semantics {
                        role = Role.Button
                        contentDescription = key.description
                        onClick { action.onDown(); action.onUp(false); true }
                    },
            )
        }
    }
}

/**
 * One number-pad cell. [digit] keys use the digit type; others ("−/−−", "Last", "Enter") use key
 * type with an optional 20dp glyph.
 */
@Immutable
data class PadKey(
    val text: String,
    val action: KeyAction,
    val description: String,
    val tag: String,
    val digit: Boolean,
    @DrawableRes val glyph: Int? = null,
)

/**
 * 4.8 Number pad: 3 columns, gap 8, full-width pills [keyHeight] tall (64 in the sheet, 56 inline).
 * [keys] has 12 entries (1-9, bottom-left, 0, bottom-right); null leaves the slot empty.
 */
@Composable
fun NumberPad(
    keys: List<PadKey?>,
    modifier: Modifier = Modifier,
    keyHeight: Dp = 64.dp,
    clickMode: Boolean = false,
) {
    val c = Infra.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    if (key == null) {
                        Spacer(Modifier.weight(1f).height(keyHeight))
                    } else {
                        val press = rememberPressState()
                        val color by animatePressColor(press.pressed, c.key, c.keyPressed)
                        val scale by animatePressScale(press.pressed && !LocalReduceMotion.current)
                        Row(
                            Modifier
                                .weight(1f)
                                .height(keyHeight)
                                .testTag(key.tag)
                                .pressScale { scale }
                                .pillFill { color }
                                .keyPress(key.action, press, key.description, clickMode = clickMode),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (key.glyph != null) {
                                Glyph(key.glyph, c.ink, size = D.glyphSm)
                                Spacer(Modifier.width(8.dp))
                            }
                            KeyTextScale {
                                BasicText(key.text, style = (if (key.digit) InfraType.digit else InfraType.key).copy(color = c.ink))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 4.9 Colour keys: four equal pills (48 tall, gap 8) with a centred 22×6 bar. A null action leaves
 * an empty cell (colour position carries meaning).
 */
@Composable
fun ColourKeys(
    red: KeyAction?,
    green: KeyAction?,
    yellow: KeyAction?,
    blue: KeyAction?,
    modifier: Modifier = Modifier,
    clickMode: Boolean = true,
) {
    val c = Infra.colors
    val items = listOf(
        Triple(red, c.keyRed, "Red key"), Triple(green, c.keyGreen, "Green key"),
        Triple(yellow, c.keyYellow, "Yellow key"), Triple(blue, c.keyBlue, "Blue key"),
    )
    val tags = listOf("key_RED", "key_GREEN", "key_YELLOW", "key_BLUE")
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, (action, bar, cd) ->
            if (action == null) {
                Spacer(Modifier.weight(1f).height(D.keySm))
            } else {
                val press = rememberPressState()
                val color by animatePressColor(press.pressed, c.key, c.keyPressed)
                val scale by animatePressScale(press.pressed && !LocalReduceMotion.current)
                Box(
                    Modifier
                        .weight(1f)
                        .height(D.keySm)
                        .testTag(tags[i])
                        .pressScale { scale }
                        .pillFill { color }
                        .keyPress(action, press, cd, clickMode = clickMode),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(22.dp, 6.dp).background(bar, Shapes.swatch))
                }
            }
        }
    }
}
