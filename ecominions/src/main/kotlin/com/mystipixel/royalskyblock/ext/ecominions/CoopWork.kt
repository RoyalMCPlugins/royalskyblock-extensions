package com.mystipixel.royalskyblock.ext.ecominions

import com.willfp.eco.core.EcoPlugin
import com.willfp.eco.core.LifecyclePosition
import com.willfp.eco.core.config.interfaces.Config

/**
 * Keeps an island's minions working while any of its members is online, not only the player who placed them.
 *
 * EcoMinions can do this itself, but ships with it off (`islands.active-while-member-online`): a minion then
 * stops the moment the player who placed it leaves, even with a coop member standing next to it. This turns the
 * setting on in memory each time EcoMinions loads its config, between eco reading the file and EcoMinions using
 * it. The file on disk stays as the server owner wrote it.
 */
object CoopWork {

    private const val SECTION = "islands"
    private const val SETTING = "active-while-member-online"

    /** Call before EcoMinions' startup reload, so from onEnable. [wanted] is asked on every reload. */
    fun register(ecoMinions: EcoPlugin, wanted: () -> Boolean) {
        ecoMinions.onReload(LifecyclePosition.START) {
            if (wanted()) {
                switchOn(ecoMinions.configYml)
            }
        }
    }

    // on the section, not by the full path: eco rewrites a file it saw a change to, which drops its comments
    private fun switchOn(config: Config) {
        val islands = config.getSubsectionOrNull(SECTION)
        if (islands != null) {
            islands.set(SETTING, true)
        } else {
            config.set("$SECTION.$SETTING", true)
        }
    }
}
