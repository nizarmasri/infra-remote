package app.infra.remote.ui.settings

import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.toggleableState
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.annotation.RawRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.infra.remote.BuildConfig
import app.infra.remote.LocalServices
import app.infra.remote.R
import app.infra.remote.data.TempUnit
import app.infra.remote.data.ThemeMode
import app.infra.remote.ui.kit.FlowAppBar
import app.infra.remote.ui.kit.Glyph
import app.infra.remote.ui.kit.Hairline
import app.infra.remote.ui.kit.ListRow
import app.infra.remote.ui.kit.LocalHaptics
import app.infra.remote.ui.kit.PageTitle
import app.infra.remote.ui.kit.SectionLabel
import app.infra.remote.ui.kit.SegmentOption
import app.infra.remote.ui.kit.Segmented
import app.infra.remote.ui.kit.Toggle
import app.infra.remote.ui.theme.Dp
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Settings (DESIGN.md 6.15): vibrate, theme, temperature unit, About rows, free-app footer. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenSources: () -> Unit, onOpenLicences: () -> Unit) {
    val c = Infra.colors
    val settings = LocalServices.current.settings
    val haptics = LocalHaptics.current
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("screen_settings")) {
        FlowAppBar(onNav = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            PageTitle(stringResource(R.string.settings_title))
            val vibrate = stringResource(R.string.settings_vibrate)
            val onText = stringResource(R.string.cd_on)
            val offText = stringResource(R.string.cd_off)
            val toggleVibrate = {
                val on = !settings.haptics
                // Feel the switch either way: tick before turning haptics off, after turning on.
                if (!on) haptics.toggle(false)
                settings.haptics = on
                if (on) haptics.toggle(true)
            }
            // The whole row is the switch (QA m8): a tap anywhere toggles, TalkBack reads one switch node.
            ListRow(
                title = vibrate,
                subtitle = stringResource(R.string.settings_vibrate_sub),
                modifier = Modifier.testTag("settings_vibrate").semantics(mergeDescendants = true) {
                    toggleableState = ToggleableState(settings.haptics)
                    stateDescription = if (settings.haptics) onText else offText
                },
                onClick = toggleVibrate,
                role = Role.Switch,
                trailing = {
                    Toggle(
                        checked = settings.haptics,
                        onCheckedChange = { toggleVibrate() },
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                },
            )
            Hairline()
            SettingRow(stringResource(R.string.settings_theme)) {
                val modes = listOf(ThemeMode.AUTO, ThemeMode.DARK, ThemeMode.LIGHT)
                Segmented(
                    options = listOf(
                        SegmentOption(stringResource(R.string.settings_theme_auto), tag = "settings_theme_auto"),
                        SegmentOption(stringResource(R.string.settings_theme_dark), tag = "settings_theme_dark"),
                        SegmentOption(stringResource(R.string.settings_theme_light), tag = "settings_theme_light"),
                    ),
                    selectedIndex = modes.indexOf(settings.theme),
                    onSelect = { i ->
                        if (modes[i] != settings.theme) haptics.segmentTick()
                        settings.theme = modes[i]
                    },
                    modifier = Modifier.width(196.dp),
                    height = 48.dp,
                    visualHeight = 40.dp,
                )
            }
            Hairline()
            SettingRow(stringResource(R.string.settings_temp)) {
                val units = listOf(TempUnit.CELSIUS, TempUnit.FAHRENHEIT)
                Segmented(
                    options = listOf(
                        SegmentOption(stringResource(R.string.settings_temp_c), tag = "settings_temp_c"),
                        SegmentOption(stringResource(R.string.settings_temp_f), tag = "settings_temp_f"),
                    ),
                    selectedIndex = units.indexOf(settings.tempUnit),
                    onSelect = { i ->
                        if (units[i] != settings.tempUnit) haptics.segmentTick()
                        settings.tempUnit = units[i]
                    },
                    modifier = Modifier.width(128.dp),
                    height = 48.dp,
                    visualHeight = 40.dp,
                )
            }
            SectionLabel(stringResource(R.string.settings_about))
            ListRow(
                title = stringResource(R.string.settings_sources),
                modifier = Modifier.testTag("settings_sources"),
                trailing = { Glyph(R.drawable.ic_chevron_right, c.ink3, size = Dp.glyphSm) },
                onClick = onOpenSources,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.settings_licences),
                modifier = Modifier.testTag("settings_licences"),
                trailing = { Glyph(R.drawable.ic_chevron_right, c.ink3, size = Dp.glyphSm) },
                onClick = onOpenLicences,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.settings_version),
                modifier = Modifier.testTag("settings_version"),
                trailing = { BasicText(BuildConfig.VERSION_NAME, style = InfraType.body.copy(color = c.ink3)) },
            )
            BasicText(
                stringResource(R.string.settings_footer),
                style = InfraType.caption.copy(color = c.ink3),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 32.dp),
            )
        }
    }
}

/** A 72dp settings row: title left, a control right (segmented control). */
@Composable
private fun SettingRow(title: String, control: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dp.rowLg).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BasicText(title, style = InfraType.rowTitle.copy(color = Infra.colors.ink), modifier = Modifier.weight(1f))
        control()
    }
}

/** "Where the codes come from": a plain page crediting the bundled IR databases, links open the browser. */
@Composable
fun SourcesScreen(onBack: () -> Unit) {
    val c = Infra.colors
    val resources = LocalResources.current
    BackHandler { onBack() }
    val blocks by produceState<List<CreditBlock>>(emptyList()) {
        value = withContext(Dispatchers.IO) { CreditsText.parseSources(readRaw(resources, R.raw.credits_sources)) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("screen_sources")) {
        FlowAppBar(onNav = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            PageTitle(stringResource(R.string.settings_sources))
            for ((i, b) in blocks.withIndex()) {
                when (b) {
                    is CreditBlock.Section -> SectionLabel(b.text, top = if (i == 0) 8.dp else 32.dp, bottom = 0.dp)
                    is CreditBlock.Heading -> BasicText(
                        b.text,
                        style = InfraType.heading.copy(color = c.ink),
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp).semantics { heading() },
                    )
                    is CreditBlock.Paragraph -> LinkedText(
                        b.text,
                        style = InfraType.body.copy(color = c.ink2),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** "Open-source licences": one row per component, tap to read the full licence text. */
@Composable
fun LicencesScreen(onBack: () -> Unit) {
    val resources = LocalResources.current
    BackHandler { onBack() }
    val entries by produceState<List<LicenceEntry>>(emptyList()) {
        value = withContext(Dispatchers.IO) { CreditsText.parseLicences(readRaw(resources, R.raw.credits_licences)) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("screen_licences")) {
        FlowAppBar(onNav = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            PageTitle(stringResource(R.string.settings_licences))
            entries.forEachIndexed { i, e ->
                if (i > 0) Hairline()
                LicenceItem(e, i)
            }
        }
    }
}

/** Raw resources the licences file may reference (explicit ids so resource shrinking keeps them). */
private val rawTexts: Map<String, Int> = mapOf(
    "licence_ofl" to R.raw.licence_ofl,
    "licence_lucide" to R.raw.licence_lucide,
    "licence_apache" to R.raw.licence_apache,
)

@Composable
private fun LicenceItem(entry: LicenceEntry, index: Int) {
    val c = Infra.colors
    val resources = LocalResources.current
    var open by rememberSaveable(entry.name, index) { mutableStateOf(false) }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(200), label = "chevron")
    Column(Modifier.fillMaxWidth().animateContentSize(tween(200))) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Dp.rowLg)
                .background(if (pressed) c.key else Color.Transparent)
                .testTag("licence_$index")
                .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                .clickable(source, indication = null, role = Role.Button) { open = !open }
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(entry.name, style = InfraType.rowTitle.copy(color = c.ink))
                if (entry.summary.isNotEmpty()) BasicText(entry.summary, style = InfraType.caption.copy(color = c.ink2))
            }
            Glyph(R.drawable.ic_chevron_down, c.ink3, Modifier.rotate(turn), size = Dp.glyphSm)
        }
        if (open) {
            val text by produceState<String?>(entry.inline, entry.raw) {
                val id = entry.raw?.let { rawTexts[it] }
                if (id != null) value = withContext(Dispatchers.IO) { readRaw(resources, id) }
            }
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (p in CreditsText.reflow(text.orEmpty())) {
                    LinkedText(p, style = InfraType.caption.copy(color = c.ink2))
                }
            }
        }
    }
}

/** Text whose URLs are tappable links (ink, underlined; never the signal colour) opening the browser. */
@Composable
private fun LinkedText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val c = Infra.colors
    val context = LocalContext.current
    val annotated: AnnotatedString = remember(text, c) {
        buildAnnotatedString {
            append(text)
            val linkStyle = TextLinkStyles(SpanStyle(color = c.ink, textDecoration = TextDecoration.Underline))
            for (r in CreditsText.links(text)) {
                val url = text.substring(r.first, r.last + 1)
                addLink(
                    LinkAnnotation.Url(url, linkStyle) { openUrl(context, url) },
                    r.first,
                    r.last + 1,
                )
            }
        }
    }
    BasicText(annotated, style = style, modifier = modifier)
}

private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser installed: nothing sensible to do.
    }
}

private fun readRaw(resources: Resources, @RawRes id: Int): String =
    resources.openRawResource(id).bufferedReader(Charsets.UTF_8).use { it.readText() }
