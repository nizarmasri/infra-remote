package app.infra.remote.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** Entry point to the design tokens inside composables: `Infra.colors.ink`, `Infra.type.heading`. */
object Infra {
    val colors: InfraColors
        @Composable @ReadOnlyComposable get() = LocalInfraColors.current
    val type: InfraType get() = InfraType
}

/** True when the system animator duration scale is 0 (DESIGN.md 3.5 "Reduce motion"). */
val LocalReduceMotion = compositionLocalOf { false }

@Composable
fun InfraTheme(dark: Boolean, reduceMotion: Boolean = false, content: @Composable () -> Unit) {
    val colors = if (dark) InfraDark else InfraLight
    val selection = remember(colors) {
        TextSelectionColors(handleColor = colors.signal, backgroundColor = colors.signal.copy(alpha = 0.3f))
    }
    CompositionLocalProvider(
        LocalInfraColors provides colors,
        LocalIndication provides NoIndication,
        LocalTextSelectionColors provides selection,
        LocalReduceMotion provides reduceMotion,
        content = content,
    )
}

/**
 * Text inside keys (labelled keys, app keys, segments, chips, rocker labels, number-pad digits) scales
 * with the system font size up to 1.3x and no further (DESIGN.md 3.2). Wrap such text in this.
 */
@Composable
fun KeyTextScale(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    if (d.fontScale <= MAX_KEY_FONT_SCALE) {
        content()
    } else {
        CompositionLocalProvider(LocalDensity provides Density(d.density, MAX_KEY_FONT_SCALE), content = content)
    }
}

const val MAX_KEY_FONT_SCALE = 1.3f

/** Ripples are off everywhere (DESIGN.md 3.1): pressed states are drawn by each component. */
object NoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun hashCode(): Int = 7
    override fun equals(other: Any?): Boolean = other === this
}
