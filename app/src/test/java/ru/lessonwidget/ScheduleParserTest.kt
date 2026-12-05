package ru.lessonwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

class ScheduleParserTest {

    // Расписание в том виде, в каком его присылают: заголовок, названия дней, тире разных видов.
    private val original = """
        Расписание
        Понедельник
        8:00-8:40 — Разговоры о ватном
        9:00-9:40 — Английский
        11:00-11:40 — обзр
        13:35-14:15 — Физическая культура
        Вторник
        8:00-8:40 — Биология
        Четверг
        8:45-9:25 — Алгебра
        13:30-14:10 — Вероятность и статистика${" "}
    """.trimIndent()

    @Test
    fun parsesOriginalFormat() {
        val r = ScheduleParser.parse(original)
        assertTrue(r.errors.toString(), r.errors.isEmpty())
        assertEquals(4, r.week[DayOfWeek.MONDAY]?.size)
        assertEquals(1, r.week[DayOfWeek.TUESDAY]?.size)
        assertEquals(2, r.week[DayOfWeek.THURSDAY]?.size)
        val first = r.week[DayOfWeek.MONDAY]!!.first()
        assertEquals("Разговоры о ватном", first.subject)
        assertEquals(LocalTime.of(8, 0), first.start)
        assertEquals(LocalTime.of(8, 40), first.end)
        assertEquals("Вероятность и статистика", r.week[DayOfWeek.THURSDAY]!!.last().subject)
    }

    @Test
    fun parsesRoomStatusAndExplicitLessonNumber() {
        val result = ScheduleParser.parse(
            "Понедельник\n8:00-8:40 — Математика [№2] [Заменён] — Кабинет 205А",
        )

        assertTrue(result.errors.toString(), result.errors.isEmpty())
        val lesson = result.week.getValue(DayOfWeek.MONDAY).single()
        assertEquals("Математика", lesson.subject)
        assertEquals(2, lesson.lessonNumber)
        assertEquals("205А", lesson.room)
        assertEquals(LessonStatus.REPLACED, lesson.status)
    }

    @Test
    fun parsesCancelledLessonWithoutInventingSubject() {
        val result = ScheduleParser.parse(
            "Понедельник\n8:00-8:40 — [№3] [Отменён]",
        )

        assertTrue(result.errors.toString(), result.errors.isEmpty())
        val lesson = result.week.getValue(DayOfWeek.MONDAY).single()
        assertEquals("", lesson.subject)
        assertEquals(3, lesson.lessonNumber)
        assertEquals(LessonStatus.CANCELLED, lesson.status)
    }

    @Test
    fun parsesRoomForOneOffChanges() {
        val result = DailyScheduleParser.parse(
            "Среда 02.12.26\n1. Физика — Кабинет 18/19",
            Schedule.DEFAULT_TEXT,
        )

        assertTrue(result.errors.toString(), result.errors.isEmpty())
        assertEquals("Физика", result.schedule?.slots?.single()?.subject)
        assertEquals("18/19", result.schedule?.slots?.single()?.room)
    }

    @Test
    fun oneOffChangesResolveExplicitLessonNumbers() {
        val week = mapOf(
            DayOfWeek.WEDNESDAY to listOf(
                Lesson("Физика", LocalTime.of(9, 0), LocalTime.of(9, 40), lessonNumber = 3),
                Lesson("Математика", LocalTime.of(10, 0), LocalTime.of(10, 40), lessonNumber = 5),
            ),
        )

        val result = DailyScheduleParser.parse(
            "Среда 02.12.26\n5. Алгебра",
            week,
        )

        assertTrue(result.errors.toString(), result.errors.isEmpty())
        assertEquals(LocalTime.of(10, 0), result.schedule?.slots?.single()?.start)
    }

    @Test
    fun defaultTextParsesWithoutErrors() {
        val r = ScheduleParser.parse(Schedule.DEFAULT_TEXT)
        assertTrue(r.errors.toString(), r.errors.isEmpty())
        assertEquals(37, r.lessonCount)
    }

    @Test
    fun defaultScheduleUsesSeparateZeroLessonsAndMondayLineup() {
        val week = ScheduleParser.parse(Schedule.DEFAULT_TEXT).week
        val monday = week.getValue(DayOfWeek.MONDAY)
        val thursday = week.getValue(DayOfWeek.THURSDAY)
        val tuesday = week.getValue(DayOfWeek.TUESDAY)

        assertEquals(
            listOf(
                "Линейка" to (LocalTime.of(8, 0) to LocalTime.of(8, 10)),
                "0. Разговоры о важном" to (LocalTime.of(8, 15) to LocalTime.of(8, 45)),
                "Иностранный язык" to (LocalTime.of(9, 0) to LocalTime.of(9, 40)),
            ),
            monday.take(3).map { it.subject to (it.start to it.end) },
        )
        assertEquals(
            listOf(
                "0. Россия - мои горизонты" to (LocalTime.of(8, 0) to LocalTime.of(8, 30)),
                "Алгебра" to (LocalTime.of(8, 45) to LocalTime.of(9, 25)),
            ),
            thursday.take(2).map { it.subject to (it.start to it.end) },
        )
        assertEquals(6, monday.count { it.isNumberedLesson })
        assertEquals(6, thursday.count { it.isNumberedLesson })
        assertEquals(
            "0. Россия - мои горизонты",
            tuesday.first().subject,
        )
        assertEquals(LocalTime.of(8, 0), tuesday.first().start)
        assertFalse(tuesday.first().isNumberedLesson)
    }

    @Test
    fun oneOffNumberedChangesSkipZeroLessonsAndLineup() {
        val schedule = ScheduleParser.parse(Schedule.DEFAULT_TEXT).week
        val monday = DailyScheduleParser.parse(
            "Понедельник 07.12.26\n1. Заменённый предмет",
            schedule,
        ).schedule
        val thursday = DailyScheduleParser.parse(
            "Четверг 03.12.26\n1. Заменённый предмет",
            schedule,
        ).schedule

        assertEquals(LocalTime.of(9, 0), monday?.slots?.single()?.start)
        assertEquals(LocalTime.of(8, 45), thursday?.slots?.single()?.start)
    }

    @Test
    fun synchronizesSavedTimetableTimesAndPreservesSubjects() {
        val oldSchedule = """
            Расписание
            Понедельник
            8:00-8:40 — Разговоры о важном
            9:00-9:40 — Английский
            Вторник
            8:00-8:40 — Биология
            Четверг
            8:45-9:25 — Алгебра
            9:45-10:25 — Английский
        """.trimIndent()

        val synchronized = Schedule.synchronizeBellTimes(oldSchedule)
        val parsed = ScheduleParser.parse(synchronized)
        val monday = parsed.week.getValue(DayOfWeek.MONDAY)
        val tuesday = parsed.week.getValue(DayOfWeek.TUESDAY)
        val thursday = parsed.week.getValue(DayOfWeek.THURSDAY)

        assertTrue(parsed.errors.toString(), parsed.errors.isEmpty())
        assertEquals(
            listOf(
                "Линейка" to LocalTime.of(8, 0),
                "0. Разговоры о важном" to LocalTime.of(8, 15),
                "Иностранный язык" to LocalTime.of(9, 0),
            ),
            monday.map { it.subject to it.start },
        )
        assertEquals(
            listOf(
                "0. Россия - мои горизонты" to LocalTime.of(8, 0),
                "Биология" to LocalTime.of(8, 45),
            ),
            tuesday.take(2).map { it.subject to it.start },
        )
        assertEquals(
            listOf(
                "0. Россия - мои горизонты" to LocalTime.of(8, 0),
                "Алгебра" to LocalTime.of(8, 45),
                "Иностранный язык" to LocalTime.of(9, 45),
            ),
            thursday.map { it.subject to it.start },
        )
        assertEquals(synchronized, Schedule.synchronizeBellTimes(synchronized))
    }

    @Test
    fun dropsExcessLessonsAndRemovesDuplicateZeroLessons() {
        val oldSchedule = """
            Расписание
            Понедельник
            8:00-8:10 — Линейка
            8:15-8:45 — Разговоры о важном
            9:00-9:40 — Английский язык
            10:00-10:40 — Алгебра
            11:00-11:40 — ОБЗР
            11:55-12:35 — Русский язык
            12:45-13:25 — География
            13:35-14:15 — Физкультура
            14:25-15:05 — История
            Четверг
            8:00-8:30 — Россия - мои горизонты
            8:45-9:25 — Россия - мои горизонты
            9:45-10:25 — Алгебра
            10:45-11:25 — Английский
            11:40-12:20 — Литература
            12:35-13:15 — История
            13:25-14:05 — Химия
            13:25-14:05 — Физкультура
        """.trimIndent()

        val synchronized = Schedule.synchronizeBellTimes(oldSchedule)
        val parsed = ScheduleParser.parse(synchronized)
        val monday = parsed.week.getValue(DayOfWeek.MONDAY)
        val thursday = parsed.week.getValue(DayOfWeek.THURSDAY)

        assertTrue(parsed.errors.toString(), parsed.errors.isEmpty())
        assertEquals(
            "Физкультура" to (LocalTime.of(13, 35) to LocalTime.of(14, 15)),
            monday.last().let { it.subject to (it.start to it.end) },
        )
        assertTrue(monday.none { it.subject == "История" })
        assertTrue(monday.zipWithNext().none { (first, second) -> first.end > second.start })
        assertEquals(
            listOf(
                "0. Россия - мои горизонты" to (LocalTime.of(8, 0) to LocalTime.of(8, 30)),
                "Алгебра" to (LocalTime.of(8, 45) to LocalTime.of(9, 25)),
                "Иностранный язык" to (LocalTime.of(9, 45) to LocalTime.of(10, 25)),
                "Литература" to (LocalTime.of(10, 45) to LocalTime.of(11, 25)),
                "История" to (LocalTime.of(11, 40) to LocalTime.of(12, 20)),
                "Химия" to (LocalTime.of(12, 35) to LocalTime.of(13, 15)),
                "Физкультура" to (LocalTime.of(13, 25) to LocalTime.of(14, 5)),
            ),
            thursday.map { it.subject to (it.start to it.end) },
        )
        assertTrue(
            thursday.zipWithNext().none { (first, second) -> first.end > second.start },
        )
        assertEquals(synchronized, Schedule.synchronizeBellTimes(synchronized))
    }

    @Test
    fun acceptsDifferentDashesAndShortDayNames() {
        val r = ScheduleParser.parse("пн:\n8.00 – 8.40 Математика\n9:00-9:40 - Физика\n9:50-10:30: Химия")
        assertTrue(r.errors.toString(), r.errors.isEmpty())
        assertEquals(listOf("Математика", "Физика", "Химия"), r.week[DayOfWeek.MONDAY]!!.map { it.subject })
    }

    @Test
    fun sortsLessonsByStartTime() {
        val r = ScheduleParser.parse("Вторник\n9:00-9:40 — Б\n8:00-8:40 — А")
        assertEquals(listOf("А", "Б"), r.week[DayOfWeek.TUESDAY]!!.map { it.subject })
    }

    @Test
    fun reportsUnrecognizedLineWithNumber() {
        val r = ScheduleParser.parse("Понедельник\n8:00-8:40 — Алгебра\nкакая-то строка")
        assertEquals(1, r.errors.size)
        assertTrue(r.errors[0].startsWith("Строка 3"))
    }

    @Test
    fun reportsLessonBeforeDayHeader() {
        val r = ScheduleParser.parse("8:00-8:40 — Алгебра\nПонедельник\n9:00-9:40 — Физика")
        assertEquals(1, r.errors.size)
        assertEquals(1, r.lessonCount)
    }

    @Test
    fun rejectsInvalidTimes() {
        val r = ScheduleParser.parse("Понедельник\n25:00-26:00 — Алгебра\n9:70-10:00 — Физика\n10:00-9:00 — Химия")
        assertEquals(3, r.errors.size)
        assertEquals(0, r.lessonCount)
    }

    @Test
    fun emptyOrGarbageTextGivesNoLessons() {
        assertEquals(0, ScheduleParser.parse("").lessonCount)
        assertEquals(0, ScheduleParser.parse("просто текст без дней").lessonCount)
    }

    @Test
    fun stripsBomAndWindowsLineEndings() {
        val r = ScheduleParser.parse("﻿Понедельник\r\n8:00-8:40 — Алгебра\r\n")
        assertTrue(r.errors.isEmpty())
        assertEquals("Алгебра", r.week[DayOfWeek.MONDAY]!!.single().subject)
    }

    @Test
    fun parsesOneDayMessageAndUsesWeekdayLessonTimes() {
        val result = DailyScheduleParser.parse(
            """
                Среда 02.12.26
                1. Нет
                2. Нет
                3. Физика
                4. Русский язык
                5. Физкультура
                6. Математика
                7. Иностранный язык
            """.trimIndent(),
            Schedule.DEFAULT_TEXT,
        )

        assertTrue(result.errors.toString(), result.errors.isEmpty())
        val schedule = result.schedule!!
        assertEquals(7, schedule.slots.size)
        assertEquals(null, schedule.slots[0].subject)
        assertEquals(LocalTime.of(8, 0), schedule.slots[0].start)
        assertEquals("Физика", schedule.slots[2].subject)
        assertEquals(LocalTime.of(9, 55), schedule.slots[2].start)
        assertEquals("Иностранный язык", schedule.slots.last().subject)
    }

    @Test
    fun oneDayParserRejectsWrongWeekdayAndDuplicateLessonNumbers() {
        val wrongDay = DailyScheduleParser.parse("Вторник 02.12.26\n1. Физика", Schedule.DEFAULT_TEXT)
        assertTrue(wrongDay.errors.isNotEmpty())

        val duplicate = DailyScheduleParser.parse(
            "Среда 02.12.26\n1. Математика\n1. Физика",
            Schedule.DEFAULT_TEXT,
        )
        assertTrue(duplicate.errors.any { it.contains("повторяется") })
    }
}
