package com.proboo.app.ui

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class RoutineIdeasTest {
    private val friday = ZonedDateTime.parse("2026-12-25T12:00:00+05:30[Asia/Kolkata]")

    @Test fun everyIdeaFitsBothEditorsAndUsesAnOptionalAlarm() {
        assertEquals((1..185).toList(), RoutineIdeas.all.map { it.id })
        assertEquals(150, RoutineIdeas.habits.size)
        assertEquals(20, RoutineIdeas.questions.size)
        assertEquals(15, RoutineIdeas.priorities.size)
        assertEquals(RoutineIdeas.habits, (0 until 15).flatMap { RoutineIdeas.matching("", 1, it) })
        for (idea in RoutineIdeas.all) {
            assertTrue(idea.name.length in 1..64 && idea.description.length in 1..500)
            assertTrue(idea.minute in 0..1439)
            val plan = idea.task(false, friday)
            assertEquals(idea.name, plan.item.title)
            assertEquals(idea.description, plan.item.description)
            assertTrue(plan.item.start > friday.toInstant().toEpochMilli())
            assertEquals(plan.item.start, plan.reminder!!.time)
            assertNull(plan.alarm)
            assertEquals("Once", plan.item.cycle)
        }
    }

    @Test fun workingHoursUseNextWeekdayAndNightJournalIsAvailableTonight() {
        val routine = RoutineIdeas.workday
        assertEquals(routine, routine.sortedBy { it.minute })
        val next = routine.first { it.minute == 600 }.task(true, friday)
        assertEquals("Weekdays", next.item.cycle)
        assertEquals(friday.plusDays(3).withHour(10).toInstant().toEpochMilli(), next.item.start)
        val journal = routine.first { it.id == 185 }.task(true, friday)
        assertEquals(friday.withHour(21).withMinute(30).toInstant().toEpochMilli(), journal.item.start)
        assertEquals("Once", journal.item.cycle)
    }

    @Test fun searchSpansPrioritiesQuestionsAndAllFifteenTopics() {
        assertTrue(RoutineIdeas.matching("JOURNALLING", 1, 1).any { it.id == 185 })
        assertTrue(RoutineIdeas.matching("WHY AM I", 0, -1).any { it.id == 162 })
        assertTrue(RoutineIdeas.matching("programming", 2, -1).any { it.id == 93 })
        assertTrue(RoutineIdeas.matching("noexactmatch", 0, -1).isEmpty())
    }
}
