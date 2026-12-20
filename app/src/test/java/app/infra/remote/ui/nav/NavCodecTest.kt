package app.infra.remote.ui.nav

import app.infra.core.DeviceCategory
import org.junit.Assert.assertEquals
import org.junit.Test

/** The back stack survives activity recreation / process death as a compact string. */
class NavCodecTest {

    @Test
    fun everyDestinationRoundTrips() {
        val stacks = listOf(
            listOf(Screen.Home),
            listOf(Screen.Home, Screen.Add(AddStart.Type)),
            listOf(Screen.Home, Screen.Settings, Screen.Sources),
            listOf(Screen.Home, Screen.Settings, Screen.Licences),
            listOf(Screen.Home, Screen.Manage, Screen.Add(AddStart.Retest("rmxuowa2s71g"))),
        ) + DeviceCategory.entries.map { listOf(Screen.Home, Screen.Add(AddStart.Brand(it))) }
        for (s in stacks) assertEquals(s, NavCodec.decode(NavCodec.encode(s)))
    }

    @Test
    fun homeOnlyEncodesToNothing() {
        assertEquals("", NavCodec.encode(listOf(Screen.Home)))
        assertEquals(listOf(Screen.Home), NavCodec.decode(null))
        assertEquals(listOf(Screen.Home), NavCodec.decode(""))
    }

    @Test
    fun oddRemoteIdsAreEscaped() {
        val s = listOf(Screen.Home, Screen.Add(AddStart.Retest("a|b%7Cc")), Screen.Settings)
        assertEquals(s, NavCodec.decode(NavCodec.encode(s)))
    }

    @Test
    fun deletedRetestRemoteAndUnknownTokensAreDropped() {
        val text = NavCodec.encode(listOf(Screen.Home, Screen.Manage, Screen.Add(AddStart.Retest("gone"))))
        assertEquals(listOf(Screen.Home, Screen.Manage), NavCodec.decode(text) { it != "gone" })
        assertEquals(listOf(Screen.Home, Screen.Settings), NavCodec.decode("future.screen|settings|add.brand.robot"))
    }

    @Test
    fun brandStartHashIsStableAcrossProcesses() {
        // Root AnimatedContent keys content by Screen; an identity hash would lose saved state.
        assertEquals("tv".hashCode(), AddStart.Brand(DeviceCategory.TV).hashCode())
        assertEquals(Screen.Add(AddStart.Brand(DeviceCategory.AC)).hashCode(), Screen.Add(AddStart.Brand(DeviceCategory.AC)).hashCode())
    }
}
