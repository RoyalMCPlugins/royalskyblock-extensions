package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.mystipixel.royalskyblock.island.Island
import com.mystipixel.royalskyblock.util.Text
import com.willfp.eco.core.EcoPlugin
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import java.util.logging.Logger

/**
 * Caps the minions on each island at `island-limit.base` plus the island's minions upgrade value, plus the
 * slots from [UniqueMinions] when those are on, so each profile's island has its own cap shared by everyone on it.
 *
 * EcoMinions' own per-island limit reads the island owner's permissions in whatever world the owner stands
 * in, which can't tell one profile's island from another's, and its per-player limit counts every profile
 * together. This listens to `MinionPlaceEvent` and cancels a placement that would go over the island's cap.
 */
class IslandMinionLimit(
    private val api: MinionsApi,
    private val minions: IslandMinions,
    private val unique: UniqueMinions,
    private val config: () -> MinionConfig,
    private val logger: Logger,
) {
    private object Listening : Listener

    private val failed = LogOnce(logger, "Could not check the island minion limit, so a minion was allowed")

    // what was last said about EcoMinions' own settings, to say it again only when it changes
    private var warned: List<String> = emptyList()

    /** Always listens, so a reload can switch the cap on and off. */
    fun register(owner: Plugin) {
        val eventClass = api.event("MinionPlaceEvent")
        val getLocation = eventClass.getMethod("getLocation")
        val getPlayer = eventClass.getMethod("getPlayer")

        Bukkit.getPluginManager().registerEvent(eventClass, Listening, EventPriority.HIGH, { _, event ->
            if (!eventClass.isInstance(event) || (event as Cancellable).isCancelled) {
                return@registerEvent
            }
            try {
                val location = getLocation.invoke(event) as Location
                val island = RoyalSkyblockPlugin.get().islands().getIslandByWorld(location.world ?: return@registerEvent)
                    ?: return@registerEvent   // EcoMinions' own limits decide there
                val limit = limitOf(island) ?: return@registerEvent
                if (minions.idsOn(island).size >= limit) {
                    event.isCancelled = true
                    val message = config().limitMessage
                    if (message.isNotBlank()) {
                        (getPlayer.invoke(event) as? Player)
                            ?.sendMessage(Text.color(message.replace("%limit%", limit.toString())))
                    }
                }
            } catch (problem: Throwable) {
                failed.log(problem)
            }
        }, owner, true)
    }

    /** The island's cap, or null while the cap is off. */
    fun limitOf(island: Island): Int? {
        val settings = config()
        if (!settings.limitEnabled) {
            return null
        }
        val upgrade = settings.limitUpgrade?.let { RoyalSkyblockPlugin.get().upgrades().get(it) }
        return settings.limitBase + unique.slotsOf(island.profileId()) +
                (upgrade?.valueAt(island.upgradeTier(upgrade.key()))?.toInt() ?: 0)
    }

    /** Log what the cap is and which EcoMinions settings get in its way. Once at startup, then only on a change. */
    fun report(first: Boolean) {
        val settings = config()
        val own = (api.plugin as? EcoPlugin)?.configYml
        val upgrade = settings.limitUpgrade?.let { RoyalSkyblockPlugin.get().upgrades().get(it) }
        val problems = ArrayList<String>()
        if (own != null) {
            problems += conflicts(
                settings,
                highestCap = settings.limitBase + settings.highestUniqueSlots() + (upgrade?.let { it.valueAt(it.maxTier()).toInt() } ?: 0),
                own = OwnLimits(
                    perPlayer = own.getIntOrNull("limits.per-player.default")
                        .takeIf { own.getBoolOrNull("limits.per-player.enabled") ?: true } ?: Int.MAX_VALUE,
                    perIsland = own.getIntOrNull("limits.per-island.default")
                        .takeIf { own.getBoolOrNull("limits.per-island.enabled") ?: false } ?: Int.MAX_VALUE,
                    privileges = own.getBoolOrNull("islands.privileges") ?: true,
                )
            )
        }
        if (settings.limitEnabled && settings.limitUpgrade != null && upgrade == null) {
            problems += "island-limit.upgrade is '${settings.limitUpgrade}', which is not an upgrade in" +
                    " RoyalSkyblock's upgrades folder: every island stays at ${settings.limitBase} minions."
        }
        if (first) {
            logger.info(if (settings.limitEnabled) "Island minion limits on: each island may hold ${settings.limitBase}"
                    + " minions plus its '${settings.limitUpgrade ?: "none"}' upgrade"
                    + (if (settings.uniqueSlots.isEmpty()) "." else " and its unique-minion slots.")
                    else "Island minion limits are off (island-limit.enabled: false).")
        }
        if (first || problems != warned) {
            problems.forEach { logger.warning(it) }
        }
        warned = problems
    }

    /** EcoMinions' own caps as configured; [Int.MAX_VALUE] for one that is off. */
    class OwnLimits(val perPlayer: Int, val perIsland: Int, val privileges: Boolean)

    companion object {
        /** What in EcoMinions' config works against this extension. [highestCap] is what a fully upgraded island holds. */
        fun conflicts(settings: MinionConfig, highestCap: Int, own: OwnLimits): List<String> {
            val problems = ArrayList<String>()
            if (settings.limitEnabled && own.perPlayer < highestCap) {
                problems += "EcoMinions stops each player at ${own.perPlayer} minions, but an island can hold up to" +
                        " $highestCap: the Minion Slots upgrade is worth less than players pay for. Set" +
                        " limits.per-player.enabled: false in plugins/EcoMinions/config.yml."
            }
            if (settings.limitEnabled && own.perIsland < highestCap) {
                problems += "EcoMinions stops each island at ${own.perIsland} minions, but an island can hold up to" +
                        " $highestCap. Set limits.per-island.enabled: false in plugins/EcoMinions/config.yml."
            }
            if (!own.privileges) {
                problems += "islands.privileges is false in plugins/EcoMinions/config.yml, so island roles don't" +
                        " decide who may place and use minions: visitors can place them on any island."
            }
            return problems
        }
    }
}
