package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.mystipixel.royalskyblock.api.IslandLoadEvent
import com.mystipixel.royalskyblock.api.ProfileDeleteEvent
import com.willfp.eco.core.Eco
import com.willfp.eco.core.EcoPlugin
import com.willfp.eco.core.data.PlayerProfile
import com.willfp.eco.core.data.keys.PersistentDataKey
import com.willfp.eco.core.data.keys.PersistentDataKeyType
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.World
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger

/**
 * Remembers every different minion (type and level) a profile has had on its island, for the extra slots in
 * `island-limit.unique-minions`. Records nothing while that is off.
 *
 * Kept in eco's player data under the RoyalSkyblock profile's own id, so a coop shares it, each of a player's
 * profiles has its own, and it outlives an island reset. Read into memory when the island loads.
 */
class UniqueMinions(private val api: MinionsApi, private val config: () -> MinionConfig, logger: Logger) {

    private object Listening : Listener

    private val key = PersistentDataKey(NamespacedKey("royalskyblock", "unique_minions"),
        PersistentDataKeyType.STRING_LIST, emptyList())
    private val known = ConcurrentHashMap<UUID, Set<String>>()
    private val unreadableSince = ConcurrentHashMap<UUID, Long>()
    private val failed = LogOnce(logger, "Could not record a profile's different minions")
    private var sweep: BukkitTask? = null
    private val readAll = Eco::class.java.methods.firstOrNull {
        it.name == "readAllProfileValuesForKeys" && it.parameterCount == 2
    }

    fun register(owner: EcoPlugin) {
        val placeEvent = api.event("MinionPlaceEvent")
        val getLocation = placeEvent.getMethod("getLocation")
        val getType = placeEvent.getMethod("getType")
        val getLevel = placeEvent.getMethod("getLevel")
        listen(owner, placeEvent) { event ->
            record((getLocation.invoke(event) as Location).world,
                entry(api.typeId(getType.invoke(event)), getLevel.invoke(event) as Int))
        }
        // another server may have added to it since
        listen(owner, IslandLoadEvent::class.java) { event ->
            known.remove(event.profileId)
            if (enabled()) {
                readOrNull(event.profileId)
            }
        }
        listen(owner, ProfileDeleteEvent::class.java) { event ->
            known.remove(event.profileId)
            unreadableSince.remove(event.profileId)
            stored(event.profileId) { data ->
                if (data.read(key).isNotEmpty()) {
                    data.write(key, emptyList())
                }
            }
        }
        // minions that level up, or stood there before this was switched on. eco's reload cancels every task
        startSweep(owner)
        owner.onCreateTasks { startSweep(owner) }
    }

    /** How many different minions the profile has had; 0 while the feature is off. */
    fun countOf(profileId: UUID?): Int {
        if (profileId == null || !enabled()) {
            return 0
        }
        // eco's data is read on the main thread only; an island loads it ahead of any other caller
        val entries = known[profileId] ?: if (Bukkit.isPrimaryThread()) readOrNull(profileId) else null
        return entries?.size ?: 0
    }

    fun slotsOf(profileId: UUID): Int = config().slotsFor(countOf(profileId))

    private fun enabled() = config().uniqueSlots.isNotEmpty()

    private fun startSweep(owner: Plugin) {
        sweep?.takeUnless { it.isCancelled }?.cancel()
        sweep = Bukkit.getScheduler().runTaskTimer(owner, Runnable {
            if (enabled()) {
                try {
                    for (minion in api.loaded()) {
                        record(api.location(minion)?.world, entry(api.typeId(api.type(minion)), api.level(minion)))
                    }
                } catch (problem: Exception) {
                    failed.log(problem)
                }
            }
        }, SWEEP_TICKS, SWEEP_TICKS)
    }

    private fun record(world: World?, entry: String) {
        if (!enabled()) {
            return
        }
        val profileId = RoyalSkyblockPlugin.get().islands().getIslandByWorld(world ?: return)?.profileId() ?: return
        val before = known[profileId] ?: readOrNull(profileId) ?: return
        if (entry !in before) {
            val after = before + entry
            stored(profileId) { it.write(key, after.toList()) }
            known[profileId] = after
        }
    }

    /** Throws when the list can't be read, so that nothing is written over it. */
    private fun read(profileId: UUID): Set<String> {
        var entries = emptySet<String>()
        stored(profileId) { entries = it.read(key).toSet() }
        if (entries.isEmpty()) {
            // eco also answers with nothing when its database fails
            entries = confirmed(profileId)
        }
        known[profileId] = entries
        return entries
    }

    // null while it can't be read; asked again after a while only, since a dead database blocks the main thread
    private fun readOrNull(profileId: UUID): Set<String>? {
        val now = System.nanoTime()
        if (unreadableSince[profileId]?.let { now - it < RETRY_NANOS } == true) {
            return null
        }
        return try {
            read(profileId).also { unreadableSince.remove(profileId) }
        } catch (problem: Throwable) {
            unreadableSince[profileId] = System.nanoTime()
            failed.log(problem)
            null
        }
    }

    // eco's bulk read is the one that reports an error; an eco without it leaves only the plain read
    private fun confirmed(profileId: UUID): Set<String> {
        val readAll = readAll ?: return emptySet()
        val values = readAll.invoke(Eco.get(), setOf(profileId), listOf(key)) as Map<*, *>
        return storedIn(values[key] as? Map<*, *>, profileId)
    }

    private fun stored(profileId: UUID, action: (PlayerProfile) -> Unit) {
        RoyalSkyblockPlugin.get().eco().transiently(profileId) { action(PlayerProfile.load(profileId)) }
    }

    private fun <T : Event> listen(owner: Plugin, type: Class<T>, action: (T) -> Unit) {
        Bukkit.getPluginManager().registerEvent(type, Listening, EventPriority.MONITOR, { _, event ->
            if (type.isInstance(event)) {
                try {
                    action(type.cast(event))
                } catch (problem: Throwable) {
                    failed.log(problem)
                }
            }
        }, owner, true)
    }

    internal companion object {
        private const val SWEEP_TICKS = 100L
        private const val RETRY_NANOS = 60_000_000_000L

        /** The list in one key's part of eco's bulk read, which leaves out what isn't stored. */
        fun storedIn(values: Map<*, *>?, profileId: UUID): Set<String> =
            (values?.get(profileId) as? Collection<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()

        private fun entry(typeId: String, level: Int) = "$typeId:$level"
    }
}
