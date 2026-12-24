package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.willfp.eco.core.EcoPlugin
import org.bukkit.Bukkit
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.scheduler.BukkitTask
import java.util.logging.Logger

/**
 * Minions belong to the island, not to whoever placed them: when a coop member leaves or is kicked, the
 * minions they placed stay where they are and pass to the island's owner, so they keep working for the
 * players still on it.
 *
 * Checked when a minion loads (an island that was unloaded when the member left) and every few seconds
 * for loaded islands, so it needs no event from RoyalSkyblock and also settles minions left by members
 * who were removed before this was installed.
 *
 * eco's reload cancels every task of the host and then re-runs its create-tasks step, so the sweep is
 * started again from [EcoPlugin.onCreateTasks]; a timer started only once dies at the first reload (the
 * one eco runs at startup included).
 */
class CoopMinions(private val api: MinionsApi, private val logger: Logger) {

    private object Listening : Listener

    private var sweep: BukkitTask? = null
    private val failed = LogOnce(logger, "Could not hand over a minion left by a former island member")

    /** Call after every plugin has enabled. */
    fun register(owner: EcoPlugin) {
        @Suppress("UNCHECKED_CAST")
        val loadEvent = Class.forName("${MinionsApi.PACKAGE}.event.MinionLoadEvent", false,
            api.plugin.javaClass.classLoader) as Class<out Event>
        val getMinion = loadEvent.getMethod("getMinion")
        Bukkit.getPluginManager().registerEvent(loadEvent, Listening, EventPriority.MONITOR, { _, event ->
            if (loadEvent.isInstance(event)) {
                settle(getMinion.invoke(event) ?: return@registerEvent)
            }
        }, owner)

        startSweep(owner)
        owner.onCreateTasks { startSweep(owner) }
    }

    // (re)start the sweep; a reload has usually cancelled the previous one already
    private fun startSweep(owner: EcoPlugin) {
        sweep?.takeUnless { it.isCancelled }?.cancel()
        sweep = Bukkit.getScheduler().runTaskTimer(owner, Runnable { api.loaded().forEach(::settle) },
            SWEEP_TICKS, SWEEP_TICKS)
    }

    // hand a minion whose owner is no longer on its island to the island's owner
    private fun settle(minion: Any) {
        try {
            val world = api.location(minion)?.world ?: return
            val placedBy = api.owner(minion) ?: return
            val host = RoyalSkyblockPlugin.get()
            val island = host.islands().getIslandByWorld(world) ?: return
            val profile = host.profiles().getProfile(island.profileId()) ?: return
            val islandOwner = profile.owner()
            if (placedBy == islandOwner || profile.isMember(placedBy)) {
                return
            }
            val heir = Bukkit.getOfflinePlayer(islandOwner)
            if (api.giveTo(minion, heir)) {
                logger.info("A minion on island ${island.id()} placed by $placedBy, who is no longer on it, now"
                        + " belongs to the island owner ${heir.name ?: islandOwner}.")
            }
        } catch (problem: Exception) {
            failed.log(problem)
        }
    }

    private companion object {
        const val SWEEP_TICKS = 100L
    }
}
