package ru.lessonwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ScheduleTest {

    private val planner = Planner(ScheduleParser.parse(Schedule.DEFAULT_TEXT).week, emptyList())

    // 2026-12-01 — вторник, 2026-12-04 — пятница, 2026-12-05 — суббота
    private fun at(day: Int, h: Int, m: Int, s: Int = 0) = LocalDateTime.of(2026, 12, day, h, m, s)

    @Test
    fun beforeFirstLesson_showsFirstLessonToday() {
        val st = planner.compute(at(1, 7, 30))
        assertEquals("Биология", st.primary?.subject)
        assertFalse(st.primaryIsCurrent)
        assertEquals("Сегодня", st.dayLabel)
        assertEquals(listOf("Физика", "Труд"), st.later.map { it.subject })
    }

    @Test
    fun duringLesson_showsCurrent() {
        val st = planner.compute(at(1, 8, 20))
        assertEquals("Биология", st.primary?.subject)
        assertTrue(st.primaryIsCurrent)
        assertEquals(20L, st.remainingMinutes)
    }

    @Test
    fun lessonStartBoundaryIsInclusive_endIsExclusive() {
        assertTrue(planner.compute(at(1, 8, 0)).primaryIsCurrent)
        val atEnd = planner.compute(at(1, 8, 40))
        assertFalse(atEnd.primaryIsCurrent)
        assertEquals("Физика", atEnd.primary?.subject)
    }

    @Test
    fun duringBreak_showsNextLesson() {
        val st = planner.compute(at(1, 8, 45))
        assertEquals("Физика", st.primary?.subject)
        assertFalse(st.primaryIsCurrent)
        assertTrue(st.isBreak)
        assertEquals(15L, st.phaseDurationMinutes)
        assertEquals(10L, st.remainingMinutes)
    }

    @Test
    fun afterLastLesson_showsTomorrow() {
        val st = planner.compute(at(1, 15, 0))
        assertEquals("Алгебра", st.primary?.subject)
        assertEquals("Завтра", st.dayLabel)
    }

    @Test
    fun fridayEvening_showsMondayWithWeekdayLabel() {
        val st = planner.compute(at(4, 20, 0))
        assertEquals("Разговоры о важном", st.primary?.subject)
        assertEquals("В понедельник", st.dayLabel)
    }

    @Test
    fun weekend_showsMonday() {
        val st = planner.compute(at(5, 12, 0))
        assertEquals("Разговоры о важном", st.primary?.subject)
        assertEquals("В понедельник", st.dayLabel)
    }

    @Test
    fun lastLesson_hasNoLaterEntries() {
        val st = planner.compute(at(4, 13, 45))
        assertTrue(st.primaryIsCurrent)
        assertEquals("Вероятность и статистика", st.primary?.subject)
        assertTrue(st.later.isEmpty())
    }

    @Test
    fun nextRefresh_isNextBoundary() {
        assertEquals(at(1, 8, 0), planner.nextRefresh(at(1, 7, 0)))
        assertEquals(at(1, 8, 1), planner.nextRefresh(at(1, 8, 0)))
        assertEquals(at(1, 8, 41), planner.nextRefresh(at(1, 8, 40)))
    }

    @Test
    fun nextRefresh_doesNotScheduleMinuteUpdatesDuringBreak() {
        assertEquals(at(1, 8, 55), planner.nextRefresh(at(1, 8, 45)))
    }

    @Test
    fun russianMinuteLabelsUseCorrectPluralForms() {
        assertEquals("1 минута", minutesLabel(1))
        assertEquals("2 минуты", minutesLabel(2))
        assertEquals("5 минут", minutesLabel(5))
        assertEquals("11 минут", minutesLabel(11))
    }

    @Test
    fun nextRefresh_afterLastLessonIsMidnight() {
        assertEquals(at(2, 0, 0), planner.nextRefresh(at(1, 15, 0)))
    }

    @Test
    fun nextRefresh_onWeekendIsMidnight() {
        assertEquals(at(6, 0, 0), planner.nextRefresh(at(5, 10, 0)))
    }

    // ---- пользовательские события ----

    private fun oneTime(title: String, day: Int, start: LocalTime, end: LocalTime) =
        CustomEvent("id-$title", title, start, end, LocalDate.of(2026, 12, day), null)

    private fun weekly(title: String, dow: DayOfWeek, start: LocalTime, end: LocalTime) =
        CustomEvent("id-$title", title, start, end, null, dow)

    private fun withEvents(vararg e: CustomEvent) =
        Planner(ScheduleParser.parse(Schedule.DEFAULT_TEXT).week, e.toList())

    @Test
    fun oneTimeEvent_appearsOnlyOnItsDate() {
        val p = withEvents(oneTime("Консультация", 1, LocalTime.of(15, 0), LocalTime.of(15, 40)))
        val tuesday = p.compute(at(1, 14, 30))
        assertEquals("★ Консультация", tuesday.primary?.displayName)
        assertEquals("Сегодня", tuesday.dayLabel)

        // следующий вторник события уже нет
        assertTrue(p.lessonsOn(LocalDate.of(2026, 12, 8)).none { it.isEvent })
    }

    @Test
    fun weeklyEvent_repeatsEveryWeek() {
        val p = withEvents(weekly("Консультация", DayOfWeek.TUESDAY, LocalTime.of(15, 0), LocalTime.of(15, 40)))
        assertTrue(p.lessonsOn(LocalDate.of(2026, 12, 1)).any { it.isEvent })
        assertTrue(p.lessonsOn(LocalDate.of(2026, 12, 8)).any { it.isEvent })
        assertTrue(p.lessonsOn(LocalDate.of(2026, 12, 2)).none { it.isEvent })
    }

    @Test
    fun eventsAreSortedAmongLessons() {
        val p = withEvents(oneTime("Ранний", 1, LocalTime.of(8, 45), LocalTime.of(8, 50)))
        val names = p.lessonsOn(LocalDate.of(2026, 12, 1)).map { it.subject }
        assertEquals(listOf("Биология", "Ранний", "Физика"), names.take(3))
    }

    @Test
    fun eventOnWeekend_isShownAndRefreshed() {
        val p = withEvents(oneTime("Олимпиада", 5, LocalTime.of(10, 0), LocalTime.of(12, 0)))
        val st = p.compute(at(5, 9, 0))
        assertEquals("Олимпиада", st.primary?.subject)
        assertEquals(at(5, 10, 0), p.nextRefresh(at(5, 9, 0)))
    }

    @Test
    fun eventOnFutureDay_isUsedAsNextWhenEarlierThanLessons() {
        val p = withEvents(oneTime("Ранняя", 2, LocalTime.of(7, 0), LocalTime.of(7, 30)))
        val st = p.compute(at(1, 15, 0))
        assertEquals("Ранняя", st.primary?.subject)
        assertEquals("Завтра", st.dayLabel)
    }

    @Test
    fun oneDayScheduleChangesOnlyListedLessonsAndShowsNoLessonWithNextClass() {
        val parsed = DailyScheduleParser.parse(
            "Среда 02.12.26\n1. Нет\n2. Нет\n3. Физика",
            Schedule.DEFAULT_TEXT,
        ).schedule!!
        val planner = Planner(
            ScheduleParser.parse(Schedule.DEFAULT_TEXT).week,
            emptyList(),
            listOf(parsed),
        )

        assertEquals(
            listOf("Физика", "Литература", "Физкультура", "География", "Английский"),
            planner.lessonsOn(LocalDate.of(2026, 12, 2)).map { it.subject },
        )
        assertEquals(
            listOf("Алгебра", "Физика", "Обществознание"),
            planner.lessonsOn(LocalDate.of(2026, 12, 9)).take(3).map { it.subject },
        )
        val state = planner.compute(LocalDateTime.of(2026, 12, 2, 8, 10))
        assertTrue(state.primaryIsCurrent)
        assertTrue(state.primaryIsNoLesson)
        assertEquals("Урока нет", state.primary?.subject)
        assertEquals("Физика", state.later.first().subject)

        val breakState = planner.compute(LocalDateTime.of(2026, 12, 2, 8, 45))
        assertTrue(breakState.isBreak)
        assertEquals(15L, breakState.phaseDurationMinutes)
        assertEquals(10L, breakState.remainingMinutes)
        assertEquals("Физика", breakState.primary?.subject)
    }

    @Test
    fun oneDayNoLessonTimeIsAWidgetRefreshBoundary() {
        val parsed = DailyScheduleParser.parse(
            "Среда 02.12.26\n1. Нет\n2. Физика",
            Schedule.DEFAULT_TEXT,
        ).schedule!!
        val planner = Planner(ScheduleParser.parse(Schedule.DEFAULT_TEXT).week, emptyList(), listOf(parsed))

        assertEquals(
            LocalDateTime.of(2026, 12, 2, 8, 0),
            planner.nextRefresh(LocalDateTime.of(2026, 12, 2, 7, 30)),
        )
    }
}
