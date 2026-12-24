package com.mystipixel.royalskyblock.ext.mythicmobs;

import com.mystipixel.royalskyblock.hooks.IslandMobProvider;
import io.lumine.mythic.bukkit.BukkitAdapter;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Spawns MythicMobs mobs on behalf of RoyalSkyblock.
 *
 * <p>Compiled against MythicMobs' API. The types only link when {@link #spawn} first runs and
 * {@link #available} touches none, so this loads safely without MythicMobs. Spawns at level 1;
 * difficulty scaling is the server's config, not this adapter's.
 */
public final class MythicMobsProvider implements IslandMobProvider {

    static final String ID = "mythicmobs";

    private final Logger logger;
    // each kind of failure is logged once, not once per spawn
    private final AtomicBoolean loggedUnknownMob = new AtomicBoolean();
    private final AtomicBoolean loggedSpawn = new AtomicBoolean();

    public MythicMobsProvider(Logger logger) {
        this.logger = logger;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return Bukkit.getPluginManager().isPluginEnabled("MythicMobs");
    }

    @Override
    public Entity spawn(String mobId, Location location) {
        try {
            var mob = MythicBukkit.inst().getMobManager().getMythicMob(mobId);
            if (mob.isEmpty()) {
                if (loggedUnknownMob.compareAndSet(false, true)) {
                    logger.warning("MythicMobs has no mob '" + mobId + "', so it was not spawned. Check the mob ids"
                            + " in island-mobs (later unknown ids are not logged).");
                }
                return null;
            }
            ActiveMob active = mob.get().spawn(BukkitAdapter.adapt(location), 1);
            if (active == null) {
                return null;
            }
            return BukkitAdapter.adapt(active.getEntity());
        } catch (Throwable notMythic) {
            // absent plugin (NoClassDefFoundError) or a reshaped API: fail the spawn rather than throw
            // inside the island spawn service
            if (loggedSpawn.compareAndSet(false, true)) {
                logger.log(Level.WARNING, "Could not spawn MythicMobs mob '" + mobId + "'; island mobs from"
                        + " MythicMobs may not appear (later spawn errors are not logged)", notMythic);
            }
            return null;
        }
    }
}
