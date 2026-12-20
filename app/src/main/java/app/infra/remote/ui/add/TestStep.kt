package app.infra.remote.ui.add

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.infra.remote.ui.kit.InputGateWhileAnimating
import app.infra.remote.ui.kit.LocalScrollSafeKeys
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import app.infra.remote.ui.kit.SnackbarAtTop
import app.infra.remote.ir.SendEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.CodesetInfo
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.Keys
import app.infra.core.RemoteButton
import app.infra.core.RemoteDefinition
import app.infra.remote.LocalServices
import app.infra.remote.BuildConfig
import app.infra.remote.R
import app.infra.remote.Services
import app.infra.remote.data.TempUnit
import app.infra.remote.ui.ac.AcCodec
import app.infra.remote.ui.ac.AcUnits
import app.infra.remote.ui.kit.ButtonStyle
import app.infra.remote.ui.kit.FlowAppBar
import app.infra.remote.ui.kit.Haptics
import app.infra.remote.ui.kit.Hold
import app.infra.remote.ui.kit.InfraButton
import app.infra.remote.ui.kit.InfraDialog
import app.infra.remote.ui.kit.KeyAction
import app.infra.remote.ui.kit.KeyActions
import app.infra.remote.ui.kit.LabelledKey
import app.infra.remote.ui.kit.LocalHaptics
import app.infra.remote.ui.kit.LocalKeyActions
import app.infra.remote.ui.kit.PowerKey
import app.infra.remote.ui.kit.RoundKey
import app.infra.remote.ui.remote.Glyphs
import app.infra.remote.ui.remote.TypeNames
import app.infra.remote.ui.remote.layout.KeyText
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.LocalReduceMotion
import app.infra.remote.ui.theme.Motion
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Drives one pairing test: loads the brand's candidates and their probes off the main thread (the
 * first one alone, then a few at a time), owns the [PairingSession] and exposes its view as Compose
 * state. Retest ([retestId]): candidates start after the saved remote's code set, wrap around and
 * exclude it, and the session starts from the saved remote's signals (its hint).
 *
 * Every answer the user gives is reported to [onJournal] ("press", "no", "yes", "cpress", "notall",
 * "all", "restart", "reopen"); a controller created with that list as [script] replays it, so a
 * recreated flow resumes where it was. Answer taps within 450 ms of a view change are ignored
 * ([AnswerGate]); replays are not.
 */
@Stable
internal class PairingController(
    val category: DeviceCategory,
    val brandId: String,
    val brandName: String,
    private val services: Services,
    private val retestId: String?,
    script: List<String> = emptyList(),
    private val onJournal: (String) -> Unit = {},
) {
    var candidates: List<CodesetInfo> by mutableStateOf(emptyList())
        private set
    private var session: PairingSession? = null
    private var tick by mutableIntStateOf(0)
    private val pendingScript = ArrayDeque(script)
    private var cachedIndex = -1
    private var cachedDefinition: RemoteDefinition? = null
    private val gate = AnswerGate({ SystemClock.uptimeMillis() })

    /** The last AC state a stateful candidate was sent ("left in"), with its candidate index. */
    private var acLeft: Pair<Int, AcState>? = null

    val view: PairingView
        get() {
            tick
            return session?.view ?: PairingView.Loading
        }

    val triedCount: Int
        get() {
            tick
            return session?.triedCount ?: 0
        }

    /** "No" answers so far (the long-run hint shows after [AddTexts.LONG_HINT_AFTER]). */
    val noAnswers: Int
        get() {
            tick
            return session?.noAnswers ?: 0
        }

    /** Distinct test signals ("of {n}"). */
    var total: Int by mutableIntStateOf(0)
        private set

    fun info(index: Int): CodesetInfo? = candidates.getOrNull(index)

    /** Loads candidates and probes; run it in a LaunchedEffect keyed on this controller. */
    suspend fun run() = load()

    fun pressed() = act("press") { it.pressed() }
    fun confirmPressed() = act("cpress") { it.confirmPressed() }
    fun no() = answer("no") { it.answerNo() }
    fun yes() = answer("yes") { it.answerYes() }
    fun notAll() = answer("notall") { it.answerNotAll() }
    fun allWorked() = answer("all") { it.answerAllWorked() }
    fun powerFails() = answer("powerfails") { it.answerPowerFails() }
    fun restart() = act("restart") { it.restart() }

    private var lastPressAt = 0L

    /** The test key was pressed and its send accepted (Ready → Asked). */
    fun testPressed() {
        lastPressAt = SystemClock.uptimeMillis()
        pressed()
    }

    /**
     * The emitter refused a send just now (carrier, encoding, HAL): the candidate stays skippable but can
     * not be confirmed (review R3-A1b). Events long after the last press are not this candidate's.
     */
    fun sendFailed() {
        if (SystemClock.uptimeMillis() - lastPressAt < 2_000) act("sendfail") { it.sendFailed() }
    }

    /** A confirm key of the current candidate was pressed and sent. */
    fun confirmKeyPressed() {
        lastPressAt = SystemClock.uptimeMillis()
        confirmPressed()
    }
    fun reopen() = act("reopen") { it.reopen() }

    /** A stateful AC candidate [index] was just sent [state] (test key, temperature, turn off). */
    fun acSent(index: Int, state: AcState?) {
        if (state == null) return
        acLeft = index to state
        // Journaled, so a restored flow still opens the saved remote in this state (review R3-A6).
        acEntry(index, state)?.let(onJournal)
    }

    /**
     * The state the unit was left in by the test of code set [ref] (to open the saved remote in it):
     * the last state sent to that candidate; null when nothing was sent to it (or a button remote).
     */
    fun acStateFor(ref: String): AcState? {
        val index = candidates.indexOfFirst { it.ref == ref }
        if (index < 0) return null
        // Only what was actually sent: an untested candidate (no emitter) opens in its defaults.
        return acLeft?.takeIf { it.first == index }?.second
    }

    private inline fun answer(name: String, f: (PairingSession) -> Unit) {
        if (!gate.open()) return // the second tap of a double tap: the question it answers was not seen
        act(name, f)
    }

    private inline fun act(name: String, f: (PairingSession) -> Unit) {
        val s = session ?: return
        val before = s.version
        f(s)
        if (s.version != before) {
            onJournal(name)
            changed()
        }
    }

    private fun changed() {
        val v = session?.view
        (v as? PairingView.Power)?.let { if (it.loaded) total = it.total }
        if (v != null) gate.observe(AnswerGate.keyOf(v))
        tick++
    }

    /** The loaded definition of candidate [index] (the stateful AC confirm needs the full remote). */
    suspend fun definition(index: Int): RemoteDefinition? {
        if (index == cachedIndex) cachedDefinition?.let { return it }
        val ref = candidates.getOrNull(index)?.ref ?: return null
        val lib = services.library()
        val d = withContext(Dispatchers.IO) { runCatching { lib.load(category, ref) }.getOrNull() } ?: return null
        cachedIndex = index
        cachedDefinition = d
        return d
    }

    private suspend fun load() {
        val lib = services.library()
        val list = withContext(Dispatchers.IO) {
            runCatching { lib.codesets(category, brandId) }.getOrDefault(emptyList())
        }
        var ordered = list
        var hint: PairingSession.Hint? = null
        // "Same signal" = same rendered infrared signal within tolerance (SignalMatch), one id space per brand.
        val ids = RenderedSignalIds(services.encoder)
        val remote = retestId?.let { services.store.get(it) }
        if (remote != null && remote.brandId == brandId && remote.category == category) {
            val at = list.indexOfFirst { it.ref == remote.codesetRef }
            if (at >= 0) ordered = list.subList(at + 1, list.size) + list.subList(0, at)
            // The saved code set, read on IO from the library (a ref names the same content in every
            // library build); the store, main-thread only, is read here on main as the fallback when the
            // pack no longer has that ref (review R3-A4: its caches are never touched off main).
            val ref = remote.codesetRef
            val saved = withContext(Dispatchers.IO) { runCatching { lib.load(category, ref) }.getOrNull() }
                ?: services.store.definition(remote.id)
            val probe = saved?.let { d -> withContext(Dispatchers.Default) { runCatching { Probes.of(d, category, ::labelOf, ids) }.getOrNull() } }
            if (probe != null) hint = PairingSession.Hint(probe.signal, if (probe.hasConfirm) probe.confirmPairs else null)
        }
        val s = PairingSession(ordered.size, hint)
        candidates = ordered
        total = ordered.size
        session = s
        changed()
        runScript()
        val started = SystemClock.elapsedRealtime()
        var i = 0
        while (i < ordered.size) {
            val from = i
            val end = minOf(ordered.size, i + if (i == 0) 1 else BATCH)
            val probes = withContext(Dispatchers.Default) {
                (from until end).map { j ->
                    runCatching { Probes.of(lib.load(category, ordered[j].ref), category, ::labelOf, ids) }.getOrNull()
                }
            }
            probes.forEachIndexed { k, p -> s.resolve(from + k, p) }
            changed()
            runScript()
            i = end
        }
        if (BuildConfig.DEBUG) Log.d("InfraAdd", "probes ${category.id}/$brandId: ${ordered.size} sets, ${ids.size} signals, ${SystemClock.elapsedRealtime() - started}ms")
    }

    /** Scripted answers (harness, or a replayed journal), applied as soon as the session can take them. */
    private fun runScript() {
        val s = session ?: return
        while (pendingScript.isNotEmpty() && s.view != PairingView.Loading) {
            val action = pendingScript.removeFirst()
            if (action.startsWith(AC_ENTRY)) {
                parseAcEntry(action)?.let { acLeft = it }
                continue
            }
            when (action) {
                "press" -> s.pressed()
                "no" -> s.answerNo()
                "yes" -> s.answerYes()
                "notall" -> s.answerNotAll()
                "cpress" -> s.confirmPressed()
                "powerfails" -> s.answerPowerFails()
                "sendfail" -> s.sendFailed()
                "all" -> s.answerAllWorked()
                "restart" -> s.restart()
                "reopen" -> s.reopen()
            }
            changed()
        }
    }

    companion object {
        private const val BATCH = 4
        private const val AC_ENTRY = "ac:"

        /** Journal entry for "AC candidate [index] was left in [state]" (survives process death, R3-A6). */
        internal fun acEntry(index: Int, state: AcState): String? = AcCodec.encode(state)?.let { "$AC_ENTRY$index:$it" }

        internal fun parseAcEntry(entry: String): Pair<Int, AcState>? {
            if (!entry.startsWith(AC_ENTRY)) return null
            val rest = entry.removePrefix(AC_ENTRY)
            val index = rest.substringBefore(':').toIntOrNull() ?: return null
            val state = AcCodec.decode(rest.substringAfter(':', "")) ?: return null
            return index to state
        }

        fun labelOf(b: RemoteButton): String = KeyText.label(b)
    }
}

/** A kit key action that also reports the press to the pairing session (Ready → Asked). */
private class ProbeAction(
    private val inner: KeyAction,
    private val canSend: () -> Boolean,
    private val onPress: () -> Unit,
) : KeyAction {
    override val hold: Hold get() = inner.hold
    override val enabled: Boolean get() = inner.enabled
    override fun onDown() {
        inner.onDown()
        // Without an emitter nothing was sent (the kit shows "This phone can’t send infrared"): asking
        // whether the device reacted would make no sense, so the step stays where it is.
        if (canSend()) onPress()
    }
    override fun onStep() = inner.onStep() // repeat-tick haptic of held keys (review R3-A7)
    override fun onDisabledPress() = inner.onDisabledPress()
    override fun onUp(cancelled: Boolean) = inner.onUp(cancelled)
}

/** Shown while the current candidate loads: drawn normally, does nothing. */
private object InertAction : KeyAction {
    override val enabled: Boolean get() = false
    override fun onDown() {}
}

/** One transmission through the kit (emitter check, haptics, send, release haptic). */
private fun tapOnce(actions: KeyActions, command: IrCommand) {
    val a = actions.tap(command)
    a.onDown()
    a.onUp(false)
}

/**
 * Step 3, Test (DESIGN.md 6.12): Ready / Asked / Confirm / Exhausted and the "Stop testing?" dialog.
 *
 * @param onLeave leave the step backwards (to Brand, or close the flow for a retest).
 * @param onChooseBrand "Choose another brand" from the exhausted state.
 * @param onSaveUntested no IR blaster: save candidate `index` (the most likely) without testing, through
 *   the Name step; null hides it (retest: nothing to replace a working remote with untested).
 */
@Composable
internal fun TestStep(
    controller: PairingController,
    stepLabel: String?,
    onLeave: () -> Unit,
    onChooseBrand: () -> Unit,
    initialStopDialog: Boolean = false,
    onSaveUntested: ((index: Int) -> Unit)? = null,
) {
    val haptics = LocalHaptics.current
    val device = stringResource(TypeNames.inline(controller.category))
    val reduce = LocalReduceMotion.current
    val stepPx = with(LocalDensity.current) { 24.dp.roundToPx() }
    // No IR blaster ("Browse remotes anyway", DESIGN 6.16): nothing can be tested, but the flow can finish.
    val noEmitter = !LocalServices.current.send.canSend
    val live = controller.view
    var stopDialog by remember { mutableStateOf(initialStopDialog) }

    // While the flow moves on to the Name step, keep showing what was on screen (not a blank state).
    val lastShown = remember { arrayOfNulls<PairingView>(1) }
    val view = if (live is PairingView.Done) lastShown[0] ?: live else live.also { lastShown[0] = it }

    fun back() {
        if (controller.triedCount >= 3) stopDialog = true else onLeave()
    }
    BackHandler { back() }

    LaunchedEffect(live is PairingView.Exhausted) {
        if (live is PairingView.Exhausted) haptics.reject()
    }

    // A failed send of the test key takes the step back to Ready (nothing reached the device).
    val services = LocalServices.current
    LaunchedEffect(controller) {
        services.send.events.collect { e -> if (e is SendEvent.Failed) controller.sendFailed() }
    }

    // Snackbars hang from the top here (over the title), so they never cover the answers or the counter
    // (QA m11 / design D5). The kit helper stays correct while screens overlap in a transition.
    SnackbarAtTop(64.dp)

    Box(Modifier.fillMaxSize().testTag("screen_add_test")) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            FlowAppBar(onNav = { back() }, step = stepLabel)
            fun kindOf(v: PairingView): String = when {
                noEmitter -> "noir" // one page: nothing is sent, so nothing steps
                v is PairingView.Confirm -> "confirm-${v.index}"
                v is PairingView.Exhausted -> "exhausted"
                else -> "power"
            }
            // Each page renders from the view captured for its own key, so the outgoing variant keeps its
            // own content while the next one slides in (review R3-A5).
            AnimatedContent(
                targetState = view,
                contentKey = ::kindOf,
                transitionSpec = {
                    // Another variant of the same power signal: the flow-step motion, so the change is seen.
                    if (initialState is PairingView.Confirm && targetState is PairingView.Confirm && !reduce) {
                        (fadeIn(tween(Motion.step, easing = Motion.emphasizedDecelerate)) +
                            slideInHorizontally(tween(Motion.step, easing = Motion.emphasizedDecelerate)) { stepPx })
                            .togetherWith(fadeOut(tween(120)) + slideOutHorizontally(tween(120)) { -stepPx })
                    } else {
                        fadeIn(tween(Motion.fade)) togetherWith fadeOut(tween(100))
                    }
                },
                label = "testState",
                modifier = Modifier.weight(1f),
            ) { v ->
              Box(Modifier.fillMaxSize()) {
                when {
                    noEmitter -> NoEmitterContent(controller, v as? PairingView.Power, onSaveUntested)
                    v is PairingView.Exhausted -> ExhaustedContent(
                        controller.brandName, device,
                        onRestart = if (controller.total > 0) ({ controller.restart() }) else null,
                        onChooseBrand = onChooseBrand,
                    )
                    v is PairingView.Confirm -> ConfirmContent(controller, v, device)
                    else -> PowerContent(controller, v as? PairingView.Power, device)
                }
                InputGateWhileAnimating(this@AnimatedContent) // the incoming page's keys arm once it has settled
              }
            }
        }
        InfraDialog(
            visible = stopDialog,
            onDismiss = { stopDialog = false },
            title = stringResource(R.string.test_stop_title),
            body = stringResource(R.string.test_stop_body, controller.triedCount, controller.total, controller.brandName),
            dismissLabel = stringResource(R.string.test_stop_leave),
            onDismissAction = { stopDialog = false; onLeave() },
            confirmLabel = stringResource(R.string.test_stop_stay),
            onConfirm = { stopDialog = false },
            tag = "add_stop_dialog",
        )
    }
}

/** Title + body block (PageTitle with the mockup's 340dp body measure). */
@Composable
internal fun StepTitle(title: String, body: String? = null) {
    val c = Infra.colors
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
        BasicText(title, style = InfraType.title.copy(color = c.ink), modifier = Modifier.semantics { heading() })
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(body, style = InfraType.body.copy(color = c.ink2), modifier = Modifier.widthIn(max = 340.dp))
        }
    }
}

private val powerKeys = setOf(Keys.POWER, Keys.POWER_ON, Keys.POWER_OFF)

@Composable
private fun PowerContent(controller: PairingController, power: PairingView.Power?, device: String) {
    val c = Infra.colors
    val actions = LocalKeyActions.current
    val services = LocalServices.current
    val probe = power?.probe
    val index = power?.index ?: -1
    val asked = power?.asked == true

    val keyName = when {
        probe == null || probe.stateful || probe.testKey == Keys.POWER -> null
        probe.testKey.isEmpty() -> probe.testLabel
        else -> KeyText.description(RemoteButton(probe.testKey, probe.testLabel, probe.test))
    }
    val title = if (keyName == null) stringResource(R.string.test_title_power, device) else stringResource(R.string.test_title_key, device, keyName)
    val q = AddTexts.questionFor(controller.category, probe?.testKey ?: Keys.POWER)
    val question = if (q.takesDevice) stringResource(q.id, device) else stringResource(q.id)

    Column(Modifier.fillMaxSize()) {
        StepTitle(title, stringResource(R.string.test_body_power, controller.brandName))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // Short stages (360x640 dp at a large font size): the key shrinks (down to 72dp) before the
            // counter or "Turn off" would be pushed out of view.
            val counterHeight = with(LocalDensity.current) { InfraType.caption.lineHeight.toDp() }
            val reserved = 16.dp + counterHeight + (if (probe?.off != null) 12.dp + 48.dp else 0.dp) + 8.dp
            val keySize = (maxHeight - reserved).coerceIn(72.dp, 120.dp)
            // Too short even for a 72dp key (AC at 360x640 dp, large font): the stage scrolls and its keys
            // become scroll-safe (a press that turns into a scroll never sends; lead's rule, QA M2).
            val scrolls = maxHeight < 72.dp + reserved
            CompositionLocalProvider(LocalScrollSafeKeys provides scrolls) {
            Column(
                Modifier.then(if (scrolls) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val action: KeyAction = if (probe == null) {
                    InertAction
                } else {
                    remember(index, probe) {
                        ProbeAction(actions.tap(probe.test), { services.send.canSend }) {
                            controller.testPressed()
                            if (probe.stateful) controller.acSent(index, probe.onState)
                        }
                    }
                }
                TestKey(probe, action, keySize)
                Spacer(Modifier.height(16.dp))
                // Shown once every candidate is in: before that the total would still shrink.
                val counter = power?.takeIf { it.loaded }?.let {
                    if (it.total > AddTexts.LONG_RUN) stringResource(R.string.test_counter_likely, it.number, it.total)
                    else stringResource(R.string.test_counter, it.number, it.total)
                } ?: ""
                Crossfade(counter, animationSpec = tween(Motion.fade), label = "counter") { text ->
                    BasicText(
                        text,
                        style = InfraType.caption.copy(color = c.ink2, textAlign = TextAlign.Center),
                        modifier = Modifier.testTag("add_counter"),
                    )
                }
                val off = probe?.off
                if (off != null) {
                    // A clear way to switch the air conditioner off again before leaving the step.
                    val shown by animateFloatAsState(if (asked) 1f else 0f, tween(if (asked) 220 else 100), label = "off")
                    Spacer(Modifier.height(12.dp))
                    InfraButton(
                        stringResource(R.string.acs_off),
                        onClick = {
                            tapOnce(actions, off)
                            if (probe.stateful) controller.acSent(index, probe.onState?.copy(power = false))
                        },
                        style = ButtonStyle.Ghost,
                        glyph = R.drawable.ic_power,
                        height = 48.dp,
                        enabled = asked,
                        tag = "add_turn_off",
                        modifier = Modifier.graphicsLayer { alpha = shown },
                    )
                }
            }
            }
        }
        // Only plausible model names (no remote part numbers or "test"); hidden when none is.
        val models = ModelNames.shown(controller.info(index)?.models.orEmpty())
        val modelsText = when (models.size) {
            0 -> null
            1 -> stringResource(R.string.test_models_one, models[0])
            else -> stringResource(R.string.test_models, models[0], models[1])
        }
        // After many "No" answers, one line about the most common cause replaces the hint and caption.
        val longHint = if (controller.noAnswers >= AddTexts.LONG_HINT_AFTER) stringResource(R.string.test_hint_long, device) else null
        // A candidate whose send failed can be skipped but never confirmed (review R3-A1b).
        val sendFailed = power?.sendFailed == true
        AnswerArea(
            asked = asked,
            key = index,
            question = if (sendFailed) stringResource(R.string.test_send_failed_title) else question,
            caption = if (sendFailed) stringResource(R.string.test_send_failed, power?.probe?.testLabel ?: "it") else longHint ?: modelsText,
            yesEnabled = !sendFailed,
            hint = longHint ?: stringResource(R.string.test_hint_press),
            onNo = { controller.no() },
            onYes = { controller.yes() },
        )
    }
}

/** The big test key: the 120dp power key, or a neutral round key for a non-power fallback key. */
@Composable
private fun TestKey(probe: Probe?, action: KeyAction, size: Dp = 120.dp) {
    val tag = Modifier.testTag("add_test_key")
    val description = probe?.let { KeyText.description(RemoteButton(it.testKey, it.testLabel, it.test)) } ?: "Power"
    val glyph = probe?.let { Glyphs.forKey(it.testKey) }
    when {
        probe == null || probe.stateful || probe.testKey in powerKeys ->
            PowerKey(action, description, tag, size = size, glyphSize = size / 3)
        glyph != null -> RoundKey(glyph, action, description, tag, size = size, glyphSize = size / 3)
        else -> LabelledKey(probe.testLabel, action, tag, height = 72.dp, textStyle = InfraType.label, horizontalPadding = 28.dp)
    }
}

/**
 * The bottom answer area of Ready/Asked. Before the first press it shows only [hint]; after it the
 * question (+ optional models caption) and the two answers fade in and rise 12dp (220ms), and they
 * fade out (100ms) for the next candidate. An invisible template fixes its height, so the stage above
 * never jumps.
 */
@Composable
private fun AnswerArea(
    asked: Boolean,
    key: Any,
    question: String,
    caption: String?,
    hint: String,
    onNo: () -> Unit,
    onYes: () -> Unit,
    yesEnabled: Boolean = true,
) {
    val c = Infra.colors
    val reduce = LocalReduceMotion.current
    val rise = with(LocalDensity.current) { 12.dp.toPx() }
    val progress = remember(key) { Animatable(if (asked) 1f else 0f) }
    LaunchedEffect(asked, key) {
        if (asked) progress.animateTo(1f, tween(220, easing = Motion.emphasizedDecelerate))
        else progress.animateTo(0f, tween(100))
    }
    Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp), contentAlignment = Alignment.BottomStart) {
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = 0f }.clearAndSetSemantics {}) {
            BasicText(question, style = InfraType.heading)
            Spacer(Modifier.height(4.dp))
            BasicText("M", style = InfraType.caption)
            Spacer(Modifier.height(20.dp))
            PairedButtons(stringResource(R.string.test_no), stringResource(R.string.test_yes), "", "", {}, {}, enabled = false)
        }
        BasicText(
            hint,
            style = InfraType.caption.copy(color = c.ink3),
            modifier = Modifier.align(Alignment.TopStart).graphicsLayer { alpha = 1f - progress.value },
        )
        if (asked || progress.value > 0f) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = progress.value
                        translationY = if (reduce) 0f else (1f - progress.value) * rise
                    },
            ) {
                BasicText(
                    question,
                    style = InfraType.heading.copy(color = c.ink),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (caption != null) {
                    Spacer(Modifier.height(4.dp))
                    BasicText(caption, style = InfraType.caption.copy(color = c.ink3))
                }
                Spacer(Modifier.height(20.dp))
                PairedButtons(
                    stringResource(R.string.test_no), stringResource(R.string.test_yes), "add_no", "add_yes",
                    onNo, onYes, enabled = asked, positiveEnabled = asked && yesEnabled,
                )
            }
        }
    }
}

/**
 * DESIGN.md 4.16 paired answers: two equal columns, gap 8, secondary left, primary right. When a label
 * would not fit half the width (large font sizes), they stack full width, primary at the bottom.
 */
@Composable
private fun PairedButtons(
    negative: String,
    positive: String,
    negativeTag: String,
    positiveTag: String,
    onNegative: () -> Unit,
    onPositive: () -> Unit,
    enabled: Boolean = true,
    positiveEnabled: Boolean = enabled,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val padding = with(LocalDensity.current) { 56.dp.toPx() }
        val half = with(LocalDensity.current) { ((maxWidth - 8.dp) / 2).toPx() }
        val fits = listOf(negative, positive).all { measurer.measure(it, InfraType.label).size.width + padding <= half }
        if (fits) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfraButton(negative, onNegative, Modifier.weight(1f), style = ButtonStyle.Secondary, tag = negativeTag, enabled = enabled)
                InfraButton(positive, onPositive, Modifier.weight(1f), style = ButtonStyle.Primary, tag = positiveTag, enabled = positiveEnabled)
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfraButton(negative, onNegative, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, tag = negativeTag, enabled = enabled)
                InfraButton(positive, onPositive, Modifier.fillMaxWidth(), style = ButtonStyle.Primary, tag = positiveTag, enabled = positiveEnabled)
            }
        }
    }
}

@Composable
private fun ConfirmContent(controller: PairingController, view: PairingView.Confirm, device: String) {
    val probe = view.probe
    // "All worked" saves and leaves in a retest (no Name step): like Save, it ignores taps until the page
    // has been seen (review R3-A3); the session ignores any tap after the first (Done).
    val armed = remember(view.index) { AnswerGate({ SystemClock.uptimeMillis() }).also { it.observe("shown") } }
    Column(Modifier.fillMaxSize()) {
        // A retest starts here without a Yes: say what is being tried instead of "Power works".
        StepTitle(
            when {
                !view.powerConfirmed -> stringResource(R.string.test_retest_title)
                probe.stateful -> stringResource(R.string.test_confirm_title_ac)
                else -> stringResource(R.string.test_confirm_title)
            },
            when {
                !view.powerConfirmed -> stringResource(R.string.test_retest_body)
                probe.power != null -> stringResource(R.string.test_confirm_body_power, device)
                else -> stringResource(R.string.test_confirm_body)
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (probe.stateful) AcTemperatureConfirm(controller, view) else ConfirmKeys(controller, probe)
        }
        // Which variant of this power signal is on screen (the counter's place on Ready), and for a retest a
        // way out when Power itself does not work.
        if (view.variants > 1 || !view.powerConfirmed) {
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // Always counted in a retest (what is being tried instead of the saved remote); else only
                // when there is more than one variant.
                if (view.variants > 1 || (!view.powerConfirmed && view.variants > 0)) {
                    BasicText(
                        stringResource(R.string.test_variant, view.variant, view.variants),
                        style = InfraType.caption.copy(color = Infra.colors.ink2, textAlign = TextAlign.Center),
                        modifier = Modifier.testTag("add_variant"),
                    )
                }
                if (!view.powerConfirmed) {
                    InfraButton(
                        stringResource(R.string.test_power_fails),
                        onClick = { controller.powerFails() },
                        style = ButtonStyle.Ghost,
                        height = 48.dp,
                        tag = "add_power_fails",
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            BasicText(stringResource(R.string.test_q_confirm), style = InfraType.heading.copy(color = Infra.colors.ink))
            // Until a key is pressed, "All worked" is disabled and the hint says what to do (space kept).
            val hint by animateFloatAsState(if (view.pressed) 0f else 1f, tween(Motion.fade), label = "confirmHint")
            Spacer(Modifier.height(4.dp))
            BasicText(
                stringResource(R.string.test_confirm_hint),
                style = InfraType.caption.copy(color = Infra.colors.ink3),
                modifier = Modifier.graphicsLayer { alpha = hint }.testTag("add_confirm_hint"),
            )
            Spacer(Modifier.height(16.dp))
            PairedButtons(
                stringResource(R.string.test_confirm_no), stringResource(R.string.test_confirm_yes),
                "add_notall", "add_allworked",
                onNegative = { controller.notAll() },
                onPositive = { if (armed.open()) controller.allWorked() },
                positiveEnabled = view.pressed,
            )
        }
    }
}

/**
 * Up to four 72dp keys with micro captions, centred; the gap shrinks on narrow screens. With a [Probe.power]
 * key it comes first in signal fill (the test may have switched the device off); pressing it sends but is
 * neutral (does not arm "All worked").
 */
@Composable
private fun ConfirmKeys(controller: PairingController, probe: Probe) {
    val c = Infra.colors
    val actions = LocalKeyActions.current
    val send = LocalServices.current.send
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        val n = probe.confirm.size + if (probe.power != null) 1 else 0
        val gap = if (n > 1) ((maxWidth - 72.dp * n) / (n - 1)).coerceIn(4.dp, 20.dp) else 0.dp
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            probe.power?.let { k ->
                val button = RemoteButton(k.key, k.label, k.command)
                val action = remember(k.command) { actions.tap(k.command) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PowerKey(action, KeyText.description(button), Modifier.testTag("add_confirm_power"), size = 72.dp, glyphSize = 28.dp)
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        k.label.uppercase(),
                        style = InfraType.micro.copy(color = c.ink3),
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
            probe.confirm.forEach { k ->
                val button = RemoteButton(k.key, k.label, k.command)
                val action = remember(k.command) { ProbeAction(actions.of(button), { send.canSend }) { controller.confirmKeyPressed() } }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    RoundKey(
                        Glyphs.forRoundKey(k.key),
                        action,
                        KeyText.description(button),
                        Modifier.testTag("add_confirm_${k.key.ifEmpty { "custom" }}"),
                        size = 72.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        k.label.uppercase(),
                        style = InfraType.micro.copy(color = c.ink3),
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        }
    }
}

/** The stateful AC being tried in Confirm: its definition and the state shown in the readout. */
@Stable
private class AcTrial {
    var remote: AcRemote? by mutableStateOf(null)
    var state: AcState? by mutableStateOf(null)

    fun stepped(sign: Int): AcState? {
        val r = remote ?: return null
        val s = state ?: return null
        val step = if (r.temperatureStep > 0f) r.temperatureStep else 1f
        val next = r.nearestValid(s.copy(temperature = s.temperature + sign * step))
        return if (next.temperature == s.temperature) null else next
    }
}

/** − / + around the readout: changes the trial state and sends it (disabled half at the limits). */
private class TempAction(
    private val trial: AcTrial,
    private val sign: Int,
    private val actions: KeyActions,
    private val haptics: Haptics,
    private val onSent: (AcState) -> Unit,
) : KeyAction {
    override val enabled: Boolean get() = trial.stepped(sign) != null
    override fun onDown() {
        val next = trial.stepped(sign) ?: return
        val cmd = trial.remote?.commandFor(next) ?: return
        trial.state = next
        tapOnce(actions, cmd)
        onSent(next)
    }
    override fun onDisabledPress() = haptics.reject()
}

/** Stateful AC confirm: − 64sp readout + from the default state; each press sends the new state. */
@Composable
private fun AcTemperatureConfirm(controller: PairingController, view: PairingView.Confirm) {
    val c = Infra.colors
    val actions = LocalKeyActions.current
    val haptics = LocalHaptics.current
    val unit = LocalServices.current.settings.tempUnit
    val trial = remember(view.index) { AcTrial() }
    LaunchedEffect(view.index) {
        val d = controller.definition(view.index) as? AcRemote ?: return@LaunchedEffect
        trial.remote = d
        trial.state = d.nearestValid(d.defaultState.copy(power = true))
    }
    val send = LocalServices.current.send
    val sent: (AcState) -> Unit = remember(trial) {
        { st -> if (send.canSend) { controller.acSent(view.index, st); controller.confirmKeyPressed() } }
    }
    val down = remember(trial) { TempAction(trial, -1, actions, haptics, sent) }
    val up = remember(trial) { TempAction(trial, 1, actions, haptics, sent) }

    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            RoundKey(R.drawable.ic_minus, down, "Temperature down", Modifier.testTag("add_temp_down"), size = 72.dp)
            val remote = trial.remote
            val state = trial.state
            // The AC screen's display rule: consecutive native steps never render the same number.
            val shown = if (remote != null && state != null) {
                AcUnits.display(state.temperature, remote.fahrenheit, remote.temperatureStep, unit).text + "°"
            } else {
                ""
            }
            BasicText(
                shown,
                style = InfraType.readout.copy(fontSize = 64.sp, lineHeight = 64.sp, color = c.ink, textAlign = TextAlign.Center),
                modifier = Modifier.widthIn(min = 132.dp).testTag("add_temp_readout").semantics { liveRegion = LiveRegionMode.Polite },
            )
            RoundKey(R.drawable.ic_plus, up, "Temperature up", Modifier.testTag("add_temp_up"), size = 72.dp)
        }
        val off = view.probe.off
        if (off != null) {
            InfraButton(
                stringResource(R.string.acs_off),
                onClick = {
                    // The unit's own "off" for the state on screen (powerCommand), else the probe's.
                    val r = trial.remote
                    val st = trial.state
                    tapOnce(actions, (if (r != null && st != null) runCatching { r.powerCommand(false, st) }.getOrNull() else null) ?: off)
                    controller.acSent(view.index, (st ?: view.probe.onState)?.copy(power = false))
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                style = ButtonStyle.Ghost,
                glyph = R.drawable.ic_power,
                height = 48.dp,
                tag = "add_turn_off",
            )
        }
    }
}

/** Exhausted: plain explanation; the two long answers stack (primary at the bottom, nearest the thumb). */
@Composable
private fun ExhaustedContent(brand: String, device: String, onRestart: (() -> Unit)?, onChooseBrand: () -> Unit) {
    // These replace the answer buttons in the same place: ignore the second tap of a double tap on "No".
    val armed = rememberArmedGate()
    Column(Modifier.fillMaxSize()) {
        StepTitle(stringResource(R.string.test_done_title, brand), stringResource(R.string.test_done_body, device))
        Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // No restart when there was nothing to try (a retest of a brand's only code set).
            if (onRestart != null) {
                InfraButton(stringResource(R.string.test_done_restart), { if (armed.open()) onRestart() }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, tag = "add_restart")
            }
            InfraButton(stringResource(R.string.test_done_other_brand), { if (armed.open()) onChooseBrand() }, Modifier.fillMaxWidth(), style = ButtonStyle.Primary, tag = "add_other_brand")
        }
    }
}

/**
 * An [AnswerGate] armed when the calling composable first appears: for a primary button that shows up
 * where another button was, so the second tap of a double tap does not press it (450 ms).
 */
@Composable
internal fun rememberArmedGate(): AnswerGate = remember {
    AnswerGate({ SystemClock.uptimeMillis() }).also { it.observe("shown") }
}

/**
 * Test step on a phone without an IR blaster (DESIGN 6.16, review R3-A1a): nothing can be tested, so it
 * says so and offers to save the most likely candidate through the Name step. No candidate stepping.
 */
@Composable
private fun NoEmitterContent(controller: PairingController, power: PairingView.Power?, onSaveUntested: ((Int) -> Unit)?) {
    val c = Infra.colors
    val armed = rememberArmedGate()
    Column(Modifier.fillMaxSize().testTag("add_noir")) {
        val noirBody = stringResource(R.string.test_noir_body)
        val body = if (onSaveUntested == null) noirBody else noirBody + " " + stringResource(R.string.test_noir_save_body, controller.brandName)
        StepTitle(stringResource(R.string.test_noir_title), body)
        Spacer(Modifier.weight(1f))
        val models = ModelNames.shown(controller.info(power?.index ?: -1)?.models.orEmpty())
        if (models.isNotEmpty() && onSaveUntested != null) {
            BasicText(
                if (models.size == 1) stringResource(R.string.test_models_one, models[0]) else stringResource(R.string.test_models, models[0], models[1]),
                style = InfraType.caption.copy(color = c.ink3),
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )
        }
        if (onSaveUntested != null) {
            InfraButton(
                stringResource(R.string.test_save_untested),
                onClick = { val at = power?.let(::untestedCandidate); if (at != null && armed.open()) onSaveUntested(at) },
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                style = ButtonStyle.Primary,
                enabled = power != null,
                tag = "add_save_untested",
            )
        }
    }
}

