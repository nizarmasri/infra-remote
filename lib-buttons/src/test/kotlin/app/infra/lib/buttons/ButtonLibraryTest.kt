package app.infra.lib.buttons

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.Keys
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import app.infra.ir.Encoders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ButtonLibraryTest {
    private val lib = TestPack.library
    private val cats = listOf(DeviceCategory.TV, DeviceCategory.MEDIA_BOX, DeviceCategory.PROJECTOR,
        DeviceCategory.AUDIO, DeviceCategory.FAN)

    private fun remote(category: DeviceCategory, ref: String) = lib.load(category, ref) as ButtonRemote

    private fun firstSet(category: DeviceCategory, brand: String): ButtonRemote {
        val sets = lib.codesets(category, brand)
        assertTrue("no code sets for $brand", sets.isNotEmpty())
        return remote(category, sets.first().ref)
    }

    private fun ButtonRemote.proto(key: String): ProtocolCommand {
        val b = this[key] ?: throw AssertionError("missing $key")
        return b.command as? ProtocolCommand ?: throw AssertionError("$key is not a protocol command")
    }

    @Test fun categoriesAndThresholds() {
        assertEquals(cats, lib.categories)
        assertTrue(lib.brands(DeviceCategory.AC).isEmpty())
        val min = mapOf(
            DeviceCategory.TV to (200 to 400), DeviceCategory.MEDIA_BOX to (250 to 550),
            DeviceCategory.PROJECTOR to (60 to 120), DeviceCategory.AUDIO to (150 to 500),
            DeviceCategory.FAN to (80 to 140),
        )
        for ((c, m) in min) {
            val brands = lib.brands(c)
            val sets = brands.sumOf { it.codesetCount }
            assertTrue("$c has ${brands.size} brands", brands.size >= m.first)
            assertTrue("$c has $sets code sets", sets >= m.second)
        }
    }

    @Test fun samsungTvGolden() {
        // Verified against irdb Samsung/TV/7,7.csv and Flipper-IRDB Samsung32 address 07 captures.
        val r = firstSet(DeviceCategory.TV, "samsung")
        val power = r.proto(Keys.POWER)
        assertEquals("NECx2", power.protocol)
        assertEquals(7, power.device)
        assertEquals(7, power.subdevice)
        assertEquals(2, power.function)
        assertEquals(7, r.proto(Keys.VOL_UP).function)
        assertEquals(11, r.proto(Keys.VOL_DOWN).function)
        assertEquals(15, r.proto(Keys.MUTE).function)
        assertEquals(18, r.proto(Keys.CH_UP).function)
        assertEquals(16, r.proto(Keys.CH_DOWN).function)
        assertEquals(243, r.proto(Keys.APP_NETFLIX).function)
        assertEquals(244, r.proto(Keys.APP_PRIME_VIDEO).function)
        assertEquals(223, r.proto(Keys.APP_DISNEY).function)
        assertEquals(121, r.proto(Keys.HOME).function)
        assertEquals(153, r.proto(Keys.POWER_ON).function)   // never the toggle's 2
        assertEquals(152, r.proto(Keys.POWER_OFF).function)
        // YouTube NECx2 7,7,250: grade A in docs/research/app-keys-round2.md section 4 (Global Cache + JP1 files)
        assertEquals(250, r.proto(Keys.APP_YOUTUBE).function)
        assertEquals("app keys in contract order",
            listOf(Keys.APP_NETFLIX, Keys.APP_YOUTUBE, Keys.APP_PRIME_VIDEO, Keys.APP_DISNEY),
            r.buttons.map { it.key }.filter { it in setOf(Keys.APP_NETFLIX, Keys.APP_YOUTUBE, Keys.APP_PRIME_VIDEO, Keys.APP_DISNEY) })
        assertTrue(lib.codesets(DeviceCategory.TV, "samsung").first().title == "Samsung TV 1")
    }

    /** Grade-A YouTube codes (app-keys-round2.md section 1) on first sets whose layout carries them. */
    @Test fun gradeAYouTubeOnFirstSets() {
        data class Yt(val brand: String, val protocol: String, val device: Int, val subdevice: Int?, val function: Int)
        for (w in listOf(
            Yt("sony", "Sony15", 196, null, 71),         // Bravia IRCC table + two JP1 files
            Yt("hisense", "NEC1", 0, 191, 170),          // EU/AU VIDAA
            Yt("tcl", "RCA-38", 15, null, 226),          // TCL Android / Google TV
            Yt("roku", "NEC1", 234, 199, 86),            // Roku TV
            Yt("philips", "RC6", 0, null, 121),
            Yt("panasonic", "Panasonic", 128, 9, 236),
        )) {
            val yt = firstSet(DeviceCategory.TV, w.brand).proto(Keys.APP_YOUTUBE)
            assertEquals("${w.brand} YouTube protocol", w.protocol, yt.protocol)
            assertEquals("${w.brand} YouTube device", w.device, yt.device)
            w.subdevice?.let { assertEquals("${w.brand} YouTube subdevice", it, yt.subdevice) }
            assertEquals("${w.brand} YouTube function", w.function, yt.function)
        }
    }

    /** Round-1 rows contradicted by round 2 (app-keys-round2.md section 9) are gone from the first sets. */
    @Test fun roundOneCorrections() {
        val tcl = firstSet(DeviceCategory.TV, "tcl")
        assertTrue("TCL 92 is the pairing prompt, not Voice", tcl[Keys.VOICE]?.let { (it.command as ProtocolCommand).function != 92 } ?: true)
        assertTrue("TCL 236 is Menu, not Apps", tcl[Keys.APPS]?.let { (it.command as ProtocolCommand).function != 236 } ?: true)
        assertEquals("Fire TV Hulu is 163", 163, firstSet(DeviceCategory.TV, "amazon").proto(Keys.APP_HULU).function)
        assertEquals(170, firstSet(DeviceCategory.TV, "hisense").proto(Keys.APP_YOUTUBE).function)
        val lg = firstSet(DeviceCategory.TV, "lg")
        assertEquals("LG Home is 124 on webOS", 124, lg.proto(Keys.HOME).function)
        assertEquals("LG 67 opens Settings on webOS", 67, lg.proto(Keys.SETTINGS).function)
    }

    @Test fun lgTvGolden() {
        val r = firstSet(DeviceCategory.TV, "lg")
        val power = r.proto(Keys.POWER)
        assertEquals("NEC1", power.protocol)
        assertEquals(4, power.device)
        assertTrue(power.subdevice == -1 || power.subdevice == 251)
        assertEquals(8, power.function)
        assertEquals(2, r.proto(Keys.VOL_UP).function)
        assertEquals(3, r.proto(Keys.VOL_DOWN).function)
        assertEquals(9, r.proto(Keys.MUTE).function)
        assertEquals(86, r.proto(Keys.APP_NETFLIX).function)
        assertEquals(92, r.proto(Keys.APP_PRIME_VIDEO).function)
        assertNull("no source has an IR YouTube key for LG", r[Keys.APP_YOUTUBE])
    }

    @Test fun sonyTvGolden() {
        val r = firstSet(DeviceCategory.TV, "sony")
        val power = r.proto(Keys.POWER)
        assertEquals("Sony12", power.protocol)
        assertEquals(1, power.device)
        assertEquals(21, power.function)
        assertEquals(18, r.proto(Keys.VOL_UP).function)
        r[Keys.APP_NETFLIX]?.let { assertEquals("Sony app keys are Sony15", "Sony15", (it.command as ProtocolCommand).protocol) }
    }

    @Test fun majorTvBrandsStartWithAUsableRemote() {
        // The first code set is what the pairing test tries first: it must at least have power and volume.
        val major = listOf("samsung", "lg", "sony", "tcl", "hisense", "xiaomi", "panasonic", "philips", "sharp",
            "toshiba", "vizio", "haier", "grundig", "telefunken", "thomson", "jvc", "hitachi", "insignia")
        for (b in major) {
            val r = firstSet(DeviceCategory.TV, b)
            assertNotNull("$b first set has no POWER", r[Keys.POWER])
            assertNotNull("$b first set has no VOL_UP", r[Keys.VOL_UP])
        }
        // Xiaomi TVs: IRP "Xiaomi" protocol, power on address 60 (Flipper "Open", SmartIR on/off toggle)
        val mi = firstSet(DeviceCategory.TV, "xiaomi").proto(Keys.POWER)
        assertEquals("Xiaomi", mi.protocol)
        assertEquals(204, mi.function)
    }

    // ---- data-audit regressions (docs/review/tv-data-audit.md)

    private val funcBits = mapOf("RC5" to 6, "RC6" to 8, "Sony12" to 7, "Sony15" to 7, "Sony20" to 7, "JVC" to 8,
        "Sharp" to 8, "Panasonic" to 8, "Proton" to 8, "Aiwa" to 8, "Mitsubishi" to 8, "RECS80" to 6, "Denon" to 8,
        "RCA-38" to 8, "Konka" to 8, "Emerson" to 6, "Velleman" to 6, "Akai" to 7, "Pioneer" to 8)

    /** Address family of a command, as the importer groups them: protocol family + every parameter but F/E. */
    private fun family(c: ProtocolCommand): String {
        val fam = when (c.protocol) {
            "NEC1", "NEC2" -> "NEC"
            "NECx1", "NECx2" -> "NECx"
            else -> c.protocol
        }
        val params = c.params.filterKeys { it != "F" && it != "E" }.toSortedMap().map { (k, v) ->
            val vv = if (k == "S" && c.protocol in setOf("Panasonic", "JVC-48", "Kaseikyo")) v and 0xF else v
            "$k=$vv"
        }
        return fam + "|" + params.joinToString(",")
    }

    private fun dominantFamily(r: ButtonRemote): String? =
        r.buttons.mapNotNull { it.command as? ProtocolCommand }.groupingBy { family(it) }.eachCount()
            .entries.sortedWith(compareBy({ -it.value }, { it.key })).firstOrNull()?.key

    @Test fun noIrextPlaceholderCodes() {
        // IRext pads remotes with all-ones codes (RC5 D=31 F=63, Sony F=127...): never off the set's address,
        // never one all-ones code under two keys
        for (c in cats) for (brand in lib.brands(c)) for (info in lib.codesets(c, brand.id)) {
            val r = remote(c, info.ref)
            val dom = dominantFamily(r)
            val ones = HashMap<String, Int>()
            for (b in r.buttons) {
                val p = b.command as? ProtocolCommand ?: continue
                val bits = funcBits[p.protocol] ?: continue
                if (p.params["F"] != (1L shl bits) - 1) continue
                if (b.key.isNotEmpty()) ones.merge(family(p), 1, Int::plus)
                assertFalse("${info.title} ${b.key}: RC5 D=31 F=63 placeholder off the set's address",
                    p.protocol == "RC5" && p.params["D"] == 31L && dom != "RC5|D=31")
            }
            assertTrue("${info.title}: one all-ones code under two keys $ones", ones.values.all { it <= 1 })
        }
    }

    @Test fun noRokuRepeatFrameCodes() {
        // Roku's repeat frame is the press with F's top bit set: F >= 128 on NEC 234/194 or 234/199 is a held key
        for (c in cats) for (brand in lib.brands(c)) for (info in lib.codesets(c, brand.id)) {
            for (b in remote(c, info.ref).buttons) {
                val p = b.command as? ProtocolCommand ?: continue
                if (p.params["D"] == 234L && (p.params["S"] == 194L || p.params["S"] == 199L)) {
                    assertTrue("${info.title} ${b.key}: Roku F=${p.params["F"]}", (p.params["F"] ?: 0L) < 128L)
                }
            }
        }
    }

    @Test fun topHundredTvBrandsStartWithPower() {
        val top = lib.brands(DeviceCategory.TV).take(100)
        assertEquals(100, top.size)
        for (b in top) assertNotNull("${b.name}: first set has no POWER", firstSet(DeviceCategory.TV, b.id)[Keys.POWER])
    }

    @Test fun topThirtyTvBrandsStartInTheirMainFamily() {
        // Reviewed golden table: the first set of each of the 30 most popular TV brands is on the brand's own
        // main address (check.py verifies the same independently from the source records' weights).
        val golden = linkedMapOf(
            "samsung" to "NECx|D=7,S=7", "lg" to "NEC|D=4", "sony" to "Sony12|D=1", "tcl" to "RCA-38|D=15",
            "hisense" to "NEC|D=0,S=191", "xiaomi" to "Xiaomi|D=134", "panasonic" to "Panasonic|D=128,S=0",
            "philips" to "RC6|D=0", "sharp" to "Sharp|D=1", "toshiba" to "NEC|D=64", "vizio" to "NEC|D=4",
            "haier" to "NECx|D=8,S=8", "skyworth" to "NECx|D=14,S=14", "grundig" to "RC5|D=0",
            "telefunken" to "RC5|D=1", "thomson" to "RCA-38|D=15", "jvc" to "JVC|D=3", "hitachi" to "NEC|D=80",
            "insignia" to "NEC|D=134,S=5", "roku" to "NEC|D=234,S=199", "amazon" to "NEC|D=2,S=125",
            "element" to "NEC|D=2,S=125", "westinghouse" to "NEC|D=1", "rca" to "RCA-38|D=15",
            "onn" to "NEC|D=234,S=199", "sanyo" to "NEC|D=56", "changhong" to "NEC|D=64", "konka" to "Konka|D=2",
            "funai" to "NEC|D=132,S=224", "magnavox" to "RC5|D=0",
        )
        assertEquals(golden.keys.toList(), lib.brands(DeviceCategory.TV).take(30).map { it.id })
        for ((brand, fam) in golden) assertEquals(brand, fam, dominantFamily(firstSet(DeviceCategory.TV, brand)))
    }

    @Test fun rokuTvIsATvRemoteAndThePlayerIsABox() {
        val tv = firstSet(DeviceCategory.TV, "roku")
        assertEquals("NEC|D=234,S=199", dominantFamily(tv))
        assertEquals(23L, tv.proto(Keys.POWER).params["F"])
        assertNotNull(tv[Keys.VOL_UP])
        assertTrue(lib.codesets(DeviceCategory.MEDIA_BOX, "roku").any { info ->
            dominantFamily(remote(DeviceCategory.MEDIA_BOX, info.ref)) == "NEC|D=234,S=194" })
    }

    @Test fun majorBrandsFirst() {
        val tv = lib.brands(DeviceCategory.TV).map { it.id }
        assertEquals(listOf("samsung", "lg", "sony"), tv.take(3))
        for (b in listOf("tcl", "hisense", "panasonic", "philips", "sharp", "toshiba", "vizio")) {
            val i = tv.indexOf(b)
            assertTrue("$b at $i", i in 0 until 25)
        }
        for (c in cats) {
            val brands = lib.brands(c)
            for (i in 1 until brands.size) {
                val a = brands[i - 1]
                val b = brands[i]
                assertTrue("$c order ${a.name} / ${b.name}", a.popularity > b.popularity ||
                    (a.popularity == b.popularity && a.name.lowercase() <= b.name.lowercase()))
            }
            assertEquals(brands.size, brands.map { it.id }.toSet().size)
        }
        assertTrue(lib.brands(DeviceCategory.MEDIA_BOX).take(10).any { it.id == "roku" })
        assertTrue(lib.brands(DeviceCategory.PROJECTOR).take(5).any { it.id == "epson" })
        assertTrue(lib.brands(DeviceCategory.AUDIO).take(6).any { it.id == "bose" })
    }

    @Test fun everyCodesetLoadsAndEveryCommandIsSendable() {
        val encoder = Encoders.default
        var commands = 0
        for (c in cats) {
            val refs = HashSet<String>()
            for (brand in lib.brands(c)) {
                val sets = lib.codesets(c, brand.id)
                assertEquals(brand.codesetCount, sets.size)
                for (info in sets) {
                    assertTrue("bad ref ${info.ref}", Regex("[0-9a-f]{12}").matches(info.ref))
                    assertTrue("duplicate ref ${info.ref}", refs.add(info.ref))
                    assertFalse(info.stateful)
                    val r = remote(c, info.ref)
                    assertEquals(info.keyCount, r.buttons.size)
                    assertTrue(r.buttons.size >= 2)
                    val canonical = r.buttons.filter { it.key.isNotEmpty() }.map { it.key }
                    assertEquals("duplicate key in ${info.title}", canonical.size, canonical.toSet().size)
                    for (b in r.buttons) {
                        assertTrue("empty label in ${info.title}", b.label.isNotBlank())
                        checkCommand(info.title, b.key, b.command)
                        try {
                            encoder.encode(b.command, 0)
                        } catch (e: Exception) {
                            fail("${info.title} ${b.key}/${b.label}: ${b.command} cannot be encoded: ${e.message}")
                        }
                        commands++
                    }
                }
            }
        }
        assertTrue(commands > 20000)
    }

    /**
     * Transmit budget (consumerir-notes §2.5, SenderConfig): a short press (`first`, rendered by the
     * production encoder) must fit 450 ms per `transmit()` call. Longer patterns are allowed only if the
     * engine's own rule can split them: recursively at the longest OFF gap of at least 10 ms, each part
     * (its final gap excluded) then within 450 ms. Held-key captures must be collapsed by the importer.
     */
    @Test fun everyShortPressFitsTheTransmitBudget() {
        val encoder = Encoders.default
        val over = ArrayList<String>()
        var checked = 0
        for (c in cats) for (brand in lib.brands(c)) for (info in lib.codesets(c, brand.id)) {
            for (b in remote(c, info.ref).buttons) {
                val first = encoder.encode(b.command, 0).first
                checked++
                val worst = longestPartUs(first, 0, first.size)
                if (worst > 450_000) over += "${c.id}/${brand.id}/${info.ref} ${b.key.ifEmpty { b.label }}: ${worst / 1000} ms"
            }
        }
        assertTrue(checked > 20000)
        assertTrue("short presses over the 450 ms call budget (${over.size}): ${over.take(10)}", over.isEmpty())
    }

    /** Longest part of [p] (indices a until b, ending on an OFF) after the engine's gap-split rule. */
    private fun longestPartUs(p: IntArray, a: Int, b: Int): Long {
        var signal = 0L
        for (i in a until b - 1) signal += p[i]
        if (signal <= 450_000) return signal
        var g = -1
        var i = a + 1
        while (i < b - 1) {
            if (p[i] >= 10_000 && (g < 0 || p[i] > p[g])) g = i
            i += 2
        }
        if (g < 0) return signal
        return maxOf(longestPartUs(p, a, g + 1), longestPartUs(p, g + 1, b))
    }

    private fun checkCommand(title: String, key: String, cmd: app.infra.core.IrCommand) {
        when (cmd) {
            is RawCommand -> {
                assertTrue("$title $key carrier ${cmd.carrierHz}", cmd.carrierHz in 15_000..500_000)
                for (p in listOfNotNull(cmd.first, cmd.repeat)) {
                    assertTrue("$title $key odd pattern", p.isNotEmpty() && p.size % 2 == 0)
                    assertTrue("$title $key non-positive duration", p.all { it > 0 })
                    assertTrue("$title $key pattern too long", p.sumOf { it.toLong() } <= 1_900_000)
                }
            }
            is ProtocolCommand -> {
                if (TestPack.supported.isNotEmpty()) {
                    assertTrue("$title $key unsupported ${cmd.protocol}", cmd.protocol in TestPack.supported)
                }
                assertFalse("toggle stored", "T" in cmd.params)
                val spec = TestPack.parameters[cmd.protocol] ?: return
                for ((name, v) in cmd.params) {
                    val s = spec[name] ?: throw AssertionError("$title $key: ${cmd.protocol} has no parameter $name")
                    assertTrue("$title $key: $name=$v outside ${s.first}..${s.second}", v in s.first..s.second)
                }
                for ((name, s) in spec) {
                    if (!s.third) assertNotNull("$title $key: ${cmd.protocol} missing $name", cmd.params[name])
                }
            }
        }
    }

    @Test fun buttonOrderFollowsContract() {
        val order = Keys.all.mapIndexed { i, info -> info.id to i }.toMap()
        for (c in cats) for (brand in lib.brands(c).take(40)) for (info in lib.codesets(c, brand.id)) {
            val r = remote(c, info.ref)
            fun rank(key: String, label: String): Triple<Int, Int, String> = when {
                key in order -> Triple(0, order.getValue(key), "")
                key.isNotEmpty() -> Triple(1, 0, key)
                else -> Triple(2, 0, label.lowercase())
            }
            val ranks = r.buttons.map { rank(it.key, it.label) }
            val sorted = ranks.sortedWith(compareBy({ it.first }, { it.second }, { it.third }))
            assertEquals("order in ${info.title}", sorted, ranks)
            for (b in r.buttons) if (b.key in order) assertEquals(Keys.label(b.key), b.label)
        }
    }

    @Test fun snapshotRoundTripsForEveryCodeset() {
        for (c in cats) for (brand in lib.brands(c)) for (info in lib.codesets(c, brand.id)) {
            val original = remote(c, info.ref)
            val snap = lib.snapshot(c, info.ref)
            val restored = lib.restore(c, snap) as ButtonRemote
            assertEquals(original.buttons.size, restored.buttons.size)
            for ((a, b) in original.buttons.zip(restored.buttons)) {
                assertEquals(a.key, b.key)
                assertEquals(a.label, b.label)
                assertEquals(a.command, b.command)
            }
        }
    }

    @Test fun restoreNeedsNoPack() {
        val info = lib.codesets(DeviceCategory.TV, "samsung").first()
        val snap = lib.snapshot(DeviceCategory.TV, info.ref)
        // A library over a different (empty-category) buffer can still restore: no pack access.
        val restored = Snapshots.decode(DeviceCategory.TV, snap)
        assertEquals(info.keyCount, restored.buttons.size)
        try {
            lib.restore(DeviceCategory.AUDIO, snap)
            fail("category mismatch must be rejected")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test fun unknownRefsAndBrands() {
        assertTrue(lib.codesets(DeviceCategory.TV, "no-such-brand").isEmpty())
        for (ref in listOf("", "xyz", "000000000000", "ffffffffffff", "12345678901234")) {
            try {
                lib.load(DeviceCategory.TV, ref)
                fail("loaded $ref")
            } catch (_: NoSuchElementException) {
            }
        }
        try {
            lib.load(DeviceCategory.AC, "000000000000")
            fail("AC is not in this library")
        } catch (_: NoSuchElementException) {
        }
    }

    @Test fun refsDifferAcrossBrandsWithSameContent() {
        val all = HashSet<String>()
        var n = 0
        for (c in cats) for (b in lib.brands(c)) for (s in lib.codesets(c, b.id)) {
            all += "${c.id}/${s.ref}"
            n++
        }
        assertEquals(n, all.size)
        assertNotEquals(0, n)
    }
}
