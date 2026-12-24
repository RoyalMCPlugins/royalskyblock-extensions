package com.mystipixel.royalskyblock.ext.ecominions

import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.util.logging.Logger

/**
 * This extension's settings, from `extensions/EcoMinions/config.yml`. A setting the file doesn't have, a whole
 * missing section included, has its default: an old or wrongly edited file must not quietly lift the cap.
 */
data class MinionConfig(
    val limitEnabled: Boolean,
    val limitBase: Int,
    /** The RoyalSkyblock upgrade whose value adds to the base; null for none. */
    val limitUpgrade: String?,
    val limitMessage: String,
    val otherProfileMessage: String,
    val notMemberMessage: String,
) {
    companion object {
        val DEFAULT = from(YamlConfiguration())

        fun from(config: ConfigurationSection) = MinionConfig(
            limitEnabled = config.getBoolean("island-limit.enabled", true),
            limitBase = config.getInt("island-limit.base", 5).coerceAtLeast(0),
            limitUpgrade = config.getString("island-limit.upgrade", "minions")?.trim()?.takeIf { it.isNotEmpty() },
            limitMessage = config.getString("island-limit.message",
                "&cThis island already has &e%limit% &cminions. Upgrade Minion Slots to place more.")!!,
            otherProfileMessage = config.getString("profile-guard.message", ProfileGuard.DEFAULT_OTHER_PROFILE)!!,
            notMemberMessage = config.getString("profile-guard.not-member-message",
                ProfileGuard.DEFAULT_NOT_A_MEMBER)!!,
        )

        /** The file's settings, or [previous] (the defaults at startup) while it can't be read. */
        fun read(file: File, previous: MinionConfig?, logger: Logger): MinionConfig {
            val yaml = YamlConfiguration()
            try {
                yaml.load(file)
            } catch (problem: Exception) {
                logger.severe("$file could not be read, so " + (if (previous != null) "the previous settings stay"
                        else "the default settings are") + " in use until it is fixed: ${problem.message}")
                return previous ?: DEFAULT
            }
            if (!yaml.isConfigurationSection("island-limit")) {
                logger.warning("$file has no island-limit section (or it is indented wrongly): the default island"
                        + " limit is in use.")
            }
            return from(yaml)
        }
    }
}
