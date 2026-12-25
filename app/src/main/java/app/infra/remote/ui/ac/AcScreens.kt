package app.infra.remote.ui.ac

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infra.core.AcRemote
import app.infra.core.ButtonRemote
import app.infra.core.Keys
import app.infra.core.RemoteButton
import app.infra.remote.LocalServices
import app.infra.remote.R
import app.infra.remote.ir.SendEvent
import app.infra.remote.data.SavedRemote
import app.infra.remote.ui.kit.Glyph
import app.infra.remote.ui.kit.HorizontalRocker
import app.infra.remote.ui.kit.KeyAction
import app.infra.remote.ui.kit.LabelledKey
import app.infra.remote.ui.kit.LocalHaptics
import app.infra.remote.ui.kit.LocalKeyActions
import app.infra.remote.ui.kit.PowerKey
import app.infra.remote.ui.kit.animatePressColor
import app.infra.remote.ui.kit.animatePressScale
import app.infra.remote.ui.kit.keyPress
import app.infra.remote.ui.kit.rememberKeyAction
import app.infra.remote.ui.kit.rememberPressState
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.KeyTextScale
import app.infra.remote.ui.theme.LocalReduceMotion

/**
 * Body of a stateful AC remote (DESIGN.md 5.9, 6.7): everything under the name-pill header, above
 * the navigation-bar inset (both applied by the caller). Bottom up: power (72) + TEMP rocker · 32 ·
 * SWING · 20 · FAN · 20 · MODE · readout block (fills the rest). State model: [AcModel]; sending,
 * haptics and persistence: [AcSession] (saved under `remote.ui["ac"]`, restored on open, nothing is
 * transmitted on open).
 */
@Composable
fun AcRemoteBody(remote: SavedRemote, definition: AcRemote, modifier: Modifier = Modifier) {
    val services = LocalServices.current
    val haptics = LocalHaptics.current
    val session = remember(remote.id, definition) {
        val model = AcModel(definition)
        AcSession(model, remote.id, model.restore(AcCodec.decodeSaved(remote.ui[AcSession.UI_KEY])), services.store, services.send, haptics)
    }
    DisposableEffect(session) { onDispose { session.dispose() } }
    // QA p15: a frame the emitter rejected puts the screen back to what the unit last received.
    LaunchedEffect(session) { services.send.events.collect { e -> if (e is SendEvent.Failed) session.sendFailed() } }
    // QA m1: once the window loses focus (Recents, shade, dialogs, Home, screen off) nothing more is sent or changed.
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(session, windowInfo) { snapshotFlow { windowInfo.isWindowFocused }.collect { if (!it) session.hostHidden() } }

    val unit = services.settings.tempUnit
    val view = session.view
    val margin = if (LocalConfiguration.current.screenWidthDp < 380) 16.dp else 20.dp
    // One group label line (micro, 14sp line; Android keeps single lines at >= 1.33em, so ~15sp).
    val microLine = with(LocalDensity.current) { 15.sp.toDp() }

    val stateWord = stringResource(AcLabels.stateRes(if (view.power) view.state.mode else null))
    val temp = if (view.tempMatters) AcUnits.display(view.state.temperature, definition.fahrenheit, definition.temperatureStep, unit) else null
    val description = if (temp != null) stringResource(R.string.ac_readout_cd, temp.spoken, stateWord.lowercase()) else stateWord
    val readout = AcReadoutModel(
        on = view.power,
        glyph = AcLabels.modeGlyph(if (view.power) view.state.mode else null),
        stateWord = stateWord,
        temp = temp,
        up = session.lastUp,
        showHint = session.offHint && !view.power,
        hint = stringResource(R.string.ac_off_hint),
        description = description,
    )

    AcPage(
        modifier.padding(horizontal = margin).testTag("screen_ac"),
        readoutMin = AcReadoutMin,
        readout = { h -> AcReadout(readout, h) },
        controls = { fit, _ -> AcStatefulControls(session, view, fit) },
        bottom = { AcStatefulBottom(session, view) },
        scrollControlsOnly = true,
        controlsHeight = { fit -> acControlsHeight(view, fit, microLine, session.model.swingKeys.isNotEmpty()) },
        roomyReadout = AcReadoutRoomy,
    )
}

/** Gaps of the stateful selectors per [AcFit]; shared by [AcStatefulControls] and its height estimate. */
private class AcSpacing(fit: AcFit) {
    val tight = fit == AcFit.TIGHT
    val gap = when (fit) { AcFit.ROOMY -> 20.dp; AcFit.COMPACT -> 14.dp; AcFit.TIGHT -> 10.dp }
    /** Above the first group: the readout's own bottom padding already separates it (tight: 8dp + 4dp). */
    val firstGap = if (tight) 4.dp else gap
    val rail = when (fit) { AcFit.ROOMY -> 32.dp; AcFit.COMPACT -> 24.dp; AcFit.TIGHT -> 14.dp }
    val labelGap = if (tight) 6.dp else 8.dp
    val rowGap = if (tight) 4.dp else 6.dp
    val modeHeight = if (tight) 52.dp else 64.dp
}

private fun segmentsHeight(n: Int, height: Dp, rowGap: Dp): Dp = when {
    n > 10 -> 48.dp
    n > 5 -> height * 2 + rowGap
    else -> height
}

/**
 * Height of [AcStatefulControls] at [fit] ([microLine] = one group label line), computed from the same [AcSpacing] so
 * [AcPage] can pick the loosest fit that leaves the readout its roomy size without composing every variant.
 */
private fun acControlsHeight(view: AcView, fit: AcFit, microLine: Dp, swingKeys: Boolean = false): Dp {
    val sp = AcSpacing(fit)
    var total = 0.dp
    var first = true
    var inset = 0.dp
    fun group(control: Dp, controlInset: Dp = 0.dp) {
        total += (if (first) sp.firstGap else sp.gap) + microLine + sp.labelGap - controlInset + control
        first = false
    }
    if (view.modes.size > 1) group(segmentsHeight(view.modes.size, sp.modeHeight, sp.rowGap))
    if (view.fans.isNotEmpty()) group(segmentsHeight(view.fans.size, 48.dp, sp.rowGap))
    when (view.swingKind) {
        SwingKind.NONE -> Unit
        SwingKind.TOGGLE_VH, SwingKind.TOGGLE_ONE -> { inset = 4.dp; group(48.dp, inset) }
        SwingKind.SEGMENTS -> group(segmentsHeight(view.swings.size, 48.dp, sp.rowGap))
    }
    // Stateless swing keys: their own group, or a second row under the selector.
    if (swingKeys) {
        if (view.swingKind == SwingKind.NONE) group(SwingKeyHeight) else total += sp.rowGap - inset + SwingKeyHeight
        inset = 0.dp
    }
    return total + sp.rail - inset
}

private val SwingKeyHeight = 48.dp

@Composable
private fun AcStatefulControls(session: AcSession, view: AcView, fit: AcFit) {
    val sp = AcSpacing(fit)
    val labelGap = sp.labelGap
    val rowGap = sp.rowGap
    var first = true
    fun lead(): Dp = (if (first) sp.firstGap else sp.gap).also { first = false }
    val on = stringResource(R.string.cd_on)
    val off = stringResource(R.string.cd_off)
    var chipInset = 0.dp
    Column(Modifier.fillMaxWidth()) {
        if (view.modes.size > 1) {
            Spacer(Modifier.height(lead()))
            AcGroup(stringResource(R.string.ac_mode), labelGap = labelGap) {
                val opts = view.modes.map { (m, enabled) ->
                    AcSeg(stringResource(AcLabels.modeRes(m)), m == view.state.mode, enabled, "ac_mode_${m.id}", AcLabels.modeGlyph(m))
                }
                AcSegments(
                    opts, onSelect = { session.mode(view.modes[it].first) }, onDisabled = session::rejected, stacked = true,
                    rowGap = rowGap, stackedHeight = sp.modeHeight,
                )
            }
        }
        if (view.fans.isNotEmpty()) {
            Spacer(Modifier.height(lead()))
            AcGroup(stringResource(R.string.ac_fan), labelGap = labelGap) {
                val opts = view.fans.map { o ->
                    AcSeg(fanLabel(o.token), o.token == view.selectedFan, o.enabled, "ac_fan_${tagOf(o.token)}")
                }
                AcSegments(opts, onSelect = { session.fan(view.fans[it].token) }, onDisabled = session::rejected, rowGap = rowGap)
            }
        }
        when (view.swingKind) {
            SwingKind.NONE -> Unit
            SwingKind.TOGGLE_VH -> {
                chipInset = 4.dp
                Spacer(Modifier.height(lead()))
                AcGroup(stringResource(R.string.ac_swing), controlInset = chipInset, labelGap = labelGap) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AcToggleChip(
                            stringResource(R.string.ac_swing_v), view.swingV, view.swingVEnabled,
                            onToggle = { session.toggleSwingAxis(true) }, onDisabled = session::rejected,
                            tag = "ac_swing_v", stateOn = on, stateOff = off, glyph = R.drawable.ic_swing_vertical,
                        )
                        AcToggleChip(
                            stringResource(R.string.ac_swing_h), view.swingH, view.swingHEnabled,
                            onToggle = { session.toggleSwingAxis(false) }, onDisabled = session::rejected,
                            tag = "ac_swing_h", stateOn = on, stateOff = off, glyph = R.drawable.ic_swing_horizontal,
                        )
                    }
                }
            }
            SwingKind.TOGGLE_ONE -> {
                chipInset = 4.dp
                Spacer(Modifier.height(lead()))
                val onToken = session.model.swingOnToken.orEmpty()
                val (label, glyph) = when (onToken) {
                    "vertical" -> stringResource(R.string.ac_swing_v) to R.drawable.ic_swing_vertical
                    "horizontal" -> stringResource(R.string.ac_swing_h) to R.drawable.ic_swing_horizontal
                    else -> stringResource(R.string.ac_swing_one) to R.drawable.ic_swing_vertical
                }
                AcGroup(stringResource(R.string.ac_swing), controlInset = chipInset, labelGap = labelGap) {
                    AcToggleChip(
                        label, view.selectedSwing == onToken, session.model.swingOneEnabled(view),
                        onToggle = session::toggleSwingOne, onDisabled = session::rejected,
                        tag = "ac_swing_one", stateOn = on, stateOff = off, glyph = glyph,
                    )
                }
            }
            SwingKind.SEGMENTS -> {
                Spacer(Modifier.height(lead()))
                AcGroup(stringResource(R.string.ac_swing), labelGap = labelGap) {
                    val tokens = view.swings.map { it.token }
                    val opts = view.swings.map { o ->
                        AcSeg(swingLabel(o.token, tokens), o.token == view.selectedSwing, o.enabled, "ac_swing_${tagOf(o.token)}")
                    }
                    AcSegments(opts, onSelect = { session.swing(view.swings[it].token) }, onDisabled = session::rejected, rowGap = rowGap)
                }
            }
        }
        // Stateless swing keys (a remote whose swing key only toggles the louvre on the unit, e.g. LG): plain keys,
        // sent on every press whatever the screen shows. Their own SWING group, or a row under the selector.
        val swingKeys = session.model.swingKeys
        if (swingKeys.isNotEmpty()) {
            if (view.swingKind == SwingKind.NONE) {
                Spacer(Modifier.height(lead()))
                AcGroup(stringResource(R.string.ac_swing), labelGap = labelGap) { AcSwingKeys(swingKeys) }
            } else {
                Spacer(Modifier.height(rowGap - chipInset))
                AcSwingKeys(swingKeys)
            }
            chipInset = 0.dp
        }
        Spacer(Modifier.height(sp.rail - chipInset))
    }
}

/**
 * The remote's stateless swing keys as labelled keys (DESIGN.md 4.3, 48 tall, swing glyph): one key reads "Swing",
 * several keep their own labels. Like every IR key they send on DOWN (on release while the selectors scroll).
 */
@Composable
private fun AcSwingKeys(keys: List<RemoteButton>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.forEachIndexed { i, b ->
            val own = b.label.takeIf { keys.size > 1 && it.isNotBlank() && !it.equals(Keys.label(Keys.SWING), ignoreCase = true) }
            LabelledKey(
                label = own?.let(AcLabels::capitalise) ?: stringResource(R.string.ac_swing_one),
                action = rememberKeyAction(b),
                modifier = Modifier.testTag(if (i == 0) "ac_swing_key" else "ac_swing_key_$i"),
                glyph = R.drawable.ic_swing_vertical,
                height = SwingKeyHeight,
            )
        }
    }
}

/** Bottom row (pinned): power 72 (lit when on, a toggle) · 16 · TEMP rocker; 16dp above the nav inset. */
@Composable
private fun AcStatefulBottom(session: AcSession, view: AcView) {
    val on = stringResource(R.string.cd_on)
    val off = stringResource(R.string.cd_off)
    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        PowerKey(
            action = session.powerAction,
            description = stringResource(R.string.ac_key_power),
            // A switch with its state (QA N3): TalkBack reads "Power, on/off, switch"; checkable for accessibility tools.
            modifier = Modifier.testTag("ac_power").semantics { toggleableState = ToggleableState(view.power) },
            size = 72.dp,
            glyphSize = 28.dp,
            lit = view.power,
            stateDescription = if (view.power) on else off,
        )
        Spacer(Modifier.width(16.dp))
        HorizontalRocker(
            minusAction = session.minus,
            plusAction = session.plus,
            label = stringResource(R.string.ac_temp),
            minusDescription = stringResource(R.string.cd_temp_down),
            plusDescription = stringResource(R.string.cd_temp_up),
            modifier = Modifier.weight(1f),
            height = 72.dp,
            minusTag = "ac_temp_down",
            plusTag = "ac_temp_up",
        )
    }
}

@Composable
private fun fanLabel(token: String): String = when {
    AcLabels.fanRes(token) != null -> stringResource(AcLabels.fanRes(token)!!)
    AcLabels.isLevel(token) -> stringResource(R.string.ac_fan_level, token)
    else -> AcLabels.capitalise(token)
}

@Composable
private fun swingLabel(token: String, all: List<String>): String =
    AcLabels.swingRes(token, all)?.let { stringResource(it) } ?: AcLabels.capitalise(token)

private fun tagOf(token: String) = token.ifEmpty { "none" }.replace(' ', '_')


// ====================================================================== simple (fixed-button) ACs

/**
 * Body of a fixed-button AC remote (DESIGN.md 5.10, 6.8): a [ButtonRemote] in category AC. Bottom up:
 * "Turn off" (full width, 72, signal) · 8 · preset grid (2 columns of 64-tall keys, code-set order) ·
 * readout block ("LAST SENT", the last preset pressed, persisted in `remote.ui["acs_last"]`, and the
 * explanation). Real code sets often also have TEMP_UP + TEMP_DOWN: those become the stateful
 * remote's bottom row (round power key + TEMP rocker) instead of two presets. A set with only a POWER
 * toggle shows "Power" on the signal key. Long sets scroll.
 */
@Composable
fun AcSimpleBody(remote: SavedRemote, definition: ButtonRemote, modifier: Modifier = Modifier) {
    val services = LocalServices.current
    val actions = LocalKeyActions.current
    val layout = remember(definition) { AcPresets.layout(definition) }
    var last by remember(remote.id) { mutableStateOf(remote.ui[SIMPLE_KEY]) }
    // "Last sent" before the newest press, and when that press was recorded: a send the emitter rejects puts it
    // back (QA p15), so "Last sent" never names a preset that did not go out.
    val undo = remember(remote.id) { SimpleUndo() }
    val record by rememberUpdatedState { label: String ->
        undo.recorded(last)
        last = label
        services.store.setUi(remote.id, SIMPLE_KEY, label)
    }
    LaunchedEffect(remote.id) {
        services.send.events.collect { e ->
            if (e is SendEvent.Failed) undo.failed()?.let { prior ->
                last = prior.value
                services.store.setUi(remote.id, SIMPLE_KEY, prior.value)
            }
        }
    }
    val margin = if (LocalConfiguration.current.screenWidthDp < 380) 16.dp else 20.dp
    val canSend = { services.send.canSend }
    val unit = services.settings.tempUnit

    fun recording(b: RemoteButton, label: String): KeyAction = RecordingAction(actions.of(b), canSend) { record(label) }

    AcPage(
        modifier.padding(horizontal = margin).testTag("screen_ac_simple"),
        readoutMin = 150.dp,
        readout = { SimpleReadout(last?.let { AcTempText.inUnit(it, unit) }) },
        // While the grid scrolls, AcPage makes its keys scroll-safe (send on release; a drag sends nothing).
        controls = { _, _ ->
            val sections = remember(layout) { AcPresets.sections(layout) }
            // Temperature-only sections use compact keys, 3-4 per row (72dp minimum).
            val gridWidth = LocalConfiguration.current.screenWidthDp - 2 * margin.value.toInt()
            val compactColumns = ((gridWidth + 8) / 80).coerceIn(3, 4)
            val c = Infra.colors
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                var index = 0
                sections.forEachIndexed { si, sec ->
                    if (si > 0) Spacer(Modifier.height(16.dp))
                    if (sec.title != null) {
                        val title = stringResource(sec.title) + (sec.titleSuffix?.let { " · $it" } ?: "")
                        BasicText(
                            title.uppercase(), style = InfraType.micro.copy(color = c.ink3), maxLines = 1,
                            modifier = Modifier.padding(start = 4.dp).testTag("acs_section_$si"),
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    val columns = if (sec.temperatures) compactColumns else 2
                    val anyGlyph = sec.presets.any { it.glyph != null }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sec.presets.chunked(columns).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { p ->
                                    val full = p.label.res?.let { stringResource(it) } ?: AcTempText.inUnit(p.label.text, unit)
                                    val face = p.face?.let { AcTempText.inUnit(it, unit) } ?: full
                                    val action = remember(p.button, full) { recording(p.button, full) }
                                    AcPresetKey(
                                        label = face, description = full, glyph = p.glyph, action = action, reserveGlyph = anyGlyph,
                                        modifier = Modifier.weight(1f).testTag("acs_preset_${index++}"), compact = sec.temperatures,
                                    )
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        },
        bottom = {
            val power = layout.power
            val c = Infra.colors
            Box(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                when {
                    layout.hasRocker -> Row(verticalAlignment = Alignment.CenterVertically) {
                        if (power != null) {
                            val sent = if (layout.powerIsOff) stringResource(R.string.ac_state_off) else stringResource(R.string.ac_key_power)
                            val action = remember(power, sent) { recording(power, sent) }
                            PowerKey(
                                action,
                                stringResource(if (layout.powerIsOff) R.string.cd_power_off else R.string.ac_key_power),
                                Modifier.testTag("acs_off"),
                                size = 72.dp, glyphSize = 28.dp,
                            )
                            Spacer(Modifier.width(16.dp))
                        }
                        val up = layout.tempUp!!
                        val down = layout.tempDown!!
                        val upLabel = stringResource(R.string.cd_temp_up)
                        val downLabel = stringResource(R.string.cd_temp_down)
                        val upAction = remember(up, upLabel) { recording(up, upLabel) }
                        val downAction = remember(down, downLabel) { recording(down, downLabel) }
                        HorizontalRocker(
                            minusAction = downAction, plusAction = upAction, label = stringResource(R.string.ac_temp),
                            minusDescription = downLabel,
                            plusDescription = upLabel,
                            modifier = Modifier.weight(1f), height = 72.dp, minusTag = "acs_temp_down", plusTag = "acs_temp_up",
                        )
                    }
                    power != null -> {
                        val label = stringResource(if (layout.powerIsOff) R.string.acs_off else R.string.ac_key_power)
                        val sent = stringResource(if (layout.powerIsOff) R.string.ac_state_off else R.string.ac_key_power)
                        val action = remember(power, sent) { recording(power, sent) }
                        AcPresetKey(
                            label = label, glyph = R.drawable.ic_power, action = action, reserveGlyph = true,
                            modifier = Modifier.fillMaxWidth().testTag("acs_off"), height = 72.dp, center = true,
                            fill = c.signal, fillPressed = c.signalPressed, content = c.onSignal,
                        )
                    }
                }
            }
        },
    )
}

private const val SIMPLE_KEY = "acs_last"

/**
 * "Last sent" before the newest press (QA p15): restored when a send fails within [WINDOW_MS] of that press. A press
 * counts as sent once [SETTLE_MS] passed without a failure (the sender reports failures only).
 */
internal class SimpleUndo(private val clock: () -> Long = android.os.SystemClock::uptimeMillis) {
    class Prior(val value: String?)

    private var prior: Prior? = null
    private var at = 0L

    fun recorded(before: String?) {
        // A press while the previous one is still unconfirmed (its failure could still arrive) keeps the older value.
        if (prior == null || clock() - at > SETTLE_MS) prior = Prior(before)
        at = clock()
    }

    fun failed(): Prior? {
        val p = prior ?: return null
        prior = null
        return if (clock() - at <= WINDOW_MS) p else null
    }

    companion object {
        const val SETTLE_MS = 800L
        const val WINDOW_MS = 1500L
    }
}

/** Delegates to the kit's IR action and records "last sent" when the press really transmits (on DOWN only). */
internal class RecordingAction(
    private val inner: KeyAction,
    private val canSend: () -> Boolean,
    private val onSent: () -> Unit,
) : KeyAction by inner {
    override fun onDown() {
        inner.onDown()
        if (canSend()) onSent()
    }
}

@Composable
private fun SimpleReadout(last: String?) {
    val c = Infra.colors
    // At least the height AcPage gives, taller when the text needs it (large font scale): never clipped.
    Box(Modifier.fillMaxSize().padding(start = 2.dp, top = 8.dp, bottom = 16.dp).testTag("acs_readout"), contentAlignment = Alignment.CenterStart) {
        Column {
            BasicText(stringResource(R.string.acs_last).uppercase(), style = InfraType.micro.copy(color = c.ink3))
            Spacer(Modifier.height(8.dp))
            BasicText(last ?: stringResource(R.string.acs_nothing), style = InfraType.display.copy(color = c.ink))
            Spacer(Modifier.height(8.dp))
            BasicText(stringResource(R.string.acs_explain), style = InfraType.body.copy(color = c.ink2), modifier = Modifier.widthIn(max = 300.dp))
        }
    }
}

/**
 * A preset key (5.10): [height] tall (64; 72 for Turn off), fully round, padding 22, 22dp glyph + 12dp
 * gap, `label` type, left-aligned ([center] for Turn off). [compact] (temperature sections of long sets): 56 tall,
 * padding 8, centred. [label] is drawn, [description] is read by TalkBack ("18°" under COOL reads "Cool 18°"). [reserveGlyph] keeps the text column
 * aligned when other keys of the grid have a glyph. Press: tone + scale 0.94, sends on DOWN (on release, and never
 * for a drag, inside a scrolling grid: `LocalScrollSafeKeys`).
 */
@Composable
private fun AcPresetKey(
    label: String,
    @DrawableRes glyph: Int?,
    action: KeyAction,
    reserveGlyph: Boolean,
    modifier: Modifier = Modifier,
    description: String = label,
    compact: Boolean = false,
    height: Dp = if (compact) 56.dp else 64.dp,
    center: Boolean = compact,
    fill: Color = Infra.colors.key,
    fillPressed: Color = Infra.colors.keyPressed,
    content: Color = Infra.colors.ink,
) {
    val press = rememberPressState()
    val color by animatePressColor(press.pressed, fill, fillPressed)
    val scale by animatePressScale(press.pressed && !LocalReduceMotion.current)
    Row(
        modifier
            .height(height)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .drawBehind { drawRoundRect(color, cornerRadius = CornerRadius(size.height / 2, size.height / 2)) }
            .keyPress(action, press, description)
            .padding(horizontal = if (compact) 8.dp else 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (center) Arrangement.Center else Arrangement.Start,
    ) {
        if (glyph != null) {
            Glyph(glyph, content, size = 22.dp)
            Spacer(Modifier.width(12.dp))
        } else if (reserveGlyph) {
            Spacer(Modifier.width(34.dp))
        }
        KeyTextScale {
            BasicText(
                label,
                style = InfraType.label.copy(color = content),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = InfraType.label.fontSize, stepSize = 0.5.sp),
            )
        }
    }
}
