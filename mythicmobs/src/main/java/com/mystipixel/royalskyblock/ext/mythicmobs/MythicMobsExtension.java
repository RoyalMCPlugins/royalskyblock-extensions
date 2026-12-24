package com.mystipixel.royalskyblock.ext.mythicmobs;

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin;
import com.willfp.eco.core.EcoPlugin;
import com.willfp.eco.core.extensions.Extension;
import org.bukkit.Bukkit;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;

/**
 * Lets RoyalSkyblock spawn MythicMobs mobs ({@code island-mobs.provider: mythicmobs}).
 *
 * <p>The provider registers in {@code onEnable} because eco enables extensions before the host's
 * enable, so it is in the registry before island mob spawning looks for it. It registers even without
 * MythicMobs installed and reports itself unavailable.
 */
public final class MythicMobsExtension extends Extension {

    // null while disabled
    private volatile MobLevels levels;

    public MythicMobsExtension(EcoPlugin plugin) {
        super(plugin);
    }

    @Override
    protected void onEnable() {
        RoyalSkyblockPlugin host = RoyalSkyblockPlugin.Companion.get();

        if (!host.extensionEnabled(getName())) {
            getLogger().info(getName() + " is listed in extensions.disabled, not registering.");
            return;
        }

        this.levels = loadLevels(MobLevels.FLAT);

        try {
            host.integrations().registerMobProvider(new MythicMobsProvider(getLogger(), () -> levels));
        } catch (Throwable failed) {
            // An extension that throws in onEnable takes its host down with it; a broken integration
            // should cost one jar, not the server.
            getLogger().severe("Could not register the MythicMobs backend: " + failed);
            return;
        }

        if (Bukkit.getPluginManager().getPlugin("MythicMobs") == null) {
            getLogger().warning("Registered, but MythicMobs is not installed: this extension does "
                    + "nothing until it is.");
            return;
        }
        getLogger().info("MythicMobs backend registered. Set island-mobs.provider to 'mythicmobs' to use it.");
    }

    // eco calls this on every host reload (and twice during startup)
    @Override
    protected void onReload() {
        if (levels != null) {
            this.levels = loadLevels(levels);
        }
    }

    // Reads extensions/<name>/config.yml, not getDataFolder() (that is the host's folder). The default is
    // copied out of this jar by hand: getResourceAsStream("/config.yml") returns the host's config.yml.
    private MobLevels loadLevels(MobLevels previous) {
        Path file = getPlugin().getDataFolder().toPath().resolve("extensions").resolve(getName())
                .resolve("config.yml");
        if (Files.notExists(file)) {
            try (JarFile jar = new JarFile(getFile());
                 InputStream bundled = jar.getInputStream(jar.getJarEntry("config.yml"))) {
                Files.createDirectories(file.getParent());
                Files.copy(bundled, file);
                getLogger().info("Wrote default config to " + file + ".");
            } catch (IOException problem) {
                getLogger().severe("Could not write " + file + ": " + problem.getMessage());
                return previous;
            }
        }
        return MobLevels.read(file.toFile(), previous, getLogger());
    }

    @Override
    protected void onDisable() {
        // Nothing to undo: the registry lives and dies with the host.
    }
}
