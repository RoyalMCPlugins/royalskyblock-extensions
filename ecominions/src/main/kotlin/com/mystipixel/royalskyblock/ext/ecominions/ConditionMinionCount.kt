package com.mystipixel.royalskyblock.ext.ecominions

import com.willfp.eco.core.config.interfaces.Config
import com.willfp.libreforge.Dispatcher
import com.willfp.libreforge.NoCompileData
import com.willfp.libreforge.ProvidedHolder
import com.willfp.libreforge.arguments
import com.willfp.libreforge.conditions.Condition
import com.willfp.libreforge.conditions.Conditions
import com.willfp.libreforge.get
import org.bukkit.entity.Player
import java.util.UUID

/**
 * `minion_count_above`: passes when the island the player's active profile is on has more than `count` minions,
 * whoever on the island placed them. Without an island it counts 0.
 *
 * ```yaml
 * conditions:
 *   - id: minion_count_above
 *     args:
 *       count: 10
 * ```
 *
 * `count` is a libreforge expression, so placeholders and maths work
 * (`count: "%royalskyblock_island_level% / 10"`).
 */
object ConditionMinionCount : Condition<NoCompileData>("minion_count_above") {

    override val description = "Passes when the player's island has more than the specified number of minions."

    override val categories = setOf("minions")

    override val arguments = arguments {
        // Four-argument overload on purpose: the two-argument form links against a synthetic
        // require$default bridge, which throws NoSuchMethodError when libreforge changes its parameters.
        require<Any?>("count", "You must specify the minion count!", { key: String -> this.get(key) }, { value: Any? -> value != null })
    }

    // null until EcoMinions can be read
    private var count: (UUID) -> Int? = { null }

    /** [count] gives the number of minions on a player's island, or null while EcoMinions can't answer. */
    fun register(count: (UUID) -> Int?) {
        this.count = count
        Conditions.register(this)
    }

    override fun isMet(
        dispatcher: Dispatcher<*>,
        config: Config,
        holder: ProvidedHolder,
        compileData: NoCompileData
    ): Boolean {
        val player = dispatcher.get<Player>() ?: return false
        val minions = count(player.uniqueId) ?: return false
        return minions > config.getIntFromExpression("count", player)
    }
}
