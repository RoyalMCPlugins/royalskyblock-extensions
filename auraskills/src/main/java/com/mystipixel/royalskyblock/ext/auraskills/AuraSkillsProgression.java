package com.mystipixel.royalskyblock.ext.auraskills;

import com.mystipixel.royalskyblock.api.ProgressionProvider;
import com.mystipixel.royalskyblock.hooks.CombatLevelSource;
import org.bukkit.Bukkit;

import java.util.logging.Logger;

/**
 * AuraSkills as a RoyalSkyblock progression backend. Which skill counts as "combat" and which stat as
 * "intimidation" is RoyalSkyblock config ({@code fighting} and {@code strength} are close matches), so
 * this extension ships no config of its own.
 */
public final class AuraSkillsProgression implements ProgressionProvider {

    static final String ID = "auraskills";

    private final Logger logger;

    public AuraSkillsProgression(Logger logger) {
        this.logger = logger;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return Bukkit.getPluginManager().isPluginEnabled("AuraSkills");
    }

    // Never null for an unknown id: AuraSkills may still be loading its skills when this is asked, so the
    // id is checked at the first read instead.
    @Override
    public CombatLevelSource skill(String skillId, int fallback) {
        return AuraSkillsLookup.skill(skillId, fallback, logger);
    }

    @Override
    public CombatLevelSource stat(String statId, int fallback) {
        return AuraSkillsLookup.stat(statId, fallback, logger);
    }
}
