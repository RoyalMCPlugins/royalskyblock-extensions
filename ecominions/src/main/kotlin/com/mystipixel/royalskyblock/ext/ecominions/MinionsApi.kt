package com.mystipixel.royalskyblock.ext.ecominions

import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.OfflinePlayer
import org.bukkit.event.Event
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.lang.reflect.Method
import java.util.UUID

/**
 * The parts of EcoMinions' API this extension uses, resolved once by reflection: EcoMinions is not a compile
 * dependency. Methods come off the declared API types, because the runtime classes may be non-public and
 * reject the call.
 */
class MinionsApi private constructor(
    val plugin: Plugin,
    private val minions: Any,
    private val fuels: Any,
    loader: ClassLoader,
) {

    private val managerClass = Class.forName("$PACKAGE.minion.MinionsManager", false, loader)
    private val minionClass = Class.forName("$PACKAGE.minion.Minion", false, loader)

    private val typeClass = Class.forName("$PACKAGE.minion.MinionDefinition", false, loader)
    private val fuelsClass = Class.forName("$PACKAGE.fuel.FuelsManager", false, loader)

    private val all: Method = managerClass.getMethod("all")
    private val setOwner: Method = managerClass.getMethod("setOwner", minionClass, OfflinePlayer::class.java)
    private val isActive: Method = managerClass.getMethod("isActive", minionClass)
    private val createItem: Method = managerClass.getMethod("createItem", typeClass, Int::class.javaPrimitiveType)
    private val getUuid: Method = minionClass.getMethod("getUuid")
    private val getOwner: Method = minionClass.getMethod("getOwner")
    private val getLocation: Method = minionClass.getMethod("getLocation")
    private val getType: Method = minionClass.getMethod("getType")
    private val getLevel: Method = minionClass.getMethod("getLevel")
    private val getStorageSize: Method = minionClass.getMethod("getStorageSize")
    private val getUsedStorage: Method = minionClass.getMethod("getUsedStorage")
    private val getTypeId: Method = typeClass.getMethod("getId")
    private val getTypeName: Method = typeClass.getMethod("getName")
    private val remainingMillis: Method = fuelsClass.getMethod("remainingMillis", minionClass)

    /** Every loaded minion. */
    fun loaded(): List<Any> = (all.invoke(minions) as Collection<*>).filterNotNull()

    fun uuid(minion: Any): UUID = getUuid.invoke(minion) as UUID

    fun owner(minion: Any): UUID? = getOwner.invoke(minion) as? UUID

    fun location(minion: Any): Location? = getLocation.invoke(minion) as? Location

    fun type(minion: Any): Any = getType.invoke(minion)

    fun typeId(type: Any): String = getTypeId.invoke(type) as String

    /** The display name from the minion's config, formatting codes included. */
    fun typeName(type: Any): String = getTypeName.invoke(type) as String

    fun level(minion: Any): Int = getLevel.invoke(minion) as Int

    fun storageSize(minion: Any): Int = getStorageSize.invoke(minion) as Int

    fun usedStorage(minion: Any): Int = getUsedStorage.invoke(minion) as Int

    /** Whether it is working now, which depends on who is online (see [CoopWork]). */
    fun isActive(minion: Any): Boolean = isActive.invoke(minions, minion) as Boolean

    /** Milliseconds until its fuel is burnt; 0 without fuel. */
    fun fuelMillis(minion: Any): Long {
        val burning = remainingMillis.invoke(fuels, minion) as Long
        // an idle minion's fuel is paused, which the API reports as none; only EcoMinions' own class has the rest
        return if (burning > 0) burning else runCatching {
            minion.javaClass.getMethod("getBurningFuelRemainingMillis").invoke(minion) as Long
        }.getOrDefault(0L)
    }

    /** The item that places this type at [level]. */
    fun item(type: Any, level: Int): ItemStack = createItem.invoke(minions, type, level) as ItemStack

    @Suppress("UNCHECKED_CAST")
    fun event(simpleName: String): Class<out Event> =
        Class.forName("$PACKAGE.event.$simpleName", false, plugin.javaClass.classLoader) as Class<out Event>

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
            return MinionsApi(plugin, apiClass.getMethod("minions").invoke(api),
                apiClass.getMethod("fuels").invoke(api), loader)
        }
    }
}
