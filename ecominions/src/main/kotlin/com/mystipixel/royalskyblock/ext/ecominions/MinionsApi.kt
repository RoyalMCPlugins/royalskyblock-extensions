package com.mystipixel.royalskyblock.ext.ecominions

import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.OfflinePlayer
import org.bukkit.plugin.Plugin
import java.lang.reflect.Method
import java.util.UUID

/**
 * The parts of EcoMinions' API this extension uses, resolved once by reflection: EcoMinions is not a compile
 * dependency. Methods come off the declared API types, because the runtime classes may be non-public and
 * reject the call.
 */
class MinionsApi private constructor(val plugin: Plugin, private val minions: Any, loader: ClassLoader) {

    private val managerClass = Class.forName("$PACKAGE.minion.MinionsManager", false, loader)
    private val minionClass = Class.forName("$PACKAGE.minion.Minion", false, loader)

    private val all: Method = managerClass.getMethod("all")
    private val setOwner: Method = managerClass.getMethod("setOwner", minionClass, OfflinePlayer::class.java)
    private val getUuid: Method = minionClass.getMethod("getUuid")
    private val getOwner: Method = minionClass.getMethod("getOwner")
    private val getLocation: Method = minionClass.getMethod("getLocation")

    /** Every loaded minion. */
    fun loaded(): List<Any> = (all.invoke(minions) as Collection<*>).filterNotNull()

    fun uuid(minion: Any): UUID = getUuid.invoke(minion) as UUID

    fun owner(minion: Any): UUID? = getOwner.invoke(minion) as? UUID

    fun location(minion: Any): Location? = getLocation.invoke(minion) as? Location

    /** False when EcoMinions or another plugin refused the change. */
    fun giveTo(minion: Any, owner: OfflinePlayer): Boolean = setOwner.invoke(minions, minion, owner) == true

    companion object {
        const val PACKAGE = "com.exanthiax.ecominions.api"

        /** Null while EcoMinions is absent or not enabled; throws when its API changed shape. */
        fun resolve(): MinionsApi? {
            val plugin = Bukkit.getPluginManager().getPlugin("EcoMinions") ?: return null
            val loader = plugin.javaClass.classLoader
            val apiClass = Class.forName("$PACKAGE.EcoMinionsApi", false, loader)
            val api = apiClass.getMethod("getOrNull").invoke(null) ?: return null
            return MinionsApi(plugin, apiClass.getMethod("minions").invoke(api), loader)
        }
    }
}
