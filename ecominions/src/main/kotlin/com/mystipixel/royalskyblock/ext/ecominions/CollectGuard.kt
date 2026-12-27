package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.api.RoyalSkyblockApi
import org.bukkit.Bukkit
import org.bukkit.entity.Item
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import java.util.logging.Logger

/**
 * Asks RoyalSkyblock before a minion picks an item up from the ground, so that an island's rules for dropped items
 * hold for its minions as they do for its hoppers. A refused item stays where it is and the minion asks again on
 * its next round.
 */
object CollectGuard {

    private const val EVENT = "com.exanthiax.ecominions.api.event.MinionCollectItemEvent"

    private object Listening : Listener

    /** False, with nothing registered, when RoyalSkyblock is too old to be asked. */
    fun register(owner: Plugin, ecoMinions: Plugin, logger: Logger): Boolean {
        if (RoyalSkyblockApi::class.java.methods.none { it.name == "islandMayTake" }) {
            return false
        }
        @Suppress("UNCHECKED_CAST")
        val collectEvent = Class.forName(EVENT, false, ecoMinions.javaClass.classLoader) as Class<out Event>
        require(Cancellable::class.java.isAssignableFrom(collectEvent)) { "$EVENT is not cancellable" }
        val getItem = collectEvent.getMethod("getItem")
        val failed = LogOnce(logger, "Could not ask RoyalSkyblock whether a minion may take an item; such items are"
                + " left on the ground")
        Bukkit.getPluginManager().registerEvent(collectEvent, Listening, EventPriority.HIGHEST, { _, event ->
            if (collectEvent.isInstance(event)) {
                check(event as Cancellable, failed) { RoyalSkyblockApi.islandMayTake(getItem.invoke(event) as Item) }
            }
        }, owner, true)
        return true
    }

    /** Cancels [event] unless [mayTake] says yes. No answer counts as no. */
    internal fun check(event: Cancellable, failed: LogOnce, mayTake: () -> Boolean) {
        val allowed = try {
            mayTake()
        } catch (problem: Throwable) {
            failed.log(problem)
            false
        }
        if (!allowed) {
            event.isCancelled = true
        }
    }
}
