package ru.lessonwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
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
        assertEquals("0. Россия - мои горизонты", st.primary?.subject)
        assertFalse(st.primaryIsCurrent)
        assertEquals("Сегодня", st.dayLabel)
        assertEquals(listOf("Биология", "Физика"), st.later.map { it.subject })
    }

    @Test
    fun duringLesson_showsCurrent() {
        val st = planner.compute(at(1, 8, 20))
        assertEquals("0. Россия - мои горизонты", st.primary?.subject)
        assertTrue(st.primaryIsCurrent)
        assertEquals(10L, st.remainingMinutes)
    }

    @Test
    fun nextRefreshTicksEveryMinuteDuringCurrentLesson() {
        val thursday = Planner(
            mapOf(
                DayOfWeek.THURSDAY to listOf(
                    Lesson("Математика", LocalTime.of(8, 0), LocalTime.of(8, 40)),
                ),
            ),
            emptyList(),
        )

        assertEquals(at(3, 8, 18), thursday.nextRefresh(at(3, 8, 17, 34)))
    }

    @Test
    fun lessonStartBoundaryIsInclusive_endIsExclusive() {
        assertTrue(planner.compute(at(1, 8, 0)).primaryIsCurrent)
        val atEnd = planner.compute(at(1, 8, 30))
        assertFalse(atEnd.primaryIsCurrent)
        assertEquals("Биология", atEnd.primary?.subject)
    }

    @Test
    fun duringBreak_showsNextLesson() {
        val st = planner.compute(at(1, 8, 35))
        assertEquals("Биология", st.primary?.subject)
        assertFalse(st.primaryIsCurrent)
        assertTrue(st.isBreak)
        assertFalse(st.isLunchBreak)
        assertEquals(15L, st.phaseDurationMinutes)
        assertEquals(10L, st.remainingMinutes)
    }

    @Test
    fun lunchBreakIsAfterFourthLessonOnTuesday() {
        val state = planner.compute(at(8, 12, 20))

        assertTrue(state.isBreak)
        assertTrue(state.isLunchBreak)
        assertEquals("Химия", state.primary?.subject)
    }

    @Test
    fun lunchBreakIsAfterThirdLessonOnMondayAndThursday() {
        val monday = planner.compute(LocalDate.of(2026, 12, 7).atTime(11, 45))
        val thursday = planner.compute(LocalDate.of(2026, 12, 10).atTime(10, 30))

        assertTrue(monday.isLunchBreak)
        assertTrue(thursday.isLunchBreak)
    }

    @Test
    fun lessonBreakAndNextLessonUseExactTransitionBoundaries() {
        val transitions = Planner(
            mapOf(
                DayOfWeek.TUESDAY to listOf(
                    Lesson("Биология", LocalTime.of(10, 0), LocalTime.of(10, 45)),
                    Lesson("Алгебра", LocalTime.of(10, 50), LocalTime.of(11, 35)),
                ),
            ),
            emptyList(),
        )

        val beforeEnd = transitions.compute(LocalDateTime.of(2026, 12, 1, 10, 44, 59))
        assertTrue(beforeEnd.primaryIsCurrent)
        assertEquals("Биология", beforeEnd.primary?.subject)
        assertEquals(LocalDateTime.of(2026, 12, 1, 10, 45), beforeEnd.phaseEnd)

        val atEnd = transitions.compute(LocalDateTime.of(2026, 12, 1, 10, 45))
        assertTrue(atEnd.isBreak)
        assertFalse(atEnd.primaryIsCurrent)
        assertEquals("Алгебра", atEnd.primary?.subject)
        assertEquals(LocalDateTime.of(2026, 12, 1, 10, 50), atEnd.phaseEnd)

        val duringBreak = transitions.compute(LocalDateTime.of(2026, 12, 1, 10, 49, 59))
        assertTrue(duringBreak.isBreak)
        assertEquals(LocalDateTime.of(2026, 12, 1, 10, 50), duringBreak.phaseEnd)

        val atNextStart = transitions.compute(LocalDateTime.of(2026, 12, 1, 10, 50))
        assertTrue(atNextStart.primaryIsCurrent)
        assertEquals("Алгебра", atNextStart.primary?.subject)
        assertEquals(LocalDateTime.of(2026, 12, 1, 11, 35), atNextStart.phaseEnd)
    }

    @Test
    fun bellScheduleRejectsOverlappingIntervals() {
        val schedule = BellSchedule(
            "test",
            "Тест",
            listOf(
                LessonBell(LocalTime.of(8, 0), LocalTime.of(8, 45)),
                LessonBell(LocalTime.of(8, 40), LocalTime.of(9, 25)),
            ),
        )

        assertEquals(
            "Урок 2 пересекается с предыдущим интервалом.",
            schedule.validationError(),
        )
    }

    @Test
    fun shiftingBellIntervalKeepsItsDuration() {
        val bell = LessonBell(LocalTime.of(10, 50), LocalTime.of(11, 35))
        val shifted = bell.shift(5)

        assertEquals(LocalTime.of(10, 55), shifted.start)
        assertEquals(LocalTime.of(11, 40), shifted.end)
        assertEquals(
            Duration.between(bell.start, bell.end),
            Duration.between(shifted.start, shifted.end),
        )
    }

    @Test
    fun afterLastLesson_showsTomorrow() {
        val st = planner.compute(at(1, 15, 0))
        assertEquals("Алгебра", st.primary?.subject)
        assertEquals("Завтра", st.dayLabel)
        assertEquals(TodayReason.LESSONS_FINISHED, st.todayReason)
    }

    @Test
    fun fridayEvening_showsMondayWithWeekdayLabel() {
        val st = planner.compute(at(4, 20, 0))
        assertEquals("Линейка", st.primary?.subject)
        assertEquals("В понедельник", st.dayLabel)
    }

    @Test
    fun weekend_showsMonday() {
        val st = planner.compute(at(5, 12, 0))
        assertEquals("Линейка", st.primary?.subject)
        assertEquals("В понедельник", st.dayLabel)
        assertEquals(TodayReason.WEEKEND, st.todayReason)
    }

    @Test
    fun holidayExplainsWhyThereAreNoLessonsToday() {
        val now = LocalDateTime.of(2025, 10, 27, 12, 0)
        val state = planner.compute(now)

        assertEquals("Линейка", state.primary?.subject)
        assertEquals(TodayReason.HOLIDAY, state.todayReason)
        assertEquals("Осенние каникулы", state.todayReasonText)
    }

    @Test
    fun mondayLineupAndZeroLessonAreSeparateScheduleEntries() {
        val monday = LocalDate.of(2026, 12, 7)
        val beforeLineup = planner.compute(monday.atTime(8, 5))
        val duringZeroLesson = planner.compute(monday.atTime(8, 20))

        assertEquals("Линейка", beforeLineup.primary?.subject)
        assertTrue(beforeLineup.primaryIsCurrent)
        assertEquals("0. Разговоры о важном", duringZeroLesson.primary?.subject)
        assertTrue(duringZeroLesson.primaryIsCurrent)
    }

    @Test
    fun mondayOneOffChangeTargetsLessonOneAfterLineupAndZeroLesson() {
        val date = LocalDate.of(2026, 12, 7)
        val change = DailyScheduleParser.parse(
            "Понедельник 07.12.26\n1. Заменённый предмет",
            Schedule.DEFAULT_TEXT,
        ).schedule!!
        val dayLessons = Planner(
            ScheduleParser.parse(Schedule.DEFAULT_TEXT).week,
            emptyList(),
            listOf(change),
        ).lessonsOn(date)

        assertEquals(
            listOf("Линейка", "0. Разговоры о важном", "Заменённый предмет"),
            dayLessons.take(3).map { it.subject },
        )
    }

    @Test
    fun emptyScheduleHasAnExplicitReason() {
        val emptyPlanner = Planner(emptyMap(), emptyList())
        val state = emptyPlanner.compute(LocalDateTime.of(2026, 12, 2, 12, 0))

        assertEquals(null, state.primary)
        assertEquals(TodayReason.NO_LESSONS, state.todayReason)
        assertEquals("На сегодня нет уроков", state.todayReasonText)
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
        assertEquals(at(1, 7, 1), planner.nextRefresh(at(1, 7, 0)))
        assertEquals(at(1, 8, 1), planner.nextRefresh(at(1, 8, 0)))
        assertEquals(at(1, 8, 31), planner.nextRefresh(at(1, 8, 30)))
    }

    @Test
    fun nextRefresh_ticksCountdownDuringBreak() {
        assertEquals(at(1, 8, 36), planner.nextRefresh(at(1, 8, 35)))
    }

    @Test
    fun russianMinuteLabelsUseCorrectPluralForms() {
        assertEquals("1 минута", minutesLabel(1))
        assertEquals("2 минуты", minutesLabel(2))
        assertEquals("5 минут", minutesLabel(5))
        assertEquals("11 минут", minutesLabel(11))
    }

    @Test
    fun durationLabelsScaleFromMinutesToHoursAndDays() {
        assertEquals("59 минут", durationLabel(59))
        assertEquals("1 час", durationLabel(60))
        assertEquals("1 час 5 минут", durationLabel(65))
        assertEquals("23 часа 59 минут", durationLabel(1439))
        assertEquals("1 день", durationLabel(1440))
        assertEquals("1 день 2 часа", durationLabel(1560))
    }

    @Test
    fun nextRefresh_afterLastLessonIsMidnight() {
        assertEquals(at(2, 0, 0), planner.nextRefresh(at(1, 15, 0)))
    }

    @Test
    fun nextRefresh_onWeekendIsMidnight() {
        assertEquals(at(6, 0, 0), planner.nextRefresh(at(5, 10, 0)))
    }

    @Test
    fun nextRefresh_crossesMidnightToTheNextDate() {
        val now = LocalDateTime.of(2026, 12, 4, 23, 59)

        assertEquals(LocalDateTime.of(2026, 12, 5, 0, 0), planner.nextRefresh(now))
    }

    @Test
    fun scheduleParserRejectsLessonsThatEndAtOrAfterMidnight() {
        val result = ScheduleParser.parse(
            "Понедельник\n23:50-00:10 — Поздний урок\n23:50-23:50 — Нулевой урок",
        )

        assertTrue(result.errors.any { it.contains("конец не позже начала") })
        assertEquals(0, result.lessonCount)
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
        assertEquals(
            listOf("★ Консультация"),
            p.lessonsOn(LocalDate.of(2026, 12, 1)).filter { it.isEvent }.map { it.displayName },
        )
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
    fun recurringEventSupportsMultipleWeekdaysEndDateAndExclusions() {
        val event = CustomEvent(
            id = "selected-days",
            title = "Консультация",
            start = LocalTime.of(15, 0),
            end = LocalTime.of(15, 40),
            date = null,
            weekday = null,
            repeatFrequency = EventRepeatFrequency.WEEKLY,
            repeatWeekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY),
            repeatFrom = LocalDate.of(2026, 12, 1),
            repeatUntil = LocalDate.of(2026, 12, 9),
            excludedDates = setOf(LocalDate.of(2026, 12, 7)),
        )
        val p = Planner(emptyMap(), listOf(event))

        assertTrue(p.lessonsOn(LocalDate.of(2026, 12, 2)).any { it.subject == "Консультация" })
        assertTrue(p.lessonsOn(LocalDate.of(2026, 12, 7)).none { it.subject == "Консультация" })
        assertTrue(p.lessonsOn(LocalDate.of(2026, 12, 9)).any { it.subject == "Консультация" })
        assertTrue(p.lessonsOn(LocalDate.of(2026, 12, 14)).none { it.subject == "Консультация" })
    }

    @Test
    fun dailyAndMonthlyRecurringEventsUseTheirStartDate() {
        val daily = CustomEvent(
            "daily",
            "Ежедневно",
            LocalTime.of(15, 0),
            LocalTime.of(15, 20),
            null,
            null,
            repeatFrequency = EventRepeatFrequency.DAILY,
            repeatFrom = LocalDate.of(2026, 12, 2),
        )
        val monthly = CustomEvent(
            "monthly",
            "Ежемесячно",
            LocalTime.of(16, 0),
            LocalTime.of(16, 20),
            null,
            null,
            repeatFrequency = EventRepeatFrequency.MONTHLY,
            repeatFrom = LocalDate.of(2026, 12, 2),
        )
        val p = Planner(emptyMap(), listOf(daily, monthly))

        assertTrue(p.lessonsOn(LocalDate.of(2026, 12, 1)).isEmpty())
        assertEquals(
            listOf("Ежедневно", "Ежемесячно"),
            p.lessonsOn(LocalDate.of(2027, 1, 2)).map { it.subject },
        )
        assertEquals(listOf("Ежедневно"), p.lessonsOn(LocalDate.of(2027, 1, 3)).map { it.subject })
    }

    @Test
    fun recurringEventValidationRequiresValidDatesAndSelectedDays() {
        val start = LocalTime.of(15, 0)
        val end = LocalTime.of(15, 20)
        val weeklyWithoutDays = CustomEvent(
            "invalid-weekly",
            "Консультация",
            start,
            end,
            null,
            null,
            repeatFrequency = EventRepeatFrequency.WEEKLY,
            repeatFrom = LocalDate.of(2026, 12, 1),
        )
        val dailyWithEndBeforeStart = CustomEvent(
            "invalid-range",
            "Ежедневно",
            start,
            end,
            null,
            null,
            repeatFrequency = EventRepeatFrequency.DAILY,
            repeatFrom = LocalDate.of(2026, 12, 1),
            repeatUntil = LocalDate.of(2026, 11, 30),
        )

        assertTrue(weeklyWithoutDays.validationError()?.contains("день") == true)
        assertTrue(dailyWithEndBeforeStart.validationError()?.contains("раньше") == true)
        assertNull(weekly("Старое еженедельное", DayOfWeek.TUESDAY, start, end).validationError())
    }

    @Test
    fun dailyScheduleValidationRejectsDuplicateNumbersButLeavesOverlapsForConfirmation() {
        val date = LocalDate.of(2026, 12, 1)
        val duplicate = DailySchedule(
            date,
            listOf(
                DailySlot(1, LocalTime.of(8, 0), LocalTime.of(8, 40), "Физика"),
                DailySlot(1, LocalTime.of(8, 40), LocalTime.of(9, 20), "Химия"),
            ),
        )
        val overlap = DailySchedule(
            date,
            listOf(
                DailySlot(1, LocalTime.of(8, 0), LocalTime.of(8, 40), "Физика"),
                DailySlot(2, LocalTime.of(8, 30), LocalTime.of(9, 10), "Химия"),
            ),
        )

        assertTrue(duplicate.validationError()?.contains("несколько") == true)
        assertNull(overlap.validationError())
        assertNull(DailySchedule(date, emptyList()).validationError())
    }

    @Test
    fun eventsAreSortedAmongLessons() {
        val p = withEvents(oneTime("Ранний", 1, LocalTime.of(8, 45), LocalTime.of(8, 50)))
        val names = p.lessonsOn(LocalDate.of(2026, 12, 1)).map { it.subject }
        assertEquals(listOf("0. Россия - мои горизонты", "Биология", "Ранний"), names.take(3))
    }

    @Test
    fun eventOnWeekend_isShownAndRefreshed() {
        val p = withEvents(oneTime("Олимпиада", 5, LocalTime.of(10, 0), LocalTime.of(12, 0)))
        val st = p.compute(at(5, 9, 0))
        assertEquals("Олимпиада", st.primary?.subject)
        assertEquals(at(5, 9, 1), p.nextRefresh(at(5, 9, 0)))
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
            listOf("Физика", "Литература", "Физкультура", "География", "Иностранный язык"),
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
            LocalDateTime.of(2026, 12, 2, 7, 31),
            planner.nextRefresh(LocalDateTime.of(2026, 12, 2, 7, 30)),
        )
    }

    @Test
    fun schoolBreaksSuppressRegularLessonsButKeepCustomEvents() {
        val mondayInAutumnBreak = LocalDate.of(2025, 10, 27)
        val planner = Planner(
            ScheduleParser.parse(Schedule.DEFAULT_TEXT).week,
            listOf(
                CustomEvent(
                    "autumn-olympiad",
                    "Олимпиада",
                    LocalTime.of(10, 0),
                    LocalTime.of(11, 0),
                    mondayInAutumnBreak,
                    null,
                ),
            ),
        )

        assertTrue(planner.lessonsOn(mondayInAutumnBreak).none { !it.isEvent })
        assertEquals(listOf("Олимпиада"), planner.lessonsOn(mondayInAutumnBreak).map { it.subject })
        assertEquals(LocalDate.of(2025, 10, 25), SchoolCalendar.breakOn(LocalDate.of(2025, 10, 25))?.start)
        assertEquals(LocalDate.of(2025, 11, 2), SchoolCalendar.breakOn(LocalDate.of(2025, 11, 2))?.endInclusive)
        assertEquals(null, SchoolCalendar.breakOn(LocalDate.of(2025, 11, 3)))
    }

    @Test
    fun weekendsSuppressRegularLessonsButKeepCustomEvents() {
        val saturday = LocalDate.of(2026, 2, 7)
        val planner = Planner(
            mapOf(DayOfWeek.SATURDAY to listOf(Lesson("Математика", LocalTime.of(8, 0), LocalTime.of(8, 40)))),
            listOf(
                CustomEvent(
                    "weekend-event",
                    "Олимпиада",
                    LocalTime.of(10, 0),
                    LocalTime.of(11, 0),
                    saturday,
                    null,
                ),
            ),
        )

        assertEquals(listOf("Олимпиада"), planner.lessonsOn(saturday).map { it.subject })
    }

    @Test
    fun schoolCalendarContainsAllRequested2025And2026Periods() {
        assertEquals(
            listOf(
                LocalDate.of(2025, 10, 25) to LocalDate.of(2025, 11, 2),
                LocalDate.of(2025, 12, 31) to LocalDate.of(2026, 1, 11),
                LocalDate.of(2026, 3, 28) to LocalDate.of(2026, 4, 5),
                LocalDate.of(2026, 5, 27) to LocalDate.of(2026, 8, 31),
            ),
            SchoolCalendar.breaks.map { it.start to it.endInclusive },
        )
    }

    @Test
    fun conflictValidatorUsesHalfOpenIntervalsAndWeeklyOccurrences() {
        val week = ScheduleParser.parse(Schedule.DEFAULT_TEXT).week
        val overlap = weekly("Консультация", DayOfWeek.TUESDAY, LocalTime.of(8, 20), LocalTime.of(8, 30))
        val adjacent = weekly("Консультация", DayOfWeek.TUESDAY, LocalTime.of(8, 30), LocalTime.of(8, 40))

        assertTrue(ScheduleConflictValidator.findConflicts(week, listOf(overlap), emptyList()).isNotEmpty())
        assertTrue(ScheduleConflictValidator.findConflicts(week, listOf(adjacent), emptyList()).isEmpty())
    }

    @Test
    fun conflictValidatorChecksMonthlyOccurrencesBeyondTheFirstMonth() {
        val mondayLesson = Lesson("Математика", LocalTime.of(8, 0), LocalTime.of(9, 0))
        val monthly = CustomEvent(
            id = "monthly-overlap",
            title = "Консультация",
            start = LocalTime.of(8, 15),
            end = LocalTime.of(8, 30),
            date = null,
            weekday = null,
            repeatFrequency = EventRepeatFrequency.MONTHLY,
            repeatFrom = LocalDate.of(2026, 12, 1),
        )

        val conflicts = ScheduleConflictValidator.findConflicts(
            mapOf(DayOfWeek.MONDAY to listOf(mondayLesson)),
            listOf(monthly),
            emptyList(),
        )

        assertTrue(conflicts.any { it.date == LocalDate.of(2027, 2, 1) })
    }

    @Test
    fun conflictValidatorAppliesOneDayChangesBeforeCheckingEvents() {
        val week = ScheduleParser.parse(Schedule.DEFAULT_TEXT).week
        val date = LocalDate.of(2026, 2, 4)
        val event = CustomEvent(
            "one-off",
            "Консультация",
            LocalTime.of(8, 20),
            LocalTime.of(8, 30),
            date,
            null,
        )
        val change = DailySchedule(
            date,
            listOf(DailySlot(1, LocalTime.of(8, 0), LocalTime.of(8, 40), "Химия")),
        )

        val conflicts = ScheduleConflictValidator.findConflicts(week, listOf(event), listOf(change))

        assertEquals(date, conflicts.single().date)
        assertEquals("Химия", conflicts.single().first)
    }

    @Test
    fun retentionKeepsConfiguredAgeAndRemovesOlderChanges() {
        val today = LocalDate.of(2026, 2, 10)
        val schedules = listOf(today, today.minusDays(7), today.minusDays(8)).map { date ->
            DailySchedule(date, emptyList())
        }

        assertEquals(
            listOf(today, today.minusDays(7)),
            retainDailySchedules(schedules, today, 7).map { it.date },
        )
        assertEquals(listOf(today), retainDailySchedules(schedules, today, 0).map { it.date })
    }

    @Test
    fun widgetShowsMoreUpcomingLessonsOnlyWhenThereIsRoom() {
        assertEquals(0, adaptiveLaterCount(240, 120, configuredCount = 2, enabled = true))
        assertEquals(1, adaptiveLaterCount(280, 140, configuredCount = 2, enabled = true))
        assertEquals(2, adaptiveLaterCount(360, 180, configuredCount = 2, enabled = true))
        assertEquals(1, adaptiveLaterCount(360, 180, configuredCount = 1, enabled = true))
        assertEquals(0, adaptiveLaterCount(360, 180, configuredCount = 2, enabled = false))
    }

    @Test
    fun localScheduleUsesDaySubjectsAndAssignedBellProfile() {
        val standard = BellSchedule(
            "standard",
            "Обычное",
            listOf(
                LessonBell(LocalTime.of(8, 0), LocalTime.of(8, 40)),
                LessonBell(LocalTime.of(8, 50), LocalTime.of(9, 30)),
            ),
        )
        val short = BellSchedule(
            "short",
            "Сокращённое",
            listOf(LessonBell(LocalTime.of(9, 0), LocalTime.of(9, 30))),
        )
        val plan = LocalSchedulePlan(
            schedules = listOf(standard, short),
            defaultScheduleId = standard.id,
            weekdayScheduleIds = mapOf(DayOfWeek.MONDAY to short.id),
            dateScheduleIds = emptyMap(),
            subjectsByDay = mapOf(
                DayOfWeek.MONDAY to listOf("Алгебра"),
                DayOfWeek.TUESDAY to listOf("Русский", "История"),
            ),
        )
        val planner = Planner(emptyMap(), emptyList(), localSchedulePlan = plan)

        assertEquals(
            listOf("Алгебра"),
            planner.lessonsOn(LocalDate.of(2026, 11, 30)).map { it.subject },
        )
        val tuesday = planner.lessonsOn(LocalDate.of(2026, 12, 1))
        assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(8, 50)), tuesday.map { it.start })
        assertEquals(listOf("Русский", "История"), tuesday.map { it.subject })
    }

    @Test
    fun dateSpecificBellSelectionOverridesOnlyThatDate() {
        val standard = BellSchedule(
            "standard",
            "Обычное",
            listOf(LessonBell(LocalTime.of(8, 0), LocalTime.of(8, 40))),
        )
        val short = BellSchedule(
            "short",
            "Сокращённое",
            listOf(LessonBell(LocalTime.of(9, 0), LocalTime.of(9, 30))),
        )
        val today = LocalDate.of(2026, 12, 1)
        val plan = LocalSchedulePlan(
            schedules = listOf(standard, short),
            defaultScheduleId = standard.id,
            weekdayScheduleIds = mapOf(DayOfWeek.TUESDAY to standard.id),
            dateScheduleIds = mapOf(today to short.id),
            subjectsByDay = mapOf(DayOfWeek.TUESDAY to listOf("Физика")),
        )

        assertEquals(LocalTime.of(9, 0), plan.lessonsFor(today).single().start)
        assertEquals(LocalTime.of(8, 0), plan.lessonsFor(today.plusWeeks(1)).single().start)
    }

    @Test
    fun missingSubjectKeepsNumberAndBellTime() {
        val profile = BellSchedule(
            "standard",
            "Обычное",
            listOf(
                LessonBell(LocalTime.of(8, 0), LocalTime.of(8, 40)),
                LessonBell(LocalTime.of(8, 50), LocalTime.of(9, 30)),
            ),
        )
        val plan = LocalSchedulePlan(
            schedules = listOf(profile),
            defaultScheduleId = profile.id,
            weekdayScheduleIds = mapOf(DayOfWeek.TUESDAY to profile.id),
            dateScheduleIds = emptyMap(),
            subjectsByDay = mapOf(DayOfWeek.TUESDAY to listOf("Математика")),
        )

        val missing = plan.lessonsFor(LocalDate.of(2026, 12, 1)).last()
        assertEquals("Урок 2", missing.displayName)
        assertEquals(LocalTime.of(8, 50), missing.start)
    }

    @Test
    fun bellScheduleRejectsOverlappingIntervalsBeforeConflictConfirmation() {
        val profile = BellSchedule(
            "overlap",
            "Ошибочное",
            listOf(
                LessonBell(LocalTime.of(8, 0), LocalTime.of(8, 45)),
                LessonBell(LocalTime.of(8, 40), LocalTime.of(9, 20)),
            ),
        )

        assertEquals(
            "Урок 2 пересекается с предыдущим интервалом.",
            profile.validationError(),
        )
        val conflicts = ScheduleConflictValidator.findConflicts(
            mapOf(
                DayOfWeek.TUESDAY to listOf(
                    Lesson("Физика", LocalTime.of(8, 0), LocalTime.of(8, 45)),
                    Lesson("Химия", LocalTime.of(8, 40), LocalTime.of(9, 20)),
                ),
            ),
            emptyList(),
            emptyList(),
        )
        assertTrue(conflicts.isNotEmpty())
    }

    @Test
    fun parserNumbersLessonsAfterLineupAndZeroLesson() {
        val parsed = ScheduleParser.parse(
            """
                Понедельник
                08:00-08:10 — Линейка
                08:15-08:45 — 0. Разговоры о важном
                09:00-09:40 — Математика
                09:50-10:30 — Русский
            """.trimIndent(),
        )

        assertEquals(
            listOf(null, null, 1, 2),
            parsed.week.getValue(DayOfWeek.MONDAY).map { it.lessonNumber },
        )
    }

    @Test
    fun dragReorderingMovesSubjectsWithoutChangingTheirBellSlots() {
        val reordered = reorderSubjects(listOf("Алгебра", "Русский", "История", "Физика", "География"), 0, 4)

        assertEquals(listOf("Русский", "История", "Физика", "География", "Алгебра"), reordered)
    }

    @Test
    fun classCatalogContainsExactlyTheRequestedClasses() {
        assertEquals(
            listOf("5А", "5Б", "6А", "6Б", "7А", "7Б", "8А", "8Б", "8В", "9А", "9Б", "10", "11"),
            SchoolClasses.initial.map { it.name },
        )
    }

    @Test
    fun weeklyPlanTextRoundTripPreservesRoomStatusAndLessonNumber() {
        val source = LocalSchedulePlan.fromWeek(
            mapOf(
                DayOfWeek.MONDAY to listOf(
                    Lesson(
                        subject = "Математика",
                        start = LocalTime.of(8, 0),
                        end = LocalTime.of(8, 40),
                        lessonNumber = 3,
                        id = "lesson-3",
                        room = "205А",
                        status = LessonStatus.REPLACED,
                    ),
                ),
            ),
            classId = "grade-8a",
        )

        val parsed = ScheduleParser.parse(source.toLegacyText())
        val restored = parsed.week.getValue(DayOfWeek.MONDAY).single()

        assertTrue(parsed.errors.toString(), parsed.errors.isEmpty())
        assertEquals("205А", restored.room)
        assertEquals(LessonStatus.REPLACED, restored.status)
        assertEquals(3, restored.lessonNumber)
    }

    @Test
    fun copyingWeeklyPlanCreatesIndependentLessonIdsAndPayloads() {
        val source = LocalSchedulePlan.fromWeek(
            mapOf(
                DayOfWeek.MONDAY to listOf(
                    Lesson("Математика", LocalTime.of(8, 0), LocalTime.of(8, 40), room = "205"),
                ),
            ),
            classId = "grade-8a",
        )

        val copy = source.independentCopyForClass("grade-8b")

        assertEquals("grade-8b", copy.classId)
        assertEquals(source.schedules, copy.schedules)
        assertEquals(source.subjectsByDay, copy.subjectsByDay)
        assertTrue(
            source.lessonDetailsByDay.getValue(DayOfWeek.MONDAY).single().id !=
                copy.lessonDetailsByDay.getValue(DayOfWeek.MONDAY).single().id,
        )
        assertEquals(
            source.lessonDetailsByDay.getValue(DayOfWeek.MONDAY).single().room,
            copy.lessonDetailsByDay.getValue(DayOfWeek.MONDAY).single().room,
        )
    }

    @Test
    fun roomConflictValidatorFindsCrossClassOverlappingRoomUse() {
        val classes = SchoolClasses.initial.take(2)
        val schedules = classes.map { schoolClass ->
            ClassScheduleData(
                schoolClass = schoolClass,
                plan = LocalSchedulePlan.fromWeek(
                    mapOf(
                        DayOfWeek.MONDAY to listOf(
                            Lesson(
                                subject = "Математика",
                                start = LocalTime.of(8, 0),
                                end = LocalTime.of(8, 40),
                                lessonNumber = 1,
                                room = "205А",
                            ),
                        ),
                    ),
                    classId = schoolClass.id,
                ),
                events = emptyList(),
                dailySchedules = emptyList(),
            )
        }

        val conflicts = ClassScheduleConflictValidator.findRoomConflicts(schedules)

        assertEquals(1, conflicts.size)
        assertEquals("205А", conflicts.single().room)
        assertEquals("5А", conflicts.single().firstClass)
        assertEquals("5Б", conflicts.single().secondClass)
        assertEquals(LocalTime.of(8, 0), conflicts.single().start)
        assertEquals(LocalTime.of(8, 40), conflicts.single().end)
    }

    @Test
    fun lessonOrderValidatorReportsNonAscendingExplicitNumbers() {
        val issues = ScheduleConflictValidator.findLessonOrderIssues(
            mapOf(
                DayOfWeek.MONDAY to listOf(
                    Lesson("Алгебра", LocalTime.of(8, 0), LocalTime.of(8, 40), lessonNumber = 2),
                    Lesson("Физика", LocalTime.of(8, 50), LocalTime.of(9, 30), lessonNumber = 1),
                ),
            ),
        )

        assertEquals(1, issues.size)
        assertTrue(issues.single().contains("№2 идёт по времени перед №1"))
    }
}
