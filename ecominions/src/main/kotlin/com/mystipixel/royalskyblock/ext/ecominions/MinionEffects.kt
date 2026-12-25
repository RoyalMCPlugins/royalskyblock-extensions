package com.mystipixel.royalskyblock.ext.ecominions

import com.willfp.eco.core.config.interfaces.Config
import com.willfp.libreforge.NoCompileData
import com.willfp.libreforge.mutators.Mutator
import com.willfp.libreforge.mutators.Mutators
import com.willfp.libreforge.mutators.parameterTransformers
import com.willfp.libreforge.toDispatcher
import com.willfp.libreforge.triggers.TriggerData
import com.willfp.libreforge.triggers.TriggerParameter
import com.willfp.libreforge.triggers.event.TriggerDispatchEvent
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import java.lang.reflect.Method
import java.util.UUID
import java.util.logging.Logger

/**
 * Decides when the effects in a minion's own config (its type, its upgrades) reach the minion's owner: only while
 * the owner is on the profile of the island the minion stands on.
 *
 * Otherwise the effects run as EcoMinions runs them for an owner who is offline: without a player. Effects on the
 * minion and its drops keep working, and the ones that need a player do nothing.
 *
 * An owner reaches an effect in two ways, and both are covered: EcoMinions puts them in the trigger, and its
 * `minion_owner_as_dispatcher` mutator looks them up again inside the chain.
 */
object MinionEffects {

    private const val MINION = "${MinionsApi.PACKAGE}.minion.Minion"

    private object Listening : Listener

    /** Call from onEnable: EcoMinions compiles its configs, and with them the mutator, in its startup reload. */
    fun register(owner: Plugin, ecoMinions: Plugin, logger: Logger) {
        val access = Access(Class.forName(MINION, false, ecoMinions.javaClass.classLoader), logger)

        // first of all listeners, so the others only act on the dispatch that goes ahead
        Bukkit.getPluginManager().registerEvent(TriggerDispatchEvent::class.java, Listening, EventPriority.LOWEST, { _, event ->
            if (event is TriggerDispatchEvent) {
                check(event, access)
            }
        }, owner, true)

        // an EcoMinions without this mutator has nothing to replace
        if (Mutators[OwnerAsDispatcher.ID] != null) {
            Mutators.register(OwnerAsDispatcher(access))
        }
    }

    // libreforge fires this for every trigger on the server that has effects: the cheap checks come first
    private fun check(event: TriggerDispatchEvent, access: Access) {
        val minion = event.dispatcher.dispatcher ?: return
        if (!access.isMinion(minion)) {
            return
        }
        val data = event.trigger.data
        val player = data.player ?: return
        if (access.reaches(player, minion)) {
            return
        }
        event.isCancelled = true
        try {
            // the same event object, so what the effects do to the drops still counts
            event.trigger.trigger.dispatch(event.dispatcher, withoutPlayer(data), null, true)
        } catch (problem: Throwable) {
            access.failed.log(problem)
        }
    }

    // not copy(): a copy remembers the player for placeholders
    private fun withoutPlayer(data: TriggerData) = TriggerData(
        data.dispatcher,
        null,
        data.victim,
        data.block,
        data.event,
        data.location,
        data.projectile,
        data.velocity,
        data.item,
        data.text,
        data.value,
        data.altValue,
    )

    /** What is read from a minion, resolved off the API type: the runtime class may be non-public. */
    private class Access(private val minionClass: Class<*>, logger: Logger) {
        private val getOwner: Method = minionClass.getMethod("getOwner")
        private val getLocation: Method = minionClass.getMethod("getLocation")
        val failed = LogOnce(logger, "Could not check a minion's effects against its owner's profile, so its owner was left out")

        fun isMinion(dispatcher: Any): Boolean = minionClass.isInstance(dispatcher)

        fun ownerOf(minion: Any): Player? = (getOwner.invoke(minion) as? UUID)?.let(Bukkit::getPlayer)

        fun reaches(player: Player, minion: Any): Boolean = try {
            ProfileGuard.onProfileOf(player.uniqueId, getLocation.invoke(minion) as? Location)
        } catch (problem: Throwable) {
            failed.log(problem)
            false
        }
    }

    /** EcoMinions' mutator of the same name, with the rule above. */
    private class OwnerAsDispatcher(private val access: Access) : Mutator<NoCompileData>(ID) {

        override val parameterTransformers = parameterTransformers {
            adds(TriggerParameter.PLAYER)
        }

        // as in EcoMinions, the rest of the chain runs on the minion when there is no owner to run it on
        override fun mutate(data: TriggerData, config: Config, compileData: NoCompileData): TriggerData {
            val minion = data.dispatcher.dispatcher?.takeIf(access::isMinion) ?: return data
            val owner = access.ownerOf(minion)?.takeIf { access.reaches(it, minion) } ?: return data
            return data.copy(dispatcher = owner.toDispatcher(), player = owner)
        }

        companion object {
            const val ID = "minion_owner_as_dispatcher"
        }
    }
}
