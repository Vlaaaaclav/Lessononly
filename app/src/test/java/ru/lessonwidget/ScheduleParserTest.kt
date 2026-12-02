package ru.lessonwidget

import org.junit.Assert.assertEquals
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
    fun defaultTextParsesWithoutErrors() {
        val r = ScheduleParser.parse(Schedule.DEFAULT_TEXT)
        assertTrue(r.errors.toString(), r.errors.isEmpty())
        assertEquals(34, r.lessonCount)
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
