package ru.lessonwidget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class WidgetCountdownTargetTest {
    private val planner = Planner(ScheduleParser.parse(Schedule.DEFAULT_TEXT).week, emptyList())

    @Test
    fun beforeFirstLesson_targetsFirstLessonStart() {
        val now = LocalDateTime.of(2026, 12, 1, 7, 30)
        val state = planner.compute(now)

        assertEquals(LocalDateTime.of(2026, 12, 1, 8, 0), widgetCountdownTarget(planner, state, now))
    }

    @Test
    fun duringLesson_targetsLessonEnd() {
        val now = LocalDateTime.of(2026, 12, 1, 8, 20)
        val state = planner.compute(now)

        assertEquals(LocalDateTime.of(2026, 12, 1, 8, 30), widgetCountdownTarget(planner, state, now))
    }

    @Test
    fun duringBreak_targetsNextLessonStart() {
        val now = LocalDateTime.of(2026, 12, 1, 8, 35)
        val state = planner.compute(now)

        assertEquals(LocalDateTime.of(2026, 12, 1, 8, 45), widgetCountdownTarget(planner, state, now))
    }

    @Test
    fun afterSchoolDay_targetsNextLessonStart() {
        val now = LocalDateTime.of(2026, 12, 1, 15, 0)
        val state = planner.compute(now)

        assertEquals(LocalDateTime.of(2026, 12, 2, 8, 0), widgetCountdownTarget(planner, state, now))
    }

    @Test
    fun emptySchedule_targetsNextMidnight() {
        val emptyPlanner = Planner(emptyMap(), emptyList())
        val now = LocalDateTime.of(2026, 12, 2, 12, 0)

        assertEquals(
            LocalDateTime.of(2026, 12, 3, 0, 0),
            widgetCountdownTarget(emptyPlanner, emptyPlanner.compute(now), now),
        )
    }
}
