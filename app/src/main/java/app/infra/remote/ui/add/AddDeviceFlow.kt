package app.infra.remote.ui.add

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.infra.core.Brand
import app.infra.core.DeviceCategory
import app.infra.remote.BuildConfig
import app.infra.remote.LocalServices
import app.infra.remote.R
import app.infra.remote.Services
import app.infra.remote.ui.ac.saveAcState
import app.infra.remote.ui.kit.InputGateWhileAnimating
import app.infra.remote.ui.kit.LocalHaptics
import app.infra.remote.ui.kit.LocalSnackbar
import app.infra.remote.ui.nav.AddStart
import app.infra.remote.ui.remote.TypeNames
import app.infra.remote.ui.theme.LocalReduceMotion
import app.infra.remote.ui.theme.Motion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The add-device flow (DESIGN.md 6.10–6.13): Type → Brand → Test → Name, plus "Test buttons again"
 * (AddStart.Retest). The navigation calls AddDeviceFlow with the signature below (kept as given).
 */

private const val STEP_TYPE = 0
private const val STEP_BRAND = 1
private const val STEP_TEST = 2
private const val STEP_NAME = 3

/**
 * The flow's position, as primitives so it survives configuration changes (and process death, should
 * the back stack ever be restored).
 */
@Stable
private class FlowState(
    step: Int,
    val startStep: Int,
    categoryId: String?,
    brandId: String?,
    brandName: String?,
    ref: String? = null,
    refTitle: String? = null,
    testGen: Int = 0,
    forward: Boolean = true,
    journal: List<String> = emptyList(),
    journalGen: Int = 0,
) {
    var step by mutableIntStateOf(step)
    var forward by mutableStateOf(forward)
    var categoryId by mutableStateOf(categoryId)
    var brandId by mutableStateOf(brandId)
    var brandName by mutableStateOf(brandName)
    var ref by mutableStateOf(ref)
    var refTitle by mutableStateOf(refTitle)

    /** Bumped every time the Test step starts afresh (a new controller, from the first candidate). */
    var testGen by mutableIntStateOf(testGen)

    /**
     * The answers given in the Test step of generation [journalGen] (see [PairingController]): replayed
     * by a recreated controller so the step resumes where it was after recreation or process death.
     */
    val journal = ArrayList(journal)
    var journalGen = journalGen

    val category: DeviceCategory? get() = categoryId?.let { DeviceCategory.fromId(it) }

    fun go(to: Int) {
        forward = to > step
        step = to
    }

    companion object {
        val Saver: Saver<FlowState, Any> = listSaver(
            save = {
                listOf(
                    it.step, it.startStep, it.categoryId, it.brandId, it.brandName, it.ref, it.refTitle, it.testGen, it.forward,
                    ArrayList(it.journal), it.journalGen,
                )
            },
            restore = {
                FlowState(
                    step = it[0] as Int, startStep = it[1] as Int, categoryId = it[2] as String?,
                    brandId = it[3] as String?, brandName = it[4] as String?, ref = it[5] as String?,
                    refTitle = it[6] as String?, testGen = it[7] as Int, forward = it[8] as Boolean,
                    @Suppress("UNCHECKED_CAST") (it.getOrNull(9) as? List<String>).orEmpty(), (it.getOrNull(10) as? Int) ?: 0,
                ).also { s ->
                    // A restored Test step replays its journal; Name needs its code set.
                    if (s.step == STEP_NAME && s.ref == null) s.step = STEP_TEST
                    if (s.step >= STEP_TEST && s.brandId == null) s.step = if (s.categoryId == null) STEP_TYPE else STEP_BRAND
                    if (s.step == STEP_BRAND && s.categoryId == null) s.step = STEP_TYPE
                }
            },
        )
    }
}

/**
 * The add-device flow (DESIGN.md 6.10–6.13): Type → Brand → Test → Name. Full screen, edge-to-edge.
 * Handles its own system back between steps; back on the first step (or on Brand when started at
 * [AddStart.Brand]) calls [onClose].
 *
 * On success it saves with `store.add(...)` (or `replaceCodeset(...)` for [AddStart.Retest], which
 * skips the Name step) and calls [onSaved] with the remote id.
 */
@Composable
fun AddDeviceFlow(start: AddStart, onClose: () -> Unit, onSaved: (remoteId: String) -> Unit) {
    val services = LocalServices.current
    val haptics = LocalHaptics.current
    val snackbar = LocalSnackbar.current
    val saveFailed = stringResource(R.string.snack_save_failed)
    val scope = rememberCoroutineScope()
    val preset = remember { if (BuildConfig.HARNESS) AddHarness.consume() else null }

    val retestId = (start as? AddStart.Retest)?.remoteId
    val retest = remember(retestId) { retestId?.let { services.store.get(it) } }
    if (retestId != null && retest == null) {
        // The remote was deleted meanwhile: nothing to test.
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val state = rememberSaveable(saver = FlowState.Saver) {
        when (start) {
            AddStart.Type -> FlowState(STEP_TYPE, STEP_TYPE, null, null, null)
            is AddStart.Brand -> FlowState(STEP_BRAND, STEP_BRAND, start.category.id, null, null)
            is AddStart.Retest -> FlowState(STEP_TEST, STEP_TEST, retest!!.category.id, retest.brandId, retest.brandName)
        }
    }

    // Library data shared by the steps: brand counts and catalogs (built off the main thread, once).
    var counts by remember { mutableStateOf<Map<DeviceCategory, Int>?>(null) }
    val catalogs = remember { mutableStateMapOf<DeviceCategory, BrandCatalog>() }
    LaunchedEffect(Unit) {
        val lib = services.library()
        val built = withContext(Dispatchers.Default) {
            DeviceCategory.entries.associateWith { cat ->
                BrandCatalog(runCatching { lib.brands(cat) }.getOrDefault(emptyList()), cat)
            }
        }
        catalogs.putAll(built)
        counts = built.mapValues { it.value.size }
    }

    // Harness deep link: jump to a step once the brand (and for Name, a code set) is known.
    var query by remember { mutableStateOf(preset?.query ?: "") }
    var focusSearch by remember { mutableStateOf(preset?.focus == true) }
    var script by remember { mutableStateOf(preset?.script ?: emptyList()) }
    var openStopDialog by remember { mutableStateOf(preset?.stopDialog == true) }
    if (preset != null) {
        LaunchedEffect(preset) {
            state.categoryId = preset.category.id
            if (preset.step == "brand") {
                state.go(STEP_BRAND)
                return@LaunchedEffect
            }
            val lib = services.library()
            val (brand, first) = withContext(Dispatchers.IO) {
                val b = runCatching { lib.brands(preset.category) }.getOrDefault(emptyList()).firstOrNull { it.id == preset.brandId }
                b to b?.let { runCatching { lib.codesets(preset.category, it.id) }.getOrNull()?.firstOrNull() }
            }
            if (brand == null) {
                Log.w("InfraHarness", "brand '${preset.brandId}' not in ${preset.category.id}")
                state.go(STEP_BRAND)
                return@LaunchedEffect
            }
            state.brandId = brand.id
            state.brandName = brand.name
            if (preset.step == "name" && first != null) {
                state.ref = first.ref
                state.refTitle = first.title
                state.go(STEP_NAME)
            } else {
                state.go(STEP_TEST)
            }
        }
    }

    val category = state.category
    val controller = remember(state.categoryId, state.brandId, state.testGen) {
        val cat = state.category
        val id = state.brandId
        if (cat != null && id != null) {
            // Same generation as the saved journal (recreation): replay it; else start a fresh journal.
            val replay = if (state.journalGen == state.testGen) state.journal.toList() else emptyList()
            if (state.journalGen != state.testGen) {
                state.journal.clear()
                state.journalGen = state.testGen
            }
            PairingController(
                cat, id, state.brandName ?: id, services,
                retestId = if (retest != null && retest.brandId == id && retest.category == cat) retest.id else null,
                script = script.also { script = emptyList() } + replay,
                onJournal = { state.journal += it },
            )
        } else {
            null
        }
    }
    if (controller != null) {
        LaunchedEffect(controller) { controller.run() }
        val done = controller.view as? PairingView.Done
        LaunchedEffect(done) {
            if (done == null) return@LaunchedEffect
            haptics.confirm()
            val info = controller.info(done.index) ?: return@LaunchedEffect
            if (retest != null) {
                val id = saveRetest(services, retest.id, controller.category, controller.brandId, controller.brandName, info.ref, info.title)
                if (id == null) {
                    // Stay on the step with the candidate offered again, so the user can retry.
                    snackbar.show(saveFailed)
                    controller.reopen()
                } else {
                    controller.acStateFor(info.ref)?.let { saveAcState(services.store, id, it) }
                    onSaved(id)
                }
            } else {
                state.ref = info.ref
                state.refTitle = info.title
                state.go(STEP_NAME)
            }
        }
    }

    val stepLabels = listOf(
        stringResource(R.string.add_step, 1), stringResource(R.string.add_step, 2),
        stringResource(R.string.add_step, 3), stringResource(R.string.add_step, 4),
    )
    fun label(step: Int): String? = if (retest != null) null else stepLabels[step]

    fun back() {
        when (state.step) {
            STEP_TYPE -> onClose()
            STEP_BRAND -> when {
                state.startStep == STEP_BRAND -> onClose()
                state.startStep == STEP_TEST && retest != null -> {
                    // Retest → "Choose another brand" → back: the remote's own brand again.
                    state.categoryId = retest.category.id
                    state.brandId = retest.brandId
                    state.brandName = retest.brandName
                    state.testGen++
                    state.go(STEP_TEST)
                }
                else -> state.go(STEP_TYPE)
            }
            STEP_TEST -> if (state.startStep == STEP_TEST && retest != null && state.brandId == retest.brandId) onClose() else state.go(STEP_BRAND)
            STEP_NAME -> {
                controller?.reopen()
                state.go(STEP_TEST)
            }
        }
    }
    BackHandler(enabled = state.step != STEP_TEST) { back() }

    var saving by remember { mutableStateOf(false) }
    fun save(name: String) {
        val cat = state.category ?: return
        val brandId = state.brandId ?: return
        val ref = state.ref ?: return
        if (saving) return
        saving = true
        scope.launch {
            val lib = services.library()
            val bytes = withContext(Dispatchers.IO) { runCatching { lib.snapshot(cat, ref) }.getOrNull() }
            val store = services.store
            val remote = bytes?.let {
                runCatching { store.add(store.uniqueName(name), cat, brandId, state.brandName ?: brandId, ref, state.refTitle ?: ref, it) }
                    .onFailure { e -> Log.w("InfraAdd", "save failed for $ref", e) }
                    .getOrNull()
            }
            if (remote == null) {
                // Stay on Name with the button enabled again.
                Log.w("InfraAdd", "could not save $ref")
                snackbar.show(saveFailed)
                saving = false
                return@launch
            }
            // Open the new AC remote in the state the test left the unit in (not "Off, 24°").
            controller?.acStateFor(ref)?.let { saveAcState(store, remote.id, it) }
            haptics.confirm()
            onSaved(remote.id)
        }
    }

    val reduce = LocalReduceMotion.current
    val dist = with(LocalDensity.current) { 24.dp.roundToPx() }
    Box(Modifier.fillMaxSize().testTag("screen_add")) {
        AnimatedContent(
            targetState = state.step,
            transitionSpec = {
                val fwd = state.forward
                val enter = fadeIn(tween(Motion.step, easing = Motion.emphasizedDecelerate)) +
                    slideInHorizontally(tween(Motion.step, easing = Motion.emphasizedDecelerate)) { if (reduce) 0 else if (fwd) dist else -dist }
                val exit = fadeOut(tween(120)) + slideOutHorizontally(tween(120)) { if (reduce) 0 else if (fwd) -dist else dist }
                enter togetherWith exit
            },
            label = "addStep",
        ) { step ->
          Box(Modifier.fillMaxSize()) {
            when (step) {
                STEP_TYPE -> TypeStep(
                    counts = counts,
                    onClose = onClose,
                    onPick = { cat ->
                        if (state.categoryId != cat.id) {
                            // Another type: the old brand belongs to the old type.
                            query = ""
                            state.brandId = null
                            state.brandName = null
                        }
                        state.categoryId = cat.id
                        state.go(STEP_BRAND)
                    },
                )
                STEP_BRAND -> {
                    val cat = category ?: DeviceCategory.TV
                    BrandStep(
                        category = cat,
                        catalog = catalogs[cat],
                        stepLabel = label(STEP_BRAND),
                        initialQuery = query,
                        autoFocus = focusSearch.also { focusSearch = false },
                        onBack = { back() },
                        onPick = { b: Brand ->
                            state.brandId = b.id
                            state.brandName = b.name
                            state.testGen++
                            state.go(STEP_TEST)
                        },
                    )
                }
                STEP_TEST -> if (controller != null) {
                    TestStep(
                        controller = controller,
                        stepLabel = label(STEP_TEST),
                        onLeave = { back() },
                        onChooseBrand = {
                            state.go(STEP_BRAND)
                        },
                        initialStopDialog = openStopDialog.also { openStopDialog = false },
                        // No IR blaster: the most likely candidate, untested, through the normal Name step.
                        // Not in a retest: a working remote is never replaced by an untested one.
                        onSaveUntested = if (retest != null) null else { index ->
                            controller.info(index)?.let { info ->
                                state.ref = info.ref
                                state.refTitle = info.title
                                state.go(STEP_NAME)
                            }
                        },
                    )
                }
                STEP_NAME -> {
                    val cat = category ?: DeviceCategory.TV
                    NameStep(
                        brandName = state.brandName ?: "",
                        shortType = stringResource(TypeNames.short(cat)),
                        stepLabel = label(STEP_NAME),
                        saving = saving,
                        onBack = { back() },
                        onSave = ::save,
                    )
                }
            }
            // No control of a step accepts a touch until its transition has settled (QA N2: a tap 150 ms
            // after a brand row must not press the incoming Test step's Power key). Also gates the outgoing step.
            InputGateWhileAnimating(this@AnimatedContent)
          }
        }
    }
}

/**
 * Saves a retest result. Same brand: replace the code set (name, order and UI state stay). Another
 * brand (chosen from the exhausted state): the store cannot change a remote's brand, so add the new
 * remote under the same name in the same place and delete the old one. Returns the remote id to open.
 */
private suspend fun saveRetest(
    services: Services,
    remoteId: String,
    category: DeviceCategory,
    brandId: String,
    brandName: String,
    ref: String,
    title: String,
): String? {
    val store = services.store
    val old = store.get(remoteId) ?: return null
    val lib = services.library()
    val bytes = withContext(Dispatchers.IO) { runCatching { lib.snapshot(category, ref) }.getOrNull() } ?: return null
    if (old.brandId == brandId && old.category == category) {
        store.replaceCodeset(remoteId, ref, title, bytes)
        return remoteId
    }
    val added = store.add(old.name, category, brandId, brandName, ref, title, bytes)
    val ids = store.remotes.map { it.id }.filter { it != added.id }.map { if (it == remoteId) added.id else it }
    store.reorder(ids)
    store.delete(remoteId)
    return added.id
}
