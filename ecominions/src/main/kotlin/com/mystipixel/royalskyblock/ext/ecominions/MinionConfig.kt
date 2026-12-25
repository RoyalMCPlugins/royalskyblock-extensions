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
    /** Minions work while any island member is online; false leaves it to EcoMinions' own setting. */
    val workForMembers: Boolean,
    val limitEnabled: Boolean,
    val limitBase: Int,
    /** The RoyalSkyblock upgrade whose value adds to the base; null for none. */
    val limitUpgrade: String?,
    /** Extra slots by how many different minions the profile has placed; empty while the feature is off. */
    val uniqueSlots: Map<Int, Int>,
    val limitMessage: String,
    val otherProfileMessage: String,
    val notMemberMessage: String,
    val menu: MenuText,
) {
    /** Everything `/is minions` shows. */
    data class MenuText(
        val title: String,
        val lore: List<String>,
        val working: String,
        val idle: String,
        val storage: String,
        val storageFull: String,
        val noFuel: String,
        val awayName: String,
        val awayNote: List<String>,
        val noIsland: String,
        val noMinions: String,
    )

    /** The extra slots for [placed] different minions: the value of the highest step reached. */
    fun slotsFor(placed: Int): Int = uniqueSlots.filterKeys { it <= placed }.maxByOrNull { it.key }?.value ?: 0

    fun highestUniqueSlots(): Int = uniqueSlots.values.maxOrNull() ?: 0

    companion object {
        // before DEFAULT, which reads them
        private val DEFAULT_SLOTS = mapOf(5 to 1, 15 to 2, 30 to 3, 50 to 4, 75 to 5, 100 to 6)
        private val DEFAULT_LORE = listOf("&7Level: &f%level%", "&7Placed by: &f%owner%", "&7Status: %status%",
            "&7Storage: %storage%", "&7Fuel: %fuel%", "&7At: &f%x%, %y%, %z%")
        private val DEFAULT_AWAY_NOTE = listOf("&8Last seen; it is out of range right now.")

        val DEFAULT = from(YamlConfiguration())

        fun from(config: ConfigurationSection) = MinionConfig(
            workForMembers = config.getBoolean("coop.work-while-member-online", true),
            limitEnabled = config.getBoolean("island-limit.enabled", true),
            limitBase = config.getInt("island-limit.base", 5).coerceAtLeast(0),
            limitUpgrade = config.text("island-limit.upgrade", "minions").trim().takeIf { it.isNotEmpty() },
            uniqueSlots = if (config.getBoolean("island-limit.unique-minions.enabled", false))
                slots(config.getConfigurationSection("island-limit.unique-minions.slots")) else emptyMap(),
            limitMessage = config.text("island-limit.message",
                "&cThis island already has &e%limit% &cminions. Upgrade Minion Slots to place more."),
            otherProfileMessage = config.text("profile-guard.message", ProfileGuard.DEFAULT_OTHER_PROFILE),
            notMemberMessage = config.text("profile-guard.not-member-message", ProfileGuard.DEFAULT_NOT_A_MEMBER),
            menu = MenuText(
                title = config.text("minions-menu.title", "Island Minions (%count%/%limit%)"),
                lore = if (config.isList("minions-menu.lore")) config.getStringList("minions-menu.lore") else DEFAULT_LORE,
                working = config.text("minions-menu.working", "&aWorking"),
                idle = config.text("minions-menu.idle", "&7Idle"),
                storage = config.text("minions-menu.storage", "&f%used%/%size% slots"),
                storageFull = config.text("minions-menu.storage-full", "&cFull (%size% slots)"),
                noFuel = config.text("minions-menu.no-fuel", "&7None"),
                awayName = config.text("minions-menu.away-name", "&7Minion out of range"),
                awayNote = if (config.isList("minions-menu.away-note")) config.getStringList("minions-menu.away-note")
                        else DEFAULT_AWAY_NOTE,
                noIsland = config.text("minions-menu.no-island", "&cYou don't have an island on this profile."),
                noMinions = config.text("minions-menu.no-minions", "&7There are no minions on your island yet."),
            ),
        )

        private fun ConfigurationSection.text(path: String, fallback: String): String = getString(path, fallback)!!

        private fun slots(steps: ConfigurationSection?): Map<Int, Int> {
            if (steps == null) {
                return DEFAULT_SLOTS
            }
            return steps.getKeys(false).mapNotNull { key ->
                key.toIntOrNull()?.takeIf { it > 0 }?.let { it to steps.getInt(key).coerceAtLeast(0) }
            }.toMap()
        }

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
