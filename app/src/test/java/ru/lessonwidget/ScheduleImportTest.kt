package ru.lessonwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

class ScheduleImportTest {
    private fun classData(plan: LocalSchedulePlan): ClassScheduleData {
        val schoolClass = SchoolClass("grade-9a", "9А", 9)
        return ClassScheduleData(schoolClass, plan, emptyList(), emptyList())
    }

    @Test
    fun textCandidateUsesExistingScheduleParser() {
        val candidate = ScheduleImportEngine.candidateFromText(
            "Понедельник\n8:00-8:40 — Алгебра — Кабинет 12\n9:00-9:40 — Физика",
            "grade-9a",
        )

        val monday = candidate.week.getValue(DayOfWeek.MONDAY)
        assertEquals("Алгебра", monday[0].subject)
        assertEquals("12", monday[0].room)
        assertEquals(LocalTime.of(9, 0), monday[1].start)
    }

    @Test
    fun replaceStrategyDoesNotRemoveDailyScheduleChanges() {
        val plan = ScheduleParser.parse(
            "Понедельник\n8:00-8:40 — Математика\n9:00-9:40 — Физика",
        ).week
        val current = classData(LocalSchedulePlan.fromWeek(plan, "grade-9a"))
            .copy(
                dailySchedules = listOf(
                    DailySchedule(
                        java.time.LocalDate.of(2026, 12, 7),
                        listOf(DailySlot(1, LocalTime.of(8, 0), LocalTime.of(8, 40), "Разовая замена", "99")),
                    ),
                ),
            )
        val candidate = ScheduleImportEngine.candidateFromText(
            "Понедельник\n8:00-8:40 — Алгебра",
            "grade-9a",
        )

        val preview = ScheduleImportEngine.preview(
            current,
            candidate,
            ScheduleImportStrategy.REPLACE,
        )
        val applied = ScheduleImportEngine.apply(current, preview, ScheduleImportStrategy.REPLACE)

        assertFalse(preview.hasBlockingIssues)
        assertEquals("Алгебра", applied.plan.weekLessons(DayOfWeek.MONDAY).single().subject)
        assertEquals(1, applied.dailySchedules.size)
        assertEquals("Разовая замена", applied.dailySchedules.single().slots.single().subject)
    }

    @Test
    fun mergeStrategyKeepsExistingRoomWhenIncomingRoomIsMissing() {
        val original = mapOf(
            DayOfWeek.MONDAY to listOf(
                Lesson("Математика", LocalTime.of(8, 0), LocalTime.of(8, 40), lessonNumber = 1, room = "12"),
            ),
        )
        val candidate = ScheduleImportCandidate(
            ScheduleImportSource.TEXT,
            "grade-9a",
            mapOf(
                DayOfWeek.MONDAY to listOf(
                    Lesson("Алгебра", LocalTime.of(8, 0), LocalTime.of(8, 40), lessonNumber = 1),
                ),
            ),
        )
        val current = classData(LocalSchedulePlan.fromWeek(original, "grade-9a"))
        val preview = ScheduleImportEngine.preview(current, candidate, ScheduleImportStrategy.MERGE)
        val applied = ScheduleImportEngine.apply(current, preview, ScheduleImportStrategy.MERGE)
        val lesson = applied.plan.weekLessons(DayOfWeek.MONDAY).single()

        assertEquals("Алгебра", lesson.subject)
        assertEquals("12", lesson.room)
    }

    @Test
    fun previewDetectsDuplicateLessonNumbers() {
        val plan = ScheduleParser.parse("Понедельник\n8:00-8:40 — Математика").week
        val current = classData(LocalSchedulePlan.fromWeek(plan, "grade-9a"))
        val candidate = ScheduleImportCandidate(
            ScheduleImportSource.TEXT,
            "grade-9a",
            mapOf(
                DayOfWeek.MONDAY to listOf(
                    Lesson("Математика", LocalTime.of(8, 0), LocalTime.of(8, 40), lessonNumber = 1),
                    Lesson("Физика", LocalTime.of(8, 45), LocalTime.of(9, 25), lessonNumber = 1),
                ),
            ),
        )

        val preview = ScheduleImportEngine.preview(current, candidate, ScheduleImportStrategy.REPLACE)

        assertTrue(preview.duplicateIssues.any { it.contains("№1") })
    }
}
