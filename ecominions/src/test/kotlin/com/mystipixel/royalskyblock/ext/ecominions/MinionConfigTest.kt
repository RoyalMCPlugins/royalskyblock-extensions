package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.ext.ecominions.IslandMinionLimit.Companion.conflicts
import com.mystipixel.royalskyblock.ext.ecominions.IslandMinionLimit.OwnLimits
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.logging.Logger

class MinionConfigTest {

    private val logger = Logger.getLogger("test")

    @TempDir
    lateinit var dir: Path

    private fun read(text: String, previous: MinionConfig? = null): MinionConfig {
        val file = dir.resolve("config.yml")
        Files.writeString(file, text)
        return MinionConfig.read(file.toFile(), previous, logger)
    }

    @Test
    fun `a missing section keeps the cap on with its defaults`() {
        val settings = read("profile-guard:\n  message: hi\n")
        assertTrue(settings.limitEnabled)
        assertEquals(5, settings.limitBase)
        assertEquals("minions", settings.limitUpgrade)
        assertEquals("hi", settings.otherProfileMessage)
    }

    @Test
    fun `minions work for the whole island unless switched off`() {
        assertTrue(read("island-limit:\n  base: 5\n").workForMembers)
        assertEquals(false, read("coop:\n  work-while-member-online: false\n").workForMembers)
    }

    @Test
    fun `an empty upgrade means none`() {
        assertNull(read("island-limit:\n  upgrade: ''\n").limitUpgrade)
    }

    @Test
    fun `a broken file keeps the previous settings, or the defaults at startup`() {
        val previous = MinionConfig.DEFAULT.copy(limitBase = 12)
        assertSame(previous, read("island-limit:\n\tbase: 1\n", previous))
        assertSame(MinionConfig.DEFAULT, read("island-limit:\n\tbase: 1\n"))
    }

    @Test
    fun `the bundled config has the default settings`() {
        val bundled = read(Files.readString(Path.of("src/main/resources/config.yml")))
        assertEquals(MinionConfig.DEFAULT, bundled)
    }

    @Test
    fun `warns only about EcoMinions limits an island can outgrow`() {
        val on = MinionConfig.DEFAULT
        val none = Int.MAX_VALUE
        assertEquals(0, conflicts(on, 15, OwnLimits(none, none, true)).size)
        assertEquals(0, conflicts(on, 15, OwnLimits(15, 20, true)).size)
        assertEquals(1, conflicts(on, 15, OwnLimits(5, none, true)).size)
        assertEquals(3, conflicts(on, 15, OwnLimits(5, 5, false)).size)
        assertEquals(0, conflicts(on.copy(limitEnabled = false), 15, OwnLimits(5, 5, true)).size)
    }

    @Test
    fun `unique-minion slots follow the highest step reached, and are off by default`() {
        assertEquals(0, MinionConfig.DEFAULT.slotsFor(500))
        val on = read("island-limit:\n  unique-minions:\n    enabled: true\n    slots:\n      10: 2\n      5: 1\n      x: 9\n")
        assertEquals(listOf(0, 1, 1, 2, 2), listOf(4, 5, 9, 10, 99).map(on::slotsFor))
        assertEquals(2, on.highestUniqueSlots())
        // without its own steps: the bundled ones
        assertEquals(6, read("island-limit:\n  unique-minions:\n    enabled: true\n").highestUniqueSlots())
    }

    @Test
    fun `fuel time is short`() {
        assertEquals(listOf("0s", "45s", "2m 5s", "2h", "1d 3h"),
            listOf(0L, 45, 125, 7200, 97260).map { MinionsMenu.duration(it * 1000) })
    }
}
