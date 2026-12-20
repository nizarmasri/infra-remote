package app.infra.remote.ui.remote

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.infra.core.Keys
import app.infra.core.RemoteButton
import app.infra.remote.R
import app.infra.remote.data.SavedRemote
import app.infra.remote.ui.kit.AppKey
import app.infra.remote.ui.kit.ColourKeys
import app.infra.remote.ui.kit.FieldVariant
import app.infra.remote.ui.kit.Glyph
import app.infra.remote.ui.kit.Hairline
import app.infra.remote.ui.kit.InfraSheet
import app.infra.remote.ui.kit.LabelledKey
import app.infra.remote.ui.kit.LeadingCircle
import app.infra.remote.ui.kit.ListRow
import app.infra.remote.ui.kit.NumberPad
import app.infra.remote.ui.kit.RoundKey
import app.infra.remote.ui.kit.SearchField
import app.infra.remote.ui.kit.SectionLabel
import app.infra.remote.ui.kit.SheetTextAction
import app.infra.remote.ui.kit.rememberKeyAction
import app.infra.remote.ui.remote.layout.KeyText
import app.infra.remote.ui.remote.layout.MorePlan
import app.infra.remote.ui.remote.layout.MoreSection
import app.infra.remote.ui.remote.layout.PadPlan
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import java.text.Normalizer

/** 6.4 Numbers sheet: "Numbers", close, 3×4 pad (64 tall keys); stays open between presses. */
@Composable
fun NumbersSheet(visible: Boolean, pad: PadPlan?, onDismiss: () -> Unit) {
    InfraSheet(visible, onDismiss, title = stringResource(R.string.numbers_title), tag = "sheet_numbers") {
        if (pad != null) {
            // Bottom: sheet inset + 8 + 8 = 40dp from the screen edge, as in the mockup (design QA L1).
            NumberPad(padKeys(pad), Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), keyHeight = 64.dp)
        }
    }
}

/**
 * 6.5 More keys sheet: nearly full height (top 64dp), sections Playback / Colour keys / Inputs /
 * Apps / Power / Other, "Find a key" filter above 16 keys. Keys use click semantics (the sheet
 * scrolls) and keep the sheet open. [scroll] is kept per remote for the session.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoreKeysSheet(visible: Boolean, more: MorePlan?, scroll: ScrollState, scrollToApps: Boolean, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    LaunchedEffect(visible) { if (!visible) query = "" }
    var appsY by remember { mutableStateOf(-1) }
    LaunchedEffect(visible, scrollToApps, appsY) {
        if (visible && scrollToApps && appsY >= 0) scroll.animateScrollTo(appsY)
    }
    InfraSheet(visible, onDismiss, title = stringResource(R.string.more_title), topOffset = 64.dp, tag = "sheet_more") {
        if (more == null) return@InfraSheet
        // The filter stays pinned above the scrolling keys (QA p5: "More apps" scrolled it half away).
        if (more.showFilter) {
            SearchField(
                query, { query = it }, stringResource(R.string.more_find),
                Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
                variant = FieldVariant.Filter, imeAction = ImeAction.Done, tag = "more_filter",
            )
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(bottom = 16.dp)) {
            val q = normalize(query)
            if (q.isNotEmpty()) {
                val matches = more.groups.flatMap { it.keys }.filterNotNull()
                    .filter { normalize(KeyText.label(it)).contains(q) || normalize(KeyText.description(it)).contains(q) }
                if (matches.isEmpty()) {
                    BasicText(
                        stringResource(R.string.more_none, query.trim()),
                        style = InfraType.body.copy(color = Infra.colors.ink2),
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp),
                    )
                } else {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) { matches.forEach { MoreLabelledKey(it) } }
                }
                return@Column
            }
            more.groups.forEach { group ->
                val labelRes = when (group.section) {
                    MoreSection.PLAYBACK -> R.string.more_sec_playback
                    MoreSection.COLOURS -> R.string.more_sec_colours
                    MoreSection.INPUTS -> R.string.more_sec_inputs
                    MoreSection.APPS -> R.string.more_sec_apps
                    MoreSection.POWER -> R.string.more_sec_power
                    MoreSection.PICTURE_SOUND -> R.string.more_sec_picture_sound
                    MoreSection.MENUS -> R.string.more_sec_menus
                    MoreSection.OTHER -> R.string.more_sec_other
                }
                SectionLabel(
                    stringResource(labelRes),
                    Modifier.then(
                        if (group.section == MoreSection.APPS) Modifier.onGloballyPositioned { appsY = it.positionInParent().y.toInt() }
                        else Modifier,
                    ),
                    top = if (group == more.groups.first() && !more.showFilter) 4.dp else 20.dp,
                    bottom = 12.dp,
                    start = 22.dp,
                )
                val keys = group.keys
                when (group.section) {
                    MoreSection.PLAYBACK -> Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        keys.filterNotNull().chunked(5).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                row.forEach { b ->
                                    RoundKey(
                                        Glyphs.forRoundKey(b.key), rememberKeyAction(b), KeyText.description(b),
                                        Modifier.testTag(keyTag(b)), clickMode = true,
                                    )
                                }
                                repeat(5 - row.size) { Spacer(Modifier.size(60.dp)) }
                            }
                        }
                    }
                    MoreSection.COLOURS -> ColourKeys(
                        keys.getOrNull(0)?.let { rememberKeyAction(it) },
                        keys.getOrNull(1)?.let { rememberKeyAction(it) },
                        keys.getOrNull(2)?.let { rememberKeyAction(it) },
                        keys.getOrNull(3)?.let { rememberKeyAction(it) },
                        Modifier.padding(horizontal = 20.dp),
                    )
                    MoreSection.APPS -> FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        keys.filterNotNull().forEach { b ->
                            if (Keys.isApp(b.key)) {
                                val info = KeyText.appInfo(b)
                                AppKey(
                                    info.name, Glyphs.swatch(info.swatch), rememberKeyAction(b), KeyText.description(b),
                                    Modifier.testTag(keyTag(b)), height = 48.dp, clickMode = true,
                                )
                            } else {
                                MoreLabelledKey(b)
                            }
                        }
                    }
                    else -> FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) { keys.filterNotNull().forEach { MoreLabelledKey(it) } }
                }
            }
        }
    }
}

@Composable
private fun MoreLabelledKey(b: RemoteButton) {
    if (Keys.isApp(b.key)) {
        val info = KeyText.appInfo(b)
        AppKey(info.name, Glyphs.swatch(info.swatch), rememberKeyAction(b), KeyText.description(b), Modifier.testTag(keyTag(b)), height = 48.dp, clickMode = true)
        return
    }
    val glyph = Glyphs.forKey(b.key)
    LabelledKey(
        KeyText.label(b), rememberKeyAction(b), Modifier.testTag(keyTag(b)),
        glyph = glyph, description = KeyText.description(b), clickMode = true,
        minWidth = 0.dp, horizontalPadding = if (glyph != null) 16.dp else 18.dp,
    )
}

/** Filter normalisation: lowercase, no diacritics, no spaces or punctuation, & → and. */
internal fun normalize(s: String): String =
    Normalizer.normalize(s.lowercase().replace("&", "and"), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("[^\\p{L}\\p{N}+]"), "")

/**
 * 6.6 Remotes sheet: "Remotes" + "Edit"; one 72dp row per remote (device circle, name, brand; the
 * current one inverted with a check); then "Add device" and "Settings".
 */
@Composable
fun RemotesSheet(
    visible: Boolean,
    remotes: List<SavedRemote>,
    currentId: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onEdit: () -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
) {
    val c = Infra.colors
    InfraSheet(
        visible, onDismiss, title = stringResource(R.string.sheet_remotes_title), tag = "sheet_remotes",
        headerAction = { SheetTextAction(stringResource(R.string.sheet_remotes_edit), onEdit, tag = "remotes_edit") },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            remotes.forEachIndexed { i, r ->
                if (i > 0) Hairline(start = 76.dp)
                val current = r.id == currentId
                ListRow(
                    title = r.name,
                    subtitle = r.brandName,
                    modifier = Modifier.testTag("remote_row_${r.id}"),
                    leading = { LeadingCircle(Glyphs.device(r.category), inverted = current) },
                    trailing = if (current) ({ Glyph(R.drawable.ic_check, c.ink) }) else null,
                    onClick = { onSelect(r.id) },
                )
            }
            Spacer(Modifier.height(8.dp))
            Hairline()
            ListRow(
                stringResource(R.string.row_add_device),
                Modifier.testTag("remotes_add"),
                minHeight = 72.dp, // as in the mockup (design QA L2)
                leading = { LeadingCircle(R.drawable.ic_plus, outlined = true) },
                onClick = onAdd,
            )
            Hairline()
            ListRow(
                stringResource(R.string.row_settings),
                Modifier.testTag("remotes_settings"),
                leading = {
                    androidx.compose.foundation.layout.Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Glyph(R.drawable.ic_settings, c.ink2)
                    }
                },
                onClick = onSettings,
            )
        }
    }
}
