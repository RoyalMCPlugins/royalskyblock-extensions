package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.ext.ecominions.MinionEffects.xpShortOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MinionEffectsTest {

    @Test
    fun `xp below the next level is untouched`() {
        assertEquals(5.0, xpShortOf(needed = 100.0, banked = 90.0, amount = 5.0))
        assertEquals(5.0, xpShortOf(needed = Double.POSITIVE_INFINITY, banked = 90.0, amount = 5.0))
    }

    @Test
    fun `xp stops just short of the next level, however much is earned`() {
        for (amount in listOf(10.0, 11.0, 1_000_000.0)) {
            val banked = 90.0 + xpShortOf(needed = 100.0, banked = 90.0, amount = amount)
            assertTrue(banked < 100.0 && banked > 99.0)
            assertEquals(0.0, xpShortOf(needed = 100.0, banked = banked, amount = 1.0), 1e-9)
        }
        assertEquals(0.0, xpShortOf(needed = 0.0, banked = 0.0, amount = 3.0))
    }
}
