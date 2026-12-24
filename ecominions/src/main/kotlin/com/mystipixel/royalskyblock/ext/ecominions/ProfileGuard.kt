package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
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
 * - the player owns the minion but is no longer on the roster (a former member, before [CoopMinions] hands
 *   the minion to the island owner).
 *
 * Visitors who don't own the minion are left to EcoMinions and [IslandHook], as before. Minions outside
 * RoyalSkyblock's islands are not touched. `royalskyblock.bypass` passes.
 *
 * Menus already open when the player switches profile are closed by RoyalSkyblock's switch.
 */
object ProfileGuard {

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

    const val DEFAULT_MESSAGE = "&cSwitch to this island's profile to use its minions."

    private object Listening : Listener

    /** What the guard does with one action. */
    enum class Verdict { ALLOW, OTHER_PROFILE, FORMER_MEMBER }

    /**
     * The rule on its own, so it can be tested without a server.
     *
     * @param onRoster the player is the island's owner or on its roster
     * @param onThisProfile the player's active profile is the island's profile
     * @param ownsMinion the player is the minion's owner in EcoMinions
     */
    fun decide(bypass: Boolean, onRoster: Boolean, onThisProfile: Boolean, ownsMinion: Boolean): Verdict = when {
        bypass -> Verdict.ALLOW
        onRoster -> if (onThisProfile) Verdict.ALLOW else Verdict.OTHER_PROFILE
        ownsMinion -> Verdict.FORMER_MEMBER
        else -> Verdict.ALLOW
    }

    /**
     * True once every event is bound. Resolves them all first, so it is all or nothing.
     * [message] is read on each refusal, so a reload can change it.
     */
    fun register(owner: Plugin, logger: Logger, message: () -> String?): Boolean {
        val ecoMinions = Bukkit.getPluginManager().getPlugin("EcoMinions") ?: return false
        val loader = ecoMinions.javaClass.classLoader
        val bindings = EVENTS.map { Binding.resolve(loader, it) }
        val failed = AtomicBoolean()
        for (binding in bindings) {
            Bukkit.getPluginManager().registerEvent(binding.eventClass, Listening, EventPriority.LOWEST, { _, event ->
                if (binding.eventClass.isInstance(event)) {
                    check(binding, event, logger, failed, message)
                }
            }, owner, true)
        }
        return true
    }

    private fun check(binding: Binding, event: Event, logger: Logger, failed: AtomicBoolean, message: () -> String?) {
        val (player, verdict) = try {
            val player = binding.getPlayer.invoke(event) as? Player ?: return
            val minion = binding.getMinion.invoke(event) ?: return
            val location = binding.getLocation.invoke(minion) as? Location ?: return
            player to (verdictFor(player, location, binding.getOwner.invoke(minion) as? UUID) ?: return)
        } catch (problem: Throwable) {
            // can't tell which profile this is for: refuse rather than risk carrying items across
            (event as Cancellable).isCancelled = true
            if (failed.compareAndSet(false, true)) {
                val cause = (problem as? InvocationTargetException)?.cause ?: problem
                logger.log(Level.WARNING, "Could not check a minion action against the player's profile; such"
                        + " actions are refused (later errors are not logged)", cause)
            }
            return
        }
        if (verdict != Verdict.ALLOW) {
            (event as Cancellable).isCancelled = true
            val text = message()
            if (!text.isNullOrBlank()) {
                player.sendMessage(Text.color(text))
            }
        }
    }

    // null where the minion is not on a RoyalSkyblock island
    private fun verdictFor(player: Player, location: Location, minionOwner: UUID?): Verdict? {
        val host = RoyalSkyblockPlugin.get()
        val island = host.islands().getIslandByWorld(location.world ?: return null) ?: return null
        val uuid = player.uniqueId
        val profile = host.profiles().getProfile(island.profileId())
        val onRoster = profile != null
                && (profile.owner() == uuid || profile.roleOf(uuid).weight() >= IslandRole.MEMBER.weight())
        val onThisProfile = profile != null && profile.id() == host.profiles().getActiveProfileId(uuid)
        return decide(
            bypass = player.hasPermission("royalskyblock.bypass"),
            // an island whose profile can't be read: refuse (as if on another profile) rather than guess
            onRoster = onRoster || profile == null,
            onThisProfile = onThisProfile,
            ownsMinion = minionOwner == uuid,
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
