package app.infra.remote.ui.kit

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infra.remote.ui.theme.Dp as D
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.KeyTextScale
import app.infra.remote.ui.theme.LocalReduceMotion
import app.infra.remote.ui.theme.Shapes

/** A glyph from `res/drawable/ic_*.xml`, tinted (glyphs never scale with font size). */
@Composable
fun Glyph(@DrawableRes id: Int, tint: Color, modifier: Modifier = Modifier, size: Dp = D.glyph) {
    Image(
        painter = painterResource(id),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.size(size),
    )
}

/** Fills the element with [color] as a circle (cheap: read in draw, no recomposition). */
internal fun Modifier.circleFill(color: () -> Color): Modifier = drawBehind { drawCircle(color()) }

/** Fills the element with [color] as a fully rounded pill. */
internal fun Modifier.pillFill(color: () -> Color): Modifier = drawBehind {
    drawRoundRect(color(), cornerRadius = CornerRadius(size.height / 2, size.height / 2))
}

internal fun Modifier.pressScale(scale: () -> Float): Modifier = graphicsLayer {
    val s = scale(); scaleX = s; scaleY = s
}

/**
 * 4.1 Round key: [size] circle (60, or 56 below 380dp), key fill, 24dp glyph. Pressed: key-pressed
 * fill + scale 0.94. Disabled: glyph ink-dim, no press response.
 */
@Composable
fun RoundKey(
    @DrawableRes glyph: Int,
    action: KeyAction,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp = D.key,
    glyphSize: Dp = D.glyph,
    clickMode: Boolean = false,
) {
    val c = Infra.colors
    val press = rememberPressState()
    val color by animatePressColor(press.pressed, c.key, c.keyPressed)
    val scale by animatePressScale(press.pressed && !LocalReduceMotion.current)
    Box(
        modifier
            .size(size)
            .pressScale { scale }
            .circleFill { color }
            .keyPress(action, press, description, clickMode = clickMode),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(glyph, if (action.enabled) c.ink else c.inkDim, size = glyphSize)
    }
}

/**
 * 4.2 Power key: round key in signal fill with on-signal glyph. [lit] = false draws it as a plain
 * round key (AC remote while the unit is off); pass [stateDescription] ("On"/"Off") to make it a
 * Role.Switch toggle.
 */
@Composable
fun PowerKey(
    action: KeyAction,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp = D.key,
    glyphSize: Dp = D.glyph,
    lit: Boolean = true,
    stateDescription: String? = null,
    @DrawableRes glyph: Int = app.infra.remote.R.drawable.ic_power,
) {
    val c = Infra.colors
    val press = rememberPressState()
    val color by animatePressColor(press.pressed, if (lit) c.signal else c.key, if (lit) c.signalPressed else c.keyPressed)
    val scale by animatePressScale(press.pressed && !LocalReduceMotion.current)
    Box(
        modifier
            .size(size)
            .pressScale { scale }
            .circleFill { color }
            .keyPress(action, press, description, role = if (stateDescription != null) Role.Switch else Role.Button)
            .then(if (stateDescription != null) Modifier.semantics { this.stateDescription = stateDescription } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(glyph, if (lit) c.onSignal else c.ink, size = glyphSize)
    }
}

/**
 * 4.2 Split power: one stadium ([width]×[height], signal fill) halved by a 2dp body-colour gap,
 * "On" and "Off" in key type. Each half is its own button.
 */
@Composable
fun SplitPowerKey(
    onAction: KeyAction,
    offAction: KeyAction,
    modifier: Modifier = Modifier,
    width: Dp = 116.dp,
    height: Dp = D.key,
    onTag: String = "key_POWER_ON",
    offTag: String = "key_POWER_OFF",
) {
    val c = Infra.colors
    Row(modifier.size(width, height), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(Triple(onAction, "On", "Power on") to onTag, Triple(offAction, "Off", "Power off") to offTag)
            .forEachIndexed { i, (t, tag) ->
                val (action, label, cd) = t
                val press = rememberPressState()
                val color by animatePressColor(press.pressed, c.signal, c.signalPressed)
                val r = height / 2
                val shape = if (i == 0) androidx.compose.foundation.shape.RoundedCornerShape(topStart = r, bottomStart = r)
                else androidx.compose.foundation.shape.RoundedCornerShape(topEnd = r, bottomEnd = r)
                Box(
                    Modifier
                        .weight(1f)
                        .height(height)
                        .testTag(tag)
                        .background(color, shape)
                        .keyPress(action, press, cd),
                    contentAlignment = Alignment.Center,
                ) {
                    KeyTextScale { BasicText(label, style = InfraType.key.copy(color = c.onSignal)) }
                }
            }
    }
}

/**
 * 4.3 Labelled key: [height] tall (48; 52/64 tall variants), min width 88, padding 18, optional 20dp
 * leading glyph + 8dp gap, single-line label (auto-shrinks to 12sp, then ellipsizes). Width wraps the
 * content unless the modifier sets it.
 */
@Composable
fun LabelledKey(
    label: String,
    action: KeyAction,
    modifier: Modifier = Modifier,
    @DrawableRes glyph: Int? = null,
    glyphTint: Color = Infra.colors.ink,
    height: Dp = D.keySm,
    textStyle: TextStyle = InfraType.key,
    description: String? = null,
    clickMode: Boolean = false,
    horizontalPadding: Dp = 18.dp,
    contentAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    fill: Color = Infra.colors.key,
    fillPressed: Color = Infra.colors.keyPressed,
    contentColor: Color = Infra.colors.ink,
    minWidth: Dp = 88.dp,
) {
    val press = rememberPressState()
    val color by animatePressColor(press.pressed, fill, fillPressed)
    val scale by animatePressScale(press.pressed && !LocalReduceMotion.current)
    Row(
        modifier
            .height(height)
            .defaultMinSize(minWidth = minWidth)
            .pressScale { scale }
            .pillFill { color }
            // The visible text already names the key; only add a description that says more.
            .keyPress(action, press, description?.takeIf { it != label }, clickMode = clickMode)
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = when (contentAlignment) {
            Alignment.Start -> Arrangement.Start
            else -> Arrangement.Center
        },
    ) {
        if (glyph != null) {
            Glyph(glyph, if (action.enabled) glyphTint else Infra.colors.inkDim, size = D.glyphSm)
            Spacer(Modifier.width(8.dp))
        }
        KeyTextScale {
            BasicText(
                label,
                modifier = if (description != null && description != label) Modifier.clearAndSetSemantics {} else Modifier,
                style = textStyle.copy(color = if (action.enabled) contentColor else Infra.colors.inkDim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = textStyle.fontSize, stepSize = 0.5.sp),
            )
        }
    }
}

/**
 * 4.7 App shortcut key: pill [height] (52, 48 compact), 10dp rounded-square swatch in the service
 * colour + 10dp gap + name in label type. No logos. [swatch] null = no swatch (e.g. "More apps").
 */
@Composable
fun AppKey(
    label: String,
    swatch: Color?,
    action: KeyAction,
    description: String,
    modifier: Modifier = Modifier,
    height: Dp = D.app,
    clickMode: Boolean = false,
    @DrawableRes glyph: Int? = null,
) {
    val c = Infra.colors
    val press = rememberPressState()
    val color by animatePressColor(press.pressed, c.key, c.keyPressed)
    val scale by animatePressScale(press.pressed && !LocalReduceMotion.current)
    Row(
        modifier
            .height(height)
            .pressScale { scale }
            .pillFill { color }
            .keyPress(action, press, description, clickMode = clickMode)
            .padding(horizontal = 8.dp), // 8 (not 10) so "Showtime"/"Showmax" fit three-across at 360dp
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (swatch != null) {
            Box(Modifier.size(D.swatch).background(swatch, Shapes.swatch))
            Spacer(Modifier.width(10.dp))
        } else if (glyph != null) {
            Glyph(glyph, c.ink, size = D.glyphSm)
            Spacer(Modifier.width(8.dp))
        }
        KeyTextScale {
            BasicText(
                label,
                // The key's description ("Open Netflix") is the spoken name; don't read the label too.
                modifier = if (description != label) Modifier.clearAndSetSemantics {} else Modifier,
                style = InfraType.label.copy(color = c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = InfraType.label.fontSize, stepSize = 0.5.sp),
            )
        }
    }
}
