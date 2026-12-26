package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.willfp.eco.core.EcoPlugin
import com.willfp.eco.core.extensions.Extension
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import java.util.jar.JarFile
import java.util.logging.Level

/**
 * Connects EcoMinions with RoyalSkyblock: island roles decide who may use a minion ([IslandHook]), a player's
 * profiles stay apart ([ProfileGuard], [MinionEffects]), each island has its own cap ([IslandMinionLimit]), minions
 * work while any member is online ([CoopWork]) and those of former members pass to the island's owner ([CoopMinions]). For the whole eco suite it adds the `minion_fuel` and
 * `minion_owner_*` triggers and the `minion_count_above` condition; EcoMinions' own triggers, such as
 * `minion_pickup` and `minion_place`, come from EcoMinions.
 *
 * Registration must happen in onEnable: eco enables extensions before the host's enable, where
 * RoyalSkyblock compiles its perk and upgrade effect chains, and a chain referencing `minion_owner_mine`
 * fails with an unknown-id violation if the trigger isn't registered yet.
 */
class EcoMinionsExtension(plugin: EcoPlugin) : Extension(plugin) {

    // null until enabled, and while the extension is off
    @Volatile
    private var settings: MinionConfig? = null

    // null until EcoMinions' API is up, on the first tick
    @Volatile
    private var minions: IslandMinions? = null

    @Volatile
    private var limit: IslandMinionLimit? = null

    @Volatile
    private var unique: UniqueMinions? = null

    private var menu: MinionsMenu? = null

    private lateinit var countFailed: LogOnce

    override fun onEnable() {
        val host = RoyalSkyblockPlugin.get()

        if (!host.extensionEnabled(name)) {
            logger.info("$name is listed in extensions.disabled, not registering.")
            return
        }

        val ecoMinions = Bukkit.getPluginManager().getPlugin("EcoMinions")
        if (ecoMinions == null) {
            logger.warning("EcoMinions is not installed: no minion triggers or conditions registered.")
            return
        }

        // the newest part of RoyalSkyblock's API used here
        if (host.integrations().javaClass.methods.none { it.name == "registerSubcommand" }) {
            logger.severe("This version of the extension needs a newer RoyalSkyblock than the one installed, so it is"
                    + " off. Update RoyalSkyblock, or go back to the extension jar you had.")
            return
        }

        countFailed = LogOnce(logger, "Could not count an island's minions")
        settings = loadConfig()

        // each step wrapped and reported separately: an extension that throws in onEnable disables its host
        step("register minion triggers") {
            val registered = MinionTriggers.register(plugin, logger)
            logger.info("Registered ${registered.size} minion triggers: ${registered.joinToString()}.")
        }
        step("register minion_count_above") {
            ConditionMinionCount.register(::count)
            logger.info("Registered the minion_count_above condition.")
        }
        step("keep minions working for the whole island") {
            CoopWork.register(ecoMinions as EcoPlugin) { current().workForMembers }
        }
        step("tie minion effects to the island's profile") { MinionEffects.register(plugin, ecoMinions, logger) }
        step("register the minion placeholders") { registerPlaceholders(host) }
        step("register /is minions") {
            host.integrations().registerSubcommand("minions", { "See every minion on your island." }) { player, _ ->
                val overview = menu
                if (overview == null) {
                    player.sendMessage("Minions are not available right now.")
                } else {
                    step("open the minions menu") { overview.open(player) }
                }
            }
        }
        step("tie minion kills to the island's profile") { KillCredit.register(plugin, logger) }

        // EcoMinions publishes its API when it enables, which may be after this host: wait for the first tick,
        // when every plugin is up
        Bukkit.getScheduler().runTask(plugin, Runnable { connect(ecoMinions) })
    }

    private fun connect(ecoMinions: Plugin) {
        step("register RoyalSkyblock islands with EcoMinions") {
            if (IslandHook.register(logger)) {
                logger.info("Registered RoyalSkyblock islands with EcoMinions: island roles now decide who may"
                        + " place, use and pick up minions (EcoMinions config: islands.privileges).")
            } else {
                logger.warning("EcoMinions has no island API: visitors are not stopped from placing minions on"
                        + " islands. Update EcoMinions to 2026.49 or later.")
            }
        }
        step("keep a minion's owner from using it on another profile") {
            if (ProfileGuard.register(plugin, logger) { verdict ->
                    if (verdict == ProfileGuard.Verdict.NOT_A_MEMBER) current().notMemberMessage
                    else current().otherProfileMessage
                }) {
                logger.info("Minions can only be used from the island's own profile, by their owners too.")
            }
        }
        step("ask RoyalSkyblock before a minion picks up an item") {
            if (!CollectGuard.register(plugin, ecoMinions, logger)) {
                logger.warning("This RoyalSkyblock is too old to be asked which items an island's minions may pick"
                        + " up. Update RoyalSkyblock.")
            }
        }

        val api = try {
            MinionsApi.resolve()
        } catch (reshaped: Throwable) {
            logger.log(Level.SEVERE, "EcoMinions' API could not be read", reshaped)
            null
        }
        if (api == null) {
            logger.severe("EcoMinions did not start or is not supported: islands have no minion limit, minion"
                    + " counts are unknown, and former members keep the minions they placed.")
            return
        }
        val overview = MinionsMenu(api, ::current)
        val counted = IslandMinions(api, overview::forget, logger)
        minions = counted
        step("hand over minions left by former island members") {
            CoopMinions(api, logger).register(plugin)
            logger.info("Minions left by former island members pass to the island owner.")
        }
        step("clear the minion counts of deleted islands") { counted.listenForDeletes(plugin) }
        val placed = UniqueMinions(api, ::current, logger)
        step("count the different minions a profile has placed") {
            placed.register(plugin)
            unique = placed
        }
        step("limit the minions on each island") {
            val cap = IslandMinionLimit(api, counted, placed, ::current, logger)
            cap.register(plugin)
            limit = cap
            cap.report(first = true)
            overview.register(plugin, counted, cap)
            menu = overview
        }
    }

    private inline fun step(what: String, action: () -> Unit) {
        try {
            action()
        } catch (failed: Throwable) {
            logger.log(Level.SEVERE, "Could not $what", failed)
        }
    }

    private fun current(): MinionConfig = settings ?: MinionConfig.DEFAULT

    // null while EcoMinions can't answer; never throws, because effects and placeholders call it
    private fun count(player: UUID): Int? = try {
        minions?.countFor(player)
    } catch (problem: Throwable) {
        countFailed.log(problem)
        null
    }

    private fun registerPlaceholders(host: RoyalSkyblockPlugin) {
        val placeholders = host.integrations()
        placeholders.registerPlaceholder("minions") { player -> count(player.uniqueId)?.toString() }
        placeholders.registerPlaceholder("minions_limit") { player -> onIsland(player.uniqueId) { cap, _ -> cap } }
        placeholders.registerPlaceholder("minions_free") { player ->
            onIsland(player.uniqueId) { cap, placed -> (cap - placed).coerceAtLeast(0) }
        }
        placeholders.registerPlaceholder("minions_unique") { player ->
            unique?.let { it.countOf(IslandMinions.activeIsland(player.uniqueId)?.profileId()).toString() }
        }
        logger.info("Registered the placeholders %royalskyblock_minions%, _minions_limit, _minions_free and"
                + " _minions_unique.")
    }

    // 0 without an island, "unlimited" while the cap is off
    private fun onIsland(player: UUID, value: (cap: Int, placed: Int) -> Int): String? {
        val cap = limit ?: return null
        val island = IslandMinions.activeIsland(player) ?: return "0"
        val most = cap.limitOf(island) ?: return "unlimited"
        return value(most, count(player) ?: return null).toString()
    }

    // eco calls this on every host reload (and twice during startup)
    override fun onReload() {
        settings ?: return   // off: stay off until a restart
        settings = loadConfig()
        step("check the minion limit settings") { limit?.report(first = false) }
    }

    // extensions/<name>/config.yml, not getDataFolder() (the host's folder). The default is copied out of this
    // jar by hand: getResourceAsStream("/config.yml") resolves parent-first and returns the host's config.yml.
    private fun loadConfig(): MinionConfig {
        val dir = File(File(plugin.dataFolder, "extensions"), name)
        val file = File(dir, "config.yml")
        if (!file.exists()) {
            try {
                Files.createDirectories(dir.toPath())
                JarFile(getFile()).use { jar ->
                    val entry = jar.getJarEntry("config.yml") ?: throw IOException("config.yml missing from jar")
                    jar.getInputStream(entry).use { Files.copy(it, file.toPath()) }
                }
                logger.info("Wrote default config to ${file.path}.")
            } catch (problem: IOException) {
                logger.severe("Could not write $file: ${problem.message}")
            }
        }
        return MinionConfig.read(file, settings, logger)
    }

    override fun onDisable() {
        // libreforge has no unregister; the registries are rebuilt with the host on reload
    }
}
