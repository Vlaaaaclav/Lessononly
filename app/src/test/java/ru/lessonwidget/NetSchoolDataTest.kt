package ru.lessonwidget

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class NetSchoolDataTest {
    @Test
    fun scheduleSyncGroupsAndSortsImportedLessonsWithoutDuplicates() {
        val profileId = 42
        val start = LocalDate.of(2026, 12, 7)
        val end = LocalDate.of(2026, 12, 13)
        val lessons = listOf(
            NetSchoolLesson(
                classMeetingId = 102,
                date = "2026-12-08T00:00:00",
                number = 2,
                startTime = "10:50",
                endTime = "11:35",
                room = "",
                subjectName = "Алгебра",
                assignments = emptyList(),
            ),
            NetSchoolLesson(
                classMeetingId = 101,
                date = "2026-12-08T00:00:00",
                number = 1,
                startTime = "10:00",
                endTime = "10:45",
                room = "",
                subjectName = "Биология",
                assignments = emptyList(),
            ),
        )

        val first = NetSchoolScheduleSync.merge(
            emptyList(),
            lessons,
            profileId,
            start,
            end,
            1_000L,
        )
        val second = NetSchoolScheduleSync.merge(
            first.events,
            lessons,
            profileId,
            start,
            end,
            2_000L,
        )

        assertEquals(2, second.importedCount + second.updatedCount)
        assertEquals(0, second.importedCount)
        assertEquals(2, second.updatedCount)
        assertEquals(2, second.events.size)
        assertEquals(
            listOf("Биология", "Алгебра"),
            second.events.sortedBy { it.start }.map { it.title },
        )
    }

    @Test
    fun scheduleSyncProtectsUserModifiedAndPreservesManualEvents() {
        val profileId = 7
        val date = LocalDate.of(2026, 12, 7)
        val imported = CustomEvent(
            id = "netschool-7-101",
            title = "Биология",
            start = LocalTime.of(10, 0),
            end = LocalTime.of(10, 45),
            date = date,
            weekday = null,
            source = EventSource.NETSCHOOL,
            externalId = "101",
            profileId = profileId,
            userModified = true,
        )
        val manual = CustomEvent(
            id = "manual",
            title = "Кружок",
            start = LocalTime.of(15, 0),
            end = LocalTime.of(16, 0),
            date = date,
            weekday = null,
        )
        val external = NetSchoolLesson(
            classMeetingId = 101,
            date = "2026-12-07",
            number = 1,
            startTime = "11:00",
            endTime = "11:45",
            room = "",
            subjectName = "Изменённая биология",
            assignments = emptyList(),
        )

        val result = NetSchoolScheduleSync.merge(
            listOf(manual, imported),
            listOf(external),
            profileId,
            date,
            date,
            3_000L,
        )

        assertTrue(result.events.any { it.id == "manual" })
        val merged = result.events.first { it.id == "netschool-7-101" }
        assertTrue(merged.userModified)
        assertEquals(LocalTime.of(10, 0), merged.start)
        assertEquals("Биология", merged.title)
    }
    @Test
    fun combinesGradesTermsLessonsAndHomework() {
        val years = NetSchoolPayloadParser.parseSchoolYears(
            JSONArray(
                """[{"isAddSchool":false,"schoolyear":{"id":21,"name":"2025-2026","startDate":"2025-09-01T00:00:00","endDate":"2026-05-31T00:00:00"}}]""",
            ),
        )
        val terms = NetSchoolPayloadParser.parseTerms(
            JSONArray(
                """[{"id":3,"name":"Первая четверть","current":true,"startDate":"2025-09-01","endDate":"2025-10-31"},{"id":4,"name":"Вторая четверть","current":false}]""",
            ),
        )
        val subjects = NetSchoolPayloadParser.parseSubjects(
            JSONArray("""[{"id":7,"name":"  Математика  "}]"""),
        )
        val lessons = NetSchoolPayloadParser.parseLessons(
            JSONArray(
                """[{"classmeetingId":101,"day":"2025-11-10T00:00:00","order":2,"startTime":"2025-11-10T09:00:00","endTime":"2025-11-10T09:40:00","roomName":"12","subjectId":7,"subjectName":"  ","lessonTheme":"Линейные уравнения","attendance":"Присутствовал","teachers":[{"id":2,"name":" Иванов   И. И. "}]}]""",
            ),
            subjects,
        )
        val dashboard = NetSchoolPayloadParser.createDashboard(
            years = years,
            selectedYear = years.single(),
            terms = terms,
            subjectNames = subjects,
            gradeTotals = JSONArray(
                """[{"subjectId":7,"termTotals":[{"term":{"id":3,"name":"Первая четверть"},"mark":"5","avgMark":4.5}]}]""",
            ),
            lessons = lessons,
            assignments = JSONArray(
                """[{"classmeetingId":101,"assignmentId":8,"assignmentName":"Задача","assignmentTypeId":3,"assignmentTypeName":"Домашнее задание","dueDate":"2025-11-11T00:00:00","description":"Страница 10","result":null,"termId":3}]""",
            ),
        )

        assertEquals(21, dashboard.selectedYearId)
        assertEquals(3, dashboard.selectedTermId)
        assertEquals("2025-2026 учебный год", years.single().name)
        assertEquals("2025-09-01", terms.first().startDate)
        assertEquals("Математика", dashboard.subjectGrades.single().subjectName)
        assertEquals(4.5, dashboard.subjectGrades.single().termMarks.single().averageMark!!, 0.0)
        assertEquals("09:00", dashboard.lessons.single().startTime)
        assertEquals(101, dashboard.lessons.single().classMeetingId)
        assertEquals("Математика", dashboard.lessons.single().subjectName)
        assertEquals(listOf("Иванов И. И."), dashboard.lessons.single().teacherNames)
        assertEquals("Линейные уравнения", dashboard.lessons.single().lessonTheme)
        assertEquals("Присутствовал", dashboard.lessons.single().attendance)
        assertEquals(3, dashboard.lessons.single().assignments.single().typeId)
        assertEquals(3, dashboard.lessons.single().assignments.single().periodId)
        assertEquals("Задача", dashboard.lessons.single().assignments.single().title)
        assertEquals(
            dashboard,
            NetSchoolPayloadParser.fromCache(NetSchoolPayloadParser.toCache(dashboard)),
        )
    }

    @Test
    fun encryptedCacheShapeRoundTripsDashboardData() {
        val dashboard = NetSchoolPayloadParser.createDashboard(
            years = emptyList(),
            selectedYear = null,
            terms = emptyList(),
            subjectNames = emptyMap(),
            gradeTotals = JSONArray(),
            lessons = emptyList(),
            assignments = JSONArray(),
        )

        val restored = NetSchoolPayloadParser.fromCache(NetSchoolPayloadParser.toCache(dashboard))

        assertTrue(restored.schoolYears.isEmpty())
        assertTrue(restored.subjectGrades.isEmpty())
        assertTrue(restored.lessons.isEmpty())
        assertNull(restored.selectedYearId)
    }

    @Test
    fun omitsUnnamedSubjectsWithoutGradesButKeepsGradedSubjects() {
        val subjectNames = NetSchoolPayloadParser.parseSubjects(
            JSONArray("""[{"id":101,"name":""},{"id":102,"name":""},{"id":103,"name":"История"}]"""),
        )
        val dashboard = NetSchoolPayloadParser.createDashboard(
            years = emptyList(),
            selectedYear = null,
            terms = listOf(NetSchoolTerm(1, "Первая четверть", current = true)),
            subjectNames = subjectNames,
            gradeTotals = JSONArray(
                """[{"subjectId":101,"termTotals":[]},{"subjectId":102,"termTotals":[{"term":{"id":1,"name":"Первая четверть"},"mark":"5","avgMark":5}]},{"subjectId":103,"termTotals":[]} ]""",
            ),
            lessons = emptyList(),
            assignments = JSONArray(),
        )

        assertEquals(listOf(102, 103), dashboard.subjectGrades.map { it.subjectId })
        assertEquals("Предмет 102", dashboard.subjectGrades[0].subjectName)
        assertEquals("История", dashboard.subjectGrades[1].subjectName)

        val legacyCache = dashboard.copy(
            subjectGrades = dashboard.subjectGrades +
                NetSchoolSubjectGrade(104, "Предмет 104", emptyList()),
        )
        val restored = NetSchoolPayloadParser.fromCache(
            NetSchoolPayloadParser.toCache(legacyCache),
        )
        assertEquals(listOf(102, 103), restored.subjectGrades.map { it.subjectId })
    }

    @Test
    fun diaryLogicUsesNetSchoolPeriodDatesAndAssignmentTypes() {
        val term = NetSchoolTerm(
            id = 4,
            name = "Вторая четверть",
            current = true,
            startDate = "2025-11-01",
            endDate = "2025-12-30",
        )
        val inPeriod = NetSchoolGradeEntry(
            lesson = NetSchoolLesson(
                classMeetingId = 50,
                date = "2025-11-10T00:00:00",
                number = 1,
                startTime = "08:00",
                endTime = "08:40",
                room = "",
                subjectName = "История",
                assignments = emptyList(),
                subjectId = 9,
            ),
            assignment = NetSchoolAssignment(
                id = 80,
                title = "Контрольная работа",
                typeId = 1,
                typeName = "Контрольная",
                dueDate = "",
                description = "",
                result = 5.0,
            ),
        )

        assertTrue(NetSchoolDiaryLogic.assignmentInTerm(inPeriod, term) == true)
        assertNull(NetSchoolDiaryLogic.assignmentInTerm(
            inPeriod.copy(assignment = inPeriod.assignment.copy(periodId = null)),
            term.copy(startDate = null, endDate = null),
        ))
        val homework = NetSchoolHomeworkEntry(
            lesson = inPeriod.lesson,
            assignment = NetSchoolAssignment(
                id = 81,
                title = "Домашняя работа",
                typeId = 0,
                typeName = "Домашнее задание",
                dueDate = "2026-01-11",
                description = "",
                result = null,
            ),
        )
        assertTrue(NetSchoolDiaryLogic.isHomework(homework.assignment))
        assertTrue(NetSchoolDiaryLogic.homeworkInTerm(homework, term) == true)
        assertEquals("assignment:81", NetSchoolDiaryLogic.homeworkKey(homework))
    }
}
