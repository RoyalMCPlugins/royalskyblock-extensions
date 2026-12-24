package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.mystipixel.royalskyblock.api.IslandDeleteEvent
import com.mystipixel.royalskyblock.hooks.EcoProfileBridge
import com.mystipixel.royalskyblock.island.Island
import com.willfp.eco.core.data.PlayerProfile
import com.willfp.eco.core.data.Profile
import com.willfp.eco.core.data.ServerProfile
import com.willfp.eco.core.data.keys.PersistentDataKey
import org.bukkit.Bukkit
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger

/**
 * Which minions stand on an island, whoever placed them and whether or not their chunk is loaded. This is the
 * one count behind the island cap, the `minion_count_above` condition and the placeholders.
 *
 * EcoMinions' own per-player count can't serve: it is stored per profile but filled for whichever profile the
 * owner is on when a minion loads, so it drifts, and it leaves out what the rest of the coop placed.
 *
 * EcoMinions only drops its saved entries when a minion is picked up or destroyed, not when its world is
 * deleted, so this also clears them when RoyalSkyblock deletes an island, and gives their ids to [onForgotten].
 */
class IslandMinions(private val api: MinionsApi, private val onForgotten: (Set<UUID>) -> Unit, logger: Logger) {

    private object Listening : Listener

    private class Counted(val count: Int, val until: Long)

    private val recent = ConcurrentHashMap<UUID, Counted>()
    private val deleteFailed = LogOnce(logger, "Could not clear the minions of a deleted island from EcoMinions'"
            + " saved counts; players may count as having more minions than they do")

    /** Every minion on the island: the loaded ones, and those EcoMinions has recorded in unloaded chunks. */
    fun idsOn(island: Island): Set<UUID> {
        val ids = LinkedHashSet(recordedOn(entries(ServerProfile.load(), ISLAND_MINIONS), IslandHook.ID, island.id()))
        for (minion in api.loaded()) {
            if (api.location(minion)?.world?.name == island.worldName()) {
                ids.add(api.uuid(minion))
            }
        }
        return ids
    }

    /** As the size of [idsOn], at most a second old: placeholders and conditions ask often. Any thread. */
    fun countOn(island: Island): Int {
        val now = System.currentTimeMillis()
        recent[island.id()]?.takeIf { it.until > now }?.let { return it.count }
        val count = idsOn(island).size
        recent[island.id()] = Counted(count, now + 1000)
        return count
    }

    /** The count on the island of the profile [player] is on; 0 without an island. */
    fun countFor(player: UUID): Int = activeIsland(player)?.let { countOn(it) } ?: 0

    fun listenForDeletes(owner: Plugin) {
        Bukkit.getPluginManager().registerEvent(IslandDeleteEvent::class.java, Listening, EventPriority.MONITOR, { _, event ->
            if (event is IslandDeleteEvent) {
                try {
                    forget(event.islandId, event.profileId)
                } catch (problem: Throwable) {
                    deleteFailed.log(problem)
                }
            }
        }, owner)
    }

    private fun forget(islandId: UUID, profileId: UUID) {
        recent.remove(islandId)
        val server = ServerProfile.load()
        val gone = recordedOn(entries(server, ISLAND_MINIONS), IslandHook.ID, islandId).toSet()
        for (key in listOf(ISLAND_MINIONS, ISLAND_LIMITS)) {
            rewrite(server, key) { withoutIsland(it, IslandHook.ID, islandId) }
        }
        if (gone.isEmpty()) {
            return
        }
        onForgotten(gone)
        val clear = { data: Profile -> rewrite(data, PLACED_MINIONS) { withoutMinions(it, gone) } }

        // EcoMinions counts under the player's own id. An eco with profile resolvers keeps that one count for all
        // their profiles, so load by id: loading by player would give the active profile's data instead. An older
        // eco has it swapped in and out with the profile, so the stored copies need clearing as well.
        Bukkit.getOnlinePlayers().forEach { clear(PlayerProfile.load(it.uniqueId)) }
        val host = RoyalSkyblockPlugin.get()
        val profile = host.profiles().peekProfile(profileId) ?: return   // deleted with its island
        for (member in profile.members()) {
            val stored = arrayListOf(EcoProfileBridge.shadowUuid(member.uuid(), profileId))
            if (Bukkit.getPlayer(member.uuid()) == null) {
                stored += member.uuid()
            } else if (host.profiles().loadedActiveProfileId(member.uuid()) == profileId) {
                continue   // in use right now, and cleared above
            }
            for (id in stored) {
                host.eco().transiently(id) { clear(PlayerProfile.load(id)) }
            }
        }
    }

    companion object {
        // EcoMinions' data: "provider|island|minion" and "provider|island|limit" for the server, "minion:type"
        // for each player
        private const val ISLAND_MINIONS = "island_minions"
        private const val ISLAND_LIMITS = "island_limits"
        private const val PLACED_MINIONS = "placed_minions"

        /** The island of the profile the player is on, from memory; null for offline players and without one. */
        fun activeIsland(player: UUID): Island? {
            val host = RoyalSkyblockPlugin.get()
            return host.islands().peekIslandByProfile(host.profiles().loadedActiveProfileId(player) ?: return null)
        }

        fun recordedOn(entries: List<String>, provider: String, islandId: UUID): List<UUID> {
            val prefix = "$provider|$islandId|"
            return entries.filter { it.startsWith(prefix) }
                .mapNotNull { runCatching { UUID.fromString(it.substring(prefix.length)) }.getOrNull() }
        }

        fun withoutIsland(entries: List<String>, provider: String, islandId: UUID): List<String> =
            entries.filterNot { it.startsWith("$provider|$islandId|") }

        fun withoutMinions(entries: List<String>, gone: Set<UUID>): List<String> {
            val ids = gone.mapTo(HashSet()) { it.toString() }
            return entries.filterNot { it.substringBefore(':') in ids }
        }

        private val keys = ConcurrentHashMap<String, PersistentDataKey<List<String>>>()

        // EcoMinions creates its keys when it loads; the lookup goes over every key on the server
        private fun key(name: String): PersistentDataKey<List<String>>? = keys[name] ?: PersistentDataKey.values()
            .firstOrNull { it.key.namespace == "ecominions" && it.key.key == name }
            ?.let {
                @Suppress("UNCHECKED_CAST")
                (it as PersistentDataKey<List<String>>).also { found -> keys[name] = found }
            }

        private fun entries(data: Profile, name: String): List<String> = key(name)?.let { data.read(it) } ?: emptyList()

        private fun rewrite(data: Profile, name: String, change: (List<String>) -> List<String>) {
            val key = key(name) ?: return
            val before = data.read(key)
            val after = change(before)
            if (after.size != before.size) {
                data.write(key, after)
            }
        }
    }
}
