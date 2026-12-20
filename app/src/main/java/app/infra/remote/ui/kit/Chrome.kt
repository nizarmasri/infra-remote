package app.infra.remote.ui.kit

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import app.infra.remote.ui.theme.lineBox
import androidx.compose.ui.res.stringResource
import androidx.annotation.DrawableRes
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.infra.remote.LocalServices
import app.infra.remote.R
import app.infra.remote.ui.theme.Dp as D
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.Motion
import kotlinx.coroutines.delay

/**
 * The transmit LED (8dp). Follows the shared [app.infra.remote.ir.SendController]: signal instantly
 * when a transmission starts, held while sending, then 90ms hold + 260ms decay to led-off. Also
 * blinks on `send.blink()`. Pass [lit] = false to force it dark (wordmark).
 */
@Composable
fun TransmitLed(modifier: Modifier = Modifier, follow: Boolean = true) {
    val c = Infra.colors
    val color = remember { Animatable(c.ledOff) }
    if (follow) {
        val send = LocalServices.current.send
        val active = send.ledActive
        val blinks = send.ledBlinks
        LaunchedEffect(active, c) {
            if (active) {
                color.snapTo(c.signal)
            } else if (color.value != c.ledOff) {
                delay(Motion.ledHold.toLong())
                color.animateTo(c.ledOff, tween(Motion.ledDecay, easing = Motion.linearOutSlowIn))
            } else {
                color.snapTo(c.ledOff)
            }
        }
        LaunchedEffect(blinks) {
            if (blinks > 0) {
                color.snapTo(c.signal)
                delay(Motion.ledHold.toLong())
                color.animateTo(c.ledOff, tween(Motion.ledDecay, easing = Motion.linearOutSlowIn))
            }
        }
    } else {
        LaunchedEffect(c) { color.snapTo(c.ledOff) }
    }
    Box(modifier.size(D.led).drawBehind { drawCircle(color.value) })
}

/**
 * 4.10 Remote header: 56dp row, 12dp side padding, holding the name pill (LED, name in heading type,
 * chevron). The pill is transparent, key-filled while pressed; tap opens the Remotes sheet.
 */
@Composable
fun NamePillHeader(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSwipe: ((direction: Int) -> Unit)? = null,
) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val maxName = (LocalConfiguration.current.screenWidthDp - 96).coerceAtLeast(120).dp
    val cd = stringResource(R.string.remote_switch_cd, name)
    Row(modifier.fillMaxWidth().height(D.header).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .height(48.dp)
                .background(if (pressed) c.key else Color.Transparent, CircleShape)
                .testTag("name_pill")
                .semantics(mergeDescendants = true) { contentDescription = cd }
                .then(if (onSwipe != null) Modifier.pillSwipe(onSwipe) else Modifier)
                .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
                .padding(start = 10.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TransmitLed()
            Spacer(Modifier.width(10.dp))
            BasicText(
                name,
                style = InfraType.heading.copy(color = c.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = maxName).lineBox(InfraType.heading.lineHeight),
            )
            Spacer(Modifier.width(8.dp))
            Glyph(R.drawable.ic_chevron_down, c.ink2, size = D.glyphSm)
        }
    }
}

/** Horizontal swipe > 48dp on the pill: +1 = next remote (swipe left), −1 = previous (swipe right). */
private fun Modifier.pillSwipe(onSwipe: (Int) -> Unit): Modifier = pointerInput(onSwipe) {
    val threshold = 48.dp.toPx()
    var total = 0f
    detectHorizontalDragGestures(
        onDragStart = { total = 0f },
        onDragEnd = {
            if (total <= -threshold) onSwipe(1) else if (total >= threshold) onSwipe(-1)
        },
        onHorizontalDrag = { change, amount -> change.consume(); total += amount },
    )
}

/**
 * Empty-state / no-IR header: the wordmark (unlit LED dot + "Infra" in heading type) left and an
 * optional settings icon button right.
 */
@Composable
fun WordmarkHeader(onSettings: (() -> Unit)?, modifier: Modifier = Modifier) {
    val c = Infra.colors
    Row(modifier.fillMaxWidth().height(D.header).padding(start = 22.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(D.led).background(c.ledOff, CircleShape))
        Spacer(Modifier.width(10.dp))
        BasicText("Infra", style = InfraType.heading.copy(color = c.ink), maxLines = 1, modifier = Modifier.lineBox(InfraType.heading.lineHeight).semantics { heading() })
        Spacer(Modifier.weight(1f))
        if (onSettings != null) IconButton(R.drawable.ic_settings, stringResource(R.string.cd_settings), onSettings, tag = "settings_button")
    }
}

/** 48dp icon button (transparent; key-filled circle while pressed). */
@Composable
fun IconButton(
    @DrawableRes glyph: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Infra.colors.ink,
    tag: String? = null,
    glyphSize: Dp = D.glyph,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        modifier
            .size(48.dp)
            .background(if (pressed) Infra.colors.key else Color.Transparent, CircleShape)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .semantics { contentDescription = description }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(glyph, tint, size = glyphSize)
    }
}

enum class NavIcon { Back, Close }

/**
 * Flow app bar (add flow, Manage, Settings): 56dp, back or close icon button on the left, optional
 * step counter ("2 of 4", caption ink-3) on the right.
 */
@Composable
fun FlowAppBar(
    onNav: () -> Unit,
    modifier: Modifier = Modifier,
    icon: NavIcon = NavIcon.Back,
    step: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = Infra.colors
    Row(modifier.fillMaxWidth().height(D.header).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            if (icon == NavIcon.Back) R.drawable.ic_arrow_back else R.drawable.ic_close,
            stringResource(if (icon == NavIcon.Back) R.string.cd_back else R.string.cd_close),
            onNav,
            tag = if (icon == NavIcon.Back) "nav_back" else "nav_close",
        )
        Spacer(Modifier.weight(1f))
        trailing()
        if (step != null) {
            BasicText(step, style = InfraType.caption.copy(color = c.ink3), modifier = Modifier.padding(end = 16.dp))
        }
    }
}

/** Page title block under a [FlowAppBar]: title type, optional body in ink-2 (8dp below). */
@Composable
fun PageTitle(title: String, modifier: Modifier = Modifier, body: String? = null) {
    val c = Infra.colors
    Column(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
        BasicText(title, style = InfraType.title.copy(color = c.ink), modifier = Modifier.semantics { heading() })
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(body, style = InfraType.body.copy(color = c.ink2))
        }
    }
}

/** Micro section label (UPPERCASE, +0.09em, ink-3) with the list padding (24 top, 8 bottom). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, top: Dp = 24.dp, bottom: Dp = 8.dp, start: Dp = 20.dp) {
    BasicText(
        text.uppercase(),
        style = InfraType.micro.copy(color = Infra.colors.ink3),
        maxLines = 1,
        modifier = modifier.padding(start = start, end = 20.dp, top = top, bottom = bottom)
            .lineBox(InfraType.micro.lineHeight).semantics { heading() },
    )
}

/** 1dp hairline in line colour, inset [start] (20, or 76 under rows with a leading circle) and [end]. */
@Composable
fun Hairline(modifier: Modifier = Modifier, start: Dp = 20.dp, end: Dp = 20.dp) {
    // Takes no space: draws the 1dp line inside the bottom edge of the row above, so a divided list
    // keeps the rows' exact pitch (64/72, as in the mockups; design QA L2).
    val color = Infra.colors.line
    Box(
        modifier.fillMaxWidth().height(0.dp).drawBehind {
            val t = D.hairline.toPx()
            val left = start.toPx()
            drawRect(color, topLeft = Offset(left, -t), size = Size(size.width - left - end.toPx(), t))
        },
    )
}

/**
 * 4.13 List row: 64 (title only) or 72 (with subtitle), 20dp padding, 16dp gap. Title body-lg 500 ink;
 * subtitle caption ink-2. Pressed: key fill full width.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleColor: Color = Infra.colors.ink,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = if (subtitle != null) D.rowLg else D.row,
    role: Role = Role.Button,
) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .background(if (pressed) c.key else Color.Transparent)
            .then(
                if (onClick != null) Modifier.clickable(interactionSource = source, indication = null, role = role, onClick = onClick)
                else Modifier,
            )
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            BasicText(title, style = InfraType.rowTitle.copy(color = titleColor))
            if (subtitle != null) BasicText(subtitle, style = InfraType.caption.copy(color = c.ink2))
        }
        trailing?.invoke()
    }
}

/**
 * 40dp leading circle with a 24dp glyph: key fill (default), inverted (selected: current remote),
 * or outlined (1.5dp line, no fill: "Add device").
 */
@Composable
fun LeadingCircle(
    @DrawableRes glyph: Int,
    modifier: Modifier = Modifier,
    inverted: Boolean = false,
    outlined: Boolean = false,
    fill: Color = Infra.colors.key,
) {
    val c = Infra.colors
    Box(
        modifier
            .size(40.dp)
            .then(
                when {
                    inverted -> Modifier.background(c.selected, CircleShape)
                    outlined -> Modifier.border(1.5.dp, c.line, CircleShape)
                    else -> Modifier.background(fill, CircleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(glyph, if (inverted) c.onSelected else c.ink)
    }
}
