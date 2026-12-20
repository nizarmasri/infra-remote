package app.infra.remote.debug

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.Keys
import app.infra.core.ProtocolCommand
import app.infra.core.RemoteButton
import app.infra.core.RemoteDefinition
import app.infra.core.sample.SampleLibrary

/**
 * Hand-built code sets that reproduce the mockups (SampleLibrary's shapes do not), plus odd ones
 * for layout checks. Debug harness and JVM tests only. Commands are real Samsung (NECx2 7/7)
 * frames so presses render to valid patterns.
 */
object Fixtures {

    private fun s(f: Int) = ProtocolCommand("NECx2", 7, 7, f)
    private var next = 0
    private fun k(id: String) = RemoteButton(id, Keys.label(id) ?: id, s((next++) % 256))
    private fun c(label: String) = RemoteButton("", label, s((next++) % 256))

    private val digits = listOf(
        Keys.DIGIT_1, Keys.DIGIT_2, Keys.DIGIT_3, Keys.DIGIT_4, Keys.DIGIT_5,
        Keys.DIGIT_6, Keys.DIGIT_7, Keys.DIGIT_8, Keys.DIGIT_9, Keys.DIGIT_0,
    )

    private fun tvCore(apps: List<String>): List<RemoteButton> = buildList {
        add(k(Keys.POWER)); add(k(Keys.INPUT))
        apps.forEach { add(k(it)) }
        listOf(Keys.UP, Keys.DOWN, Keys.LEFT, Keys.RIGHT, Keys.OK, Keys.BACK, Keys.HOME, Keys.MENU).forEach { add(k(it)) }
        listOf(Keys.VOL_UP, Keys.VOL_DOWN, Keys.MUTE, Keys.CH_UP, Keys.CH_DOWN).forEach { add(k(it)) }
        digits.forEach { add(k(it)) }
        add(k(Keys.CH_PREV)); add(k(Keys.ENTER))
    }

    /** The More-sheet mockup's extra keys. */
    private fun tvExtras(): List<RemoteButton> = buildList {
        listOf(Keys.PREVIOUS, Keys.REWIND, Keys.PLAY_PAUSE, Keys.FAST_FORWARD, Keys.NEXT, Keys.STOP, Keys.RECORD).forEach { add(k(it)) }
        listOf(Keys.RED, Keys.GREEN, Keys.YELLOW, Keys.BLUE).forEach { add(k(it)) }
        listOf(Keys.INPUT_TV, Keys.INPUT_HDMI1, Keys.INPUT_HDMI2, Keys.INPUT_HDMI3, Keys.INPUT_AV, Keys.INPUT_USB).forEach { add(k(it)) }
        listOf(Keys.ASPECT, Keys.EXIT, Keys.GUIDE, Keys.INFO, Keys.PICTURE_MODE, Keys.PIP, Keys.SLEEP, Keys.SOUND_MODE, Keys.SUBTITLE)
            .forEach { add(k(it)) }
        add(c("E-Manual")); add(c("3D")); add(c("Ambient"))
    }

    /** tv-rich mockup: 4 apps (2×2), d-pad, Back/Home/Menu, VOL · Mute · keypad · CH; More as more-keys mock. */
    val samsung: ButtonRemote by lazy {
        ButtonRemote(tvCore(listOf(Keys.APP_NETFLIX, Keys.APP_YOUTUBE, Keys.APP_PRIME_VIDEO, Keys.APP_DISNEY)) + tvExtras())
    }

    /** tv-rich-three: the Samsung reference case, Netflix · YouTube · Prime. */
    val three: ButtonRemote by lazy {
        ButtonRemote(tvCore(listOf(Keys.APP_NETFLIX, Keys.APP_YOUTUBE, Keys.APP_PRIME_VIDEO)) + tvExtras())
    }

    /** tv-sparse: Power, Input, digits with −/−− and Last, Exit, Menu, VOL · Mute · CH. */
    val sparse: ButtonRemote by lazy {
        ButtonRemote(
            buildList {
                add(k(Keys.POWER)); add(k(Keys.INPUT))
                digits.forEach { add(k(it)) }
                add(k(Keys.DIGIT_DASH)); add(k(Keys.CH_PREV)); add(k(Keys.EXIT)); add(k(Keys.MENU))
                listOf(Keys.VOL_UP, Keys.VOL_DOWN, Keys.MUTE, Keys.CH_UP, Keys.CH_DOWN).forEach { add(k(it)) }
            },
        )
    }

    /** generic mockup: soundbar with sound modes, media row, VOL · Mute · BASS, a few More keys. */
    val soundbar: ButtonRemote by lazy {
        ButtonRemote(
            listOf(
                k(Keys.POWER), k(Keys.INPUT), c("Movie"), c("Music"), k(Keys.NIGHT_MODE), c("Clear voice"),
                k(Keys.SURROUND), k(Keys.INPUT_BLUETOOTH), k(Keys.INPUT_OPTICAL), k(Keys.INPUT_HDMI1), c("Dimmer"),
                k(Keys.PREVIOUS), k(Keys.PLAY_PAUSE), k(Keys.NEXT),
                k(Keys.VOL_UP), k(Keys.VOL_DOWN), k(Keys.MUTE), k(Keys.BASS_UP), k(Keys.BASS_DOWN),
            ),
        )
    }

    /** Projector: d-pad + Menu/Back, VOL · ZOOM, features. */
    val projector: ButtonRemote by lazy {
        ButtonRemote(
            listOf(
                k(Keys.POWER), k(Keys.INPUT), k(Keys.UP), k(Keys.DOWN), k(Keys.LEFT), k(Keys.RIGHT), k(Keys.OK),
                k(Keys.MENU), k(Keys.BACK), k(Keys.VOL_UP), k(Keys.VOL_DOWN), k(Keys.ZOOM_IN), k(Keys.ZOOM_OUT),
                k(Keys.BLANK), k(Keys.FREEZE), k(Keys.KEYSTONE_UP), k(Keys.KEYSTONE_DOWN), k(Keys.ASPECT), c("Eco"),
            ),
        )
    }

    /** Fan: power, speed rocker, features. */
    val fan: ButtonRemote by lazy {
        ButtonRemote(
            listOf(
                k(Keys.POWER), k(Keys.FAN_SPEED_UP), k(Keys.FAN_SPEED_DOWN), k(Keys.OSCILLATE), k(Keys.TIMER),
                k(Keys.FAN_MODE), k(Keys.LIGHT), c("Ionizer"),
            ),
        )
    }

    /** TV box: apps, d-pad, media row, nav, VOL/CH, digits. */
    val box: ButtonRemote by lazy {
        ButtonRemote(
            buildList {
                add(k(Keys.POWER)); add(k(Keys.APP_NETFLIX)); add(k(Keys.APP_YOUTUBE))
                listOf(Keys.UP, Keys.DOWN, Keys.LEFT, Keys.RIGHT, Keys.OK, Keys.BACK, Keys.HOME, Keys.MENU).forEach { add(k(it)) }
                listOf(Keys.REWIND, Keys.PLAY_PAUSE, Keys.FAST_FORWARD, Keys.VOL_UP, Keys.VOL_DOWN, Keys.MUTE, Keys.CH_UP, Keys.CH_DOWN).forEach { add(k(it)) }
                listOf(Keys.GUIDE, Keys.INFO, Keys.RECORD, Keys.SUBTITLE, Keys.RED, Keys.GREEN).forEach { add(k(it)) }
            },
        )
    }

    /** Odd set: split power, CH up only, no OK, eight apps (→ "More apps"). */
    val odd: ButtonRemote by lazy {
        ButtonRemote(
            listOf(
                k(Keys.POWER_ON), k(Keys.POWER_OFF), k(Keys.UP), k(Keys.DOWN), k(Keys.LEFT), k(Keys.RIGHT),
                k(Keys.EXIT), k(Keys.GUIDE), k(Keys.VOL_UP), k(Keys.VOL_DOWN), k(Keys.CH_UP),
                k(Keys.APP_NETFLIX), k(Keys.APP_YOUTUBE), k(Keys.APP_PRIME_VIDEO), k(Keys.APP_DISNEY),
                k(Keys.APP_MAX), k(Keys.APP_HULU), k(Keys.APP_SPOTIFY), RemoteButton("APP_CRUNCHYROLL", "Crunchyroll", s(250)),
            ),
        )
    }

    /** Two keys only (simple column). */
    val minimal: ButtonRemote by lazy { ButtonRemote(listOf(k(Keys.POWER), k(Keys.MUTE))) }

    val buttonFixtures: Map<String, Pair<ButtonRemote, DeviceCategory>> by lazy {
        mapOf(
            "samsung" to (samsung to DeviceCategory.TV),
            "rich" to (samsung to DeviceCategory.TV),
            "three" to (three to DeviceCategory.TV),
            "sparse" to (sparse to DeviceCategory.TV),
            "soundbar" to (soundbar to DeviceCategory.AUDIO),
            "generic" to (soundbar to DeviceCategory.AUDIO),
            "projector" to (projector to DeviceCategory.PROJECTOR),
            "fan" to (fan to DeviceCategory.FAN),
            "box" to (box to DeviceCategory.MEDIA_BOX),
            "odd" to (odd to DeviceCategory.TV),
            "minimal" to (minimal to DeviceCategory.TV),
        )
    }

    /** SampleLibrary code sets by ref (e.g. "smp-lg-1", "smp-daikin-1"). */
    fun sample(category: DeviceCategory, ref: String): RemoteDefinition = SampleLibrary().load(category, ref)
}
