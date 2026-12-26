package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.ext.ecominions.UniqueMinions.Companion.storedIn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.UUID

class UniqueMinionsTest {

    private val profile = UUID.randomUUID()

    @Test
    fun `a stored list is found`() {
        assertEquals(setOf("stone:1", "stone:2"), storedIn(mapOf(profile to listOf("stone:1", "stone:2")), profile))
    }

    @Test
    fun `nothing stored is an empty list`() {
        assertEquals(emptySet<String>(), storedIn(null, profile))
        assertEquals(emptySet<String>(), storedIn(mapOf(UUID.randomUUID() to listOf("stone:1")), profile))
    }
}
