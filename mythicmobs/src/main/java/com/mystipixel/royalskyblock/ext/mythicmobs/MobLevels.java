package com.mystipixel.royalskyblock.ext.mythicmobs;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.logging.Logger;

/**
 * Which MythicMobs level an island's mobs spawn at, from this extension's config.yml.
 *
 * @param perIslandLevel mob levels per island level; 0 keeps every mob at level 1
 * @param max            the highest level a mob spawns at
 */
record MobLevels(double perIslandLevel, double max) {

    /** Every mob at level 1. */
    static final MobLevels FLAT = new MobLevels(0, 100);

    /** Never below 1, whatever the settings say. */
    double forIsland(double islandLevel) {
        return Math.max(1, Math.min(max, Math.floor(1 + islandLevel * perIslandLevel)));
    }

    static MobLevels from(ConfigurationSection config) {
        return new MobLevels(config.getDouble("level.per-island-level", FLAT.perIslandLevel),
                config.getDouble("level.max", FLAT.max));
    }

    /** The file's settings, or {@code previous} while the file can't be read. */
    static MobLevels read(File file, MobLevels previous, Logger logger) {
        YamlConfiguration loaded = new YamlConfiguration();
        try {
            loaded.load(file);
            return from(loaded);
        } catch (IOException | InvalidConfigurationException broken) {
            logger.severe(file + " could not be read, so island mobs keep the levels they had until it is fixed: "
                    + broken.getMessage());
            return previous;
        }
    }
}
