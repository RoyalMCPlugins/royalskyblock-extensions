package com.mystipixel.royalskyblock.ext.mythicmobs;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class MobLevelsTest {

    @TempDir
    Path dir;

    @Test
    void levelOneUnlessConfigured() {
        assertEquals(1, MobLevels.FLAT.forIsland(500));
        assertEquals(MobLevels.FLAT, MobLevels.from(new YamlConfiguration()));
    }

    @Test
    void scalesWithTheIslandWithinItsBounds() {
        MobLevels levels = new MobLevels(0.05, 20);
        assertEquals(11, levels.forIsland(200));   // the documented example
        assertEquals(1, levels.forIsland(19));
        assertEquals(20, levels.forIsland(10_000));
        assertEquals(1, new MobLevels(-1, 20).forIsland(200));
        assertEquals(1, new MobLevels(1, 0).forIsland(200));
    }

    @Test
    void theBundledConfigChangesNothing() {
        File bundled = new File("src/main/resources/config.yml");
        assertEquals(MobLevels.FLAT, MobLevels.read(bundled, null, Logger.getLogger("test")));
    }

    @Test
    void aBrokenFileKeepsThePreviousLevels() throws IOException {
        Path file = dir.resolve("config.yml");
        Files.writeString(file, "level:\n\tmax: 5\n");
        MobLevels previous = new MobLevels(1, 50);
        assertSame(previous, MobLevels.read(file.toFile(), previous, Logger.getLogger("test")));
    }
}
