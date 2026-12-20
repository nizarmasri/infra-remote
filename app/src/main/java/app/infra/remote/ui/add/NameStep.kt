package app.infra.remote.ui.add

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import app.infra.remote.ui.theme.KeyTextScale
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.infra.remote.R
import app.infra.remote.ui.kit.ButtonStyle
import app.infra.remote.ui.kit.FieldVariant
import app.infra.remote.ui.kit.FlowAppBar
import app.infra.remote.ui.kit.InfraButton
import app.infra.remote.ui.kit.LocalHaptics
import app.infra.remote.ui.kit.SearchField
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType

private val rooms = listOf(R.string.room_living, R.string.room_bedroom, R.string.room_kitchen, R.string.room_office, R.string.room_kids)

/**
 * Step 4, Name (DESIGN.md 6.13): name field prefilled "{Brand} {short type}" (not focused), room chips,
 * "Save remote" at the bottom (above the keyboard when it is open). [saving] disables the button while
 * the snapshot is taken so a double tap cannot add two remotes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NameStep(
    brandName: String,
    shortType: String,
    stepLabel: String?,
    saving: Boolean,
    onBack: () -> Unit,
    onSave: (name: String) -> Unit,
) {
    val c = Infra.colors
    val haptics = LocalHaptics.current
    val armed = rememberArmedGate()
    val keyboard = LocalSoftwareKeyboardController.current
    val default = NameSuggest.brandDefault(brandName, shortType)
    var name by rememberSaveable(brandName) { mutableStateOf(default) }
    var room by rememberSaveable(brandName) { mutableIntStateOf(-1) }
    val roomNames = rooms.map { stringResource(it) }
    val canSave = NameSuggest.tidy(name).isNotEmpty() && !saving

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .testTag("screen_add_name"),
    ) {
        FlowAppBar(onNav = onBack, step = stepLabel)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            StepTitle(stringResource(R.string.name_title))
            Column(Modifier.padding(horizontal = 20.dp)) {
                SearchField(
                    value = name,
                    onValueChange = {
                        name = it
                        room = -1
                    },
                    placeholder = default,
                    variant = FieldVariant.Name,
                    imeAction = ImeAction.Done,
                    onImeAction = {
                        keyboard?.hide()
                        if (canSave) onSave(NameSuggest.tidy(name))
                    },
                    capitalization = KeyboardCapitalization.Sentences,
                    tag = "add_name_field",
                )
                BasicText(
                    stringResource(R.string.name_rooms).uppercase(),
                    style = InfraType.micro.copy(color = c.ink3),
                    modifier = Modifier.padding(start = 2.dp, top = 24.dp, bottom = 12.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    roomNames.forEachIndexed { i, r ->
                        RoomChip(
                            label = r,
                            selected = room == i,
                            onClick = {
                                haptics.segmentTick()
                                if (room == i) {
                                    room = -1
                                    name = default
                                } else {
                                    room = i
                                    name = NameSuggest.room(r, shortType)
                                }
                            },
                            tag = "add_room_$i",
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
        InfraButton(
            stringResource(R.string.name_save),
            onClick = {
                // Save sits where "All worked" was: the second tap of a double tap must not save (QA m3).
                if (armed.open()) {
                    keyboard?.hide()
                    onSave(NameSuggest.tidy(name))
                }
            },
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            style = ButtonStyle.Primary,
            enabled = canSave,
            tag = "add_save",
        )
    }
}

/**
 * Room chip of the Name step (4.13 metrics as in the mockup): a 40dp pill, 16dp text padding, the key
 * style without letter-spacing, so the five rooms wrap 4 + 1 at 411dp. The layout is 40dp tall (rows 8dp
 * apart); Compose still extends the touch target to 48dp.
 */
@Composable
private fun RoomChip(label: String, selected: Boolean, onClick: () -> Unit, tag: String) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill = when {
        selected -> c.selected
        pressed -> c.keyPressed
        else -> c.key
    }
    Box(
        Modifier
            .height(40.dp)
            .testTag(tag)
            .semantics { this.selected = selected }
            .background(fill, CircleShape)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        KeyTextScale {
            BasicText(label, style = InfraType.key.copy(color = if (selected) c.onSelected else c.ink, letterSpacing = 0.sp), maxLines = 1)
        }
    }
}

