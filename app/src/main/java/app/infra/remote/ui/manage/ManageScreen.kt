package app.infra.remote.ui.manage

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.infra.core.DeviceCategory
import app.infra.remote.BuildConfig
import app.infra.remote.LocalServices
import app.infra.remote.R
import app.infra.remote.data.SavedRemote
import app.infra.remote.ui.kit.ButtonStyle
import app.infra.remote.ui.kit.FlowAppBar
import app.infra.remote.ui.kit.Glyph
import app.infra.remote.ui.kit.Haptics
import app.infra.remote.ui.kit.Hairline
import app.infra.remote.ui.kit.InfraButton
import app.infra.remote.ui.kit.LeadingCircle
import app.infra.remote.ui.kit.LocalHaptics
import app.infra.remote.ui.kit.LocalSnackbar
import app.infra.remote.ui.kit.PageTitle
import app.infra.remote.ui.remote.Glyphs
import app.infra.remote.ui.remote.TypeNames
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.LocalReduceMotion
import kotlinx.coroutines.launch

/** "{Brand} · {Type}" (manage rows, edit sheet). AC reads "Air conditioner": "AC" is a name suffix. */
@Composable
@ReadOnlyComposable
internal fun remoteSubtitle(r: SavedRemote): String {
    val type = stringResource(if (r.category == DeviceCategory.AC) TypeNames.long(r.category) else TypeNames.short(r.category))
    return if (r.brandName.isBlank()) type else stringResource(R.string.manage_subtitle, r.brandName, type)
}

/**
 * Drag-to-reorder over a LazyColumn: the dragged row follows the finger (translation), swaps with the
 * row under its centre (haptic tick per swap), neighbours slide via animateItem (200ms). The new order
 * is handed to [onDrop] when the finger lifts.
 */
@Stable
/**
 * The order to show and save after a drag: [dragged] (the drag's order) restricted to remotes that still
 * exist, with any remote it does not know (an Undo that arrived during the drag) put back at its
 * position in [current] instead of at the end.
 */
internal fun mergeOrder(dragged: List<String>, current: List<String>): List<String> {
    val exists = current.toHashSet()
    val out = dragged.filterTo(ArrayList(current.size)) { it in exists }
    val known = out.toHashSet()
    current.forEachIndexed { i, id -> if (id !in known) out.add(minOf(i, out.size), id) }
    return out
}

private class ReorderState(
    private val list: LazyListState,
    private val haptics: Haptics,
    private val onDrop: (List<String>) -> Unit,
) {
    var order by mutableStateOf<List<String>>(emptyList())
    var dragging by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set

    fun start(key: String, ids: List<String>) {
        if (dragging != null) return
        order = ids
        dragging = key
        offset = 0f
        haptics.dragStart()
    }

    fun drag(dy: Float) {
        val key = dragging ?: return
        offset += dy
        val items = list.layoutInfo.visibleItemsInfo
        val me = items.firstOrNull { it.key == key } ?: return
        val center = me.offset + offset + me.size / 2f
        val target = items.firstOrNull {
            it.key != key && it.key is String && (it.key as String) in order &&
                center > it.offset && center < it.offset + it.size
        } ?: return
        val from = order.indexOf(key)
        val to = order.indexOf(target.key as String)
        if (from < 0 || to < 0) return
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        // The dragged row now sits where the target was: keep it under the finger.
        val newOffset = if (to > from) target.offset + target.size - me.size else target.offset
        offset -= (newOffset - me.offset)
        haptics.segmentTick()
    }

    fun end() {
        if (dragging == null) return
        dragging = null
        offset = 0f
        haptics.dragEnd()
        onDrop(order)
    }

    /** Harness: show a row lifted without a finger. */
    fun lift(key: String, ids: List<String>) {
        order = ids
        dragging = key
    }
}

/**
 * Manage remotes (DESIGN.md 6.14): rows with device circle, name, "{Brand} · {Type}", drag handle;
 * long-press (or the handle) lifts a row to reorder; tap opens the Edit sheet (rename, Test buttons
 * again, delete); delete shows an Undo snackbar (also over the empty state after the last remote).
 */
@Composable
fun ManageScreen(onBack: () -> Unit, onAddDevice: () -> Unit, onRetest: (remoteId: String) -> Unit) {
    val services = LocalServices.current
    val store = services.store
    val haptics = LocalHaptics.current
    val snackbar = LocalSnackbar.current
    val resources = LocalResources.current // lint: no resource reads through LocalContext
    val preset = remember { if (BuildConfig.HARNESS) ManageHarness.consume() else null }
    val listState = rememberLazyListState()
    val reorder = remember { ReorderState(listState, haptics) { ids -> store.reorder(mergeOrder(ids, store.remotes.map { it.id })) } }
    var editing by rememberSaveable { mutableStateOf(preset?.edit) }
    var sheetVisible by remember { mutableStateOf(preset?.edit != null) }

    // Snackbars sit 12dp above the "Add device" button (16 bottom + 56 tall + 12).
    DisposableEffect(snackbar) {
        val previous = snackbar.bottomOffset
        snackbar.bottomOffset = 84.dp
        onDispose { snackbar.bottomOffset = previous }
    }

    val remotes = store.remotes
    val byId = remotes.associateBy { it.id }
    val rows = if (reorder.dragging != null) {
        mergeOrder(reorder.order, remotes.map { it.id }).mapNotNull { byId[it] }
    } else {
        remotes
    }

    fun delete(id: String) {
        val name = store.get(id)?.name ?: return
        sheetVisible = false
        val deleted = store.delete(id) ?: return
        val message = resources.getString(R.string.snack_deleted, name)
        snackbar.show(message, resources.getString(R.string.snack_undo), { store.undoDelete(deleted) })
        if (store.remotes.isEmpty()) onBack() // the empty state appears under the Undo snackbar
    }

    LaunchedEffect(preset) {
        preset?.lift?.let { reorder.lift(it, store.remotes.map { r -> r.id }) }
        preset?.deleteFirst?.let { delete(it) }
    }

    BackHandler(enabled = !sheetVisible) { onBack() }

    Box(Modifier.fillMaxSize().testTag("screen_manage")) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            FlowAppBar(onNav = onBack)
            PageTitle(stringResource(R.string.manage_title))
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
                items(rows.size, key = { rows[it].id }) { i ->
                    val r = rows[i]
                    val lifted = reorder.dragging == r.id
                    val neighbourLifted = i > 0 && reorder.dragging == rows[i - 1].id
                    RemoteRow(
                        remote = r,
                        lifted = lifted,
                        divider = i > 0 && !lifted && !neighbourLifted,
                        canMoveUp = i > 0,
                        canMoveDown = i < rows.lastIndex,
                        modifier = Modifier
                            .zIndex(if (lifted) 1f else 0f)
                            .graphicsLayer { translationY = if (lifted) reorder.offset else 0f }
                            .animateItem(
                                fadeInSpec = tween(200),
                                placementSpec = if (lifted) null else tween(200),
                                fadeOutSpec = tween(200),
                            ),
                        onClick = {
                            editing = r.id
                            sheetVisible = true
                        },
                        onLift = { reorder.start(r.id, rows.map { it.id }) },
                        onDrag = { reorder.drag(it) },
                        onDrop = { reorder.end() },
                        onMove = { delta ->
                            val ids = rows.map { it.id }.toMutableList()
                            val to = (i + delta).coerceIn(0, ids.lastIndex)
                            ids.add(to, ids.removeAt(i))
                            haptics.segmentTick()
                            store.reorder(ids)
                        },
                    )
                }
                if (rows.isNotEmpty()) {
                    item(key = "hint") {
                        BasicText(
                            stringResource(R.string.manage_hint),
                            style = InfraType.caption.copy(color = Infra.colors.ink3),
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp).animateItem(),
                        )
                    }
                }
            }
            InfraButton(
                stringResource(R.string.manage_add),
                onClick = onAddDevice,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                style = ButtonStyle.Secondary,
                glyph = R.drawable.ic_plus,
                tag = "manage_add",
            )
        }
        EditRemoteSheet(
            remote = editing?.let { store.get(it) },
            visible = sheetVisible,
            autoFocus = preset?.focus ?: true,
            onDismiss = { sheetVisible = false },
            onSave = { id, name ->
                if (name != store.get(id)?.name) store.rename(id, store.uniqueName(name, exceptId = id))
                sheetVisible = false
            },
            onRetest = { id ->
                sheetVisible = false
                onRetest(id)
            },
            onDelete = { id -> delete(id) },
        )
    }
}

/**
 * One 72dp remote row. Lifted: key-filled 20dp-radius container inset 8dp, scale 1.02, leading circle
 * key-pressed, handle ink. Long-press anywhere lifts it; the handle drags at once. TalkBack gets
 * "Move up/down" actions instead of dragging.
 */
@Composable
private fun RemoteRow(
    remote: SavedRemote,
    lifted: Boolean,
    divider: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLift: () -> Unit,
    onDrag: (Float) -> Unit,
    onDrop: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val c = Infra.colors
    val reduce = LocalReduceMotion.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (lifted && !reduce) 1.02f else 1f, tween(150), label = "lift")
    val subtitle = remoteSubtitle(remote)
    // Pointer blocks outlive recompositions: always call the latest callbacks.
    val lift by rememberUpdatedState(onLift)
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    val click by rememberUpdatedState(onClick)
    // A long press that lifted the row must not also open the Edit sheet when the finger comes up without
    // moving (the click and the drop arrive on the same release, in either order).
    val gesture = remember { LiftGuard() }
    Column(modifier.fillMaxWidth()) {
        if (divider) Hairline(start = 76.dp) else Box(Modifier.fillMaxWidth().padding(top = 1.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .drawBehind {
                    val inset = 8.dp.toPx()
                    when {
                        lifted -> drawRoundRect(
                            c.key, topLeft = Offset(inset, 0f), size = Size(size.width - 2 * inset, size.height),
                            cornerRadius = CornerRadius(20.dp.toPx()),
                        )
                        pressed -> drawRect(c.key)
                    }
                }
                .testTag("manage_row_${remote.id}")
                .semantics {
                    customActions = buildList {
                        if (canMoveUp) add(CustomAccessibilityAction("Move up") { onMove(-1); true })
                        if (canMoveDown) add(CustomAccessibilityAction("Move down") { onMove(1); true })
                    }
                }
                .pointerInput(remote.id) {
                    // A long press that starts on the handle belongs to the handle's own gesture: the row
                    // neither lifts nor ends the handle's drag (QA m6, hold on the handle then drag).
                    val handleZone = (48.dp + 8.dp).toPx()
                    var mine = false
                    detectDragGesturesAfterLongPress(
                        onDragStart = { at ->
                            mine = at.x < size.width - handleZone
                            if (mine) {
                                gesture.lifted()
                                lift()
                            }
                        },
                        onDrag = { change, amount ->
                            if (mine) {
                                change.consume()
                                drag(amount.y)
                            }
                        },
                        onDragEnd = { if (mine) { mine = false; gesture.dropped(); drop() } },
                        onDragCancel = { if (mine) { mine = false; gesture.dropped(); drop() } },
                    )
                }
                .clickable(source, indication = null, role = Role.Button) { if (gesture.allowsClick()) click() }
                .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LeadingCircle(Glyphs.device(remote.category), fill = if (lifted) c.keyPressed else c.key)
            Column(Modifier.weight(1f)) {
                BasicText(remote.name, style = InfraType.rowTitle.copy(color = c.ink))
                BasicText(subtitle, style = InfraType.caption.copy(color = c.ink2))
            }
            Box(
                Modifier
                    .size(48.dp)
                    .testTag("manage_handle_${remote.id}")
                    .semantics { contentDescription = "Reorder ${remote.name}" }
                    .pointerInput(remote.id) {
                        // The handle owns its gesture from the first touch (so the row's long-press lift does
                        // not start and then cancel it): it lifts as soon as the finger moves past the touch
                        // slop, whether at once or after holding (QA m6), and drags until the finger lifts.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            var lifted = false
                            var pending = Offset.Zero
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val delta = change.positionChange()
                                change.consume()
                                if (!lifted) {
                                    pending += delta
                                    if (pending.getDistance() > viewConfiguration.touchSlop) {
                                        lifted = true
                                        lift()
                                        drag(pending.y)
                                    }
                                } else if (delta.y != 0f) {
                                    drag(delta.y)
                                }
                            }
                            if (lifted) drop()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Glyph(R.drawable.ic_drag_handle, if (lifted) c.ink else c.ink3)
            }
        }
    }
}

/** Swallows the click that ends a long-press lift (see [RemoteRow]). */
private class LiftGuard {
    private var lifted = false
    private var droppedAt = Long.MIN_VALUE / 2

    fun lifted() { lifted = true }

    fun dropped() {
        lifted = false
        droppedAt = SystemClock.uptimeMillis()
    }

    fun allowsClick(): Boolean {
        val blocked = lifted || SystemClock.uptimeMillis() - droppedAt < 300
        lifted = false
        return !blocked
    }
}

