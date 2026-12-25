package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.willfp.eco.core.config.interfaces.Config
import com.willfp.libreforge.NoCompileData
import com.willfp.libreforge.mutators.Mutator
import com.willfp.libreforge.mutators.Mutators
import com.willfp.libreforge.mutators.parameterTransformers
import com.willfp.libreforge.toDispatcher
import com.willfp.libreforge.triggers.Trigger
import com.willfp.libreforge.triggers.TriggerData
import com.willfp.libreforge.triggers.TriggerParameter
import com.willfp.libreforge.triggers.event.TriggerDispatchEvent
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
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
 * An owner reaches an effect in three ways, and all are covered: EcoMinions puts them in the trigger, its
 * `minion_owner_as_dispatcher` mutator looks them up again inside the chain, and a type's `level-up-effects` run on
 * them directly. Nothing can be changed about that last one, so a minion with such effects waits just short of its
 * next level until its owner is back.
 */
object MinionEffects {

    private const val MINION = "${MinionsApi.PACKAGE}.minion.Minion"
    private const val XP_GAIN = "${MinionsApi.PACKAGE}.event.MinionXpGainEvent"

    private object Listening : Listener

    /** Call from onEnable: EcoMinions compiles its configs, and with them the mutator, in its startup reload. */
    fun register(owner: Plugin, ecoMinions: Plugin, logger: Logger) {
        val loader = ecoMinions.javaClass.classLoader
        val access = Access(Class.forName(MINION, false, loader), logger)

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

        holdLevelUps(owner, loader, access, logger)
    }

    private fun holdLevelUps(owner: Plugin, loader: ClassLoader, access: Access, logger: Logger) {
        @Suppress("UNCHECKED_CAST")
        val gainEvent = Class.forName(XP_GAIN, false, loader) as Class<out Event>
        val getMinion = gainEvent.getMethod("getMinion")
        val getAmount = gainEvent.getMethod("getAmount")
        val setAmount = gainEvent.getMethod("setAmount", Double::class.javaPrimitiveType)
        val failed = LogOnce(logger, "Could not tell how far a minion is from its next level, so it earns no XP while"
                + " its owner is on another profile")

        // last of all listeners, when the amount is settled
        Bukkit.getPluginManager().registerEvent(gainEvent, Listening, EventPriority.HIGHEST, { _, event ->
            if (!gainEvent.isInstance(event)) {
                return@registerEvent
            }
            val minion = getMinion.invoke(event)
            if (!access.ownerIsOnAnotherProfile(minion)) {
                return@registerEvent
            }
            try {
                val levelUp = access.nextLevel(minion) ?: return@registerEvent
                setAmount.invoke(event, xpShortOf(levelUp.needed, levelUp.banked, getAmount.invoke(event) as Double))
            } catch (problem: Throwable) {
                (event as Cancellable).isCancelled = true
                failed.log(problem)
            }
        }, owner, true)
    }

    /** As much of [amount] as fits on top of [banked] without reaching [needed]; EcoMinions ignores a gain of 0. */
    fun xpShortOf(needed: Double, banked: Double, amount: Double): Double = when {
        banked + amount < needed -> amount
        else -> (needed * JUST_SHORT - banked).coerceAtLeast(0.0)
    }

    private const val JUST_SHORT = 0.9999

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
            event.trigger.trigger.dispatch(event.dispatcher, withoutPlayer(event.trigger.trigger, data), null, true)
        } catch (problem: Throwable) {
            access.failed.log(problem)
        }
    }

    // Not copy(): a copy remembers the player for placeholders. The item and velocity default to the player's own, so
    // the item only stays where the trigger brings one, such as a drop.
    private fun withoutPlayer(trigger: Trigger, data: TriggerData) = TriggerData(
        data.dispatcher,
        null,
        data.victim,
        data.block,
        data.event,
        data.location,
        data.projectile,
        null,
        data.item.takeIf { TriggerParameter.ITEM in trigger.parameters },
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

        // off EcoMinions' own classes: its API leaves out what a level costs and what it gives
        fun nextLevel(minion: Any): NextLevel? {
            val levelling = minionClass.getMethod("getType").invoke(minion).let { it.javaClass.getMethod("getLevelling").invoke(it) }
            levelling.javaClass.getMethod("getLevelUpEffects").invoke(levelling) ?: return null
            val curve = levelling.javaClass.getMethod("getCurve").invoke(levelling) ?: return null
            val level = minionClass.getMethod("getLevel").invoke(minion) as Int
            val xpToReach = levelling.javaClass.getMethod("getCurve").returnType.getMethod("xpToReach", Int::class.javaPrimitiveType)
            return NextLevel(xpToReach.invoke(curve, level + 1) as Double, minionClass.getMethod("getXp").invoke(minion) as Double)
        }

        // not while their profile is still loading
        fun ownerIsOnAnotherProfile(minion: Any): Boolean {
            val owner = ownerOf(minion) ?: return false
            return RoyalSkyblockPlugin.get().profiles().loadedActiveProfileId(owner.uniqueId) != null && !reaches(owner, minion)
        }

        fun reaches(player: Player, minion: Any): Boolean = try {
            ProfileGuard.onProfileOf(player.uniqueId, getLocation.invoke(minion) as? Location)
        } catch (problem: Throwable) {
            failed.log(problem)
            false
        }
    }

    private class NextLevel(val needed: Double, val banked: Double)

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
