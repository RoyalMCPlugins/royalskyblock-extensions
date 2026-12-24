package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.RoyalSkyblockPlugin
import com.mystipixel.royalskyblock.island.Island
import com.mystipixel.royalskyblock.island.IslandRole
import com.mystipixel.royalskyblock.profile.Profile
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.UUID
import java.util.logging.Logger
import kotlin.math.abs
import kotlin.math.max

/**
 * Tells EcoMinions who may place, use and pick up minions on a RoyalSkyblock island, through its
 * island API (`EcoMinionsApi.islands().register(IslandProvider)`). Without it EcoMinions sees no island
 * anywhere, so any visitor could place a minion on someone else's island and keep what it makes, coop
 * members couldn't open each other's minions, and minions could sit outside the island border.
 *
 * Rules, matching island protection:
 * - place: a roster member (member, co-owner, owner) who is on this island's profile, inside the border;
 * - use: anyone who may build here (coop-trusted included) and, for roster members, is on this profile,
 *   so items can't be carried from one of their profiles to another;
 * - pick up: co-owner or owner on this profile.
 *
 * EcoMinions lets a minion's own owner and admins pass without asking this hook, so [ProfileGuard] applies
 * the "on this profile" rule to the owner as well.
 *
 * Reflection and a [Proxy] keep the jar free of an EcoMinions compile dependency, like [MinionTriggers].
 */
object IslandHook {

    private const val API = "com.exanthiax.ecominions.api.EcoMinionsApi"
    private const val PROVIDER = "com.exanthiax.ecominions.api.island.IslandProvider"
    private const val ISLAND = "com.exanthiax.ecominions.api.island.MinionIsland"
    const val ID = "RoyalSkyblock"

    /** True once the provider is registered with EcoMinions. Call after every plugin has enabled. */
    fun register(logger: Logger): Boolean {
        val ecoMinions = Bukkit.getPluginManager().getPlugin("EcoMinions") ?: return false
        val loader = ecoMinions.javaClass.classLoader
        val apiClass = Class.forName(API, false, loader)
        val api = apiClass.getMethod("getOrNull").invoke(null) ?: return false
        val islands = apiClass.getMethod("islands").invoke(api)
        val providerClass = Class.forName(PROVIDER, false, loader)
        val islandClass = Class.forName(ISLAND, false, loader)
        val provider = Proxy.newProxyInstance(loader, arrayOf(providerClass), ProviderHandler(islandClass, logger))
        islands.javaClass.getMethod("register", providerClass).apply { isAccessible = true }.invoke(islands, provider)
        return true
    }

    private class ProviderHandler(private val islandClass: Class<*>, private val logger: Logger) : InvocationHandler {
        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? = when (method.name) {
            "getId" -> ID
            "islandAt" -> islandAt(args!![0] as Location)
            "islandsOf" -> islandsOf(args!![0] as UUID)
            else -> objectMethod(proxy, method, args, "IslandProvider[$ID]")
        }

        private fun islandAt(location: Location): Any? {
            val host = RoyalSkyblockPlugin.get()
            val island = host.islands().getIslandByWorld(location.world ?: return null) ?: return null
            val profile = host.profiles().getProfile(island.profileId()) ?: return null
            return wrap(island, profile, location)
        }

        private fun islandsOf(uuid: UUID): Collection<Any> {
            val host = RoyalSkyblockPlugin.get()
            val profiles = if (Bukkit.isPrimaryThread()) host.profiles().getProfiles(uuid)
            else host.profiles().peekProfiles(uuid) ?: return emptyList()
            return profiles.mapNotNull { profile ->
                host.islands().peekIslandByProfile(profile.id())?.let { wrap(it, profile, null) }
            }
        }

        private fun wrap(island: Island, profile: Profile, at: Location?): Any =
            Proxy.newProxyInstance(islandClass.classLoader, arrayOf(islandClass), IslandHandler(island, profile.id(), profile, at, logger))
    }

    private class IslandHandler(
        val island: Island,
        // the profile's id, not the object: RoyalSkyblock swaps in a fresh Profile when its roster changes, and
        // EcoMinions keeps this island for as long as the minion is loaded
        private val profileId: UUID,
        private val initial: Profile,
        // where the minion is or is going: privileges there also need the spot inside the border
        private val at: Location?,
        private val logger: Logger
    ) : InvocationHandler {
        // the current copy from RoyalSkyblock's cache, never a blocking read: EcoMinions asks often
        private val profile: Profile
            get() = RoyalSkyblockPlugin.get().profiles().peekProfileOffline(profileId) ?: initial

        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? = when (method.name) {
            "getProvider" -> ID
            "getId" -> island.id().toString()
            "getOwner" -> profile.owner()
            "members" -> members()
            "isMember" -> (args!![0] as UUID).let { uuid -> profile.let { it.owner() == uuid || it.isMember(uuid) } }
            "isAllowed" -> try {
                isAllowed(args!![0] as Player, (args[1] as Enum<*>).name)
            } catch (failed: RuntimeException) {
                logger.warning("Could not check minion access on island ${island.id()}: $failed")
                false
            }
            // equal by island id, so EcoMinions' caches and limit index see one island, not one per lookup
            "hashCode" -> island.id().hashCode()
            "equals" -> args?.getOrNull(0)?.let { other ->
                Proxy.isProxyClass(other.javaClass)
                        && (Proxy.getInvocationHandler(other) as? IslandHandler)?.island?.id() == island.id()
            } ?: false
            else -> objectMethod(proxy, method, args, "MinionIsland[${island.id()}]")
        }

        private fun members(): Collection<UUID> = profile.let { p -> p.members().map { it.uuid() }.toSet() + p.owner() }

        private fun isAllowed(player: Player, privilege: String): Boolean {
            if (player.hasPermission("royalskyblock.bypass")) {
                return true
            }
            val uuid = player.uniqueId
            val profile = profile
            val role = if (uuid == profile.owner()) IslandRole.OWNER else profile.roleOf(uuid)
            val onRoster = role.weight() >= IslandRole.MEMBER.weight()
            // a roster member acts for the profile they are on: their other profiles must stay apart
            val onThisProfile = !onRoster
                    || profile.id() == RoyalSkyblockPlugin.get().profiles().getActiveProfileId(uuid)
            return when (privilege) {
                "PLACE" -> onRoster && onThisProfile && inside()
                "USE" -> role.canBuild() && onThisProfile
                "PICKUP" -> role.weight() >= IslandRole.CO_OWNER.weight() && onThisProfile
                else -> false
            }
        }

        // the same square island protection and the level scan use
        private fun inside(): Boolean {
            val spot = at ?: return true
            val paste = RoyalSkyblockPlugin.get().conf().getConfigurationSection("island.paste")
            val cx = paste?.getInt("x", 0) ?: 0
            val cz = paste?.getInt("z", 0) ?: 0
            val r = max(1, island.radius())
            return abs(spot.blockX - cx) <= r && abs(spot.blockZ - cz) <= r
        }
    }

    private fun objectMethod(proxy: Any, method: Method, args: Array<out Any?>?, label: String): Any? = when (method.name) {
        "toString" -> label
        "hashCode" -> System.identityHashCode(proxy)
        "equals" -> proxy === args?.getOrNull(0)
        else -> throw UnsupportedOperationException("${method.name} is not implemented by RoyalSkyblock's island hook")
    }
}
