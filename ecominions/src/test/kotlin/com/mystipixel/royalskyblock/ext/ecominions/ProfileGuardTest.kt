package com.mystipixel.royalskyblock.ext.ecominions

import com.mystipixel.royalskyblock.ext.ecominions.ProfileGuard.Verdict
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ProfileGuardTest {

    private fun decide(bypass: Boolean = false, onRoster: Boolean, onThisProfile: Boolean, ownsMinion: Boolean) =
        ProfileGuard.decide(bypass, onRoster, onThisProfile, ownsMinion)

    @Test
    fun `owner on the island's profile may use the minion`() {
        assertEquals(Verdict.ALLOW, decide(onRoster = true, onThisProfile = true, ownsMinion = true))
    }

    @Test
    fun `owner on another profile is refused`() {
        assertEquals(Verdict.OTHER_PROFILE, decide(onRoster = true, onThisProfile = false, ownsMinion = true))
    }

    @Test
    fun `coop member on another profile is refused for someone else's minion too`() {
        assertEquals(Verdict.OTHER_PROFILE, decide(onRoster = true, onThisProfile = false, ownsMinion = false))
    }

    @Test
    fun `former member who still owns the minion is refused`() {
        assertEquals(Verdict.FORMER_MEMBER, decide(onRoster = false, onThisProfile = false, ownsMinion = true))
    }

    @Test
    fun `visitors are left to EcoMinions and the island hook`() {
        assertEquals(Verdict.ALLOW, decide(onRoster = false, onThisProfile = false, ownsMinion = false))
    }

    @Test
    fun `bypass always passes`() {
        assertEquals(Verdict.ALLOW, decide(bypass = true, onRoster = true, onThisProfile = false, ownsMinion = true))
        assertEquals(Verdict.ALLOW, decide(bypass = true, onRoster = false, onThisProfile = false, ownsMinion = true))
    }
}
