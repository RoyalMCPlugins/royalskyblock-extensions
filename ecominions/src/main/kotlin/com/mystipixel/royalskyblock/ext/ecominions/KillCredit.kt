package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.mystipixel.royalskyblock.island.IslandRole
import org.bukkit.Bukkit
import org.bukkit.damage.DamageType
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDeathEvent
import org.bukkit.plugin.Plugin
import java.util.logging.Logger

/**
 * A slayer minion with `credit-owner: true` makes its owner the killer of its mobs, wherever they are. This takes
 * that credit away again while the owner is on another profile than the island's, as for a minion's other rewards.
 *
 * The kill is told apart from the owner's own by how the mob died: EcoMinions sets its health to 0, so it has no
 * cause at all, not even a fall or fire.
 */
object KillCredit {

    private object Listening : Listener

    private val UNDEALT = setOf(DamageType.GENERIC, DamageType.GENERIC_KILL)

    fun register(owner: Plugin, logger: Logger) {
        val failed = LogOnce(logger, "Could not check a minion's kill against its owner's profile")
        // before the plugins that reward the killer
        Bukkit.getPluginManager().registerEvent(EntityDeathEvent::class.java, Listening, EventPriority.LOWEST, { _, event ->
            if (event is EntityDeathEvent) {
                try {
                    check(event)
                } catch (problem: Throwable) {
                    failed.log(problem)
                }
            }
        }, owner, true)
    }

    private fun check(event: EntityDeathEvent) {
        val killer = event.entity.killer ?: return
        val source = event.damageSource
        if (source.causingEntity != null || source.damageType !in UNDEALT || ProfileGuard.onProfileOf(killer.uniqueId, event.entity.location)) {
            return
        }
        val host = RoyalSkyblockPlugin.get()
        val island = host.islands().getIslandByWorld(event.entity.world) ?: return
        // someone who is no member of the island has no minion there: another plugin's kill, and really theirs
        val profile = host.profiles().getProfile(island.profileId())
        if (profile == null || profile.roleOf(killer.uniqueId).weight() >= IslandRole.MEMBER.weight()) {
            event.entity.killer = null
        }
    }
}
