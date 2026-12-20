package app.infra.remote.ir

import app.infra.core.IrCommand
import app.infra.core.IrSender
import app.infra.core.IrTransmitter
import app.infra.core.ProtocolCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA m1: a held key stops the moment the app is covered (focus loss, pause, stop, screen off). */
class HostHiddenTest {
    private class FakeSender : IrSender {
        override var listener: IrSender.Listener? = null
        val log = ArrayList<String>()
        override fun press(command: IrCommand) { log += "press" }
        override fun release() { log += "release" }
        override fun tap(command: IrCommand) { log += "tap" }
        override fun close() = Unit
    }

    private val tx = object : IrTransmitter {
        override val hasEmitter = true
        override val carrierRanges = emptyList<IntRange>()
        override fun transmit(carrierHz: Int, pattern: IntArray) = Unit
    }

    private val cmd = ProtocolCommand("NEC1", mapOf("D" to 7L, "F" to 2L))

    @Test
    fun hidingTheAppReleasesTheHoldAndEndsKeyGestures() {
        val sender = FakeSender()
        val send = SendController(sender, tx)
        val owner = Any()
        val epoch = HoldGuard.epoch
        assertTrue(send.press(owner, cmd))
        assertTrue(send.owns(owner))
        send.onHostHidden()
        assertEquals(listOf("press", "release"), sender.log)
        assertFalse(send.owns(owner))
        assertEquals(epoch + 1, HoldGuard.epoch)
        // The finger lifting later does not release twice, and nothing repeats.
        send.release(owner)
        assertEquals(listOf("press", "release"), sender.log)
    }

    @Test
    fun hidingWithNothingHeldSendsNothing() {
        val sender = FakeSender()
        val send = SendController(sender, tx)
        send.onHostHidden()
        assertEquals(emptyList<String>(), sender.log)
    }
}
