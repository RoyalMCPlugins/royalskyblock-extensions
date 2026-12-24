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
}
