package app.infra.lib.ac

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.Keys
import app.infra.core.RawCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

class AcLibraryTest {

    companion object {
        private val packFile = File("../app/src/main/assets/irdb/ac.pack")
        private val fixtureFile = File("src/test/resources/ac-fixture.json")

        val packBuffer: ByteBuffer by lazy {
            RandomAccessFile(packFile, "r").use { f -> f.channel.map(FileChannel.MapMode.READ_ONLY, 0, f.length()) }
        }
        val lib: AcLibrary by lazy { AcLibrary(packBuffer) }

        @Suppress("UNCHECKED_CAST")
        val fixture: Map<String, Any?> by lazy { MiniJson.parse(fixtureFile.readText()) as Map<String, Any?> }

        val allEntries by lazy {
            lib.brands(DeviceCategory.AC).flatMap { b -> lib.codesets(DeviceCategory.AC, b.id).map { b to it } }
        }

        fun checkPattern(cmd: RawCommand, what: String) {
            assertTrue("$what carrier ${cmd.carrierHz}", cmd.carrierHz in 30_000..60_000)
            val p = cmd.first
            assertTrue("$what even length", p.size >= 2 && p.size % 2 == 0)
            assertTrue("$what positive", p.all { it > 0 })
            val total = p.sumOf { it.toLong() }
            assertTrue("$what total $total us", total < 1_900_000)
            assertEquals("$what no repeat", null, cmd.repeat)
        }

        fun stateOf(m: Map<String, Any?>, remote: AcRemote): AcState = AcState(
            power = m["power"] as Boolean,
            mode = AcMode.fromId(m["mode"] as String)!!,
            temperature = (m["temp"] as Double?)?.toFloat() ?: remote.defaultState.temperature,
            fan = m["fan"] as String,
            swing = m["swing"] as String,
        )

        @Suppress("UNCHECKED_CAST")
        fun intList(v: Any?): IntArray = (v as List<Double>).map { it.toInt() }.toIntArray()

        // --- independent bit decoder (same algorithm as tools/pipeline/ac/acpipe/clean.py) ---
        data class BitParams(val hdr: Double, val thr: Double?, val oneMed: Double?)

        fun bitParams(f: IntArray): BitParams {
            val marks = f.filterIndexed { i, _ -> i % 2 == 0 }.sorted()
            val hdr = 2.5 * marks[marks.size / 2]
            val data = (0 until f.size / 2).filter { f[2 * it] < hdr && f[2 * it + 1] < 5000 }.map { f[2 * it + 1] }.sorted()
            if (data.isEmpty() || data.last() < data.first() * 1.3 || data.last() - data.first() < 200) {
                return BitParams(hdr, null, null)
            }
            // optimal 2-class split in log space (Otsu), as in clean.bit_params
            val logs = data.map { ln(it.toDouble()) }
            val n = logs.size
            val ps = DoubleArray(n + 1)
            val pq = DoubleArray(n + 1)
            for (i in 0 until n) { ps[i + 1] = ps[i] + logs[i]; pq[i + 1] = pq[i] + logs[i] * logs[i] }
            var best = Double.MAX_VALUE
            var a = 0.0
            var b = 0.0
            for (i in 1 until n) {
                if (logs[i] - logs[i - 1] < 1e-12) continue
                val sl = ps[i]; val sh = ps[n] - ps[i]
                val ss = (pq[i] - sl * sl / i) + (pq[n] - pq[i] - sh * sh / (n - i))
                if (ss < best - 1e-12) { best = ss; a = sl / i; b = sh / (n - i) }
            }
            if (best == Double.MAX_VALUE) return BitParams(hdr, null, null)
            val thr = exp((a + b) / 2)
            val ones = data.filter { it >= thr }
            return BitParams(hdr, thr, ones.getOrNull(ones.size / 2)?.toDouble())
        }

        /** Same rule as clean.classes_match: positions may differ only where the capture was borderline. */
        fun classesMatch(o: IntArray, c: IntArray): Boolean {
            val p = bitParams(o)
            val a = bitClasses(o, p)
            val b = bitClasses(c, p)
            if (a == b) return true
            if (a.length != b.length) return false
            fun near(v: Int, thr: Double?) = thr != null && abs(v - thr) <= 0.12 * thr
            for (i in a.indices) {
                if (a[i] == b[i]) continue
                val v = o[i]
                val ok = if (i % 2 == 0) near(v, p.hdr) else
                    near(v, p.thr) || near(v, 5000.0) || (p.oneMed != null && near(v, 1.8 * p.oneMed)) || near(o[i - 1], p.hdr)
                if (!ok) return false
            }
            return true
        }

        fun bitClasses(f: IntArray, p: BitParams): String {
            val sb = StringBuilder()
            for (i in 0 until f.size / 2) {
                val m = f[2 * i]
                val s = f[2 * i + 1]
                val big = m >= p.hdr
                sb.append(if (big) 'M' else 'm')
                sb.append(
                    when {
                        s >= 5000 -> 'G'
                        big -> 'H'
                        p.thr == null || s < p.thr -> '0'
                        p.oneMed == null || s < 1.8 * p.oneMed -> '1'
                        else -> 'S'
                    },
                )
            }
            return sb.toString()
        }
    }

    @Test
    fun headerAndCounts() {
        @Suppress("UNCHECKED_CAST")
        val summary = fixture["summary"] as Map<String, Any?>
        val brands = lib.brands(DeviceCategory.AC)
        assertEquals((summary["brands"] as Double).toInt(), brands.size)
        assertTrue("brands ${brands.size}", brands.size >= 300)
        val stateful = allEntries.filter { it.second.stateful }.map { it.second.ref.substringAfter('/') }.toSet().size
        assertTrue("distinct stateful code sets $stateful", stateful >= 700)
        val simple = allEntries.filter { !it.second.stateful }.map { it.second.ref.substringAfter('/') }.toSet().size
        assertTrue("distinct simple code sets $simple", simple >= 100)
        assertEquals(emptyList<Any>(), lib.brands(DeviceCategory.TV))
        assertEquals(listOf(DeviceCategory.AC), lib.categories)
    }

    @Test
    fun majorBrandsComeFirst() {
        val brands = lib.brands(DeviceCategory.AC)
        for (i in 1 until brands.size) {
            val a = brands[i - 1]
            val b = brands[i]
            assertTrue("order ${a.id} before ${b.id}", a.popularity > b.popularity ||
                (a.popularity == b.popularity && a.name.lowercase() <= b.name.lowercase()))
        }
        val top = brands.take(15).map { it.id }
        for (major in listOf("daikin", "mitsubishi-electric", "lg", "samsung", "gree", "midea", "panasonic")) {
            assertTrue("$major in top 15: $top", major in top)
        }
        assertEquals("daikin", brands.first().id)
        brands.forEach { assertEquals(it.codesetCount, lib.codesets(DeviceCategory.AC, it.id).size) }
    }

    @Test
    fun refsUniqueAndStable() {
        val refs = lib.allRefs()
        assertEquals(refs.size, refs.toSet().size)
        @Suppress("UNCHECKED_CAST")
        val expected = ((fixture["summary"] as Map<String, Any?>)["refs"] as List<String>)
        assertEquals(expected.sorted(), refs.sorted())
        allEntries.forEach { (b, info) ->
            assertTrue(info.ref, info.ref.startsWith(b.id + "/"))
            assertTrue(info.title, info.title.startsWith(b.name + " AC "))
        }
    }

    @Test
    fun everyCodesetLoadsAndEveryStateIsSendable() {
        var states = 0
        var powerOnTables = 0
        val loaded = HashSet<String>()
        for ((brand, info) in allEntries) {
            val key = info.ref.substringAfter('/')
            val def = lib.load(DeviceCategory.AC, info.ref)
            if (!loaded.add(key)) continue
            when (def) {
                is TableAcRemote -> {
                    assertTrue(info.ref, info.stateful)
                    assertTrue(def.modes.isNotEmpty())
                    assertEquals(info.ref, def.stateCount, info.keyCount)
                    assertTrue(def.minTemperature <= def.maxTemperature)
                    val d = def.defaultState
                    assertTrue("${info.ref} default power", d.power)
                    checkPattern(def.commandFor(d) as RawCommand, "${info.ref} default")
                    checkPattern(def.commandFor(d.copy(power = false)) as RawCommand, "${info.ref} off")
                    val pOn = def.powerCommand(true, d) as RawCommand
                    checkPattern(pOn, "${info.ref} power on")
                    assertEquals(def.commandFor(d.copy(power = false)), def.powerCommand(false, d))
                    val onFrame = def.powerOnCommand()
                    if (onFrame == null) {
                        assertEquals(def.commandFor(d), pOn)
                    } else {
                        powerOnTables++
                        val f = onFrame.first
                        assertTrue(info.ref, pOn.first.size >= f.size && (0 until f.size - 1).all { pOn.first[it] == f[it] })
                    }
                    val offPattern = (def.commandFor(d.copy(power = false)) as RawCommand).first
                    val offBits = bitClasses(offPattern, bitParams(offPattern))
                    for (s in def.allStates()) {
                        val c = def.commandFor(s)
                        assertNotNull("${info.ref} $s", c)
                        checkPattern(c as RawCommand, "${info.ref} $s")
                        assertEquals("${info.ref} nearestValid identity", s, def.nearestValid(s))
                        // no state may send the off frame (review C1)
                        assertFalse("${info.ref} $s sends the off frame", c.first.contentEquals(offPattern))
                        assertNotEquals("${info.ref} $s decodes like the off frame", offBits, bitClasses(c.first, bitParams(c.first)))
                        states++
                    }
                    // fans / swings use the token vocabulary in display order
                    if ("auto" in def.fans) assertEquals(info.ref, "auto", def.fans.first())
                }
                is ButtonRemote -> {
                    assertTrue(info.ref, !info.stateful)
                    assertEquals(info.keyCount, def.buttons.size)
                    // every key sends a distinct frame, and a simple set has at least two keys
                    assertTrue(info.ref, def.buttons.size >= 2)
                    val bits = def.buttons.map { val f = (it.command as RawCommand).first; bitClasses(f, bitParams(f)) }
                    assertEquals("${info.ref} keys with the same frame", bits.size, bits.toSet().size)
                    def.buttons.forEach {
                        checkPattern(it.command as RawCommand, "${info.ref} ${it.label}")
                        assertTrue(it.key.isEmpty() || Keys.info(it.key) != null)
                    }
                }
                else -> fail("unexpected definition ${def::class} for ${brand.id}")
            }
        }
        assertTrue("states $states", states > 100_000)
        println("tables with a separate power-on frame: $powerOnTables")
    }

    @Test
    fun nearestValidAlwaysHasACommand() {
        val rnd = Random(42)
        val fanPool = listOf("auto", "quiet", "low", "mid", "high", "turbo", "1", "3", "x", "")
        val swingPool = listOf("off", "on", "auto", "vertical", "top", "x", "")
        val seen = HashSet<String>()
        for ((_, info) in allEntries) {
            if (!info.stateful || !seen.add(info.ref.substringAfter('/'))) continue
            val ac = lib.load(DeviceCategory.AC, info.ref) as AcRemote
            repeat(60) {
                val s = AcState(
                    power = rnd.nextInt(10) != 0,
                    mode = AcMode.entries[rnd.nextInt(AcMode.entries.size)],
                    temperature = if (rnd.nextInt(20) == 0) Float.NaN else 10f + rnd.nextInt(160) / 2f,
                    fan = (fanPool + ac.fans)[rnd.nextInt(fanPool.size + ac.fans.size)],
                    swing = (swingPool + ac.swings)[rnd.nextInt(swingPool.size + ac.swings.size)],
                )
                val v = ac.nearestValid(s)
                assertEquals(s.power, v.power)
                assertTrue("${info.ref} mode ${v.mode}", v.mode in ac.modes)
                if (s.mode in ac.modes) assertEquals("${info.ref} keeps mode", s.mode, v.mode)
                assertTrue(v.fan.isEmpty() && ac.fans.isEmpty() || v.fan in ac.fans)
                assertTrue(v.swing.isEmpty() && ac.swings.isEmpty() || v.swing in ac.swings)
                assertTrue(v.temperature in ac.minTemperature..ac.maxTemperature)
                assertNotNull("${info.ref} $s -> $v", ac.commandFor(v))
                assertEquals("idempotent", v, ac.nearestValid(v))
            }
        }
    }

    @Test
    fun fixtureFramesMatchPipelineExactly() {
        @Suppress("UNCHECKED_CAST")
        val sets = fixture["codesets"] as List<Map<String, Any?>>
        assertTrue(sets.size >= 10)
        val sources = HashSet<String>()
        var compared = 0
        for (cs in sets) {
            val ref = cs["ref"] as String
            sources += cs["source"] as String
            val def = lib.load(DeviceCategory.AC, ref)
            @Suppress("UNCHECKED_CAST")
            for (st in cs["states"] as List<Map<String, Any?>>) {
                val expected = intList(st["frame"])
                val cmd = when (def) {
                    is AcRemote -> def.commandFor(stateOf(st, def))
                    is ButtonRemote -> def.buttons[(st["index"] as Double).toInt()].also {
                        assertEquals(st["key"], it.key)
                        if ((st["label"] as String).isNotEmpty()) assertEquals(st["label"], it.label)
                    }.command
                    else -> null
                } as RawCommand?
                assertNotNull("$ref $st", cmd)
                assertEquals("$ref carrier", (cs["carrierHz"] as Double).toInt(), cmd!!.carrierHz)
                assertTrue("$ref ${st["mode"]}/${st["fan"]}/${st["swing"]}/${st["temp"]}", expected.contentEquals(cmd.first))
                compared++
            }
            // frames outside the states (pipeline stage `augment`): a separate swing, stateless keys
            @Suppress("UNCHECKED_CAST")
            val sep = cs["swingSep"] as List<Map<String, Any?>>?
            @Suppress("UNCHECKED_CAST")
            val keys = cs["keys"] as List<Map<String, Any?>>?
            if (sep != null) {
                def as AcRemote
                assertEquals("$ref swing options", sep.map { it["swing"] }, def.swings)
                for (x in sep) {
                    val cmd = def.swingCommand(x["swing"] as String) as RawCommand?
                    assertNotNull("$ref swing ${x["swing"]}", cmd)
                    assertTrue("$ref swing ${x["swing"]}", intList(x["frame"]).contentEquals(cmd!!.first))
                    compared++
                }
            } else if (def is AcRemote) {
                assertTrue("$ref has no separate swing", def.swings.all { def.swingCommand(it) == null })
            }
            if (def is AcRemote) {
                assertEquals("$ref keys", keys.orEmpty().map { it["key"] }, def.keys.map { it.key })
                keys.orEmpty().zip(def.keys).forEach { (x, b) ->
                    assertTrue("$ref key ${b.key}", intList(x["frame"]).contentEquals((b.command as RawCommand).first))
                    compared++
                }
            }
        }
        assertTrue(compared > 50)
        println("fixture: $compared frames from sources $sources")
    }

    /**
     * The LG 28-bit family keeps the louvre out of its state frame (pipeline stage `augment`): a code set has either a
     * separate swing (one absolute frame per option) or a stateless swing key, never a swing axis in its states. The
     * frames are checked as LG words, independently of the pipeline: the header and bit timings of the code set's own
     * off frame, the 0x88 signature and the nibble checksum, and the words the protocol documents.
     */
    @Test
    fun lgLouvreFramesAreSeparateAndWellFormed() {
        @Suppress("UNCHECKED_CAST")
        val summary = fixture["summary"] as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val separate = (summary["separateSwing"] as List<String>).toSet()
        @Suppress("UNCHECKED_CAST")
        val keyed = (summary["keyed"] as List<String>).toSet()
        assertTrue("code sets with a separate swing: $separate", separate.size >= 3)
        assertTrue("code sets with a swing key: $keyed", keyed.size >= 8)
        assertTrue((separate intersect keyed).isEmpty())

        /** The 28-bit word of an LG frame (header, 28 x mark + space, mark, gap), or null. */
        fun word(p: IntArray): Int? {
            if (p.size != 60 || p[59] < 5000) return null
            var v = 0
            for (k in 0 until 28) {
                val s = p[3 + 2 * k]
                if (p[2 + 2 * k] !in 250..900 || s !in 250..2600) return null
                v = (v shl 1) or (if (s > 1050) 1 else 0)
            }
            return v
        }
        fun checksumOk(v: Int) = v ushr 20 == 0x88 && (listOf(16, 12, 8, 4).sumOf { (v ushr it) and 0xF } and 0xF) == (v and 0xF)
        val absolute = mapOf(
            "off" to 0x881315A, "on" to 0x8813149, "top" to 0x881309D, "high" to 0x881308C, "mid high" to 0x881307B,
            "middle" to 0x881306A, "low" to 0x8813059, "bottom" to 0x8813048,
        )
        val seen = HashSet<String>()
        var lgFirst: TableAcRemote? = null
        for ((brand, info) in allEntries) {
            val h = info.ref.substringAfter('/')
            val def = lib.load(DeviceCategory.AC, info.ref) as? TableAcRemote ?: continue
            if (brand.id == "lg" && lgFirst == null) lgFirst = def
            if (!seen.add(h)) continue
            assertEquals("${info.ref} separate swing", h in separate, def.separateSwing)
            assertEquals("${info.ref} keys", h in keyed, def.keys.isNotEmpty())
            if (h !in separate && h !in keyed) {
                assertTrue(info.ref, def.swings.all { def.swingCommand(it) == null })
                continue
            }
            val off = (def.commandFor(def.defaultState.copy(power = false)) as RawCommand)
            assertEquals("${info.ref} off word", 0x88C0051, word(off.first))
            fun check(cmd: RawCommand, what: String): Int {
                checkPattern(cmd, "${info.ref} $what")
                assertEquals("${info.ref} $what carrier", off.carrierHz, cmd.carrierHz)
                // the code set's own header and trailing gap
                assertEquals("${info.ref} $what header", off.first.take(2), cmd.first.take(2))
                assertEquals("${info.ref} $what gap", off.first.last(), cmd.first.last())
                val w = word(cmd.first)
                assertNotNull("${info.ref} $what is an LG frame", w)
                assertTrue("${info.ref} $what checksum of ${Integer.toHexString(w!!)}", checksumOk(w))
                return w
            }
            if (h in separate) {
                assertEquals(info.ref, absolute.keys.toList(), def.swings)
                for ((token, expected) in absolute) {
                    assertEquals("${info.ref} swing $token", expected, check(def.swingCommand(token)!!, "swing $token"))
                }
                assertNull(def.swingCommand("nope"))
                // no state frame depends on the swing, and every swing is kept
                for (m in def.modes) assertFalse("${info.ref} $m has a swing axis", def.axesOf(m)!!.second)
                val d = def.defaultState
                assertEquals("off", d.swing)
                for (token in def.swings) {
                    assertEquals(def.commandFor(d), def.commandFor(d.copy(swing = token)))
                    assertEquals(d.copy(swing = token), def.nearestValid(d.copy(swing = token)))
                }
                assertEquals(def.commandFor(d), def.powerCommand(true, d.copy(swing = "top")))
            } else {
                assertTrue("${info.ref} has no swing options", def.swings.isEmpty())
                assertEquals(info.ref, listOf(Keys.SWING), def.keys.map { it.key })
                val w = check(def.keys.single().command as RawCommand, "swing key")
                assertTrue("${info.ref} swing key word ${Integer.toHexString(w)}", w == 0x8810001 || w == 0x8813004)
                assertEquals("Swing", def.keys.single().label)
            }
        }
        assertEquals(separate + keyed, seen.filter { it in separate || it in keyed }.toSet())
        // the code set a new LG remote is paired with first has a swing selector
        assertTrue("LG AC 1: $lgFirst", lgFirst!!.separateSwing)
    }

    /**
     * A remote saved by release 1.0.0 holds a snapshot of the pack of that release (resources/snapshots). It still
     * restores, without a swing, as it was; the library has the same ref, and its snapshot now carries the swing: the
     * same states frame for frame, so the app can renew the saved remote in place.
     */
    @Test
    fun aSnapshotFromTheFirstReleaseRestoresAndItsRefNowHasTheSwing() {
        for ((name, separate) in listOf("lg-7h5kttvy-1.0.0.snap" to true, "lg-uvyelqll-1.0.0.snap" to false)) {
            val old = File("src/test/resources/snapshots/$name").readBytes()
            val ref = AcLibrary.snapshotRef(old)!!
            val before = lib.restore(DeviceCategory.AC, old) as TableAcRemote
            assertTrue("$ref as saved: no swing", before.swings.isEmpty() && before.keys.isEmpty() && !before.separateSwing)
            val fresh = lib.snapshot(DeviceCategory.AC, ref)
            assertFalse("$ref: the library's snapshot changed", fresh.contentEquals(old))
            val after = lib.restore(DeviceCategory.AC, fresh) as TableAcRemote
            if (separate) {
                assertTrue(ref, after.separateSwing && after.swings.size == 8 && after.keys.isEmpty())
            } else {
                assertTrue(ref, !after.separateSwing && after.swings.isEmpty() && after.keys.map { it.key } == listOf(Keys.SWING))
            }
            // the states are the very same ones
            assertEquals(before.modes, after.modes)
            assertEquals(before.fans, after.fans)
            assertEquals(before.stateCount, after.stateCount)
            assertEquals(before.commandFor(before.defaultState.copy(power = false)), after.commandFor(after.defaultState.copy(power = false)))
            val states = before.allStates()
            assertEquals(states.map { it.copy(swing = "") }, after.allStates().map { it.copy(swing = "") })
            for (s in states) assertEquals("$ref $s", before.commandFor(s), after.commandFor(s.copy(swing = after.defaultState.swing)))
        }
    }

    /**
     * POCO-class phones may reject a single transmit call over ~500 ms, and the send engine only
     * splits at OFF gaps of at least 10 ms: every state must last at most 450 ms or split into such
     * parts. Code sets that cannot (listed by the pipeline) must be ranked last for their brands.
     */
    @Test
    fun everyStateFitsTheTransmitBudget() {
        fun ok(p: IntArray): Boolean {
            if (p.sumOf { it.toLong() } <= 450_000) return true
            var part = 0L
            for (i in p.indices) {
                if (i % 2 == 1 && p[i] >= 10_000) {
                    if (part > 450_000) return false
                    part = 0
                } else {
                    part += p[i]
                }
            }
            return part <= 450_000
        }
        @Suppress("UNCHECKED_CAST")
        val allowed = ((fixture["summary"] as Map<String, Any?>)["transmitRisk"] as List<String>).toSet()
        val seen = HashSet<String>()
        val risky = HashSet<String>()
        var checked = 0
        for ((_, info) in allEntries) {
            val h = info.ref.substringAfter('/')
            if (!seen.add(h)) continue
            val patterns = ArrayList<IntArray>()
            when (val def = lib.load(DeviceCategory.AC, info.ref)) {
                is TableAcRemote -> {
                    patterns += (def.commandFor(def.defaultState.copy(power = false)) as RawCommand).first
                    patterns += (def.powerCommand(true, def.defaultState) as RawCommand).first
                    for (s in def.allStates()) patterns += (def.commandFor(s) as RawCommand).first
                }
                is ButtonRemote -> def.buttons.forEach { patterns += (it.command as RawCommand).first }
                else -> fail()
            }
            checked += patterns.size
            if (!patterns.all { ok(it) }) risky += h
        }
        assertTrue("unlisted transmit violations: ${risky - allowed}", (risky - allowed).isEmpty())
        for (b in lib.brands(DeviceCategory.AC)) {
            val list = lib.codesets(DeviceCategory.AC, b.id).map { it.ref.substringAfter('/') in risky }
            val firstRisky = list.indexOf(true)
            if (firstRisky >= 0) assertTrue("${b.id}: risky code sets must come last", list.drop(firstRisky).all { it })
        }
        println("transmit budget: $checked patterns, ${risky.size} code sets at risk (ranked last)")
    }

    /**
     * Invariants of the data audit (docs/review/ac-data-audit.md), compared by decoded bits as the
     * pipeline does: two modes never send one frame, and inside a mode no fan, swing or temperature
     * option always sends another option's frame (a control that changes nothing). Toggle remotes
     * (power key = toggle) carry it as their power-on frame.
     */
    @Test
    fun auditInvariantsHold() {
        @Suppress("UNCHECKED_CAST")
        val toggles = ((fixture["summary"] as Map<String, Any?>)["toggles"] as List<String>).toSet()
        assertTrue("toggle remotes listed", toggles.size >= 10)
        val seen = HashSet<String>()
        var tables = 0
        for ((_, info) in allEntries) {
            val h = info.ref.substringAfter('/')
            if (!seen.add(h)) continue
            val def = lib.load(DeviceCategory.AC, info.ref) as? TableAcRemote ?: continue
            tables++
            val bitsOf = HashMap<AcState, String>()
            for (s in def.allStates()) {
                val f = (def.commandFor(s) as RawCommand).first
                bitsOf[s] = bitClasses(f, bitParams(f))
            }
            val modesByBits = HashMap<String, MutableSet<AcMode>>()
            for ((s, b) in bitsOf) modesByBits.getOrPut(b) { HashSet() }.add(s.mode)
            for ((_, ms) in modesByBits) assertEquals("${info.ref}: modes $ms share a frame", 1, ms.size)
            for (m in def.modes) {
                val ax = def.axesOf(m)!!
                val inMode = bitsOf.filterKeys { it.mode == m }
                fun check(axis: String, valueOf: (AcState) -> Any, otherOf: (AcState) -> Any) {
                    val byValue = HashMap<Any, HashMap<Any, String>>()
                    for ((s, b) in inMode) byValue.getOrPut(valueOf(s)) { HashMap() }[otherOf(s)] = b
                    val vals = byValue.keys.toList()
                    for (a in vals) for (b in vals) {
                        if (a == b) continue
                        val ta = byValue[a]!!
                        val tb = byValue[b]!!
                        val dup = tb.isNotEmpty() && tb.all { (o, bits) -> ta[o] == bits }
                        assertFalse("${info.ref} $m: $axis $b always sends $a's frame", dup)
                    }
                }
                if (ax.first) check("fan", { it.fan }, { it.swing to it.temperature })
                if (ax.second) check("swing", { it.swing }, { it.fan to it.temperature })
                if (ax.third) check("temperature", { it.temperature }, { it.fan to it.swing })
            }
            val off = def.commandFor(def.defaultState.copy(power = false)) as RawCommand
            if (h in toggles) {
                val on = def.powerOnCommand()
                assertNotNull("${info.ref}: toggle remote needs its power-on frame", on)
                assertTrue(info.ref, on!!.first.contentEquals(off.first))
            }
            assertNotNull(info.ref, def.powerCommand(true, def.defaultState))
            assertEquals(info.ref, off, def.powerCommand(false, def.defaultState))
        }
        assertTrue("tables $tables", tables >= 600)
    }

    /** Every distinct frame of every code set equals the pipeline's (order-independent digest). */
    @Test
    fun everyFrameOfEveryCodesetMatchesThePipelineDigest() {
        @Suppress("UNCHECKED_CAST")
        val digests = (fixture["summary"] as Map<String, Any?>)["digests"] as Map<String, List<Double>>
        val seen = HashSet<String>()
        for ((_, info) in allEntries) {
            val h = info.ref.substringAfter('/')
            if (!seen.add(h)) continue
            val frames = HashSet<List<Int>>()
            when (val def = lib.load(DeviceCategory.AC, info.ref)) {
                is TableAcRemote -> {
                    def.powerOnCommand()?.let { frames += it.first.toList() }
                    frames += (def.commandFor(def.defaultState.copy(power = false)) as RawCommand).first.toList()
                    for (s in def.allStates()) frames += (def.commandFor(s) as RawCommand).first.toList()
                    for (w in def.swings) def.swingCommand(w)?.let { frames += it.first.toList() }
                    def.keys.forEach { frames += (it.command as RawCommand).first.toList() }
                }
                is ButtonRemote -> def.buttons.forEach { frames += (it.command as RawCommand).first.toList() }
                else -> fail()
            }
            val crcs = frames.map { f ->
                val b = ByteBuffer.allocate(f.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                f.forEach { b.putInt(it) }
                java.util.zip.CRC32().apply { update(b.array()) }.value
            }.sorted()
            val all = ByteBuffer.allocate(crcs.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            crcs.forEach { all.putInt(it.toInt()) }
            val digest = java.util.zip.CRC32().apply { update(all.array()) }.value
            val expected = digests[h] ?: error("no digest for $h")
            assertEquals("${info.ref} frame count", expected[0].toInt(), crcs.size)
            assertEquals("${info.ref} frames digest", expected[1].toLong(), digest)
        }
        assertEquals(digests.size, seen.size)
    }

    @Test
    fun cleanedFramesStayCloseToCapturesAndKeepTheirBits() {
        @Suppress("UNCHECKED_CAST")
        val sets = fixture["codesets"] as List<Map<String, Any?>>
        var checked = 0
        var outliers = 0
        var values = 0
        for (cs in sets) {
            @Suppress("UNCHECKED_CAST")
            for (st in cs["states"] as List<Map<String, Any?>>) {
                val orig = st["original"] ?: continue
                val o = intList(orig)
                val c = intList(st["frame"])
                assertEquals("${cs["ref"]} length", o.size, c.size)
                assertTrue("${cs["ref"]} bits", classesMatch(o, c))
                for (i in 1 until o.size - 1 step 2) { // inter-section gaps are preserved (send engine paces them)
                    if (o[i] >= 5000) assertTrue("${cs["ref"]} gap ${o[i]} -> ${c[i]}", abs(o[i] - c[i]) <= 0.05 * o[i])
                }
                var out = 0
                for (i in 0 until o.size - 1) { // last entry = normalised trailing gap
                    if (abs(o[i] - c[i]) > maxOf(0.3 * o[i], 150.0)) out++
                }
                assertTrue("${cs["ref"]} outliers $out", out <= maxOf(2, (0.02 * o.size).toInt()))
                outliers += out
                values += o.size
                checked++
            }
        }
        assertTrue(checked > 50)
        assertTrue("outlier rate", outliers < values * 0.002)
    }

    @Test
    fun snapshotRestoreRoundTripsEveryCodeset() {
        val seen = HashSet<String>()
        for ((_, info) in allEntries) {
            if (!seen.add(info.ref.substringAfter('/'))) continue
            val snap = lib.snapshot(DeviceCategory.AC, info.ref)
            assertEquals(info.ref, AcLibrary.snapshotRef(snap))
            val a = lib.load(DeviceCategory.AC, info.ref)
            // restore must not need the pack
            val b = AcLibrary(ByteBuffer.wrap(minimalPack())).restore(DeviceCategory.AC, snap)
            when (a) {
                is TableAcRemote -> {
                    b as TableAcRemote
                    assertEquals(a.toString(), b.toString())
                    assertEquals(a.defaultState, b.defaultState)
                    for (s in a.allStates()) assertEquals(a.commandFor(s), b.commandFor(s))
                    assertEquals(a.commandFor(a.defaultState.copy(power = false)), b.commandFor(b.defaultState.copy(power = false)))
                    assertEquals(a.swings.map { a.swingCommand(it) }, b.swings.map { b.swingCommand(it) })
                    assertEquals(a.keys.map { Triple(it.key, it.label, it.command) }, b.keys.map { Triple(it.key, it.label, it.command) })
                }
                is ButtonRemote -> {
                    b as ButtonRemote
                    assertEquals(a.buttons.map { it.key to it.label }, b.buttons.map { it.key to it.label })
                    a.buttons.zip(b.buttons).forEach { (x, y) -> assertEquals(x.command, y.command) }
                }
                else -> fail("unexpected definition $a")
            }
        }
    }

    /** A valid pack with no brands: proves restore() works without the real index. */
    private fun minimalPack(): ByteArray {
        val b = ByteBuffer.allocate(48).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("IACP".toByteArray()).putShort(1).putShort(0)
        b.putInt(0).putInt(0).putInt(0) // counts
        b.putInt(48).putInt(48).putInt(48).putInt(48).putInt(48).putInt(0).putInt(48)
        return b.array()
    }

    @Test
    fun corruptDataFailsClearly() {
        val ref = allEntries.first { it.second.stateful }.second.ref
        val snap = lib.snapshot(DeviceCategory.AC, ref)
        for (pos in listOf(4, snap.size / 2, snap.size - 1)) {
            val bad = snap.copyOf()
            bad[pos] = (bad[pos].toInt() xor 0x5A).toByte()
            try {
                lib.restore(DeviceCategory.AC, bad)
                fail("corrupt snapshot accepted (byte $pos)")
            } catch (e: AcDataException) {
                // expected
            }
        }
        // snapshots written by older versions (v1) keep restoring
        val v1 = snap.copyOf().also { it[4] = 1 }
        assertEquals(lib.load(DeviceCategory.AC, ref).toString(), lib.restore(DeviceCategory.AC, v1).toString())
        for (bad in listOf(ByteArray(0), "IACS".toByteArray(), snap.copyOf(snap.size - 5))) {
            try {
                lib.restore(DeviceCategory.AC, bad)
                fail("truncated snapshot accepted")
            } catch (e: AcDataException) {
            }
        }
        val packBytes = packFile.readBytes()
        try {
            AcLibrary(ByteBuffer.wrap(packBytes.copyOf(packBytes.size / 2)))
            fail("truncated pack accepted")
        } catch (e: AcDataException) {
        }
        val wrongMagic = packBytes.copyOf(64).also { it[0] = 'X'.code.toByte() }
        try {
            AcLibrary(ByteBuffer.wrap(wrongMagic))
            fail("bad magic accepted")
        } catch (e: AcDataException) {
        }
        // a flipped byte inside a code-set blob is caught by the checksum
        val flipped = packBytes.copyOf()
        flipped[flipped.size - 10] = (flipped[flipped.size - 10].toInt() xor 0x01).toByte()
        val lib2 = AcLibrary(ByteBuffer.wrap(flipped))
        var caught = 0
        for (r in lib2.allRefs()) {
            try {
                lib2.load(DeviceCategory.AC, r)
            } catch (e: AcDataException) {
                caught++
            }
        }
        assertTrue("checksum caught", caught >= 1)
        try {
            lib.load(DeviceCategory.AC, "nope/xxxx")
            fail()
        } catch (e: NoSuchElementException) {
        }
    }

    @Test
    fun performanceBudgets() {
        // cold: a fresh instance over the mapped pack
        val t0 = System.nanoTime()
        val fresh = AcLibrary(packBuffer)
        val brands = fresh.brands(DeviceCategory.AC)
        val coldMs = (System.nanoTime() - t0) / 1e6
        println("cold construct + brands(): %.2f ms (%d brands)".format(coldMs, brands.size))
        assertTrue("brands() cold $coldMs ms", coldMs < 50)
        val refs = allEntries.map { it.second.ref }
        // warm up the JIT a little, as a phone would after the first screen
        refs.take(20).forEach { fresh.load(DeviceCategory.AC, it) }
        val t1 = System.nanoTime()
        val times = DoubleArray(refs.size)
        for ((i, r) in refs.withIndex()) {
            val s = System.nanoTime()
            fresh.load(DeviceCategory.AC, r)
            times[i] = (System.nanoTime() - s) / 1e6
        }
        val avgMs = (System.nanoTime() - t1) / 1e6 / refs.size
        // a single sample can include a GC pause or a busy machine: re-time the slowest loads once
        // and judge each by its better run
        for (i in times.indices.sortedByDescending { times[it] }.take(30)) {
            repeat(3) {
                val s = System.nanoTime()
                fresh.load(DeviceCategory.AC, refs[i])
                times[i] = minOf(times[i], (System.nanoTime() - s) / 1e6)
            }
        }
        val maxMs = times.max()
        println("load(): avg %.3f ms, max %.3f ms over %d".format(avgMs, maxMs, refs.size))
        assertTrue("load avg $avgMs ms", avgMs < 3)
        assertTrue("load max $maxMs ms", maxMs < 10)
        val ac = fresh.load(DeviceCategory.AC, refs.first { r -> allEntries.first { it.second.ref == r }.second.stateful }) as TableAcRemote
        val states = ac.allStates()
        val t2 = System.nanoTime()
        var n = 0
        repeat(20) { for (s in states) { ac.commandFor(s); n++ } }
        val perUs = (System.nanoTime() - t2) / 1e3 / n
        println("commandFor(): %.2f us".format(perUs))
        assertTrue("commandFor $perUs us", perUs < 200)
        val snap = fresh.snapshot(DeviceCategory.AC, ac.let { refs.first() })
        val t3 = System.nanoTime()
        repeat(50) { fresh.restore(DeviceCategory.AC, snap) }
        val restoreMs = (System.nanoTime() - t3) / 1e6 / 50
        println("restore(): %.3f ms".format(restoreMs))
        assertTrue(restoreMs < 5)
    }
}
