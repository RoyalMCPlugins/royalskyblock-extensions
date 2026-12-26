package com.mystipixel.royalskyblock.ext.ecominions

import org.bukkit.Bukkit
import org.bukkit.entity.Item
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.entity.ItemDespawnEvent
import org.bukkit.event.entity.ItemMergeEvent
import org.bukkit.event.inventory.InventoryPickupItemEvent
import org.bukkit.plugin.Plugin
import java.util.UUID

/**
 * How much of an item on the ground a minion took. EcoMinions reports the item before it knows how much fits, so
 * the answer is what is missing from it a tick later, or as soon as anything else touches the item. Main thread only.
 */
class CollectClaims {

    private class Claim(val reported: Int) {
        var left: Int? = null
    }

    private object Listening : Listener

    private val open = HashMap<UUID, Claim>()

    /** Whatever else can change an item's amount or make it disappear. */
    fun register(owner: Plugin) {
        listen(owner, EntityPickupItemEvent::class.java) { settle(it.item.uniqueId, it.item.itemStack.amount + it.remaining) }
        listen(owner, InventoryPickupItemEvent::class.java) { settle(it.item) }
        listen(owner, ItemDespawnEvent::class.java) { settle(it.entity) }
        listen(owner, ItemMergeEvent::class.java) {
            settle(it.entity)
            settle(it.target)
        }
    }

    /** A minion reaches for [item]; ask the answer a tick later for how much it took. */
    fun report(item: Item): () -> Int {
        val taken = report(item.uniqueId, item.itemStack.amount)
        return { taken(if (item.isValid) item.itemStack.amount else 0) }
    }

    /** The answer is given what is left of the item by then; that no longer matters once the claim is settled. */
    fun report(item: UUID, amount: Int): (left: Int) -> Int {
        // another minion was here first: what it left is what this one finds
        settle(item, amount)
        val claim = Claim(amount)
        open[item] = claim
        return { left ->
            if (open[item] === claim) {
                settle(item, left)
            }
            (claim.reported - (claim.left ?: left)).coerceAtLeast(0)
        }
    }

    /** So much of the item is [left] by the minion that reached for it last. */
    fun settle(item: UUID, left: Int) {
        open.remove(item)?.left = left
    }

    private fun settle(item: Item) = settle(item.uniqueId, item.itemStack.amount)

    // first of all listeners, before anything is changed; a cancelled one settles a little early, which is just as right
    private fun <T : Event> listen(owner: Plugin, type: Class<T>, action: (T) -> Unit) {
        Bukkit.getPluginManager().registerEvent(type, Listening, EventPriority.LOWEST, { _, event ->
            if (open.isNotEmpty() && type.isInstance(event)) {
                action(type.cast(event))
            }
        }, owner)
    }
}
