package app.infra.remote.data

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.CompositeLibrary
import app.infra.core.DeviceCategory
import app.infra.core.IrLibrary
import app.infra.core.Keys
import app.infra.core.sample.SampleLibrary
import app.infra.lib.ac.AcLibrary
import app.infra.remote.ui.ac.AcCodec
import app.infra.remote.ui.ac.AcModel
import app.infra.remote.ui.ac.AcSession
import app.infra.remote.ui.ac.AcSnapshot
import app.infra.remote.ui.ac.SwingKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.concurrent.Executor

/**
 * An air conditioner saved by release 1.0.0 keeps a snapshot of that release's code set (test resources
 * `snapshots/`, built from its pack). The LG code sets had no swing then. [SnapshotRefresh] renews such a remote from
 * the current library, which gives it the swing and leaves everything else as the user has it.
 */
class SnapshotRefreshTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val pack = File("src/main/assets/irdb/ac.pack")
    private val direct = Executor { it.run() }

    private fun library(): IrLibrary {
        val buf = RandomAccessFile(pack, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        return CompositeLibrary(listOf(AcLibrary(buf), SampleLibrary()))
    }

    private fun old(name: String): ByteArray = File("src/test/resources/snapshots/$name").readBytes()

    private fun store(dir: File, lib: IrLibrary) = FileRemoteStore(dir, { c, b -> lib.restore(c, b) }, direct)

    @Test
    fun aSavedLgRemoteGainsItsSwingAndKeepsEverythingElse() {
        assumeTrue("real pack present", pack.isFile)
        val lib = library()
        val dir = tmp.newFolder()
        val s = store(dir, lib)
        val saved = s.add("Bedroom AC", DeviceCategory.AC, "lg", "LG", "lg/7h5kttvy", "LG AC 1", old("lg-7h5kttvy-1.0.0.snap"))
        // what the 1.0.0 screen saved: heating at 22, fan 2, and no swing (the code set had none)
        val state = AcState(true, AcMode.HEAT, 22f, "2", "")
        s.setUi(saved.id, AcSession.UI_KEY, AcCodec.encode(AcSnapshot(true, state, state))!!)
        val before = s.definition(saved.id) as AcRemote
        assertTrue("as saved: no swing", before.swings.isEmpty())
        assertEquals(SwingKind.NONE, AcModel(before).swingKind)

        val plan = SnapshotRefresh.plan(s.remotes, s::snapshotBytes, lib)
        assertEquals(listOf(saved.id), plan.map { it.id })
        val epoch = s.snapshotEpoch
        assertTrue(s.renewSnapshot(plan[0].id, plan[0].codesetRef, plan[0].snapshot))
        assertTrue("readers of the definition recompose", s.snapshotEpoch > epoch)

        val after = s.definition(saved.id) as AcRemote
        assertEquals(listOf("off", "on", "top", "high", "mid high", "middle", "low", "bottom"), after.swings)
        val model = AcModel(after)
        assertTrue(model.separateSwing)
        assertEquals(SwingKind.SEGMENTS, model.swingKind)
        // the remote itself is untouched: name, code set, order, and the state it showed (swing now "off")
        val r = s.get(saved.id)!!
        assertEquals(saved.copy(ui = r.ui), r)
        val shown = model.restore(AcCodec.decodeSaved(r.ui[AcSession.UI_KEY]))
        assertEquals(state.copy(swing = "off"), shown.state)
        assertTrue(shown.power)
        assertEquals("the same state frame as before", before.commandFor(state), after.commandFor(shown.state))
        assertTrue(model.view(shown).swings.all { it.enabled })

        // written through: a new process restores the renewed remote, and there is nothing left to renew
        val again = store(dir, lib)
        assertEquals(after.swings, (again.definition(saved.id) as AcRemote).swings)
        assertArrayEquals(plan[0].snapshot, again.snapshotBytes(saved.id))
        assertTrue(SnapshotRefresh.plan(again.remotes, again::snapshotBytes, lib).isEmpty())
    }

    @Test
    fun aSavedRemoteOfAKeyedCodeSetGainsItsSwingKey() {
        assumeTrue(pack.isFile)
        val lib = library()
        val s = store(tmp.newFolder(), lib)
        val saved = s.add("Office AC", DeviceCategory.AC, "lg", "LG", "lg/uvyelqll", "LG AC 2", old("lg-uvyelqll-1.0.0.snap"))
        assertTrue((s.definition(saved.id) as AcRemote).keys.isEmpty())
        for (p in SnapshotRefresh.plan(s.remotes, s::snapshotBytes, lib)) s.renewSnapshot(p.id, p.codesetRef, p.snapshot)
        val after = s.definition(saved.id) as AcRemote
        assertEquals(listOf(Keys.SWING), after.keys.map { it.key })
        assertTrue(after.swings.isEmpty())
        assertEquals(1, AcModel(after).swingKeys.size)
    }

    @Test
    fun onlyAirConditionersTheLibraryStillHasAreRenewed() {
        assumeTrue(pack.isFile)
        val lib = library()
        val sample = SampleLibrary()
        val s = store(tmp.newFolder(), lib)
        val current = lib.snapshot(DeviceCategory.AC, "lg/7h5kttvy")
        val upToDate = s.add("A", DeviceCategory.AC, "lg", "LG", "lg/7h5kttvy", "LG AC 1", current)
        // a code set this library does not have (its content was corrected since: another ref now): left as it is
        val gone = s.add("B", DeviceCategory.AC, "lg", "LG", "lg/aaaaaaaa", "LG AC 9", old("lg-7h5kttvy-1.0.0.snap"))
        // other categories never: their refs do not promise the same content
        val tv = s.add("C", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "Samsung TV 1", sample.snapshot(DeviceCategory.TV, "smp-lg-1"))
        assertTrue(SnapshotRefresh.applies(s.remotes))
        assertTrue(SnapshotRefresh.plan(s.remotes, s::snapshotBytes, lib).isEmpty())
        assertNotNull(s.definition(gone.id))
        assertNotNull(s.definition(tv.id))
        assertNotNull(s.definition(upToDate.id))
        assertFalse(SnapshotRefresh.applies(s.remotes.filter { it.category != DeviceCategory.AC }))
    }

    @Test
    fun anUnreadableSnapshotIsRepaired() {
        assumeTrue(pack.isFile)
        val lib = library()
        val s = store(tmp.newFolder(), lib)
        val broken = s.add("A", DeviceCategory.AC, "lg", "LG", "lg/7h5kttvy", "LG AC 1", byteArrayOf(1, 2, 3))
        assertEquals("shown as needing to be added again", null, s.definition(broken.id))
        val plan = SnapshotRefresh.plan(s.remotes, s::snapshotBytes, lib)
        assertEquals(1, plan.size)
        assertTrue(s.renewSnapshot(plan[0].id, plan[0].codesetRef, plan[0].snapshot))
        assertNotNull(s.definition(broken.id))
    }

    @Test
    fun aRemoteRepairedOrRemovedMeanwhileIsNotOverwritten() {
        assumeTrue(pack.isFile)
        val lib = library()
        val s = store(tmp.newFolder(), lib)
        val a = s.add("A", DeviceCategory.AC, "lg", "LG", "lg/7h5kttvy", "LG AC 1", old("lg-7h5kttvy-1.0.0.snap"))
        val b = s.add("B", DeviceCategory.AC, "lg", "LG", "lg/uvyelqll", "LG AC 2", old("lg-uvyelqll-1.0.0.snap"))
        val plan = SnapshotRefresh.plan(s.remotes, s::snapshotBytes, lib)
        assertEquals(2, plan.size)
        // between the background check and its result: A was re-paired to another code set, B was deleted
        s.replaceCodeset(a.id, "lg/uvyelqll", "LG AC 2", lib.snapshot(DeviceCategory.AC, "lg/uvyelqll"))
        s.delete(b.id)
        assertFalse(s.renewSnapshot(plan[0].id, plan[0].codesetRef, plan[0].snapshot))
        assertFalse(s.renewSnapshot(plan[1].id, plan[1].codesetRef, plan[1].snapshot))
        assertEquals(listOf(Keys.SWING), (s.definition(a.id) as AcRemote).keys.map { it.key })
    }
}
