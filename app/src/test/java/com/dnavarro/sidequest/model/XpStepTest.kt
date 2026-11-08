package com.dnavarro.sidequest.model

import org.junit.Assert.assertEquals
import org.junit.Test

class XpStepTest {
    private fun skill(threshold: Int = 100) = Skill(id = "s", name = "S", xpThreshold = threshold)
    private fun Skill.state() = Triple(level, xp, lifetimeXp)

    @Test fun `adding a chunk can level up several times`() {
        assertEquals(Triple(3, 50, 250L), skill().addXp(250).state())
    }

    @Test fun `removing a chunk can drop levels`() {
        // Level 3 with 50 XP, remove 120: 250 - 120 = 130 -> level 2, 30 XP.
        assertEquals(Triple(2, 30, 130L), skill().addXp(250).removeXp(120).state())
    }

    @Test fun `removing more than there is stops at level 1 with 0 XP`() {
        assertEquals(Triple(1, 0, 0L), skill().addXp(40).removeXp(9999).state())
        assertEquals(skill(), skill().removeXp(5))
    }

    @Test fun `zero or negative amounts change nothing`() {
        val s = skill().addXp(40)
        assertEquals(s, s.addXp(0))
        assertEquals(s, s.removeXp(0))
        assertEquals(s, s.removeXp(-3))
    }

    @Test fun `app state gain and lose use the amount`() {
        var s = AppState().addSkill("a", SkillDraft("A", "", SkillIcon.SWORD, 100))
        s = s.gainXp("a", 150)
        assertEquals(2, s.skill("a")!!.level)
        assertEquals(50, s.skill("a")!!.xp)
        s = s.loseXp("a", 60)
        assertEquals(1, s.skill("a")!!.level)
        assertEquals(90, s.skill("a")!!.xp)
    }

    @Test fun `daily adventure still ignores manual xp`() {
        val s = AppState()
        assertEquals(s, s.gainXp(Skill.DAILY_ADVENTURE_ID, 500).loseXp(Skill.DAILY_ADVENTURE_ID, 500))
    }

    @Test fun `a big gain is one folded level-up celebration`() {
        val s = AppState().addSkill("a", SkillDraft("A", "", SkillIcon.SWORD, 100))
        val c = Celebrations.between(s, s.gainXp("a", 350))
        assertEquals(Celebration.SkillLevelUp("a", "A", SkillIcon.SWORD, 1, 4), c.first())
    }
}
