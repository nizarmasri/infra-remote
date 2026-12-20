package app.infra.remote.ui.remote

import app.infra.remote.ui.kit.rememberPressState
import app.infra.remote.ui.kit.keyPress
import app.infra.remote.ui.kit.animatePressColor
import app.infra.remote.ui.kit.Glyph
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.res.stringResource
import android.util.Log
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import app.infra.remote.ui.kit.LocalScrollSafeKeys
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.Keys
import app.infra.core.RemoteButton
import app.infra.remote.BuildConfig
import app.infra.remote.R
import app.infra.remote.ui.kit.AppKey
import app.infra.remote.ui.kit.DPad
import app.infra.remote.ui.kit.DPadKey
import app.infra.remote.ui.kit.Hold
import app.infra.remote.ui.kit.HorizontalRocker
import app.infra.remote.ui.kit.KeyAction
import app.infra.remote.ui.kit.LabelledKey
import app.infra.remote.ui.kit.NumberPad
import app.infra.remote.ui.kit.PadKey
import app.infra.remote.ui.kit.PowerKey
import app.infra.remote.ui.kit.Rocker
import app.infra.remote.ui.kit.RoundKey
import app.infra.remote.ui.kit.SplitPowerKey
import app.infra.remote.ui.kit.rememberKeyAction
import app.infra.remote.ui.nav.RemoteSheet
import app.infra.remote.ui.remote.layout.Cell
import app.infra.remote.ui.remote.layout.KeyStyle
import app.infra.remote.ui.remote.layout.KeyText
import app.infra.remote.ui.remote.layout.Metrics
import app.infra.remote.ui.remote.layout.PadPlan
import app.infra.remote.ui.remote.layout.RailMode
import app.infra.remote.ui.remote.layout.RailSide
import app.infra.remote.ui.remote.layout.RemoteLayout
import app.infra.remote.ui.remote.layout.RemotePlan
import app.infra.remote.ui.remote.layout.Row3
import app.infra.remote.ui.remote.layout.Zone
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType

/**
 * The remote body for button devices (TV, box, projector, soundbar, fan): lays out the
 * [RemoteLayout] plan for the space it is given (the area under the header, above the navigation
 * inset). [onPlan] reports the plan so the screen can build the More / Numbers sheets from it.
 */
@Composable
fun ButtonRemoteBody(
    definition: ButtonRemote,
    category: DeviceCategory,
    onOpenSheet: (RemoteSheet) -> Unit,
    onPlan: (RemotePlan) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = maxWidth.value
        val h = maxHeight.value
        val plan = remember(definition, category, w, h) {
            val t0 = System.nanoTime()
            RemoteLayout.plan(definition, category, w, h).also {
                if (BuildConfig.HARNESS) Log.i("InfraLayout", "plan ${(System.nanoTime() - t0) / 1000}us")
            }
        }
        SideEffect {
            onPlan(plan)
            if (BuildConfig.HARNESS) Log.i("InfraLayout", plan.describe())
        }
        val m = plan.metrics
        CompositionLocalProvider(LocalScrollSafeKeys provides keysScrollSafe(plan)) {
            // When the body must scroll, the rail (volume) stays pinned above the navigation inset and
            // only the zones above it scroll: it is never cut at the screen edge (design QA N11).
            val last = plan.zones.lastOrNull()
            val pinned = if (plan.scroll && (last?.zone is Zone.Rail || last?.zone is Zone.RailRow)) last else null
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(start = m.margin.dp, end = m.margin.dp, bottom = Metrics.BOTTOM_PAD.dp)
                    .testTag("remote_body"),
                verticalArrangement = Arrangement.Bottom,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(if (plan.scroll) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    plan.zones.forEach { placed ->
                        if (placed === pinned) return@forEach
                        if (placed.gapAbove > 0f) Spacer(Modifier.height(placed.gapAbove.dp))
                        ZoneView(placed.zone, plan, onOpenSheet)
                    }
                }
                if (pinned != null) {
                    Spacer(Modifier.height(pinned.gapAbove.dp))
                    // Outside the scroll container: plain keys, no scroll-safe delay.
                    CompositionLocalProvider(LocalScrollSafeKeys provides false) { ZoneView(pinned.zone, plan, onOpenSheet) }
                }
            }
        }
    }
}

/**
 * QA M2, a hard rule: whenever the body scrolls, every key on it sends on release and a gesture that
 * becomes a scroll never sends (`LocalScrollSafeKeys`). The body scrolls exactly when the plan does.
 */
internal fun keysScrollSafe(plan: RemotePlan): Boolean = plan.scroll

@Composable
private fun ZoneView(zone: Zone, plan: RemotePlan, onOpenSheet: (RemoteSheet) -> Unit) {
    val m = plan.metrics
    when (zone) {
        is Zone.TopRow -> Row3View(zone.row, m, zone.height) { CellView(it, m, onOpenSheet) }
        is Zone.MediaRow -> if (zone.bar) TransportBar(zone) else Row3View(zone.row, m, zone.height) { CellView(it, m, onOpenSheet) }
        is Zone.UpDown -> UpDownRocker(zone, m)
        is Zone.LeftRight -> LeftRightRocker(zone)
        is Zone.PadRow -> Row3View(zone.row, m, zone.height) { cell ->
            val b = (cell as Cell.Key).button
            if (b.key == Keys.OK || b.key == Keys.ENTER) OkKey(b, m) else CellView(cell, m, onOpenSheet)
        }
        is Zone.NavRow -> Row3View(zone.row, m, zone.height) { CellView(it, m, onOpenSheet) }
        is Zone.RailRow -> Row3View(zone.row, m, zone.height) { CellView(it, m, onOpenSheet) }
        is Zone.Apps -> AppsGrid(zone, onOpenSheet)
        is Zone.FeatureGrid -> FeatureGrid(zone)
        is Zone.NumberPad -> NumberPad(padKeys(PadPlan(zone.cells)), keyHeight = Metrics.PAD_KEY_H.dp, modifier = Modifier.fillMaxWidth())
        is Zone.DPad -> DPadView(zone)
        is Zone.Rail -> RailView(zone, m, onOpenSheet)
        is Zone.Simple -> SimpleColumn(zone)
    }
}

/** Three-column row on the shared grid (5.2): children centred on the column centres. */
@Composable
private fun Row3View(row: Row3, m: Metrics, height: Float, cell: @Composable (Cell) -> Unit) {
    Layout(
        content = {
            row.left?.let { Box(Modifier.layoutId(0)) { cell(it) } }
            row.centre?.let { Box(Modifier.layoutId(1)) { cell(it) } }
            row.right?.let { Box(Modifier.layoutId(2)) { cell(it) } }
        },
        modifier = Modifier.fillMaxWidth().height(height.dp),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val heightPx = constraints.maxHeight
        val colW = m.rockerW.dp.roundToPx()
        val loose = Constraints(maxWidth = width, maxHeight = heightPx)
        val placed = measurables.map { (it.layoutId as Int) to it.measure(loose) }
        layout(width, heightPx) {
            placed.forEach { (slot, p) ->
                val y = (heightPx - p.height) / 2
                val x = when (slot) {
                    0 -> if (p.width > colW) 0 else (colW - p.width) / 2
                    2 -> if (p.width > colW) width - p.width else width - colW + (colW - p.width) / 2
                    else -> (width - p.width) / 2
                }
                p.place(x, y)
            }
        }
    }
}

internal fun keyTag(b: RemoteButton): String =
    // Custom keys: from the raw code-set label, so tags don't move when label cleaning changes.
    if (b.key.isNotEmpty()) "key_${b.key}" else "key_custom_${b.label.lowercase().removePrefix("key_").replace(TAG_JUNK, "_").trim('_')}"

private val TAG_JUNK = Regex("[^a-z0-9]+")

@Composable
private fun CellView(cell: Cell, m: Metrics, onOpenSheet: (RemoteSheet) -> Unit) {
    val keySize = m.key.dp
    when (cell) {
        is Cell.Key -> {
            val b = cell.button
            val action = rememberKeyAction(b)
            val mod = Modifier.testTag(keyTag(b))
            when (cell.style) {
                KeyStyle.POWER -> PowerKey(action, KeyText.description(b), mod, size = keySize)
                KeyStyle.ROUND -> RoundKey(Glyphs.forRoundKey(b.key), action, KeyText.description(b), mod, size = keySize)
                KeyStyle.LABELLED -> LabelledKey(KeyText.label(b), action, mod, glyph = Glyphs.forKey(b.key), description = KeyText.description(b))
            }
        }
        is Cell.SplitPower -> SplitPowerKey(
            rememberKeyAction(cell.on), rememberKeyAction(cell.off),
            width = m.splitPowerW.dp, height = keySize,
        )
        Cell.More -> RoundKey(
            R.drawable.ic_more, remember { UiAction { onOpenSheet(RemoteSheet.More) } }, stringResource(R.string.cd_more_keys),
            Modifier.testTag("key_more"), size = keySize, clickMode = true,
        )
        Cell.Keypad -> RoundKey(
            R.drawable.ic_keypad, remember { UiAction { onOpenSheet(RemoteSheet.Numbers) } }, stringResource(R.string.cd_keypad),
            Modifier.testTag("key_keypad"), size = keySize, clickMode = true,
        )
    }
}

/** A non-IR key action (opens a sheet): no haptic, fires on click. */
internal class UiAction(private val block: () -> Unit) : KeyAction {
    override fun onDown() = block()
}

@Composable
private fun AppsGrid(zone: Zone.Apps, onOpenSheet: (RemoteSheet) -> Unit) {
    // In three narrow columns the grid glyph would squeeze "More apps" (see AppLabelFitTest).
    val appsGlyph = if (zone.columns >= 3) null else R.drawable.ic_apps
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var start = 0
        val rows = zone.rowSizes.map { n -> zone.cells.subList(start, (start + n).coerceAtMost(zone.cells.size)).also { start += n } }
        rows.forEachIndexed { rowIndex, row ->
            val slots = zone.rowSizes[rowIndex].coerceAtLeast(row.size)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { cell ->
                    val mod = Modifier.weight(1f)
                    val b = cell.button
                    when {
                        cell.moreApps -> AppKey(
                            stringResource(R.string.more_apps_cell), null, remember { UiAction { onOpenSheet(RemoteSheet.MoreApps) } },
                            stringResource(R.string.more_apps_cell),
                            mod.testTag("key_more_apps"), height = zone.keyHeight.dp, clickMode = true, glyph = appsGlyph,
                        )
                        b != null && b.key == Keys.APPS -> AppKey(
                            cell.label, null, rememberKeyAction(b), KeyText.description(b), mod.testTag(keyTag(b)),
                            height = zone.keyHeight.dp, glyph = appsGlyph,
                        )
                        b != null -> AppKey(
                            cell.label, cell.swatch?.let { Glyphs.swatch(it) }, rememberKeyAction(b), KeyText.description(b),
                            mod.testTag(keyTag(b)), height = zone.keyHeight.dp,
                        )
                    }
                }
                repeat(slots - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun FeatureGrid(zone: Zone.FeatureGrid) {
    val c = Infra.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Metrics.GRID_GAP.dp)) {
        zone.cells.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Metrics.GRID_GAP.dp)) {
                row.forEach { b ->
                    LabelledKey(
                        KeyText.label(b), rememberKeyAction(b), Modifier.weight(1f).testTag(keyTag(b)),
                        glyph = Glyphs.forKey(b.key), glyphTint = c.ink2, height = Metrics.FEATURE_H.dp,
                        textStyle = InfraType.label, description = KeyText.description(b),
                    )
                }
            }
        }
    }
}

@Composable
private fun DPadView(zone: Zone.DPad) {
    val up = zone.up?.let { rememberKeyAction(it) }
    val down = zone.down?.let { rememberKeyAction(it) }
    val left = zone.left?.let { rememberKeyAction(it) }
    val right = zone.right?.let { rememberKeyAction(it) }
    val ok = zone.ok?.let { rememberKeyAction(it.command, Hold.Continuous) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        DPad(
            size = zone.size.dp,
            up = DPadKey(up, "Up", "key_UP"),
            down = DPadKey(down, "Down", "key_DOWN"),
            left = DPadKey(left, "Left", "key_LEFT"),
            right = DPadKey(right, "Right", "key_RIGHT"),
            ok = DPadKey(ok, "OK", "key_OK"),
        )
    }
}

@Composable
private fun RailView(zone: Zone.Rail, m: Metrics, onOpenSheet: (RemoteSheet) -> Unit) {
    @Composable
    fun side(s: RailSide) {
        Box(Modifier.width(m.rockerW.dp), contentAlignment = Alignment.Center) {
            when (s) {
                is RailSide.Rocker -> {
                    val isCh = s.up.key == Keys.CH_UP
                    Rocker(
                        upGlyph = if (isCh) R.drawable.ic_chevron_up else R.drawable.ic_plus,
                        downGlyph = if (isCh) R.drawable.ic_chevron_down else R.drawable.ic_minus,
                        label = s.label,
                        // Every rocker repeats when held, custom ± pairs too (DESIGN 3.7; review 3 R3-L4).
                        upAction = rememberKeyAction(s.up.command, Hold.Repeat),
                        downAction = rememberKeyAction(s.down.command, Hold.Repeat),
                        upDescription = KeyText.description(s.up),
                        downDescription = KeyText.description(s.down),
                        width = m.rockerW.dp, height = m.rockerH.dp,
                        upTag = keyTag(s.up), downTag = keyTag(s.down),
                    )
                }
                // A lone channel key reads as "Ch +" / "Ch −": its glyph alone looks like cast (D12).
                is RailSide.Single -> if (s.button.key == Keys.CH_UP || s.button.key == Keys.CH_DOWN) LabelledKey(
                    KeyText.label(s.button), rememberKeyAction(s.button), Modifier.testTag(keyTag(s.button)),
                    height = 48.dp, minWidth = m.rockerW.dp, horizontalPadding = 12.dp, description = KeyText.description(s.button),
                ) else RoundKey(
                    Glyphs.forRoundKey(s.button.key), rememberKeyAction(s.button), KeyText.description(s.button),
                    Modifier.testTag(keyTag(s.button)), size = m.key.dp,
                )
            }
        }
    }

    @Composable
    fun centre() {
        if (zone.centre.isEmpty()) return
        Column(verticalArrangement = Arrangement.spacedBy(m.railColGap.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            zone.centre.forEach { CellView(it, m, onOpenSheet) }
        }
    }

    Box(Modifier.fillMaxWidth().height(zone.height.dp)) {
        when (zone.mode) {
            RailMode.SPREAD -> {
                Box(Modifier.align(Alignment.CenterStart)) { zone.left?.let { side(it) } }
                Box(Modifier.align(Alignment.Center)) { centre() }
                Box(Modifier.align(Alignment.CenterEnd)) { zone.right?.let { side(it) } }
            }
            RailMode.GROUPED -> Row(
                Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                zone.left?.let { side(it) }
                centre()
                zone.right?.let { side(it) }
            }
        }
    }
}

/**
 * Media row as one 52dp segmented stadium (design QA D6): present transport keys in canonical order
 * (REW/PREV · PLAY · FF/NEXT), equal segments, 2dp background gaps like the split power key. A
 * partial set keeps the bar full width with fewer, wider segments.
 */
@Composable
private fun TransportBar(zone: Zone.MediaRow) {
    val buttons = listOfNotNull(zone.row.left, zone.row.centre, zone.row.right).mapNotNull { (it as? Cell.Key)?.button }
    Row(
        Modifier.fillMaxWidth().height(zone.height.dp).clip(CircleShape).testTag("transport_bar"),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        buttons.forEach { b -> TransportSegment(b, Modifier.weight(1f)) }
    }
}

@Composable
private fun TransportSegment(b: RemoteButton, modifier: Modifier) {
    val c = Infra.colors
    val press = rememberPressState()
    val color by animatePressColor(press.pressed, c.key, c.keyPressed)
    Box(
        modifier
            .fillMaxHeight()
            .drawBehind { drawRect(color) }
            .testTag(keyTag(b))
            .keyPress(rememberKeyAction(b), press, KeyText.description(b)),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(Glyphs.forRoundKey(b.key), c.ink, size = 24.dp)
    }
}

/** Up/Down without Left/Right (D7): a vertical rocker labelled Menu in the centre column; OK on the right. */
@Composable
private fun UpDownRocker(zone: Zone.UpDown, m: Metrics) {
    Box(Modifier.fillMaxWidth().height(zone.height.dp), contentAlignment = Alignment.Center) {
        Rocker(
            upGlyph = R.drawable.ic_chevron_up, downGlyph = R.drawable.ic_chevron_down, label = "Menu",
            upAction = rememberKeyAction(zone.up), downAction = rememberKeyAction(zone.down),
            upDescription = KeyText.description(zone.up), downDescription = KeyText.description(zone.down),
            width = m.rockerW.dp, height = m.rockerH.dp, upTag = keyTag(zone.up), downTag = keyTag(zone.down),
        )
        zone.ok?.let { ok ->
            Box(Modifier.align(Alignment.CenterEnd).width(m.rockerW.dp), contentAlignment = Alignment.Center) { OkKey(ok, m) }
        }
    }
}

/** Left and Right only (design QA N3): a 64dp horizontal rocker across the content width, chevrons, no label. */
@Composable
private fun LeftRightRocker(zone: Zone.LeftRight) {
    HorizontalRocker(
        minusAction = rememberKeyAction(zone.left), plusAction = rememberKeyAction(zone.right), label = "",
        minusDescription = KeyText.description(zone.left), plusDescription = KeyText.description(zone.right),
        modifier = Modifier.fillMaxWidth(), height = zone.height.dp,
        minusTag = keyTag(zone.left), plusTag = keyTag(zone.right),
        minusGlyph = R.drawable.ic_chevron_left, plusGlyph = R.drawable.ic_chevron_right,
    )
}

/** OK without a full pad (design QA N3): a round key reading "OK". Long press keeps sending. */
@Composable
private fun OkKey(b: RemoteButton, m: Metrics) {
    LabelledKey(
        "OK", rememberKeyAction(b.command, Hold.Continuous), Modifier.testTag(keyTag(b)),
        height = m.key.dp, minWidth = m.key.dp, horizontalPadding = 0.dp, description = KeyText.description(b),
    )
}

@Composable
private fun SimpleColumn(zone: Zone.Simple) {
    val c = Infra.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Metrics.SIMPLE_GAP.dp)) {
        zone.buttons.forEach { b ->
            val power = Keys.group(b.key) == Keys.Group.POWER
            LabelledKey(
                KeyText.label(b), rememberKeyAction(b), Modifier.width(220.dp).testTag(keyTag(b)),
                glyph = Glyphs.forKey(b.key), height = Metrics.SIMPLE_KEY_H.dp, textStyle = InfraType.label,
                description = KeyText.description(b),
                fill = if (power) c.signal else c.key, fillPressed = if (power) c.signalPressed else c.keyPressed,
                contentColor = if (power) c.onSignal else c.ink, glyphTint = if (power) c.onSignal else c.ink,
            )
        }
    }
}

/** Number-pad cells (4.8) for a plan's pad. */
@Composable
internal fun padKeys(pad: PadPlan): List<PadKey?> = pad.cells.map { b ->
    if (b == null) null else {
        val action = rememberKeyAction(b)
        when (b.key) {
            Keys.DIGIT_DASH -> PadKey("−/−−", action, "Dash", keyTag(b), digit = false)
            Keys.CH_PREV -> PadKey("Last", action, "Last channel", keyTag(b), digit = false, glyph = R.drawable.ic_channel_prev)
            Keys.ENTER -> PadKey("Enter", action, "Enter", keyTag(b), digit = false, glyph = R.drawable.ic_enter)
            else -> PadKey(KeyText.label(b), action, KeyText.description(b), keyTag(b), digit = true)
        }
    }
}
