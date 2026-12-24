package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.mystipixel.royalskyblock.island.Island
import com.mystipixel.royalskyblock.island.IslandRole
import com.mystipixel.royalskyblock.util.Text
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Keeps a player's profiles apart at their minions, including the minions they placed themselves.
 *
 * EcoMinions lets a minion's owner open, empty, fill, fuel, upgrade and pick up the minion before it asks
 * [IslandHook], so the hook's "on this profile" rule never applied to the owner. A coop member who placed
 * minions on the coop's island could switch to another profile (an Ironman one included), `/is visit` the
 * coop and carry the minion's items, or the minion itself, into the other profile's inventory.
 *
 * This listens to EcoMinions' cancellable player events on a minion and cancels them when:
 * - the player is on the island's roster (owner, co-owner or member) but their active profile is another one;
 * - the player is not on the roster but EcoMinions would let them in anyway: a former member who still owns
 *   the minion (before [CoopMinions] hands it to the island owner), or a minion nobody owns.
 *
 * It also holds back a sale (the auto-sell upgrade) while the minion's owner is on another profile: EcoMinions
 * pays the owner's purse, which would be that other profile's. The items stay in the minion until they return.
 *
 * Visitors who don't own the minion are left to EcoMinions and [IslandHook], as before. Minions outside
 * RoyalSkyblock's islands are not touched. `royalskyblock.bypass` passes.
 *
 * Menus already open when the player switches profile are closed by RoyalSkyblock's switch.
 */
object ProfileGuard {

    private const val BYPASS = "royalskyblock.bypass"
    private const val EVENT_PACKAGE = "com.exanthiax.ecominions.api.event."

    /** Each one is cancellable and carries the player and the minion. */
    private val EVENTS = listOf(
        "MinionOpenEvent",
        "MinionExtractEvent",
        "MinionDepositEvent",
        "MinionPickupEvent",
        "MinionFuelEvent",
        "MinionUpgradeEvent",
    )

    const val DEFAULT_OTHER_PROFILE = "&cSwitch to this island's profile to use its minions."
    const val DEFAULT_NOT_A_MEMBER = "&cOnly members of this island can use its minions."

    private object Listening : Listener

    /** What the guard does with one action. */
    enum class Verdict { ALLOW, OTHER_PROFILE, NOT_A_MEMBER }

    /**
     * The rule on its own, so it can be tested without a server.
     *
     * @param onRoster the player is the island's owner or on its roster
     * @param onThisProfile the player's active profile is the island's profile
     * @param ownsMinion EcoMinions lets the player in without asking the island: it is theirs, or nobody's
     */
    fun decide(bypass: Boolean, onRoster: Boolean, onThisProfile: Boolean, ownsMinion: Boolean): Verdict = when {
        bypass -> Verdict.ALLOW
        onRoster -> if (onThisProfile) Verdict.ALLOW else Verdict.OTHER_PROFILE
        ownsMinion -> Verdict.NOT_A_MEMBER
        else -> Verdict.ALLOW
    }

    /**
     * True once every event is bound. Resolves them all first, so it is all or nothing.
     * [message] gives the text for a refusal; it is asked each time, so a reload can change it.
     */
    fun register(owner: Plugin, logger: Logger, message: (Verdict) -> String?): Boolean {
        val ecoMinions = Bukkit.getPluginManager().getPlugin("EcoMinions") ?: return false
        val loader = ecoMinions.javaClass.classLoader
        val bindings = EVENTS.map { Binding.resolve(loader, it) }
        val failed = AtomicBoolean()
        for (binding in bindings) {
            Bukkit.getPluginManager().registerEvent(binding.eventClass, Listening, EventPriority.HIGHEST, { _, event ->
                if (binding.eventClass.isInstance(event)) {
                    check(binding, event, logger, failed, message)
                }
            }, owner, true)
        }
        registerSales(loader, owner, logger)
        return true
    }

    private fun registerSales(loader: ClassLoader, owner: Plugin, logger: Logger) {
        @Suppress("UNCHECKED_CAST")
        val sellEvent = Class.forName(EVENT_PACKAGE + "MinionSellEvent", false, loader) as Class<out Event>
        val getMinion = sellEvent.getMethod("getMinion")
        val getLocation = getMinion.returnType.getMethod("getLocation")
        val getOwner = getMinion.returnType.getMethod("getOwner")
        val failed = AtomicBoolean()
        Bukkit.getPluginManager().registerEvent(sellEvent, Listening, EventPriority.HIGHEST, { _, event ->
            if (!sellEvent.isInstance(event)) {
                return@registerEvent
            }
            try {
                val minion = getMinion.invoke(event)
                val minionOwner = getOwner.invoke(minion) as? UUID ?: return@registerEvent
                if (!onProfileOf(minionOwner, getLocation.invoke(minion) as? Location)) {
                    (event as Cancellable).isCancelled = true
                }
            } catch (problem: Throwable) {
                (event as Cancellable).isCancelled = true
                if (failed.compareAndSet(false, true)) {
                    logger.log(Level.WARNING, "Could not check which profile a minion's sale would pay; sales are"
                            + " held back (later errors are not logged)", problem)
                }
            }
        }, owner, true)
    }

    /**
     * Whether what a minion at [location] earns may go to [player] right now: they are on the profile of the
     * island it stands on, or it stands on no island.
     */
    fun onProfileOf(player: UUID, location: Location?): Boolean {
        val island = RoyalSkyblockPlugin.get().islands().getIslandByWorld(location?.world ?: return true) ?: return true
        return actsAsMember(player, island)
    }

    // the host's own rule: the role on the island, held only while its profile is the active one
    private fun actsAsMember(player: UUID, island: Island): Boolean =
        RoyalSkyblockPlugin.get().profiles().actingRole(player, island).weight() >= IslandRole.MEMBER.weight()

    private fun check(binding: Binding, event: Event, logger: Logger, failed: AtomicBoolean, message: (Verdict) -> String?) {
        val (player, verdict) = try {
            val player = binding.getPlayer.invoke(event) as? Player ?: return
            val minion = binding.getMinion.invoke(event) ?: return
            val location = binding.getLocation.invoke(minion) as? Location ?: return
            player to (verdictFor(player, location, binding.getOwner.invoke(minion) as? UUID) ?: return)
        } catch (problem: Throwable) {
            // can't tell which profile this is for: refuse rather than risk carrying items across
            if (!bypasses(binding, event)) {
                (event as Cancellable).isCancelled = true
            }
            if (failed.compareAndSet(false, true)) {
                val cause = (problem as? InvocationTargetException)?.cause ?: problem
                logger.log(Level.WARNING, "Could not check a minion action against the player's profile; such"
                        + " actions are refused (later errors are not logged)", cause)
            }
            return
        }
        if (verdict != Verdict.ALLOW) {
            (event as Cancellable).isCancelled = true
            val text = message(verdict)
            if (!text.isNullOrBlank()) {
                player.sendMessage(Text.color(text))
            }
        }
    }

    private fun bypasses(binding: Binding, event: Event): Boolean =
        runCatching { (binding.getPlayer.invoke(event) as Player).hasPermission(BYPASS) }.getOrDefault(false)

    // null where the minion is not on a RoyalSkyblock island
    private fun verdictFor(player: Player, location: Location, minionOwner: UUID?): Verdict? {
        val host = RoyalSkyblockPlugin.get()
        val island = host.islands().getIslandByWorld(location.world ?: return null) ?: return null
        val uuid = player.uniqueId
        val profile = host.profiles().getProfile(island.profileId())
        val onRoster = profile != null && profile.roleOf(uuid).weight() >= IslandRole.MEMBER.weight()
        val onThisProfile = actsAsMember(uuid, island)
        return decide(
            bypass = player.hasPermission(BYPASS),
            // an island whose profile can't be read: refuse (as if on another profile) rather than guess
            onRoster = onRoster || profile == null,
            onThisProfile = onThisProfile,
            // EcoMinions lets anyone at a minion nobody owns
            ownsMinion = minionOwner == null || minionOwner == uuid,
        )
    }

    /** One event's methods, resolved off the declared types: runtime classes may be non-public. */
    private class Binding(
        val eventClass: Class<out Event>,
        val getPlayer: Method,
        val getMinion: Method,
        val getLocation: Method,
        val getOwner: Method,
    ) {
        companion object {
            fun resolve(loader: ClassLoader, simpleName: String): Binding {
                @Suppress("UNCHECKED_CAST")
                val eventClass = Class.forName(EVENT_PACKAGE + simpleName, false, loader) as Class<out Event>
                require(Cancellable::class.java.isAssignableFrom(eventClass)) { "$simpleName is not cancellable" }
                val getMinion = eventClass.getMethod("getMinion")
                val minionType = getMinion.returnType
                return Binding(
                    eventClass = eventClass,
                    getPlayer = eventClass.getMethod("getPlayer"),
                    getMinion = getMinion,
                    getLocation = minionType.getMethod("getLocation"),
                    getOwner = minionType.getMethod("getOwner"),
                )
            }
        }
    }
}
