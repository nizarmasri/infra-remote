package app.infra.remote.ui.kit

import app.infra.remote.ui.theme.lineBox
import androidx.compose.ui.res.stringResource
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infra.remote.R
import app.infra.remote.ui.theme.Dp as D
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.KeyTextScale
import app.infra.remote.ui.theme.Shapes

enum class FieldVariant(val height: Dp, val radius: Dp, val textSize: Int, val weight: FontWeight) {
    /** Brand search: 52 tall, radius 18, 17sp. */
    Search(52.dp, 18.dp, 17, FontWeight.Normal),

    /** Remote name: 60 tall, 20sp weight 500, no leading glyph. */
    Name(60.dp, 18.dp, 20, FontWeight.Medium),

    /** More-sheet filter: 44 tall, radius 14, 15sp. */
    Filter(44.dp, 14.dp, 15, FontWeight.Normal),

    /** Plain text field (Edit sheet name): Search metrics (52 tall, radius 18, 17sp), no leading glyph. */
    Plain(52.dp, 18.dp, 17, FontWeight.Normal),
}

/**
 * 4.14 Search / text field: key fill, 16dp padding, leading `ic_search` (not for Name / Plain),
 * placeholder ink-3, signal caret, 1.5dp ink-3 inner outline when focused, clear button when not empty.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    variant: FieldVariant = FieldVariant.Search,
    focusRequester: FocusRequester? = null,
    imeAction: ImeAction = ImeAction.Search,
    onImeAction: () -> Unit = {},
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    tag: String = "field",
) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // Back with the keyboard up hides it; the field then lets go of focus so the next Back reaches the
    // screen (QA m7: three Backs to close the More sheet after typing).
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.isImeVisible
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible, focused) {
        if (imeVisible && focused) imeWasVisible = true
        else if (!imeVisible && imeWasVisible) {
            imeWasVisible = false
            if (focused) focusManager.clearFocus()
        }
    }
    val shape = RoundedCornerShape(variant.radius)
    val style = TextStyle(
        fontFamily = InfraType.bodyLg.fontFamily,
        fontSize = variant.textSize.sp,
        fontWeight = variant.weight,
        lineHeight = (variant.textSize + 6).sp,
        color = c.ink,
    )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .height(variant.height)
            .testTag(tag)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(c.signal),
        interactionSource = source,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxSize()
                    .background(c.key, shape)
                    .then(if (focused) Modifier.border(1.5.dp, c.ink3, shape) else Modifier)
                    .padding(start = 16.dp, end = if (value.isNotEmpty()) 4.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (variant != FieldVariant.Name && variant != FieldVariant.Plain) {
                    Glyph(R.drawable.ic_search, c.ink2, size = if (variant == FieldVariant.Filter) D.glyphSm else D.glyph)
                    Spacer(Modifier.width(10.dp))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        BasicText(placeholder, style = style.copy(color = c.ink3), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
                if (value.isNotEmpty()) {
                    IconButton(R.drawable.ic_close, stringResource(R.string.cd_clear), { onValueChange("") }, tint = c.ink2, glyphSize = D.glyphSm, tag = "${tag}_clear")
                }
            }
        },
    )
}

/**
 * 4.15 Chip: 40 tall (48 touch target), padding 16, key fill, key type, optional 18dp glyph.
 * Selected: inverted (selected / on-selected). [toggle] = true gives toggle semantics (swing,
 * extras), otherwise selection semantics (room chips).
 */
@Composable
fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes glyph: Int? = null,
    toggle: Boolean = false,
    tag: String? = null,
) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill = when {
        selected -> c.selected
        pressed -> c.keyPressed
        else -> c.key
    }
    val ink = if (selected) c.onSelected else c.ink
    Box(
        modifier
            .height(48.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .semantics {
                if (toggle) toggleableState = ToggleableState(selected) else this.selected = selected
            }
            .clickable(source, indication = null, role = if (toggle) Role.Switch else Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.height(40.dp).background(fill, CircleShape).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) {
                Glyph(glyph, ink, size = D.glyphXs)
                Spacer(Modifier.width(8.dp))
            }
            KeyTextScale { BasicText(label, style = InfraType.key.copy(color = ink), maxLines = 1) }
        }
    }
}

/** One option of a [Segmented] control. */
data class SegmentOption(val label: String, @DrawableRes val glyph: Int? = null, val tag: String? = null)

/**
 * Segmented control (4.12 / 6.15): equal-width fully round segments, gap 6. Text segments are
 * [height] 48 (settings: 40 visual in a 48 target); [stacked] puts a 22dp glyph above a 12sp label
 * (AC mode, 64 tall). Selected = inverted fill. Radio semantics.
 */
@Composable
fun Segmented(
    options: List<SegmentOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    stacked: Boolean = false,
    visualHeight: Dp = height,
) {
    val c = Infra.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, o ->
            val source = remember { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            val sel = i == selectedIndex
            val fill = when {
                sel -> c.selected
                pressed -> c.keyPressed
                else -> c.key
            }
            val ink = if (sel) c.onSelected else c.ink
            Box(
                Modifier
                    .weight(1f)
                    .height(height)
                    .then(if (o.tag != null) Modifier.testTag(o.tag) else Modifier)
                    .semantics { selected = sel }
                    .clickable(source, indication = null, role = Role.RadioButton) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                if (stacked) {
                    Column(
                        Modifier.fillMaxWidth().height(visualHeight).background(fill, CircleShape),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (o.glyph != null) Glyph(o.glyph, ink, size = 22.dp)
                        Spacer(Modifier.height(4.dp))
                        KeyTextScale {
                            BasicText(
                                o.label,
                                style = InfraType.key.copy(fontSize = 12.sp, lineHeight = 14.sp, color = ink, textAlign = TextAlign.Center),
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().height(visualHeight).background(fill, CircleShape),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (o.glyph != null) {
                            Glyph(o.glyph, ink, size = D.glyphXs)
                            Spacer(Modifier.width(6.dp))
                        }
                        KeyTextScale { BasicText(o.label, style = InfraType.key.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}

enum class ButtonStyle { Primary, Secondary, Ghost, Danger, Outline }

/**
 * 4.16 Button: 56 tall, fully round, padding 28, label type, optional 20dp glyph. Primary (signal,
 * max one per screen), Secondary (key), Ghost, Danger (signal-ink text), Outline (1.5dp line, no
 * fill: "Other device"). Pressed: darker tone + scale 0.97. Disabled: key fill, ink-dim label.
 */
@Composable
fun InfraButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Secondary,
    @DrawableRes glyph: Int? = null,
    enabled: Boolean = true,
    height: Dp = D.button,
    tag: String? = null,
) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val (base, down, ink) = when {
        !enabled -> Triple(if (style == ButtonStyle.Primary || style == ButtonStyle.Secondary) c.key else Color.Transparent, c.key, c.inkDim)
        style == ButtonStyle.Primary -> Triple(c.signal, c.signalPressed, c.onSignal)
        style == ButtonStyle.Secondary -> Triple(c.key, c.keyPressed, c.ink)
        style == ButtonStyle.Danger -> Triple(Color.Transparent, c.key, c.signalInk)
        else -> Triple(Color.Transparent, c.key, c.ink)
    }
    val fill by animatePressColor(pressed && enabled, base, down)
    val scale by animatePressScale(pressed && enabled, 0.97f)
    Row(
        modifier
            .height(height)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .pressScale { scale }
            .pillFill { fill }
            .then(if (style == ButtonStyle.Outline) Modifier.border(1.5.dp, c.line, CircleShape) else Modifier)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 28.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            Glyph(glyph, ink, size = D.glyphSm)
            Spacer(Modifier.width(10.dp))
        }
        BasicText(text, style = InfraType.label.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * 4.20 Toggle: 52×32 track. Off: key track, 1.5dp ink-3 outline, 16dp ink-3 knob left. On: ink track,
 * 24dp bg knob right. 150ms knob slide. Ink only, never signal.
 */
@Composable
fun Toggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, description: String? = null) {
    val c = Infra.colors
    val knob by animateDpAsState(if (checked) 24.dp else 16.dp, tween(150), label = "knob")
    val x by animateDpAsState(if (checked) 24.dp else 8.dp, tween(150), label = "knobX")
    val onText = stringResource(R.string.cd_on)
    val offText = stringResource(R.string.cd_off)
    Box(
        modifier
            .size(52.dp, 48.dp)
            .semantics {
                toggleableState = ToggleableState(checked)
                stateDescription = if (checked) onText else offText
                if (description != null) contentDescription = description
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Switch) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(52.dp, 32.dp)
                .background(if (checked) c.ink else c.key, RoundedCornerShape(16.dp))
                .then(if (!checked) Modifier.border(1.5.dp, c.ink3, RoundedCornerShape(16.dp)) else Modifier),
        ) {
            Box(
                Modifier
                    .offset(x = x, y = (32.dp - knob) / 2)
                    .size(knob)
                    .background(if (checked) c.bg else c.ink3, CircleShape),
            )
        }
    }
}

/**
 * 4.21 Type tile: radius 24, key fill, padding 20, [height] 152 (add flow) or 168 (empty state).
 * 32dp glyph top-left; label (heading) + caption (ink-2) bottom-left.
 */
@Composable
fun TypeTile(
    @DrawableRes glyph: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
    height: Dp = 152.dp,
    tag: String? = null,
    wrap: Boolean = false,
) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill by animatePressColor(pressed, c.key, c.keyPressed)
    val scale by animatePressScale(pressed, 0.97f)
    Column(
        modifier
            // wrap: [height] is the minimum and the tile grows with the text (design QA N12).
            .then(if (wrap) Modifier.heightIn(min = height) else Modifier.height(height))
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .pressScale { scale }
            .background(fill, Shapes.tile)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(20.dp),
    ) {
        Glyph(glyph, c.ink, size = 32.dp)
        Spacer(Modifier.weight(1f).heightIn(min = if (wrap) 16.dp else 0.dp))
        if (wrap) {
            // Half-width tiles at 360dp / 1.3x: the label and caption wrap to two lines instead of
            // ellipsizing ("Air conditi…", "Samsung, LG,…").
            KeyTextScale {
                BasicText(label, style = InfraType.heading.copy(color = c.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (caption != null) BasicText(caption, style = InfraType.caption.copy(color = c.ink2), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else {
            BasicText(label, style = InfraType.heading.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.lineBox(InfraType.heading.lineHeight))
            if (caption != null) BasicText(caption, style = InfraType.caption.copy(color = c.ink2), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
