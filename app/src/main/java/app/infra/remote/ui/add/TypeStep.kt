package app.infra.remote.ui.add

import app.infra.remote.ui.theme.KeyTextScale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.infra.remote.ui.kit.animatePressColor
import app.infra.remote.ui.kit.animatePressScale
import app.infra.remote.ui.theme.InfraType
import app.infra.remote.ui.theme.Shapes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.infra.core.DeviceCategory
import app.infra.remote.R
import app.infra.remote.ui.kit.FlowAppBar
import app.infra.remote.ui.kit.Glyph
import app.infra.remote.ui.kit.Hairline
import app.infra.remote.ui.kit.LeadingCircle
import app.infra.remote.ui.kit.ListRow
import app.infra.remote.ui.kit.NavIcon
import app.infra.remote.ui.kit.SectionLabel
import app.infra.remote.ui.remote.Glyphs
import app.infra.remote.ui.remote.TypeNames
import app.infra.remote.ui.theme.Dp
import app.infra.remote.ui.theme.Infra
import java.text.NumberFormat

/** Library brand counts as shown on tiles and in the search placeholder (DESIGN.md 6.10, 8.3). */
internal fun brandCountLabel(count: Int?): String? = when {
    count == null || count <= 0 -> null
    count < 10 -> NumberFormat.getIntegerInstance().format(count)
    else -> NumberFormat.getIntegerInstance().format(count / 10 * 10)
}

private val otherTypes = listOf(DeviceCategory.MEDIA_BOX, DeviceCategory.AUDIO, DeviceCategory.PROJECTOR, DeviceCategory.FAN)

/**
 * 4.21 type tile (152dp, radius 24, key fill, 32dp glyph, label + caption bottom-left), like the kit's
 * TypeTile but the label may wrap to two lines and the tile grows with the font size: "Air conditioner"
 * otherwise truncates at 360dp or at 1.3x font scale.
 */
@Composable
private fun WrappingTypeTile(
    glyph: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
    tag: String? = null,
) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill by animatePressColor(pressed, c.key, c.keyPressed)
    val scale by animatePressScale(pressed, 0.97f)
    Column(
        modifier
            .fillMaxHeight()
            .heightIn(min = 152.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(fill, Shapes.tile)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Glyph(glyph, c.ink, size = 32.dp)
        Column(Modifier.padding(top = 16.dp)) {
            // Half-width tiles: the label follows the font size up to the keys' limit (1.3x), then wraps to two
            // lines, so "Air conditioner" never ellipsizes at 2.0x (QA p10).
            KeyTextScale {
                BasicText(label, style = InfraType.heading.copy(color = c.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (caption != null) BasicText(caption, style = InfraType.caption.copy(color = c.ink2), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Step 1, Type (DESIGN.md 6.10). [counts] = brands per category (null while loading or unknown). */
@Composable
internal fun TypeStep(
    counts: Map<DeviceCategory, Int>?,
    onClose: () -> Unit,
    onPick: (DeviceCategory) -> Unit,
) {
    val c = Infra.colors
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().testTag("screen_add_type")) {
        FlowAppBar(onNav = onClose, icon = NavIcon.Close, step = stringResource(R.string.add_step, 1))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            StepTitle(stringResource(R.string.add_type_title))
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (cat in listOf(DeviceCategory.TV, DeviceCategory.AC)) {
                    WrappingTypeTile(
                        glyph = Glyphs.device(cat),
                        label = stringResource(TypeNames.long(cat)),
                        onClick = { onPick(cat) },
                        modifier = Modifier.weight(1f),
                        caption = brandCountLabel(counts?.get(cat))?.let { stringResource(R.string.add_type_brands, it) },
                        tag = "add_type_${cat.id}",
                    )
                }
            }
            SectionLabel(stringResource(R.string.add_type_other))
            otherTypes.forEachIndexed { i, cat ->
                if (i > 0) Hairline(start = 76.dp)
                ListRow(
                    title = stringResource(TypeNames.long(cat)),
                    modifier = Modifier.testTag("add_type_${cat.id}"),
                    leading = { LeadingCircle(Glyphs.device(cat)) },
                    trailing = { Glyph(R.drawable.ic_chevron_right, c.ink3, size = Dp.glyphSm) },
                    onClick = { onPick(cat) },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
