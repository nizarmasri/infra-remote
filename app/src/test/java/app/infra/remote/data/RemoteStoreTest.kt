package app.infra.remote.data

import app.infra.core.DeviceCategory
import app.infra.core.sample.SampleLibrary
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Executor

class RemoteStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val sample = SampleLibrary()
    private val codec = SnapshotCodec { c, b -> sample.restore(c, b) }
    private val direct = Executor { it.run() }
    private var now = 1_000L

    private fun store(dir: File) = FileRemoteStore(dir, codec, direct) { now++ }

    private fun snap(ref: String) = sample.snapshot(DeviceCategory.TV, ref)

    @Test
    fun addPersistsAndReloads() {
        val dir = tmp.newFolder()
        val s = store(dir)
        val a = s.add("Living room TV", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "Samsung TV 1", snap("smp-samsung-1"))
        val b = s.add("Bedroom TV", DeviceCategory.TV, "lg", "LG", "smp-lg-1", "LG TV 1", snap("smp-lg-1"))
        assertEquals(b.id, s.lastUsedId)
        assertTrue(File(dir, "remotes.json").isFile)
        assertTrue(File(dir, "remotes/${a.id}.snap").isFile)

        val again = store(dir)
        assertEquals(listOf("Living room TV", "Bedroom TV"), again.remotes.map { it.name })
        assertEquals(b.id, again.lastUsedId)
        assertNotNull(again.definition(a.id))
        assertEquals(DeviceCategory.TV, again.get(a.id)!!.category)
    }

    @Test
    fun renameReorderMarkUsedAndUiState() {
        val dir = tmp.newFolder()
        val s = store(dir)
        val a = s.add("A", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "t", snap("smp-samsung-1"))
        val b = s.add("B", DeviceCategory.TV, "lg", "LG", "smp-lg-1", "t", snap("smp-lg-1"))
        s.rename(a.id, "  Kitchen TV ")
        s.reorder(listOf(b.id, a.id))
        s.markUsed(a.id)
        s.setUi(a.id, "ac", "1|cool|24|auto|off")
        s.setUi(a.id, "x", "y")
        s.setUi(a.id, "x", null)

        val again = store(dir)
        assertEquals(listOf("B", "Kitchen TV"), again.remotes.map { it.name })
        assertEquals(listOf(0, 1), again.remotes.map { it.order })
        assertEquals(a.id, again.lastUsedId)
        assertEquals(mapOf("ac" to "1|cool|24|auto|off"), again.get(a.id)!!.ui)
    }

    @Test
    fun deleteAndUndoRestoresPositionSnapshotAndLastUsed() {
        val dir = tmp.newFolder()
        val s = store(dir)
        val a = s.add("A", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "t", snap("smp-samsung-1"))
        val b = s.add("B", DeviceCategory.TV, "lg", "LG", "smp-lg-1", "t", snap("smp-lg-1"))
        s.add("C", DeviceCategory.TV, "sony", "Sony", "smp-sony-1", "t", snap("smp-sony-1"))
        s.markUsed(b.id)
        val deleted = s.delete(b.id)!!
        assertEquals(listOf("A", "C"), s.remotes.map { it.name })
        assertEquals(a.id, s.lastUsedId) // falls back to the first
        assertTrue(!File(dir, "remotes/${b.id}.snap").exists())
        s.undoDelete(deleted)
        assertEquals(listOf("A", "B", "C"), s.remotes.map { it.name })
        assertEquals(b.id, s.lastUsedId)
        assertNotNull(store(dir).definition(b.id))
    }

    @Test
    fun corruptSnapshotMeansNeedsReadding() {
        val dir = tmp.newFolder()
        val s = store(dir)
        val a = s.add("A", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "t", snap("smp-samsung-1"))
        File(dir, "remotes/${a.id}.snap").writeText("not a snapshot")
        val again = store(dir)
        assertNull(again.definition(a.id))
        assertEquals(1, again.remotes.size)
    }

    @Test
    fun corruptIndexStartsEmpty() {
        val dir = tmp.newFolder()
        File(dir, "remotes.json").writeText("{ broken")
        assertTrue(store(dir).remotes.isEmpty())
    }

    @Test
    fun replaceCodesetKeepsNameAndOrder() {
        val dir = tmp.newFolder()
        val s = store(dir)
        val a = s.add("A", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "Samsung TV 1", snap("smp-samsung-1"))
        s.replaceCodeset(a.id, "smp-samsung-2", "Samsung TV 2", snap("smp-samsung-2"))
        val again = store(dir)
        assertEquals("smp-samsung-2", again.get(a.id)!!.codesetRef)
        assertEquals("A", again.get(a.id)!!.name)
        assertArrayEquals(snap("smp-samsung-2"), File(dir, "remotes/${a.id}.snap").readBytes())
    }

    @Test
    fun uniqueNames() {
        val s = FileRemoteStore(null, codec, direct)
        s.add("Samsung TV", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "t", snap("smp-samsung-1"))
        assertEquals("Samsung TV 2", s.uniqueName("Samsung TV"))
        s.add("Samsung TV 2", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-2", "t", snap("smp-samsung-2"))
        assertEquals("samsung tv 3", s.uniqueName("samsung tv"))
        assertEquals("LG TV", s.uniqueName("LG TV"))
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val r = SavedRemote("r1", "Name “quoted”", DeviceCategory.AC, "gree", "Gree", "ref", "Gree AC 1", 3, 99L, mapOf("ac" to "{\"t\":24}"))
        val (list, last) = FileRemoteStore.decode(FileRemoteStore.encode(listOf(r), "r1"))
        assertEquals(listOf(r), list)
        assertEquals("r1", last)
        val (_, none) = FileRemoteStore.decode(FileRemoteStore.encode(listOf(r), null))
        assertNull(none)
    }
}
