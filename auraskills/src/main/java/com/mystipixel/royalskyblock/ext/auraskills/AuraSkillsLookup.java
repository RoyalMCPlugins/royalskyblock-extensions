package com.mystipixel.royalskyblock.ext.auraskills;

import com.mystipixel.royalskyblock.hooks.CombatLevelSource;
import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.registry.GlobalRegistry;
import dev.aurelium.auraskills.api.registry.NamespacedId;
import dev.aurelium.auraskills.api.user.SkillsUser;
import org.bukkit.OfflinePlayer;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.ToDoubleBiFunction;
import java.util.logging.Level;
import java.util.logging.Logger;

// Reads one AuraSkills skill or stat for a player. RoyalSkyblock only asks for one while AuraSkills
// is enabled, so its types are never linked without it.
final class AuraSkillsLookup<T> implements CombatLevelSource {

    private final String id;
    private final int fallback;
    private final Logger logger;
    private final BiFunction<GlobalRegistry, NamespacedId, T> find;
    private final ToDoubleBiFunction<SkillsUser, T> level;
    // each kind of failure is logged once, not once per read
    private final AtomicBoolean loggedUnknown = new AtomicBoolean();
    private final AtomicBoolean loggedRead = new AtomicBoolean();

    static AuraSkillsLookup<?> skill(String skillId, int fallback, Logger logger) {
        return new AuraSkillsLookup<>(skillId, fallback, logger, GlobalRegistry::getSkill, SkillsUser::getSkillLevel);
    }

    // includes modifiers, so a stat granted by an item counts
    static AuraSkillsLookup<?> stat(String statId, int fallback, Logger logger) {
        return new AuraSkillsLookup<>(statId, fallback, logger, GlobalRegistry::getStat, SkillsUser::getStatLevel);
    }

    private AuraSkillsLookup(String id, int fallback, Logger logger, BiFunction<GlobalRegistry, NamespacedId, T> find,
                             ToDoubleBiFunction<SkillsUser, T> level) {
        this.id = id;
        this.fallback = fallback;
        this.logger = logger;
        this.find = find;
        this.level = level;
    }

    @Override
    public int levelOf(OfflinePlayer player) {
        if (player == null) {
            return fallback;
        }
        try {
            AuraSkillsApi api = AuraSkillsApi.get();
            // a plain id is one of AuraSkills' own, "plugin/id" one another plugin added
            T element = find.apply(api.getGlobalRegistry(), NamespacedId.fromDefault(id));
            if (element == null) {
                if (loggedUnknown.compareAndSet(false, true)) {
                    logger.warning("AuraSkills has no skill or stat '" + id + "'; using " + fallback
                            + " instead. Check island-mobs in RoyalSkyblock's config.yml.");
                }
                return fallback;
            }
            SkillsUser user = api.getUser(player.getUniqueId());
            return user.isLoaded() ? (int) level.applyAsDouble(user, element) : fallback;
        } catch (Throwable failed) {
            if (loggedRead.compareAndSet(false, true)) {
                logger.log(Level.WARNING, "Could not read AuraSkills '" + id + "'; using " + fallback
                        + " instead (later read errors are not logged)", failed);
            }
            return fallback;
        }
    }
}
