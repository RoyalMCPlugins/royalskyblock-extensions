package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.libreforge.RoyalTrigger
import com.willfp.libreforge.triggers.Triggers
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Item
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.lang.reflect.Method
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Adds the minion triggers EcoMinions doesn't provide to players, usable from any eco plugin's config.
 *
 * EcoMinions registers its own `minion_pickup`, `minion_place`, `minion_upgrade`, `minion_collect` and
 * more. This adapter used to register the first three too, which put two triggers under one id; it now
 * leaves them to EcoMinions. EcoMinions dispatches its mining triggers (`minion_collect`,
 * `minion_mine_block`) to the minion, so only the minion's own type and upgrades see them, never a
 * player's perks or items. The `minion_owner_*` triggers carry those moments to the owner.
 *
 * Reflective because EcoMinions is not a compile dependency. Each trigger carries `player`, `location`
 * (the minion's) and `text` (the minion type id, so a config can filter by type).
 */
object MinionTriggers {

    private const val EVENT_PACKAGE = "com.exanthiax.ecominions.api.event."

    /** Fires when a player fuels a minion. `value` is the minion's level. */
    val FUEL = RoyalTrigger("minion_fuel", "Fires when a player fuels a minion.", "minions")

    /**
     * Fires for a minion's owner, while they are online, each time one of their minions mines a block.
     * `value` is how many items the block dropped.
     */
    val OWNER_MINE = RoyalTrigger(
        "minion_owner_mine",
        "Fires for a minion's owner, while online, each time one of their minions mines a block.",
        "minions"
    )

    val OWNER_KILL = ownerTrigger("minion_owner_kill", "kills a mob")
    val OWNER_CATCH = ownerTrigger("minion_owner_catch", "catches something while fishing")
    val OWNER_BREED = ownerTrigger("minion_owner_breed", "breeds two animals")
    val OWNER_COLLECT = ownerTrigger("minion_owner_collect", "picks up an item from the ground")
    val OWNER_OFFLINE = ownerTrigger("minion_owner_offline", "is given what it made while its island was unloaded")

    private fun ownerTrigger(id: String, does: String) =
        RoyalTrigger(id, "Fires for a minion's owner, while online, each time one of their minions $does.", "minions")

    /**
     * Registers every trigger whose event this EcoMinions has and returns their ids. Only triggers that can
     * fire are registered, so a config referencing another one gets an unknown-id error rather than silence.
     */
    fun register(owner: Plugin, logger: Logger): List<String> {
        val ecoMinions = Bukkit.getPluginManager().getPlugin("EcoMinions") ?: return emptyList()
        val loader = ecoMinions.javaClass.classLoader
        val sources = listOf<Pair<RoyalTrigger, () -> Binding>>(
            FUEL to { fuel(loader) },
            OWNER_MINE to { owner(loader, "MinionMineEvent", OWNER_MINE, "getDrops") },
            OWNER_KILL to { owner(loader, "MinionKillEvent", OWNER_KILL, "getDrops") },
            OWNER_CATCH to { owner(loader, "MinionCatchEvent", OWNER_CATCH, "getDrops") },
            OWNER_BREED to { owner(loader, "MinionBreedEvent", OWNER_BREED, null) },
            OWNER_COLLECT to { owner(loader, "MinionCollectItemEvent", OWNER_COLLECT, "getItem") },
            OWNER_OFFLINE to { owner(loader, "MinionOfflineProgressEvent", OWNER_OFFLINE, "getDrops") },
        )
        val registered = ArrayList<String>()
        for ((trigger, resolve) in sources) {
            try {
                resolve().bind(owner, logger)
                registered += trigger.id
            } catch (reshaped: Throwable) {
                logger.log(Level.WARNING, "Could not read the EcoMinions event behind ${trigger.id}: that trigger"
                        + " is off", reshaped)
            }
        }
        return registered
    }

    // the player who fuelled it; value is the minion's level
    private fun fuel(loader: ClassLoader): Binding {
        val minion = MinionAccess.resolve(loader, "MinionFuelEvent")
        val getPlayer = minion.eventClass.getMethod("getPlayer")
        return Binding(minion, FUEL) { event, it ->
            val player = getPlayer.invoke(event) as? Player ?: return@Binding null
            player to ((minion.getLevel.invoke(it) as? Int)?.toDouble() ?: 0.0)
        }
    }

    // the owner, if online and on the profile the minion belongs to; value is the number of items the event's
    // [items] getter returns, or 1 without one
    private fun owner(loader: ClassLoader, event: String, trigger: RoyalTrigger, items: String?): Binding {
        val minion = MinionAccess.resolve(loader, event)
        val getOwner = minion.minionType.getMethod("getOwner")
        val getItems = items?.let { minion.eventClass.getMethod(it) }
        return Binding(minion, trigger) { fired, it ->
            val ownerId = getOwner.invoke(it) as? UUID ?: return@Binding null
            val player = Bukkit.getPlayer(ownerId) ?: return@Binding null
            // on another profile the reward would go to that profile's purse
            if (!ProfileGuard.onProfileOf(ownerId, minion.getLocation.invoke(it) as? Location)) {
                return@Binding null
            }
            player to (getItems?.let { getter -> itemCount(getter.invoke(fired)) } ?: 1).toDouble()
        }
    }

    // drops are a list of stacks, a collected item is the entity on the ground
    private fun itemCount(items: Any?): Int = when (items) {
        is Collection<*> -> items.sumOf { itemCount(it) }
        is ItemStack -> items.amount
        is Item -> items.itemStack.amount
        else -> 0
    }

    /** The methods every minion event shares, resolved off the declared types. */
    private class MinionAccess(
        val eventClass: Class<out Event>,
        val minionType: Class<*>,
        val getMinion: Method,
        val getLocation: Method,
        val getLevel: Method,
        val getType: Method,
        val getTypeId: Method
    ) {
        companion object {
            fun resolve(loader: ClassLoader, simpleName: String): MinionAccess {
                @Suppress("UNCHECKED_CAST")
                val eventClass = Class.forName(EVENT_PACKAGE + simpleName, false, loader) as Class<out Event>
                // resolve off the declared Minion interface: the runtime class may be non-public and
                // reject the call
                val getMinion = eventClass.getMethod("getMinion")
                val minionType = getMinion.returnType
                val getType = minionType.getMethod("getType")
                return MinionAccess(
                    eventClass = eventClass,
                    minionType = minionType,
                    getMinion = getMinion,
                    getLocation = minionType.getMethod("getLocation"),
                    getLevel = minionType.getMethod("getLevel"),
                    getType = getType,
                    getTypeId = getType.returnType.getMethod("getId")
                )
            }
        }
    }

    /** One event bound to one trigger; [target] picks the player and value, or null to skip the event. */
    private class Binding(
        val access: MinionAccess,
        val trigger: RoyalTrigger,
        val target: (Event, Any) -> Pair<Player, Double>?
    ) {
        fun bind(owner: Plugin, logger: Logger) {
            // once per trigger, not once per event
            val failed = LogOnce(logger, "Could not fire ${trigger.id}; it will not fire for this event")
            Triggers.register(trigger)

            Bukkit.getPluginManager().registerEvent(
                access.eventClass,
                EmptyListener,
                EventPriority.MONITOR, // observing only: never alter what EcoMinions is doing
                { _, event -> if (access.eventClass.isInstance(event)) dispatch(event, failed) },
                owner
            )
        }

        private fun dispatch(event: Event, failed: LogOnce) {
            // a cancelled event didn't happen (EcoMinions skips the fuelling or the drop), so it must not reward
            if ((event as? Cancellable)?.isCancelled == true) {
                return
            }
            try {
                val minion = access.getMinion.invoke(event) ?: return
                val (player, value) = target(event, minion) ?: return
                trigger.fire(
                    player,
                    access.getLocation.invoke(minion) as? Location,
                    access.getTypeId.invoke(access.getType.invoke(minion)) as? String,
                    value
                )
            } catch (problem: Throwable) {
                // EcoMinions changed shape: drop this dispatch rather than throw inside another plugin's event
                failed.log(problem)
            }
        }
    }

    // the executor does the work; Bukkit just needs a listener to own the registration
    private object EmptyListener : Listener
}
