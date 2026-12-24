package com.mystipixel.royalskyblock.ext.ecominions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.UUID

class IslandMinionsTest {

    private val island = UUID.randomUUID()
    private val other = UUID.randomUUID()
    private val minion = UUID.randomUUID()
    private val elsewhere = UUID.randomUUID()

    private val recorded = listOf("RoyalSkyblock|$island|$minion", "RoyalSkyblock|$other|$elsewhere",
        "BentoBox|$island|$elsewhere", "RoyalSkyblock|$island|not-a-uuid")

    @Test
    fun `reads only this island's minions from this plugin`() {
        assertEquals(listOf(minion), IslandMinions.recordedOn(recorded, "RoyalSkyblock", island))
    }

    @Test
    fun `clearing an island leaves the others`() {
        assertEquals(listOf(recorded[1], recorded[2]), IslandMinions.withoutIsland(recorded, "RoyalSkyblock", island))
    }

    @Test
    fun `clearing a player's minions goes by the minion, whatever its type`() {
        val placed = listOf("$minion:cobblestone", "$elsewhere:wheat")
        assertEquals(listOf("$elsewhere:wheat"), IslandMinions.withoutMinions(placed, setOf(minion)))
    }
}
