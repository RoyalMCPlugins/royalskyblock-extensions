package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.willfp.eco.core.EcoPlugin
import com.willfp.eco.core.extensions.Extension
import org.bukkit.Bukkit

/**
 * Adds what EcoMinions doesn't give players in libreforge (the `minion_fuel` and `minion_owner_mine`
 * triggers and the `minion_count_above` condition) for the whole eco suite, and registers RoyalSkyblock's
 * islands with EcoMinions' island API so island roles decide minion access ([IslandHook]). EcoMinions' own triggers,
 * such as `minion_pickup` and `minion_place`, come from EcoMinions.
 *
 * Registration must happen in onEnable: eco enables extensions before the host's enable, where
 * RoyalSkyblock compiles its perk and upgrade effect chains, and a chain referencing `minion_owner_mine`
 * fails with an unknown-id violation if the trigger isn't registered yet.
 */
class EcoMinionsExtension(plugin: EcoPlugin) : Extension(plugin) {

    override fun onEnable() {
        val host = RoyalSkyblockPlugin.get()

        if (!host.extensionEnabled(name)) {
            logger.info("$name is listed in extensions.disabled, not registering.")
            return
        }

        if (Bukkit.getPluginManager().getPlugin("EcoMinions") == null) {
            logger.warning("EcoMinions is not installed: no minion triggers or conditions registered.")
            return
        }

        // each wrapped and reported separately: an extension that throws in onEnable disables its host
        try {
            if (MinionTriggers.register(plugin, logger)) {
                logger.info("Registered minion triggers (minion_fuel, minion_owner_mine).")
            } else {
                logger.warning("EcoMinions is installed but its events could not be read: minion triggers are off.")
            }
        } catch (failed: Throwable) {
            logger.severe("Could not register minion triggers: $failed")
        }

        // EcoMinions publishes its API when it enables, which may be after this host: wait for the first tick,
        // when every plugin is up
        Bukkit.getScheduler().runTask(plugin, Runnable {
            val config = loadConfig()
            try {
                if (IslandHook.register(logger)) {
                    logger.info("Registered RoyalSkyblock islands with EcoMinions: island roles now decide who may"
                            + " place, use and pick up minions (EcoMinions config: islands.privileges).")
                } else {
                    logger.warning("EcoMinions has no island API: visitors are not stopped from placing minions on"
                            + " islands. Update EcoMinions to 2026.49 or later.")
                }
            } catch (failed: Throwable) {
                logger.severe("Could not register RoyalSkyblock islands with EcoMinions: $failed")
            }
            try {
                val otherProfile = config.getString("profile-guard.message", ProfileGuard.DEFAULT_OTHER_PROFILE)
                val notAMember = config.getString("profile-guard.not-member-message", ProfileGuard.DEFAULT_NOT_A_MEMBER)
                if (ProfileGuard.register(plugin, logger) { verdict ->
                        if (verdict == ProfileGuard.Verdict.NOT_A_MEMBER) notAMember else otherProfile
                    }) {
                    logger.info("Minions can only be used from the island's own profile, by their owners too.")
                }
            } catch (failed: Throwable) {
                logger.severe("Could not register the minion profile guard: $failed. A minion's owner can use it"
                        + " from another profile.")
            }
            try {
                if (CoopMinions.register(plugin, logger)) {
                    logger.info("Minions left by former island members pass to the island owner.")
                }
            } catch (failed: Throwable) {
                logger.severe("Could not register coop minion hand-over: $failed")
            }
            try {
                if (IslandMinionLimit.register(plugin, config.getConfigurationSection("island-limit"), logger)) {
                    logger.info("Island minion limits on: each island's cap is island-limit.base plus its"
                            + " minions upgrade.")
                }
            } catch (failed: Throwable) {
                logger.severe("Could not register island minion limits: $failed")
            }
        })

        try {
            if (ConditionMinionCount.register()) {
                logger.info("Registered the minion_count_above condition.")
            } else {
                logger.warning("EcoMinions is installed but its API could not be read: minion_count_above is off.")
            }
        } catch (failed: Throwable) {
            logger.severe("Could not register minion_count_above: $failed")
        }
    }

    // extensions/<name>/config.yml, not getDataFolder() (the host's folder). The default is copied out of this
    // jar by hand: getResourceAsStream("/config.yml") resolves parent-first and returns the host's config.yml.
    private fun loadConfig(): org.bukkit.configuration.file.FileConfiguration {
        val dir = java.io.File(java.io.File(plugin.dataFolder, "extensions"), name)
        val file = java.io.File(dir, "config.yml")
        return try {
            if (!file.exists()) {
                if (!dir.exists() && !dir.mkdirs()) {
                    throw java.io.IOException("could not create $dir")
                }
                java.util.jar.JarFile(getFile()).use { jar ->
                    val entry = jar.getJarEntry("config.yml") ?: throw java.io.IOException("config.yml missing from jar")
                    jar.getInputStream(entry).use { java.nio.file.Files.copy(it, file.toPath()) }
                }
                logger.info("Wrote default config to ${file.path}.")
            }
            org.bukkit.configuration.file.YamlConfiguration().apply { load(file) }
        } catch (problem: Exception) {
            // a typo must not silently lift the cap: fall back to the bundled values, loudly
            logger.severe("Could not read $file (${problem.message}); using the default island limits.")
            org.bukkit.configuration.file.YamlConfiguration().apply {
                set("island-limit.enabled", true)
                set("island-limit.base", 5)
                set("island-limit.upgrade", "minions")
            }
        }
    }

    override fun onDisable() {
        // libreforge has no unregister; the registries are rebuilt with the host on reload
    }
}
