package app.infra.remote.ui.remote.layout

import app.infra.core.Keys
import app.infra.core.ProtocolCommand
import app.infra.core.RemoteButton
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Font
import java.awt.font.FontRenderContext
import java.awt.font.TextAttribute
import java.io.File

/**
 * App key faces against the real font (Host Grotesk SemiBold, kerning on). Rules (design QA M1):
 * - every face fits a three-across key at 360dp and font scale 1.0 at the 12sp auto-shrink floor
 *   (larger text may then ellipsize, as 4.7 allows), and at 412dp at 14sp or more;
 * - a shortened face is only used where the full name would not fit at 12sp (no initialisms, no
 *   needless truncation); the design's own short forms (Prime, Max, Rakuten) are kept.
 */
class AppLabelFitTest {

    private val base: Font by lazy {
        System.setProperty("java.awt.headless", "true")
        Font.createFont(Font.TRUETYPE_FONT, File("src/main/res/font/host_grotesk_semibold.ttf"))
    }
    private val frc = FontRenderContext(null, true, true)
    private fun width(text: String, sp: Float): Double =
        base.deriveFont(mapOf(TextAttribute.SIZE to sp, TextAttribute.KERNING to TextAttribute.KERNING_ON)).getStringBounds(text, frc).width

    /** Text room in a three-across app key: cell − 2×8 padding − 10 swatch − 10 gap. */
    private fun room3(screenDp: Float): Double = ((Metrics(screenDp).content - 2 * 8f) / 3 - 16f - 20f).toDouble()

    private val ids = (Keys.all.map { it.id }.filter { Keys.isApp(it) } + KeyText.namedAppIds).distinct()
    private fun info(id: String) = KeyText.appInfo(RemoteButton(id, "", ProtocolCommand("NEC1", 1, -1, 1)))
    private val designShorts = setOf(Keys.APP_PRIME_VIDEO, Keys.APP_MAX, Keys.APP_RAKUTEN)

    @Test
    fun everyFaceFitsThreeAcrossWithAutoShrink() {
        val tooWide360 = ids.map { it to info(it).short }.filter { width(it.second, 12f) > room3(360f) + 0.5 }
        val tooWide412 = ids.map { it to info(it).short }.filter { width(it.second, 14f) > room3(412f) + 0.5 }
        ids.forEach { println("AppLabelFit $it '${info(it).short}' 12sp=${"%.1f".format(width(info(it).short, 12f))}/${"%.1f".format(room3(360f))}") }
        assertTrue("faces too wide at 360dp even at 12sp: $tooWide360", tooWide360.isEmpty())
        assertTrue("faces too wide at 412dp at 14sp: $tooWide412", tooWide412.isEmpty())
    }

    @Test
    fun shortFacesOnlyWhereTheNameCannotFit() {
        val needless = ids.filter { it !in designShorts }.map(::info)
            .filter { it.short != it.name && width(it.name, 12f) <= room3(360f) + 0.5 }
            .map { "${it.name} -> ${it.short}" }
        assertTrue("shortened although the full name fits at 12sp: $needless", needless.isEmpty())
        assertTrue("Paramount+ is spelled out", info(Keys.APP_PARAMOUNT).short == "Paramount+")
    }

    @Test
    fun moreAppsCellFitsThreeAcrossWithoutGlyph() {
        val room = (Metrics(360f).content - 2 * 8f) / 3 - 16f
        assertTrue(width("More apps", 15f) <= room + 0.5)
    }

    @Test
    fun fullNamesFitTwoAcrossAt360() {
        val room = (Metrics(360f).content - 8f) / 2 - 36f
        val tooWide = ids.map { info(it).name }.filter { width(it, 15f) > room + 0.5 }
        assertTrue("full app names too wide for 360dp two-across: $tooWide", tooWide.isEmpty())
    }
}
