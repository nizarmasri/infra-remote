package app.infra.remote.ui.manage

import org.junit.Assert.assertEquals
import org.junit.Test

class ManageOrderTest {

    @Test
    fun aDragOrderIsKeptWhenNothingChanged() {
        assertEquals(listOf("b", "a", "c"), mergeOrder(listOf("b", "a", "c"), listOf("a", "b", "c")))
    }

    @Test
    fun anUndoDuringADragReturnsTheRemoteToItsPlaceNotTheEnd() {
        // "x" was deleted before the drag and restored (at index 1) while "c" was being dragged to the top.
        assertEquals(listOf("c", "x", "a", "b"), mergeOrder(listOf("c", "a", "b"), listOf("a", "x", "b", "c")))
        assertEquals(listOf("x", "b", "a"), mergeOrder(listOf("b", "a"), listOf("x", "a", "b")))
    }

    @Test
    fun remotesThatNoLongerExistAreDropped() {
        assertEquals(listOf("b", "a"), mergeOrder(listOf("b", "gone", "a"), listOf("a", "b")))
    }
}
