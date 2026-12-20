package app.infra.remote.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Spacing, radius and size tokens (dp) from tokens.css. Compact (< 380dp wide) values via [compact]. */
object Dp {
    val s1 = 4.dp
    val s2 = 8.dp
    val s3 = 12.dp
    val s4 = 16.dp
    val s5 = 20.dp
    val s6 = 24.dp
    val s8 = 32.dp
    val s10 = 40.dp
    val s12 = 48.dp
    val s16 = 64.dp

    val margin = 20.dp
    val marginCompact = 16.dp

    val key = 60.dp
    val keyCompact = 56.dp
    val keyLg = 72.dp
    val keySm = 48.dp
    val rockerW = 64.dp
    val rockerH = 176.dp
    val rockerWCompact = 60.dp
    val rockerHCompact = 160.dp
    val dpadOk = 92.dp
    val app = 52.dp
    val appCompact = 48.dp
    val header = 56.dp
    val row = 64.dp
    val rowLg = 72.dp
    val field = 52.dp
    val button = 56.dp
    val glyph = 24.dp
    val glyphLg = 28.dp
    val glyphSm = 20.dp
    val glyphXs = 18.dp
    val led = 8.dp
    val swatch = 10.dp
    val hairline = 1.dp

    /** Below this width the compact overrides apply. */
    val compactBelow = 380.dp
}

object Shapes {
    val round = RoundedCornerShape(percent = 50)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val dialog = RoundedCornerShape(28.dp)
    val tile = RoundedCornerShape(24.dp)
    val field = RoundedCornerShape(18.dp)
    val fieldSmall = RoundedCornerShape(14.dp)
    val group = RoundedCornerShape(20.dp)
    val swatch = RoundedCornerShape(3.dp)
    val snackbar = RoundedCornerShape(16.dp)
}

/** Motion tokens (ms) and easings, DESIGN.md 3.5. */
object Motion {
    const val pressIn = 40
    const val release = 160
    const val ledHold = 90
    const val ledDecay = 260
    const val fade = 150
    const val sheet = 300
    const val step = 280
    const val digit = 200

    val emphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val linearOutSlowIn = LinearOutSlowInEasing
    val fastOutSlowIn = FastOutSlowInEasing
    val fastOutLinearIn = FastOutLinearInEasing

    /** Hold-to-repeat cadence (DESIGN.md 3.7): first step after 400ms, then every 110ms. */
    const val repeatDelay = 400L
    const val repeatInterval = 110L
}
