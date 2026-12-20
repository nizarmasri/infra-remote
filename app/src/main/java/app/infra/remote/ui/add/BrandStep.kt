package app.infra.remote.ui.add

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infra.core.Brand
import app.infra.core.DeviceCategory
import app.infra.remote.R
import app.infra.remote.ui.kit.FieldVariant
import app.infra.remote.ui.kit.FlowAppBar
import app.infra.remote.ui.kit.Hairline
import app.infra.remote.ui.kit.LocalHaptics
import app.infra.remote.ui.kit.SearchField
import app.infra.remote.ui.kit.SectionLabel
import app.infra.remote.ui.remote.TypeNames
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import kotlinx.coroutines.launch

/** One item of the default (not searching) brand list. */
private sealed interface BrandItem {
    val key: String

    class Header(val label: String, val letter: Char) : BrandItem {
        override val key = "h_$letter"
    }

    class Row(val entry: BrandEntry, val section: Char, val divider: Boolean) : BrandItem {
        override val key = "${section}_${entry.brand.id}"
    }
}

/** The default list: POPULAR (★) then A–Z sections, with each section letter's item index. */
private class BrandListModel(catalog: BrandCatalog, popularLabel: String) {
    val items = ArrayList<BrandItem>(catalog.size + 40)
    val headerIndex = LinkedHashMap<Char, Int>()
    val sectionOf: CharArray

    init {
        if (catalog.popular.isNotEmpty()) {
            headerIndex[STAR] = 0
            items += BrandItem.Header(popularLabel, STAR)
            catalog.popular.forEachIndexed { i, e -> items += BrandItem.Row(e, STAR, divider = i > 0) }
        }
        var letter = ' '
        var first = true
        for (e in catalog.entries) {
            if (e.letter != letter) {
                letter = e.letter
                headerIndex[letter] = items.size
                items += BrandItem.Header(letter.toString(), letter)
                first = true
            }
            items += BrandItem.Row(e, letter, divider = !first)
            first = false
        }
        sectionOf = CharArray(items.size) { i ->
            when (val it = items[i]) {
                is BrandItem.Header -> it.letter
                is BrandItem.Row -> it.section
            }
        }
    }

    /** Index letters: ★ (if there is a POPULAR section), A–Z, #. */
    val indexLetters: List<Char> = buildList {
        if (STAR in headerIndex) add(STAR)
        addAll('A'..'Z')
        add('#')
    }

    /** Item to jump to for [letter]: its section, or the next section that exists. */
    fun jumpTarget(letter: Char): Int? {
        headerIndex[letter]?.let { return it }
        if (letter == STAR) return 0
        val order = ('A'..'Z') + '#'
        val from = order.indexOf(letter)
        if (from < 0) return null
        for (l in order.drop(from)) headerIndex[l]?.let { return it }
        return headerIndex.values.lastOrNull()
    }

    companion object {
        const val STAR = '★'
    }
}

/**
 * Step 2, Brand (DESIGN.md 6.11): search field (not auto-focused), POPULAR + A–Z list with the right
 * edge index, live search with highlights, no-results state. [catalog] is null while it loads.
 */
@Composable
internal fun BrandStep(
    category: DeviceCategory,
    catalog: BrandCatalog?,
    stepLabel: String?,
    initialQuery: String,
    autoFocus: Boolean,
    onBack: () -> Unit,
    onPick: (Brand) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var query by rememberSaveable(category) { mutableStateOf(initialQuery) }
    val focusRequester = remember { FocusRequester() }
    val popularLabel = stringResource(R.string.brand_popular)
    val model = remember(catalog) { catalog?.let { BrandListModel(it, popularLabel) } }
    val hits = remember(catalog, query) { catalog?.search(query).orEmpty() }
    val searching = query.isNotBlank()
    val listState = rememberLazyListState()
    val searchState = rememberLazyListState()

    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(query) { searchState.scrollToItem(0) }

    val hideKeyboardOnScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    keyboard?.hide()
                    focus.clearFocus()
                }
                return Offset.Zero
            }
        }
    }

    fun pick(b: Brand) {
        keyboard?.hide()
        focus.clearFocus()
        onPick(b)
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .testTag("screen_add_brand"),
    ) {
        FlowAppBar(onNav = onBack, step = stepLabel)
        StepTitle(stringResource(R.string.brand_title, stringResource(TypeNames.inline(category))))
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = brandCountLabel(catalog?.size)?.let { stringResource(R.string.brand_search_hint, it) } ?: "",
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            focusRequester = focusRequester,
            onImeAction = { keyboard?.hide() },
            tag = "add_brand_search",
        )
        Box(Modifier.weight(1f).fillMaxWidth().nestedScroll(hideKeyboardOnScroll)) {
            when {
                model == null -> {}
                searching && hits.isEmpty() -> NoResults(query)
                searching -> SearchResults(hits, searchState, ::pick)
                else -> {
                    DefaultList(model, listState, ::pick)
                    IndexScrubber(model, listState, Modifier.align(Alignment.TopEnd))
                }
            }
        }
    }
}

@Composable
private fun DefaultList(model: BrandListModel, state: LazyListState, onPick: (Brand) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().testTag("add_brand_list"), state = state, contentPadding = PaddingValues(bottom = 16.dp)) {
        items(model.items.size, key = { model.items[it].key }, contentType = { if (model.items[it] is BrandItem.Header) 0 else 1 }) { i ->
            when (val item = model.items[i]) {
                is BrandItem.Header ->
                    if (item.letter == BrandListModel.STAR) SectionLabel(item.label)
                    else SectionLabel(item.label, top = 20.dp, bottom = 4.dp)
                is BrandItem.Row -> Column {
                    if (item.divider) Hairline()
                    BrandRow(AnnotatedString(item.entry.brand.name), plain = true, popular = false, tag = "add_brand_${item.entry.brand.id}") {
                        onPick(item.entry.brand)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResults(hits: List<BrandHit>, state: LazyListState, onPick: (Brand) -> Unit) {
    val c = Infra.colors
    LazyColumn(Modifier.fillMaxSize().testTag("add_brand_results"), state = state, contentPadding = PaddingValues(bottom = 16.dp)) {
        items(hits.size, key = { hits[it].entry.brand.id }) { i ->
            val hit = hits[i]
            val name = hit.entry.brand.name
            val text = remember(hit, c) {
                buildAnnotatedString {
                    val h = hit.highlight
                    if (h == null) {
                        append(name)
                    } else {
                        append(name.substring(0, h.first))
                        withStyle(SpanStyle(color = c.ink, fontWeight = FontWeight.SemiBold)) { append(name.substring(h.first, h.last + 1)) }
                        append(name.substring(h.last + 1))
                    }
                }
            }
            Column {
                if (i > 0) Hairline()
                BrandRow(text, plain = false, popular = hit.entry.isPopular, tag = "add_brand_${hit.entry.brand.id}") { onPick(hit.entry.brand) }
            }
        }
    }
}

/**
 * 56dp brand row. [plain] = default list (body-lg 500 ink); otherwise a search result (body-lg 400
 * ink-2 with the matched part in ink 600 already styled), with a trailing "Popular" tag if [popular].
 */
@Composable
private fun BrandRow(text: AnnotatedString, plain: Boolean, popular: Boolean, tag: String, onClick: () -> Unit) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(if (pressed) c.key else Color.Transparent)
            .testTag(tag)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text,
            style = if (plain) InfraType.rowTitle.copy(color = c.ink) else InfraType.bodyLg.copy(color = c.ink2),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (popular) {
            Spacer(Modifier.width(12.dp))
            BasicText(stringResource(R.string.brand_popular_tag), style = InfraType.caption.copy(color = c.ink3))
        }
    }
}

@Composable
private fun NoResults(query: String) {
    val c = Infra.colors
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp).testTag("add_brand_none"),
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText(
            stringResource(R.string.brand_none_title, query.trim()),
            style = InfraType.heading.copy(color = c.ink),
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        BasicText(stringResource(R.string.brand_none_body), style = InfraType.body.copy(color = c.ink2))
        Spacer(Modifier.height(48.dp))
    }
}

/**
 * Right-edge index (★, A–Z, #): 20dp strip, 10sp 600 letters ink-3, current letter ink. Tap or drag
 * to jump (segment tick per new letter). An accelerator only: ~14dp targets, the list works without it.
 */
@Composable
private fun IndexScrubber(model: BrandListModel, state: LazyListState, modifier: Modifier = Modifier) {
    val c = Infra.colors
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val letters = model.indexLetters
    var scrubbing by remember { mutableStateOf<Char?>(null) }
    val current by remember(model) {
        derivedStateOf { model.sectionOf.getOrNull(state.firstVisibleItemIndex) ?: letters.first() }
    }
    val shown = scrubbing ?: current
    BoxWithConstraints(modifier.fillMaxHeight().padding(top = 16.dp, bottom = 8.dp, end = 4.dp)) {
        val pitch = minOf(14.5.dp, maxHeight / letters.size)
        val density = LocalDensity.current
        val pitchPx = with(density) { pitch.toPx() }
        val letterSize = with(density) { minOf(10.dp, pitch * 0.72f).toPx() / (this.density * fontScale) }.sp
        Column(
            Modifier
                .width(32.dp)
                .height(pitch * letters.size)
                .testTag("add_brand_index")
                .semantics { contentDescription = "Brand index" }
                .pointerInput(model, pitchPx) {
                    fun letterAt(y: Float): Char = letters[(y / pitchPx).toInt().coerceIn(0, letters.lastIndex)]
                    fun jump(l: Char) {
                        if (l == scrubbing) return
                        scrubbing = l
                        haptics.segmentTick()
                        model.jumpTarget(l)?.let { target -> scope.launch { state.scrollToItem(target) } }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        jump(letterAt(down.position.y))
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            jump(letterAt(change.position.y))
                        }
                        scrubbing = null
                    }
                },
            horizontalAlignment = Alignment.End,
        ) {
            for (l in letters) {
                Box(Modifier.width(20.dp).height(pitch).padding(end = 0.dp), contentAlignment = Alignment.Center) {
                    BasicText(
                        l.toString(),
                        style = InfraType.micro.copy(
                            // Fixed geometry (an accelerator strip): letters do not grow with the font size.
                            fontSize = letterSize,
                            lineHeight = letterSize * 1.35f,
                            letterSpacing = 0.sp,
                            color = if (l == shown) c.ink else c.ink3,
                            textAlign = TextAlign.Center,
                        ),
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        }
    }
}
