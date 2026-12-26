package com.mystipixel.royalskyblock.ext.ecominions

import org.bukkit.event.Cancellable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger

class CollectGuardTest {

    private class Collecting(private var cancelled: Boolean = false) : Cancellable {
        override fun isCancelled(): Boolean = cancelled
        override fun setCancelled(cancel: Boolean) {
            cancelled = cancel
        }
    }

    private val logged = mutableListOf<LogRecord>()
    private val logger = Logger.getAnonymousLogger().apply {
        useParentHandlers = false
        addHandler(object : Handler() {
            override fun publish(record: LogRecord) {
                logged += record
            }

            override fun flush() = Unit
            override fun close() = Unit
        })
    }
    private val failed = LogOnce(logger, "failed")

    @Test
    fun `the minion takes what the island may take`() {
        val event = Collecting()
        CollectGuard.check(event, failed) { true }
        assertFalse(event.isCancelled)
    }

    @Test
    fun `the item stays when the island may not take it`() {
        val event = Collecting()
        CollectGuard.check(event, failed) { false }
        assertTrue(event.isCancelled)
        assertEquals(0, logged.size)
    }

    @Test
    fun `an answer that can't be had counts as no and is logged once`() {
        repeat(3) {
            val event = Collecting()
            CollectGuard.check(event, failed) { throw NoSuchMethodError("changed") }
            assertTrue(event.isCancelled)
        }
        assertEquals(1, logged.size)
    }

    @Test
    fun `a yes doesn't undo another plugin's no`() {
        val event = Collecting(cancelled = true)
        CollectGuard.check(event, failed) { true }
        assertTrue(event.isCancelled)
    }
}
