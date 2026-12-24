package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.util.Text
import com.willfp.eco.core.gui.menu.Menu
import com.willfp.eco.core.gui.menu.MenuLayer
import com.willfp.eco.core.gui.page.PageChanger
import com.willfp.eco.core.gui.slot.Slot
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * `/is minions`: every minion on the island of the player's active profile, whoever placed it, with its level,
 * storage, fuel and whether it is working. Look only: nothing can be taken or changed here.
 *
 * EcoMinions only knows the details of minions in loaded chunks, so each is remembered as it was when its
 * chunk unloaded.
 */
class MinionsMenu(private val api: MinionsApi, private val config: () -> MinionConfig) {

    private object Listening : Listener

    /** What the menu shows of one minion. */
    private class Seen(
        val type: Any,
        val level: Int,
        val owner: UUID?,
        val location: Location?,
        val working: Boolean,
        val used: Int,
        val size: Int,
        val fuelMillis: Long,
    )

    private val lastSeen = ConcurrentHashMap<UUID, Seen>()
    private lateinit var minions: IslandMinions
    private lateinit var limit: IslandMinionLimit

    fun register(owner: Plugin, minions: IslandMinions, limit: IslandMinionLimit) {
        this.minions = minions
        this.limit = limit
        for ((name, keep) in listOf("MinionUnloadEvent" to true, "MinionLoadEvent" to false)) {
            val eventClass = api.event(name)
            val getMinion = eventClass.getMethod("getMinion")
            Bukkit.getPluginManager().registerEvent(eventClass, Listening, EventPriority.MONITOR, { _, event ->
                if (eventClass.isInstance(event)) {
                    val minion = getMinion.invoke(event)
                    if (keep) lastSeen[api.uuid(minion)] = look(minion) else lastSeen.remove(api.uuid(minion))
                }
            }, owner)
        }
    }

    /** These minions are gone with their island. */
    fun forget(ids: Set<UUID>) {
        ids.forEach(lastSeen::remove)
    }

    fun open(player: Player) {
        val text = config().menu
        val island = IslandMinions.activeIsland(player.uniqueId)
        if (island == null) {
            player.sendMessage(Text.color(text.noIsland))
            return
        }
        val ids = minions.idsOn(island)
        if (ids.isEmpty()) {
            player.sendMessage(Text.color(text.noMinions))
            return
        }
        val loaded = api.loaded().associateBy { api.uuid(it) }
        val (known, unknown) = ids
            .map { id -> loaded[id]?.let { look(it) to true } ?: (lastSeen[id] to false) }
            .partition { it.first != null }
        val items = known
            .sortedWith(compareBy({ api.typeId(it.first!!.type) }, { -it.first!!.level }))
            .map { (seen, isLoaded) -> icon(seen!!, isLoaded, text) } +
                unknown.map { named(ItemStack(Material.ARMOR_STAND), text.awayName, emptyList()) }

        val pages = items.chunked(PER_PAGE)
        val menu = Menu.builder(ROWS)
            .setTitle(Text.legacy(text.title.replace("%count%", items.size.toString())
                .replace("%limit%", limit.limitOf(island)?.toString() ?: "∞")))
            .maxPages(pages.size)
        pages.forEachIndexed { index, content ->
            val page = Menu.builder(ROWS)
            content.forEachIndexed { slot, item ->
                page.setSlot(slot / COLUMNS + 1, slot % COLUMNS + 1, Slot.builder(item).build())
            }
            menu.addPage(index + 1, page)
        }
        // on top: a page covers the whole menu, its empty slots included
        if (pages.size > 1) {
            menu.addComponent(MenuLayer.TOP, ROWS, 1, PageChanger(named(ItemStack(Material.ARROW), "&e«", emptyList()),
                PageChanger.Direction.BACKWARDS))
            menu.addComponent(MenuLayer.TOP, ROWS, COLUMNS, PageChanger(named(ItemStack(Material.ARROW), "&e»", emptyList()),
                PageChanger.Direction.FORWARDS))
        }
        menu.build().open(player)
    }

    private fun look(minion: Any) = Seen(
        type = api.type(minion),
        level = api.level(minion),
        owner = api.owner(minion),
        location = api.location(minion),
        working = api.isActive(minion),
        used = api.usedStorage(minion),
        size = api.storageSize(minion),
        fuelMillis = api.fuelMillis(minion),
    )

    private fun icon(seen: Seen, isLoaded: Boolean, text: MinionConfig.MenuText): ItemStack {
        val values = mapOf(
            "%level%" to seen.level.toString(),
            "%owner%" to (seen.owner?.let { Bukkit.getOfflinePlayer(it).name } ?: "-"),
            "%status%" to if (seen.working && isLoaded) text.working else text.idle,
            "%storage%" to (if (seen.used >= seen.size) text.storageFull else text.storage)
                .replace("%used%", seen.used.toString()).replace("%size%", seen.size.toString()),
            "%fuel%" to if (seen.fuelMillis > 0) "&f" + duration(seen.fuelMillis) else text.noFuel,
            "%x%" to (seen.location?.blockX ?: "?").toString(),
            "%y%" to (seen.location?.blockY ?: "?").toString(),
            "%z%" to (seen.location?.blockZ ?: "?").toString(),
        )
        val lore = text.lore.map { line -> values.entries.fold(line) { out, (token, value) -> out.replace(token, value) } }
        // EcoMinions keeps a placed minion whose type was removed from its configs, but can't make its item
        val item = runCatching { api.item(seen.type, seen.level) }.getOrElse { ItemStack(Material.ARMOR_STAND) }
        return named(item, api.typeName(seen.type),
            if (isLoaded) lore else lore + text.awayNote)
    }

    // a plain look-alike: without EcoMinions' data on it, a copy that ever got out would place nothing
    private fun named(item: ItemStack, name: String, lore: List<String>): ItemStack {
        item.editMeta { meta ->
            meta.persistentDataContainer.keys.forEach(meta.persistentDataContainer::remove)
            meta.setDisplayName(Text.legacy(name))
            meta.lore = lore.map(Text::legacy)
        }
        return item
    }

    companion object {
        private const val ROWS = 6
        private const val COLUMNS = 9
        private const val PER_PAGE = (ROWS - 1) * COLUMNS

        /** Two units at most: 1d 3h, 2h 5m, 40m, 30s. */
        fun duration(millis: Long): String {
            val seconds = millis / 1000
            val parts = listOf(seconds / 86400 to "d", seconds / 3600 % 24 to "h", seconds / 60 % 60 to "m",
                seconds % 60 to "s")
            val first = parts.indexOfFirst { it.first > 0 }
            return if (first < 0) "0s" else parts.drop(first).take(2).filter { it.first > 0 }
                .joinToString(" ") { "${it.first}${it.second}" }
        }
    }
}
