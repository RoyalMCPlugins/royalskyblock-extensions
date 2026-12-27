package com.mystipixel.royalskyblock.ext.ecominions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.UUID

class CollectClaimsTest {

    private val claims = CollectClaims()
    private val item = UUID.randomUUID()

    @Test
    fun `only what is gone a tick later counts`() {
        assertEquals(64, claims.report(item, 64)(0))
        assertEquals(10, claims.report(item, 64)(54))
        assertEquals(0, claims.report(item, 64)(64))
    }

    @Test
    fun `two minions at one stack are not paid for more than the stack`() {
        val first = claims.report(item, 64)
        val second = claims.report(item, 54)
        assertEquals(10, first(0))
        assertEquals(54, second(0))
    }

    @Test
    fun `what someone else takes afterwards doesn't count`() {
        val full = claims.report(item, 64)
        claims.settle(item, 64)
        assertEquals(0, full(0))
    }

    @Test
    fun `a rest that grows by merging doesn't take away from what was collected`() {
        val taken = claims.report(item, 64)
        claims.settle(item, 54)
        assertEquals(10, taken(60))
    }

    @Test
    fun `items don't mix`() {
        val one = claims.report(item, 5)
        val other = claims.report(UUID.randomUUID(), 7)
        claims.settle(item, 5)
        assertEquals(0, one(0))
        assertEquals(7, other(0))
    }

    @Test
    fun `the next round starts fresh`() {
        assertEquals(10, claims.report(item, 64)(54))
        assertEquals(54, claims.report(item, 54)(0))
    }
}
