package com.dnavarro.sidequest.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class QuestDueDateTest {
    private val mon = LocalDate.of(2026, 11, 23)
    private val tue = mon.plusDays(1)
    private val wed = mon.plusDays(2)
    private val thu = mon.plusDays(3)

    private fun draft(due: LocalDate?, xp: Int = 50, name: String = "Dishes") =
        QuestDraft(name, "", SkillIcon.DISHES, xp, due)

    // ---- Expiry ----

    @Test fun `a quest stays active through its due day and expires the day after`() {
        val s = AppState().addQuest("q", draft(due = tue), today = mon)
        assertTrue(s.expireOverdue(tue).quest("q")!!.isActive)
        val after = s.expireOverdue(wed)
        assertTrue(after.quest("q")!!.expired)
        assertEquals(listOf("q"), after.expiredQuests.map { it.id })
        assertTrue(after.activeQuests.isEmpty())
    }

    @Test fun `expiring gives no xp and an expired quest can't be completed`() {
        val s = AppState().addQuest("q", draft(due = tue, xp = 300), today = mon).expireOverdue(wed)
        assertEquals(0, s.renownXp)
        val tried = s.completeQuest("q", nowMillis = 1, today = wed)
        assertEquals(0, tried.renownXp)
        assertFalse(tried.quest("q")!!.isCompleted)
    }

    @Test fun `completing after midnight without a refresh expires instead`() {
        val s = AppState().addQuest("q", draft(due = tue, xp = 300), today = mon)
        val late = s.completeQuest("q", nowMillis = 1, today = wed)
        assertTrue(late.quest("q")!!.expired)
        assertEquals(0, late.renownXp)
    }

    @Test fun `quests without a due date never expire`() {
        val s = AppState().addQuest("q", draft(due = null), today = mon).expireOverdue(mon.plusYears(5))
        assertTrue(s.quest("q")!!.isActive)
    }

    @Test fun `only the 10 most recent expired quests are kept`() {
        var s = AppState()
        for (i in 1..12) s = s.addQuest("q$i", draft(due = mon.plusDays(i.toLong()), name = "Q$i"), today = mon)
        s = s.expireOverdue(mon.plusDays(20))
        assertEquals(10, s.expiredQuests.size)
        assertNull(s.quest("q1"))
        assertNull(s.quest("q2"))
        assertEquals("q12", s.expiredQuests.first().id)
    }

    // ---- Reactivation ----

    @Test fun `a new due date of today or later brings an expired quest back, and it then pays out`() {
        val expired = AppState().addQuest("q", draft(due = mon, xp = 150), today = mon).expireOverdue(tue)
        val back = expired.editQuest("q", draft(due = tue, xp = 150), today = tue)
        assertTrue(back.quest("q")!!.isActive)
        val done = back.completeQuest("q", nowMillis = 5, today = tue)
        assertEquals(150, done.renownXp)
        assertTrue(done.quest("q")!!.isCompleted)
    }

    @Test fun `a future due date also brings it back`() {
        val expired = AppState().addQuest("q", draft(due = mon), today = mon).expireOverdue(tue)
        assertTrue(expired.editQuest("q", draft(due = thu), today = tue).quest("q")!!.isActive)
    }

    @Test fun `removing the due date brings it back with no deadline`() {
        val expired = AppState().addQuest("q", draft(due = mon), today = mon).expireOverdue(tue)
        val back = expired.editQuest("q", draft(due = null), today = tue).quest("q")!!
        assertTrue(back.isActive)
        assertNull(back.dueDate)
    }

    @Test fun `editing other fields of an expired quest keeps it expired`() {
        val expired = AppState().addQuest("q", draft(due = mon), today = mon).expireOverdue(wed)
        val edited = expired.editQuest("q", draft(due = mon, name = "Renamed"), today = wed).quest("q")!!
        assertTrue(edited.expired)
        assertEquals("Renamed", edited.name)
        // A different day that's still in the past doesn't revive it either.
        assertTrue(expired.editQuest("q", draft(due = tue), today = wed).quest("q")!!.expired)
    }

    @Test fun `unticking a completed quest whose day has passed sends it to expired`() {
        val s = AppState().addQuest("q", draft(due = tue, xp = 80), today = mon).completeQuest("q", 1, today = mon)
        assertEquals(80, s.renownXp)
        val undone = s.uncompleteQuest("q", today = wed)
        assertEquals(0, undone.renownXp)
        assertTrue(undone.quest("q")!!.expired)
    }

    // ---- Reminders ----

    @Test fun `a quest due on a later day gets a reminder on its due day`() {
        val s = AppState().addQuest("q", draft(due = wed), today = mon)
        assertEquals(wed, s.nextReminderDay(mon))
        assertEquals(listOf("q"), s.questsToRemindOn(wed).map { it.id })
        assertTrue(s.questsToRemindOn(tue).isEmpty())
    }

    @Test fun `no reminder for a quest created on its due day`() {
        val s = AppState().addQuest("q", draft(due = mon), today = mon)
        assertNull(s.nextReminderDay(mon))
        assertTrue(s.questsToRemindOn(mon).isEmpty())
    }

    @Test fun `no reminder when a due date is changed to the same day`() {
        val s = AppState().addQuest("q", draft(due = thu), today = mon).editQuest("q", draft(due = tue), today = tue)
        assertNull(s.nextReminderDay(tue))
    }

    @Test fun `editing other fields keeps the reminder`() {
        val s = AppState().addQuest("q", draft(due = wed), today = mon)
            .editQuest("q", draft(due = wed, name = "Renamed"), today = wed)
        assertEquals(wed, s.nextReminderDay(wed))
    }

    @Test fun `the reminder goes out once per day, then moves to the next due day`() {
        val s = AppState()
            .addQuest("a", draft(due = wed, name = "A"), today = mon)
            .addQuest("b", draft(due = thu, name = "B"), today = mon)
        assertEquals(wed, s.nextReminderDay(wed))
        val sent = s.markQuestReminderSent(wed)
        assertEquals(thu, sent.nextReminderDay(wed))
    }

    @Test fun `finished quests get no reminder`() {
        val s = AppState().addQuest("q", draft(due = wed), today = mon).completeQuest("q", 1, today = mon)
        assertNull(s.nextReminderDay(mon))
        assertTrue(s.questsToRemindOn(wed).isEmpty())
    }

    @Test fun `a revived quest is reminded on its new day`() {
        val revived = AppState().addQuest("q", draft(due = mon), today = mon).expireOverdue(tue)
            .editQuest("q", draft(due = thu), today = tue)
        assertEquals(thu, revived.nextReminderDay(tue))
    }

    // ---- Saving ----

    @Test fun `older saves load with no due dates, and due dates survive saving`() {
        val lenient = Json { ignoreUnknownKeys = true }
        val old = lenient.decodeFromString(AppState.serializer(), """{"quests":[{"id":"q","name":"Old"}]}""")
        assertTrue(old.quest("q")!!.isActive)
        assertNull(old.quest("q")!!.dueDate)

        val json = Json { encodeDefaults = true }
        val s = AppState().addQuest("q", draft(due = wed), today = mon).markQuestReminderSent(mon)
        assertEquals(s, json.decodeFromString(AppState.serializer(), json.encodeToString(AppState.serializer(), s)))
    }
}
