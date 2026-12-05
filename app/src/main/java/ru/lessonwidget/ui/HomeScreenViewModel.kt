package ru.lessonwidget.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lessonwidget.DailySchedule
import ru.lessonwidget.Lesson
import ru.lessonwidget.LessonStatus
import ru.lessonwidget.Planner
import ru.lessonwidget.ScheduleState
import ru.lessonwidget.SchoolCalendar
import ru.lessonwidget.SchoolClass
import ru.lessonwidget.Store
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

data class HomeScreenUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val schoolClass: SchoolClass? = null,
    val planner: Planner? = null,
    val dailySchedules: List<DailySchedule> = emptyList(),
    val scheduleState: ScheduleState? = null,
    val now: LocalDateTime = LocalDateTime.now(),
    val primaryDate: LocalDate? = null,
    val upcomingLessons: List<Pair<LocalDate, Lesson>> = emptyList(),
    val lessonsRemaining: Int = 0,
    val hasOneOffScheduleToday: Boolean = false,
)

class HomeScreenViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(HomeScreenUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                updateTime()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = it.planner == null, error = null) }
            try {
                val data = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val classId = Store.selectedClassId(context)
                    val schoolClass = Store.schoolClasses(context).first { it.id == classId }
                    HomeData(
                        schoolClass = schoolClass,
                        planner = Store.planner(context, classId),
                        dailySchedules = Store.dailySchedules(context, classId),
                    )
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = null,
                        schoolClass = data.schoolClass,
                        planner = data.planner,
                        dailySchedules = data.dailySchedules,
                    ).withTime(LocalDateTime.now())
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = error.message ?: "Не удалось загрузить расписание.")
                }
            }
        }
    }

    private fun updateTime() {
        val now = LocalDateTime.now()
        _uiState.update { it.withTime(now) }
    }

    private fun HomeScreenUiState.withTime(now: LocalDateTime): HomeScreenUiState {
        val currentPlanner = planner ?: return copy(now = now)
        val state = currentPlanner.compute(now)
        val today = now.toLocalDate()
        val lessonsRemaining = currentPlanner.lessonsOn(today).count {
            !it.isEvent && it.status != LessonStatus.CANCELLED && it.start.isAfter(now.toLocalTime())
        }
        val primaryDate = state.primary?.let { primary ->
            (0L..14L).asSequence()
                .map(today::plusDays)
                .firstOrNull { currentPlanner.lessonsOn(it).contains(primary) }
        }
        return copy(
            now = now,
            scheduleState = state,
            primaryDate = primaryDate,
            upcomingLessons = findUpcomingLessons(currentPlanner, state, today),
            lessonsRemaining = lessonsRemaining,
            hasOneOffScheduleToday = dailySchedules.any { it.date == today } && SchoolCalendar.isSchoolDay(today),
        )
    }

    private fun findUpcomingLessons(
        planner: Planner,
        state: ScheduleState,
        today: LocalDate,
    ): List<Pair<LocalDate, Lesson>> {
        val primary = state.primary ?: return lessonsOnNextScheduledDay(planner, today.plusDays(1))

        if (state.primaryIsNoLesson) {
            val phaseEnd = state.phaseEnd?.toLocalTime()
            val laterToday = phaseEnd?.let { end ->
                planner.lessonsOn(today).filter {
                    it.status != LessonStatus.CANCELLED && !it.start.isBefore(end)
                }
            }.orEmpty()
            return if (laterToday.isNotEmpty()) laterToday.map { today to it }
            else lessonsOnNextScheduledDay(planner, today.plusDays(1))
        }

        val primaryDate = (0L..14L).asSequence()
            .map(today::plusDays)
            .firstOrNull { planner.lessonsOn(it).contains(primary) }
            ?: return lessonsOnNextScheduledDay(planner, today.plusDays(1))

        val remainingToday = planner.lessonsOn(primaryDate)
            .dropWhile { it != primary }
            .drop(if (state.isBreak || !state.primaryIsCurrent) 0 else 1)
            .filter { it.status != LessonStatus.CANCELLED }
            .map { primaryDate to it }
        return if (remainingToday.isNotEmpty()) remainingToday
        else lessonsOnNextScheduledDay(planner, primaryDate.plusDays(1))
    }

    private fun lessonsOnNextScheduledDay(
        planner: Planner,
        startDate: LocalDate,
    ): List<Pair<LocalDate, Lesson>> {
        for (offset in 0L..14L) {
            val date = startDate.plusDays(offset)
            val lessons = planner.lessonsOn(date).filter { it.status != LessonStatus.CANCELLED }
            if (lessons.isNotEmpty()) return lessons.map { date to it }
        }
        return emptyList()
    }

    private data class HomeData(
        val schoolClass: SchoolClass,
        val planner: Planner,
        val dailySchedules: List<DailySchedule>,
    )
}
