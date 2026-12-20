package app.infra.remote.ui.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.infra.remote.R
import app.infra.remote.data.SavedRemote
import app.infra.remote.ui.add.NameSuggest
import app.infra.remote.ui.kit.ButtonStyle
import app.infra.remote.ui.kit.FieldVariant
import app.infra.remote.ui.kit.Glyph
import app.infra.remote.ui.kit.Hairline
import app.infra.remote.ui.kit.InfraButton
import app.infra.remote.ui.kit.InfraSheet
import app.infra.remote.ui.kit.SearchField
import app.infra.remote.ui.theme.Infra
import app.infra.remote.ui.theme.InfraType
import kotlinx.coroutines.delay

/**
 * 6.14 Edit sheet: name field (focused, keyboard up), "{Brand} · {Type}", "Test buttons again",
 * "Delete remote", primary Save. Keeps the last remote while it animates closed.
 */
@Composable
internal fun EditRemoteSheet(
    remote: SavedRemote?,
    visible: Boolean,
    autoFocus: Boolean,
    onDismiss: () -> Unit,
    onSave: (id: String, name: String) -> Unit,
    onRetest: (id: String) -> Unit,
    onDelete: (id: String) -> Unit,
) {
    val c = Infra.colors
    val keyboard = LocalSoftwareKeyboardController.current
    var shown by remember { mutableStateOf(remote) }
    if (remote != null) shown = remote
    val r = shown

    // IME padding around the sheet: the kit sheet only pads for the navigation bar.
    Box(Modifier.fillMaxSize().imePadding()) {
        InfraSheet(
            visible = visible && r != null,
            onDismiss = {
                keyboard?.hide()
                onDismiss()
            },
            title = stringResource(R.string.edit_title),
            tag = "sheet_edit",
        ) {
            if (r == null) return@InfraSheet
            var name by rememberSaveable(r.id) { mutableStateOf(r.name) }
            val focus = remember { FocusRequester() }
            LaunchedEffect(r.id, visible, autoFocus) {
                if (visible && autoFocus) {
                    delay(120) // after the sheet starts rising
                    runCatching { focus.requestFocus() }
                }
            }
            val canSave = NameSuggest.tidy(name).isNotEmpty()
            fun save() {
                if (!canSave) return
                keyboard?.hide()
                onSave(r.id, NameSuggest.tidy(name))
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            ) {
                SearchField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = r.name,
                    variant = FieldVariant.Plain,
                    focusRequester = focus,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                    onImeAction = { save() },
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                    tag = "manage_edit_name",
                )
                BasicText(
                    remoteSubtitle(r),
                    style = InfraType.caption.copy(color = c.ink3),
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 12.dp, bottom = 20.dp),
                )
                Column(Modifier.padding(bottom = 16.dp)) {
                    SheetRow(
                        glyph = R.drawable.ic_restart,
                        title = stringResource(R.string.edit_retest),
                        subtitle = stringResource(R.string.edit_retest_sub),
                        color = c.ink,
                        tag = "manage_edit_retest",
                    ) {
                        keyboard?.hide()
                        onRetest(r.id)
                    }
                    Hairline(start = 40.dp, end = 0.dp)
                    SheetRow(
                        glyph = R.drawable.ic_delete,
                        title = stringResource(R.string.edit_delete),
                        subtitle = null,
                        color = c.signalInk,
                        tag = "manage_edit_delete",
                    ) {
                        keyboard?.hide()
                        onDelete(r.id)
                    }
                }
                InfraButton(
                    stringResource(R.string.edit_save),
                    onClick = { save() },
                    modifier = Modifier.fillMaxWidth(),
                    style = ButtonStyle.Primary,
                    enabled = canSave,
                    tag = "manage_edit_save",
                )
            }
        }
    }
}

/** A sheet action row: 24dp glyph without a circle (2dp inset), title (+ subtitle), [color] for danger. */
@Composable
private fun SheetRow(glyph: Int, title: String, subtitle: String?, color: Color, tag: String, onClick: () -> Unit) {
    val c = Infra.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(if (pressed) c.key else Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .testTag(tag)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Glyph(glyph, color)
        Column(Modifier.weight(1f)) {
            BasicText(title, style = InfraType.rowTitle.copy(color = color))
            if (subtitle != null) BasicText(subtitle, style = InfraType.caption.copy(color = c.ink2))
        }
    }
}
