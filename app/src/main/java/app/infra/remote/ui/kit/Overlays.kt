package app.infra.remote.ui.kit

import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.text.style.TextOverflow
import app.infra.remote.ui.theme.lineBox
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.infra.remote.R
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.Motion
import app.infra.remote.ui.theme.Dp as D
import app.infra.remote.ui.theme.Shapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * 4.17 Bottom sheet: surface fill, 28dp top corners, scrim, grab handle, 52dp header (title in
 * heading type + close button or [headerAction]). Height = content (max 90% of the screen), or a
 * fixed sheet that starts [topOffset] below the top of the screen (More keys: 64dp). Bottom padding =
 * navigation inset + 8. Dismiss: close button, drag down (25% or fling), back, tap on the scrim.
 *
 * Place it last inside a full-screen Box of your screen; it draws over everything (edge-to-edge).
 * [content] is responsible for its own scrolling (use verticalScroll/LazyColumn; nested scrolling at
 * the top drags the sheet).
 */
@Composable
fun InfraSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    topOffset: Dp? = null,
    headerAction: (@Composable () -> Unit)? = null,
    tag: String = "sheet",
    content: @Composable ColumnScope.() -> Unit,
) {
    var mounted by remember { mutableStateOf(visible) }
    val progress = remember { Animatable(if (visible) 1f else 0f) } // 1 = shown
    var heightPx by remember { mutableFloatStateOf(0f) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            drag.snapTo(0f)
            progress.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 600f))
        } else if (mounted) {
            // Fold any drag offset into the progress so the close animation starts where the sheet is.
            if (heightPx > 0f && drag.value > 0f) {
                progress.snapTo((progress.value - drag.value / heightPx).coerceIn(0f, 1f))
                drag.snapTo(0f)
            }
            progress.animateTo(0f, tween(200, easing = Motion.fastOutLinearIn))
            mounted = false
        }
    }
    if (!mounted) return

    BackHandler(enabled = visible) { onDismiss() }

    fun settle(velocity: Float) {
        scope.launch {
            if (heightPx > 0f && (drag.value > heightPx * 0.25f || velocity > 1800f)) onDismiss()
            else drag.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 600f))
        }
    }

    val nested = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0 && drag.value > 0f) {
                    val consumed = max(available.y, -drag.value)
                    scope.launch { drag.snapTo(drag.value + consumed) }
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0 && source == NestedScrollSource.UserInput) {
                    scope.launch { drag.snapTo(drag.value + available.y) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drag.value > 0f) {
                    settle(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }
    val dragState = rememberDraggableState { delta -> scope.launch { drag.snapTo(max(0f, drag.value + delta)) } }
    val c = Infra.colors
    val scrimLabel = stringResource(R.string.cd_scrim_sheet)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxH = maxHeight
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                .background(c.scrim)
                // Enabled while the sheet animates out too: a tap there (the second tap of a double tap
                // on a sheet button) is swallowed instead of reaching a key underneath (R3-A3).
                .clickable(remember { MutableInteractionSource() }, indication = null) { if (visible) onDismiss() }
                .semantics { contentDescription = scrimLabel }, // a labelled "Close sheet" node (QA p11)
        )
        Column(
            modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .then(if (topOffset != null) Modifier.height(maxH - topOffset) else Modifier.heightIn(max = maxH * 0.9f))
                .onSizeChanged { heightPx = it.height.toFloat() }
                .graphicsLayer { translationY = (1f - progress.value) * heightPx + drag.value }
                .background(c.surface, Shapes.sheet)
                .testTag(tag)
                .semantics { if (title != null) paneTitle = title }
                .clickable(remember { MutableInteractionSource() }, indication = null) {} // swallow taps
                .nestedScroll(nested),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .draggable(dragState, Orientation.Vertical, onDragStopped = { v -> settle(v) }),
            ) {
                Box(
                    Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .align(Alignment.CenterHorizontally)
                        .size(36.dp, 4.dp)
                        .alpha(0.5f)
                        .background(c.ink3, RoundedCornerShape(2.dp)),
                )
                if (title != null) {
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).padding(start = 20.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            title, style = InfraType.heading.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).lineBox(InfraType.heading.lineHeight),
                        )
                        if (headerAction != null) headerAction()
                        else IconButton(R.drawable.ic_close, stringResource(R.string.cd_close), onDismiss, tag = "${tag}_close")
                    }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = topOffset != null)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 8.dp),
                content = content,
            )
        }
        // While the sheet slides in or out, no touch reaches it or what is under it: the second tap
        // of a double tap on the key that opened it must not land on a digit of the Numbers sheet,
        // nor on a remote key once it closes (review 3, R3-A3).
        val settling by remember { derivedStateOf { progress.isRunning || progress.value < 1f } }
        if (settling || !visible) InputGate()
    }
}

/** A text action for a sheet header ("Edit"): label type, ink, 14dp padding, 48dp target. */
@Composable
fun SheetTextAction(text: String, onClick: () -> Unit, tag: String? = null) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        Modifier
            .height(48.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clickable(source, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.height(40.dp).background(if (pressed) c.key else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(20.dp))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(text, style = InfraType.label.copy(color = c.ink))
        }
    }
}

/**
 * 4.18 Dialog: centred, 24dp side margins, surface, radius 28, padding 24. Title heading, body ink-2,
 * actions right-aligned (dismissive ghost left, preferred secondary right). Fade + scale from 0.96.
 */
@Composable
fun InfraDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    body: String,
    dismissLabel: String,
    onDismissAction: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    tag: String = "dialog",
) {
    val c = Infra.colors
    val scrimLabel = stringResource(R.string.cd_scrim_dialog)
    BackHandler(enabled = visible) { onDismiss() }
    AnimatedVisibility(visible, enter = fadeIn(tween(180)), exit = fadeOut(tween(150))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(c.scrim)
                .clickable(remember { MutableInteractionSource() }, indication = null) { onDismiss() }
                .semantics { contentDescription = scrimLabel },
        )
    }
    AnimatedVisibility(
        visible,
        enter = fadeIn(tween(180, easing = Motion.emphasizedDecelerate)) + scaleIn(tween(180, easing = Motion.emphasizedDecelerate), initialScale = 0.96f),
        exit = fadeOut(tween(120)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth()
                    .background(c.surface, Shapes.dialog)
                    .testTag(tag)
                    .semantics { paneTitle = title }
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .padding(24.dp),
            ) {
                BasicText(title, style = InfraType.heading.copy(color = c.ink))
                Spacer(Modifier.height(12.dp))
                BasicText(body, style = InfraType.body.copy(color = c.ink2))
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    InfraButton(dismissLabel, onDismissAction, style = ButtonStyle.Ghost, height = 48.dp, tag = "${tag}_dismiss")
                    Spacer(Modifier.width(8.dp))
                    InfraButton(confirmLabel, onConfirm, style = ButtonStyle.Secondary, height = 48.dp, tag = "${tag}_confirm")
                }
            }
            InputGateWhileAnimating(this@AnimatedVisibility) // no tap on the buttons until it has settled
        }
    }
}

@Immutable
data class SnackbarData(
    val id: Long,
    val message: String,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
    val durationMs: Long,
)

/**
 * Snackbar queue of one (a new message replaces the current one). Screens call
 * `LocalSnackbar.current.show(...)`. [bottomOffset] = distance above the navigation inset (default
 * 16dp); a screen whose bottom-most control is taller sets it so the snackbar sits 12dp above it.
 */
@Stable
class SnackbarState {
    var current by mutableStateOf<SnackbarData?>(null)
        private set
    var bottomOffset by mutableStateOf(16.dp)

    /**
     * Top placements requested by screens in composition ([SnackbarAtTop]), oldest first. A list
     * keyed by caller, not one value: during a screen transition the entering screen composes before
     * the leaving one disposes, and the newest request must win whatever order they leave in.
     */
    private val tops = mutableStateListOf<Pair<Any, Dp>>()

    /**
     * Older single-value form of the top placement (set in a DisposableEffect, restored on dispose).
     * Prefer [SnackbarAtTop]: it is safe when screens overlap during a transition. Reads return only
     * what was set here, so a save-and-restore pair always restores null.
     */
    var topOffset by mutableStateOf<Dp?>(null)

    /**
     * Where the snackbar hangs from the top, or null for the bottom placement: this far below the
     * status bar (remote screens put it under the header so it never covers keys; design QA D5).
     */
    val effectiveTop: Dp? get() = topOffset ?: tops.lastOrNull()?.second

    /** Adds [owner]'s top placement, or updates it in place (its rank stays). */
    fun putTop(owner: Any, offset: Dp) {
        val i = tops.indexOfFirst { it.first === owner }
        if (i < 0) tops.add(owner to offset) else if (tops[i].second != offset) tops[i] = owner to offset
    }

    fun removeTop(owner: Any) {
        tops.removeAll { it.first === owner }
    }

    private var counter = 0L

    /** Undo snackbars last 6s, others 4s. Never use for success confirmations. */
    fun show(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long = if (actionLabel != null) 6000 else 4000,
    ) {
        current = SnackbarData(++counter, message, actionLabel, onAction, durationMs)
    }

    fun dismiss() {
        current = null
    }
}

val LocalSnackbar = staticCompositionLocalOf<SnackbarState> { error("SnackbarState not provided") }

/**
 * Swallows every pointer that lands on it, in the Initial pass, so nothing beneath sees it. A pointer
 * that went down on the gate stays routed to it for its whole gesture, even after the gate is gone,
 * so it can never start a key later.
 */
@Composable
fun InputGate(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        },
    )
}

/**
 * Place last inside the content of an AnimatedContent / AnimatedVisibility: blocks touches while
 * that content is entering or leaving, until it has settled (review 3, R3-A3: keys send on DOWN, so
 * the incoming screen must not take the second tap of a double tap).
 */
@Composable
fun InputGateWhileAnimating(scope: AnimatedVisibilityScope) {
    val t = scope.transition
    if (t.currentState != EnterExitState.Visible || t.targetState != EnterExitState.Visible) InputGate()
}

/**
 * While this is in composition, snackbars hang [offset] below the status bar instead of sitting at
 * the bottom. Use it on screens whose bottom holds the controls the user is answering with (the Test
 * step's answer buttons, the empty state's tiles; QA m11, p9). Default: just under a 56dp header.
 * The previous placement comes back when the screen leaves.
 */
@Composable
fun SnackbarAtTop(offset: Dp = D.header + 8.dp) {
    val state = LocalSnackbar.current
    val owner = remember { Any() }
    SideEffect { state.putTop(owner, offset) }
    DisposableEffect(state, owner) { onDispose { state.removeTop(owner) } }
}

/** 4.19 Snackbar host: inverted (ink fill, bg text), radius 16, min 52 tall, 12dp side margins. */
@Composable
fun SnackbarHost(state: SnackbarState, modifier: Modifier = Modifier) {
    val c = Infra.colors
    val data = state.current
    var shown by remember { mutableStateOf<SnackbarData?>(null) }
    val risePx = with(LocalDensity.current) { 16.dp.roundToPx() }
    LaunchedEffect(data) {
        if (data != null) {
            shown = data
            delay(data.durationMs)
            if (state.current?.id == data.id) state.dismiss()
        }
    }
    val top = state.effectiveTop
    Box(modifier.fillMaxSize(), contentAlignment = if (top != null) Alignment.TopCenter else Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = data != null,
            enter = fadeIn(tween(200)) +
                slideInVertically(tween(200, easing = Motion.emphasizedDecelerate)) { if (top != null) -risePx else risePx },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { if (top != null) -it / 4 else it / 4 },
            modifier = if (top != null) {
                Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = top, start = 12.dp, end = 12.dp)
            } else {
                Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = state.bottomOffset, start = 12.dp, end = 12.dp)
            },
        ) {
            val d = data ?: shown
            if (d != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .background(c.ink, Shapes.snackbar)
                        .testTag("snackbar")
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(d.message, style = InfraType.body.copy(color = c.bg), maxLines = 2, modifier = Modifier.weight(1f))
                    if (d.actionLabel != null) {
                        Box(
                            Modifier
                                .height(40.dp)
                                .testTag("snackbar_action")
                                .clickable(remember { MutableInteractionSource() }, indication = null) {
                                    d.onAction?.invoke(); state.dismiss()
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(d.actionLabel, style = InfraType.label.copy(color = c.bg))
                        }
                    }
                }
            }
        }
    }
}
