package app.infra.remote.ui.remote

import androidx.compose.ui.Alignment
import app.infra.remote.ui.theme.Dp as D
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import app.infra.remote.ui.kit.SnackbarAtTop
import app.infra.remote.ui.kit.InputGateWhileAnimating
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.infra.core.AcRemote
import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.remote.LocalServices
import app.infra.remote.R
import app.infra.remote.data.SavedRemote
import app.infra.remote.ui.ac.AcRemoteBody
import app.infra.remote.ui.ac.AcSimpleBody
import app.infra.remote.ui.kit.ButtonStyle
import app.infra.remote.ui.kit.InfraButton
import app.infra.remote.ui.kit.LocalHaptics
import app.infra.remote.ui.kit.LocalSnackbar
import app.infra.remote.ui.kit.NamePillHeader
import app.infra.remote.ui.kit.TypeTile
import app.infra.remote.ui.kit.WordmarkHeader
import app.infra.remote.ui.nav.AddStart
import app.infra.remote.ui.nav.LocalNavigator
import app.infra.remote.ui.nav.RemoteSheet
import app.infra.remote.ui.nav.Screen
import app.infra.remote.ui.remote.layout.RemotePlan
import app.infra.remote.ui.remote.layout.Zone
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.Motion

/** Session state of the home surface (kept across navigation while the process lives). */
class HomeSession {
    /** More-sheet scroll position per remote id, for the session (DESIGN.md 6.5). */
    val moreScroll = HashMap<String, ScrollState>()
    var pendingSheet: RemoteSheet? = null

    /** Bumped to close any open sheet (a launcher shortcut opened another remote; QA p12). */
    var sheetResets by mutableIntStateOf(0)
        private set

    fun closeSheets() {
        sheetResets++
    }
}

/**
 * [Screen.Home]: the last-used remote, the empty state, or the No-IR screen (DESIGN.md 6.1). With no
 * blaster but saved remotes (after "Browse remotes anyway") the remotes show and keys REJECT.
 */
@Composable
fun HomeScreen(session: HomeSession) {
    val services = LocalServices.current
    val store = services.store
    val nav = LocalNavigator.current
    val remotes = store.remotes
    // After the first frame: renew saved air conditioners from the library once per install (off the main thread).
    LaunchedEffect(Unit) {
        withFrameNanos { }
        services.renewSnapshots()
    }
    when {
        remotes.isEmpty() && !services.transmitter.hasEmitter -> NoIrScreen(
            onSettings = { nav.push(Screen.Settings) },
            onBrowse = { nav.push(Screen.Add(AddStart.Type)) },
        )
        remotes.isEmpty() -> EmptyScreen(
            onSettings = { nav.push(Screen.Settings) },
            onTv = { nav.push(Screen.Add(AddStart.Brand(DeviceCategory.TV))) },
            onAc = { nav.push(Screen.Add(AddStart.Brand(DeviceCategory.AC))) },
            onOther = { nav.push(Screen.Add(AddStart.Type)) },
        )
        else -> RemoteScreen(store.lastUsedId ?: remotes.first().id, session)
    }
}

@Composable
private fun RemoteScreen(currentId: String, session: HomeSession) {
    val services = LocalServices.current
    val store = services.store
    val nav = LocalNavigator.current
    val haptics = LocalHaptics.current
    val snackbar = LocalSnackbar.current
    var sheet by remember { mutableStateOf(session.pendingSheet.also { session.pendingSheet = null }) }
    val plans = remember { mutableStateMapOf<String, RemotePlan>() }
    val current = store.get(currentId)
    val risePx = with(LocalDensity.current) { 12.dp.roundToPx() }
    val bodyPress = remember { arrayOf<() -> Unit>({}) } // set below, once the plan is known
    val resets = session.sheetResets
    var seenResets by remember { mutableIntStateOf(resets) }
    LaunchedEffect(resets) {
        if (resets != seenResets) {
            seenResets = resets
            sheet = null
        }
    }

    fun open(s: RemoteSheet) {
        services.send.releaseAll()
        if (s == RemoteSheet.Remotes) services.settings.remotesHintSeen = true
        sheet = s
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            NamePillHeader(
                current?.name.orEmpty(),
                onClick = { open(RemoteSheet.Remotes) },
                onSwipe = { dir ->
                    val list = store.remotes
                    val i = list.indexOfFirst { it.id == currentId }
                    val next = list.getOrNull(i + dir)
                    if (i >= 0 && next != null) {
                        services.send.releaseAll()
                        haptics.clockTick()
                        store.markUsed(next.id)
                    }
                },
            )
            AnimatedContent(
                targetState = currentId,
                transitionSpec = {
                    (fadeIn(tween(180, easing = Motion.emphasizedDecelerate)) +
                        slideInVertically(tween(180, easing = Motion.emphasizedDecelerate)) { risePx })
                        .togetherWith(fadeOut(tween(100)))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // Any press on the remote dismisses a snackbar that hides the header or the hint
                    // (design QA N10). Observed in the Initial pass, never consumed: the key still works.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                if (e.changes.any { it.changedToDownIgnoreConsumed() }) bodyPress[0]()
                            }
                        }
                    },
                label = "remoteSwitch",
            ) { id ->
                val remote = store.get(id)
                // snapshotEpoch: a snapshot renewed from the library (same ref) gives a new definition.
                val definition = remember(id, remote?.codesetRef, store.snapshotEpoch) { remote?.let { store.definition(id) } }
                if (definition != null) {
                    // After this remote's first frame is drawn: warm the encoder off the main thread.
                    LaunchedEffect(definition) {
                        withFrameNanos { }
                        services.prewarmSend(definition)
                    }
                }
                Box(Modifier.fillMaxSize().navigationBarsPadding()) {
                    when {
                        remote == null -> Unit
                        definition is AcRemote -> AcRemoteBody(remote, definition, Modifier.fillMaxSize())
                        definition is ButtonRemote && remote.category == DeviceCategory.AC ->
                            AcSimpleBody(remote, definition, Modifier.fillMaxSize())
                        definition is ButtonRemote -> ButtonRemoteBody(
                            definition, remote.category, onOpenSheet = ::open,
                            onPlan = { plans[id] = it },
                        )
                        else -> NeedsReaddBody(remote)
                    }
                    InputGateWhileAnimating(this@AnimatedContent) // the incoming remote arms once settled
                }
            }
        }

        // Snackbars on remote screens hang from the top, so they never cover the keys in use
        // (design QA D5). Under the header when the free space above the keys can hold one (52 + 2×8);
        // otherwise (dense layouts, AC bodies without a plan) over the header row itself.
        val plan = plans[currentId]
        val free = if (plan != null && !plan.scroll) plan.bodyHeight - plan.contentHeight else 0f
        val hintText = stringResource(R.string.remotes_hint)
        val hintShowing = snackbar.current?.message == hintText
        val overHeader = free < 68f
        SnackbarAtTop(if (overHeader) 2.dp else D.header + 8.dp)
        bodyPress[0] = { if (snackbar.current != null && (overHeader || hintShowing)) snackbar.dismiss() }

        // One-time hint until the Remotes sheet has been opened (D9). A caption in the free space above
        // the keys when 34dp are free (its 18sp line, scaled, plus 8dp either side: design QA N4);
        // otherwise said once as a 6s top snackbar the first time a remote opens. On those layouts the
        // snackbar sits over the header row, so it never covers Power; it passes touches through, so a
        // tap on it lands on the name pill and opens the switcher.
        val hintNeed = InfraType.caption.lineHeight.value * LocalDensity.current.fontScale + 16f
        val isAc = current?.category == DeviceCategory.AC
        val hintSeen = services.settings.remotesHintSeen
        LaunchedEffect(currentId, plan != null, hintSeen) {
            if (!hintSeen && current != null && (plan != null || isAc) && free < hintNeed) {
                snackbar.show(hintText, durationMs = 6000)
                services.settings.remotesHintSeen = true
            }
        }
        if (!hintSeen && free >= hintNeed && sheet == null) {
            BasicText(
                hintText,
                style = InfraType.caption.copy(color = Infra.colors.ink3),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = D.header + 8.dp, start = 22.dp, end = 20.dp)
                    .testTag("remotes_hint"),
            )
        }

        NumbersSheet(sheet == RemoteSheet.Numbers, plan?.pad, onDismiss = { sheet = null })
        val scroll = session.moreScroll.getOrPut(currentId) { ScrollState(0) }
        MoreKeysSheet(
            sheet == RemoteSheet.More || sheet == RemoteSheet.MoreApps, plan?.more, scroll,
            scrollToApps = sheet == RemoteSheet.MoreApps, onDismiss = { sheet = null },
        )
        RemotesSheet(
            visible = sheet == RemoteSheet.Remotes,
            remotes = store.remotes,
            currentId = currentId,
            onDismiss = { sheet = null },
            onSelect = { id ->
                sheet = null
                if (id != currentId) {
                    haptics.clockTick()
                    store.markUsed(id)
                }
            },
            onEdit = { sheet = null; nav.push(Screen.Manage) },
            onAdd = { sheet = null; nav.push(Screen.Add(AddStart.Type)) },
            onSettings = { sheet = null; nav.push(Screen.Settings) },
        )
    }
}

/** A saved remote whose snapshot can no longer be restored. */
@Composable
private fun NeedsReaddBody(remote: SavedRemote) {
    val nav = LocalNavigator.current
    val c = Infra.colors
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.Bottom) {
        BasicText(stringResource(R.string.readd_title), style = InfraType.display.copy(color = c.ink), modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(12.dp))
        BasicText(stringResource(R.string.readd_body), style = InfraType.bodyLg.copy(color = c.ink2))
        Spacer(Modifier.height(32.dp))
        InfraButton(
            stringResource(R.string.readd_action), { nav.push(Screen.Add(AddStart.Brand(remote.category))) },
            Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, tag = "readd",
        )
    }
}

/** 6.2 Empty state. */
@Composable
fun EmptyScreen(onSettings: () -> Unit, onTv: () -> Unit, onAc: () -> Unit, onOther: () -> Unit) {
    val c = Infra.colors
    SnackbarAtTop() // an Undo snackbar never covers the tiles (QA p9)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("screen_empty")) {
        WordmarkHeader(onSettings)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            BasicText(stringResource(R.string.empty_title), style = InfraType.display.copy(color = c.ink), modifier = Modifier.padding(start = 2.dp).widthIn(max = 330.dp).semantics { heading() })
            Spacer(Modifier.height(12.dp))
            BasicText(stringResource(R.string.empty_body), style = InfraType.bodyLg.copy(color = c.ink2), modifier = Modifier.padding(start = 2.dp).widthIn(max = 330.dp))
            Spacer(Modifier.height(32.dp))
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TypeTile(
                    R.drawable.ic_device_tv, stringResource(R.string.empty_tile_tv), onTv, Modifier.weight(1f).fillMaxHeight(),
                    caption = stringResource(R.string.empty_tile_tv_caption), height = 168.dp, tag = "empty_tv", wrap = true,
                )
                TypeTile(
                    R.drawable.ic_device_ac, stringResource(R.string.empty_tile_ac), onAc, Modifier.weight(1f).fillMaxHeight(),
                    caption = stringResource(R.string.empty_tile_ac_caption), height = 168.dp, tag = "empty_ac", wrap = true,
                )
            }
            Spacer(Modifier.height(8.dp))
            InfraButton(
                stringResource(R.string.empty_other), onOther, Modifier.fillMaxWidth(),
                style = ButtonStyle.Outline, glyph = R.drawable.ic_plus, tag = "empty_other",
            )
        }
    }
}

/** 6.16 No IR blaster. */
@Composable
fun NoIrScreen(onSettings: () -> Unit, onBrowse: () -> Unit) {
    val c = Infra.colors
    SnackbarAtTop()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("screen_noir")) {
        WordmarkHeader(onSettings)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            UnlitMark(Modifier.padding(start = 2.dp))
            Spacer(Modifier.height(24.dp))
            BasicText(stringResource(R.string.noir_title), style = InfraType.display.copy(color = c.ink), modifier = Modifier.widthIn(max = 340.dp).semantics { heading() })
            Spacer(Modifier.height(12.dp))
            BasicText(stringResource(R.string.noir_body), style = InfraType.bodyLg.copy(color = c.ink2), modifier = Modifier.widthIn(max = 340.dp))
            Spacer(Modifier.height(32.dp))
            InfraButton(stringResource(R.string.noir_browse), onBrowse, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, tag = "noir_browse")
        }
    }
}

/** The "sent dot" mark, unlit: stem ink-dim, dot led-off, 44dp wide (DESIGN.md 2). */
@Composable
private fun UnlitMark(modifier: Modifier = Modifier) {
    val c = Infra.colors
    // Geometry from design/icon/ic_launcher_foreground.xml (108 viewport), scaled to 44dp wide.
    val s = 44f / 34.17f
    val w = 44.dp
    val h = (49.1f * s).dp
    val px = with(LocalDensity.current) { 1.dp.toPx() }
    Canvas(modifier.size(w, h)) {
        val k = s * px
        drawRoundRect(
            c.inkDim, topLeft = Offset(0f, (48.7f - 29.45f) * k), size = Size(14.92f * k, 29.85f * k),
            cornerRadius = CornerRadius(7.46f * k, 7.46f * k),
        )
        drawCircle(c.ledOff, radius = 6.28f * k, center = Offset((65.75f - 37.86f) * k, (35.73f - 29.45f) * k))
    }
}
