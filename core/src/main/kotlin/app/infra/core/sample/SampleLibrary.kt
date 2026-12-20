package app.infra.core.sample

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.Brand
import app.infra.core.ButtonRemote
import app.infra.core.CodesetInfo
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.IrLibrary
import app.infra.core.Keys
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import app.infra.core.RemoteButton
import app.infra.core.RemoteDefinition

/**
 * A tiny hand-written library with realistic shapes. It exists so the UI can be built and tested
 * before (and independently of) the real bundled library, and it documents the contracts by
 * example. It is NOT the product data.
 */
class SampleLibrary : IrLibrary {

    override val categories: List<DeviceCategory> =
        listOf(DeviceCategory.TV, DeviceCategory.AC, DeviceCategory.AUDIO)

    private class Entry(val brand: String, val info: CodesetInfo, val definition: RemoteDefinition)

    private val entries: Map<DeviceCategory, List<Entry>> = mapOf(
        DeviceCategory.TV to listOf(
            Entry("samsung", CodesetInfo("smp-samsung-1", "Samsung TV 1", listOf("BN59-01315", "AA59-00786A", "UE55NU7100"), samsungTv.buttons.size, false), samsungTv),
            Entry("samsung", CodesetInfo("smp-samsung-2", "Samsung TV 2", emptyList(), sparseTv.buttons.size, false), sparseTv),
            Entry("lg", CodesetInfo("smp-lg-1", "LG TV 1", listOf("AKB75095308", "MR20GA"), lgTv.buttons.size, false), lgTv),
            Entry("sony", CodesetInfo("smp-sony-1", "Sony TV 1", listOf("RMT-TX100U"), sonyTv.buttons.size, false), sonyTv),
        ),
        DeviceCategory.AC to listOf(
            Entry("daikin", CodesetInfo("smp-daikin-1", "Daikin AC 1", listOf("FTXS25", "ARC433"), 300, true), SampleAc(swing = true)),
            Entry("gree", CodesetInfo("smp-gree-1", "Gree AC 1", emptyList(), 150, true), SampleAc(swing = false)),
            Entry("gree", CodesetInfo("smp-gree-2", "Gree AC 2", emptyList(), simpleAc.buttons.size, false), simpleAc),
        ),
        DeviceCategory.AUDIO to listOf(
            Entry("bose", CodesetInfo("smp-bose-1", "Bose soundbar 1", listOf("Solo 5"), soundbar.buttons.size, false), soundbar),
        ),
    )

    private val brandNames = mapOf(
        "samsung" to ("Samsung" to 100), "lg" to ("LG" to 95), "sony" to ("Sony" to 90),
        "daikin" to ("Daikin" to 80), "gree" to ("Gree" to 70), "bose" to ("Bose" to 60),
    )

    override fun brands(category: DeviceCategory): List<Brand> =
        entries[category].orEmpty().groupBy { it.brand }.map { (id, list) ->
            val (name, popularity) = brandNames.getValue(id)
            Brand(id, name, popularity, list.size)
        }.sortedWith(compareByDescending<Brand> { it.popularity }.thenBy { it.name })

    override fun codesets(category: DeviceCategory, brandId: String): List<CodesetInfo> =
        entries[category].orEmpty().filter { it.brand == brandId }.map { it.info }

    override fun load(category: DeviceCategory, ref: String): RemoteDefinition =
        entries[category].orEmpty().firstOrNull { it.info.ref == ref }?.definition
            ?: throw NoSuchElementException("Unknown code set $ref")

    override fun snapshot(category: DeviceCategory, ref: String): ByteArray {
        load(category, ref)
        return ref.toByteArray(Charsets.UTF_8)
    }

    override fun restore(category: DeviceCategory, snapshot: ByteArray): RemoteDefinition =
        load(category, String(snapshot, Charsets.UTF_8))

    private companion object {
        fun key(id: String, command: IrCommand) = RemoteButton(id, Keys.label(id) ?: id, command)
        fun custom(label: String, command: IrCommand) = RemoteButton("", label, command)

        /** Samsung TVs: IRP protocol NECx2 (what Flipper calls Samsung32), device 7, subdevice 7. */
        fun s(f: Int) = ProtocolCommand("NECx2", 7, 7, f)

        val samsungTv = ButtonRemote(
            listOf(
                key(Keys.POWER, s(2)), key(Keys.INPUT, s(1)), key(Keys.MUTE, s(15)),
                key(Keys.VOL_UP, s(7)), key(Keys.VOL_DOWN, s(11)),
                key(Keys.CH_UP, s(18)), key(Keys.CH_DOWN, s(16)), key(Keys.CH_PREV, s(19)), key(Keys.CH_LIST, s(107)),
                key(Keys.UP, s(96)), key(Keys.DOWN, s(97)), key(Keys.LEFT, s(101)), key(Keys.RIGHT, s(98)), key(Keys.OK, s(104)),
                key(Keys.BACK, s(88)), key(Keys.HOME, s(121)), key(Keys.MENU, s(26)), key(Keys.EXIT, s(45)),
                key(Keys.INFO, s(31)), key(Keys.GUIDE, s(79)), key(Keys.OPTIONS, s(75)),
                key(Keys.DIGIT_1, s(4)), key(Keys.DIGIT_2, s(5)), key(Keys.DIGIT_3, s(6)),
                key(Keys.DIGIT_4, s(8)), key(Keys.DIGIT_5, s(9)), key(Keys.DIGIT_6, s(10)),
                key(Keys.DIGIT_7, s(12)), key(Keys.DIGIT_8, s(13)), key(Keys.DIGIT_9, s(14)),
                key(Keys.DIGIT_0, s(17)), key(Keys.DIGIT_DASH, s(35)),
                key(Keys.PLAY, s(71)), key(Keys.PAUSE, s(74)), key(Keys.STOP, s(70)),
                key(Keys.REWIND, s(69)), key(Keys.FAST_FORWARD, s(72)), key(Keys.RECORD, s(73)),
                key(Keys.RED, s(108)), key(Keys.GREEN, s(20)), key(Keys.YELLOW, s(21)), key(Keys.BLUE, s(22)),
                key(Keys.APP_NETFLIX, s(243)), key(Keys.APP_PRIME_VIDEO, s(244)), key(Keys.APP_YOUTUBE, s(245)),
                key(Keys.APP_DISNEY, s(246)), key(Keys.APP_SAMSUNG_TV_PLUS, s(247)),
                key(Keys.POWER_ON, s(153)), key(Keys.POWER_OFF, s(152)),
                key(Keys.INPUT_HDMI1, s(233)), key(Keys.INPUT_HDMI2, s(190)), key(Keys.INPUT_TV, s(27)),
                key(Keys.SUBTITLE, s(37)), key(Keys.ASPECT, s(62)), key(Keys.PICTURE_MODE, s(40)),
                key(Keys.SOUND_MODE, s(43)), key(Keys.SLEEP, s(3)), key(Keys.TEXT, s(44)), key(Keys.PIP, s(32)),
                custom("E-Manual", s(63)), custom("Ambient", s(140)), custom("Eco sensor", s(119)),
                custom("AD/Subt.", s(39)), custom("Sports mode", s(141)), custom("3D", s(159)),
            ),
        )

        /** A deliberately sparse code set: no D-pad centre, no apps, no digits. */
        val sparseTv = ButtonRemote(
            listOf(
                key(Keys.POWER, s(2)), key(Keys.VOL_UP, s(7)), key(Keys.VOL_DOWN, s(11)), key(Keys.MUTE, s(15)),
                key(Keys.CH_UP, s(18)), key(Keys.CH_DOWN, s(16)), key(Keys.INPUT, s(1)), key(Keys.MENU, s(26)),
            ),
        )

        /** LG TVs: NEC1, device 4. */
        fun l(f: Int) = ProtocolCommand("NEC1", 4, -1, f)

        val lgTv = ButtonRemote(
            listOf(
                key(Keys.POWER, l(8)), key(Keys.INPUT, l(11)), key(Keys.MUTE, l(9)),
                key(Keys.VOL_UP, l(2)), key(Keys.VOL_DOWN, l(3)), key(Keys.CH_UP, l(0)), key(Keys.CH_DOWN, l(1)),
                key(Keys.UP, l(64)), key(Keys.DOWN, l(65)), key(Keys.LEFT, l(7)), key(Keys.RIGHT, l(6)), key(Keys.OK, l(68)),
                key(Keys.BACK, l(40)), key(Keys.HOME, l(124)), key(Keys.SETTINGS, l(67)), key(Keys.EXIT, l(91)),
                key(Keys.INFO, l(170)), key(Keys.GUIDE, l(169)),
                key(Keys.DIGIT_1, l(17)), key(Keys.DIGIT_2, l(18)), key(Keys.DIGIT_3, l(19)),
                key(Keys.DIGIT_4, l(20)), key(Keys.DIGIT_5, l(21)), key(Keys.DIGIT_6, l(22)),
                key(Keys.DIGIT_7, l(23)), key(Keys.DIGIT_8, l(24)), key(Keys.DIGIT_9, l(25)), key(Keys.DIGIT_0, l(16)),
                key(Keys.PLAY, l(176)), key(Keys.PAUSE, l(186)), key(Keys.STOP, l(177)),
                key(Keys.REWIND, l(143)), key(Keys.FAST_FORWARD, l(142)),
                key(Keys.RED, l(114)), key(Keys.GREEN, l(113)), key(Keys.YELLOW, l(99)), key(Keys.BLUE, l(97)),
                key(Keys.APP_NETFLIX, l(86)), key(Keys.APP_PRIME_VIDEO, l(92)),
                custom("Live TV", l(158)), custom("Energy saving", l(149)),
            ),
        )

        /** Sony TVs: Sony12, device 1. */
        fun y(f: Int) = ProtocolCommand("Sony12", 1, -1, f)

        val sonyTv = ButtonRemote(
            listOf(
                key(Keys.POWER, y(21)), key(Keys.INPUT, y(37)), key(Keys.MUTE, y(20)),
                key(Keys.VOL_UP, y(18)), key(Keys.VOL_DOWN, y(19)), key(Keys.CH_UP, y(16)), key(Keys.CH_DOWN, y(17)),
                key(Keys.UP, y(116)), key(Keys.DOWN, y(117)), key(Keys.LEFT, y(52)), key(Keys.RIGHT, y(51)), key(Keys.OK, y(101)),
                key(Keys.HOME, y(96)), key(Keys.INFO, y(58)),
                key(Keys.DIGIT_1, y(0)), key(Keys.DIGIT_2, y(1)), key(Keys.DIGIT_3, y(2)),
                key(Keys.DIGIT_4, y(3)), key(Keys.DIGIT_5, y(4)), key(Keys.DIGIT_6, y(5)),
                key(Keys.DIGIT_7, y(6)), key(Keys.DIGIT_8, y(7)), key(Keys.DIGIT_9, y(8)), key(Keys.DIGIT_0, y(9)),
                key(Keys.POWER_ON, y(46)), key(Keys.POWER_OFF, y(47)),
            ),
        )

        fun b(f: Int) = ProtocolCommand("NEC1", 186, 85, f)

        val soundbar = ButtonRemote(
            listOf(
                key(Keys.POWER, b(76)), key(Keys.VOL_UP, b(3)), key(Keys.VOL_DOWN, b(2)), key(Keys.MUTE, b(1)),
                key(Keys.INPUT_BLUETOOTH, b(129)), key(Keys.INPUT_OPTICAL, b(15)), key(Keys.INPUT_AUX, b(13)),
                key(Keys.BASS_UP, b(64)), key(Keys.BASS_DOWN, b(65)), custom("Dialogue mode", b(77)),
            ),
        )

        /** A fake but well-formed 38 kHz frame whose payload depends on [seed]. */
        fun fakeFrame(seed: Int): RawCommand {
            val bits = 48
            val pattern = IntArray(2 + bits * 2 + 2)
            pattern[0] = 9000; pattern[1] = 4500
            var x = seed * 2654435761L
            for (i in 0 until bits) {
                pattern[2 + i * 2] = 560
                pattern[3 + i * 2] = if ((x shr (i % 31)) and 1L == 1L) 1690 else 560
                if (i % 31 == 30) x = x * 6364136223846793005L + 1442695040888963407L
            }
            pattern[pattern.size - 2] = 560; pattern[pattern.size - 1] = 40000
            return RawCommand(38000, pattern)
        }

        /** "Simple" AC: only a handful of fixed captures, shown with the button layout. */
        val simpleAc = ButtonRemote(
            listOf(
                key(Keys.POWER_OFF, fakeFrame(1)), key(Keys.AC_COOL, fakeFrame(2)), key(Keys.AC_HEAT, fakeFrame(3)),
                key(Keys.AC_DRY, fakeFrame(4)), custom("Cool 18°", fakeFrame(5)), custom("Heat 28°", fakeFrame(6)),
            ),
        )
    }

    /** A stateful AC backed by procedurally generated fake frames. */
    private class SampleAc(swing: Boolean) : AcRemote {
        override val fahrenheit = false
        override val minTemperature = 16f
        override val maxTemperature = 30f
        override val temperatureStep = 1f
        override val modes = listOf(AcMode.COOL, AcMode.HEAT, AcMode.DRY, AcMode.FAN, AcMode.AUTO)
        override val fans = listOf("auto", "low", "mid", "high")
        override val swings = if (swing) listOf("off", "vertical") else emptyList()
        override val defaultState = AcState(true, AcMode.COOL, 24f, "auto", swings.firstOrNull() ?: "")

        override fun commandFor(state: AcState): IrCommand? {
            if (!state.power) return fakeFrame(999)
            val valid = nearestValid(state)
            if (valid != state) return null
            val seed = state.mode.ordinal * 100000 + (state.temperature * 2).toInt() * 100 +
                fans.indexOf(state.fan) * 10 + swings.indexOf(state.swing).coerceAtLeast(0)
            return fakeFrame(seed)
        }

        override fun nearestValid(state: AcState): AcState {
            val mode = if (state.mode in modes) state.mode else modes.first()
            val temp = Math.round(state.temperature.coerceIn(minTemperature, maxTemperature)).toFloat()
            val fan = if (state.fan in fans) state.fan else fans.first()
            val swing = if (swings.isEmpty()) "" else if (state.swing in swings) state.swing else swings.first()
            return AcState(state.power, mode, temp, fan, swing)
        }
    }
}
