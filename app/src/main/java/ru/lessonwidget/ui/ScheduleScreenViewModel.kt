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
import ru.lessonwidget.Planner
import ru.lessonwidget.SchoolCalendar
import ru.lessonwidget.SchoolClass
import ru.lessonwidget.Store
import java.time.LocalDate
import java.time.LocalDateTime

data class ScheduleScreenUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val schoolClass: SchoolClass? = null,
    val planner: Planner? = null,
    val dailySchedules: List<DailySchedule> = emptyList(),
    val selectedDate: LocalDate = LocalDate.now(),
    val now: LocalDateTime = LocalDateTime.now(),
    val lessons: List<Lesson> = emptyList(),
    val emptyReasonTitle: String = "На этот день занятий нет.",
    val emptyReasonDescription: String = "Выбери другой день или измени расписание.",
)

class ScheduleScreenViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(ScheduleScreenUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                _uiState.update { it.withDate(it.selectedDate) }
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
                    ScheduleData(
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
                    ).withDate(it.selectedDate)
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

    fun selectDate(date: LocalDate) {
        _uiState.update { it.withDate(date) }
    }

    fun showPreviousWeek() = selectDate(_uiState.value.selectedDate.minusWeeks(1))

    fun showNextWeek() = selectDate(_uiState.value.selectedDate.plusWeeks(1))

    fun showToday() = selectDate(LocalDate.now())

    private fun ScheduleScreenUiState.withDate(date: LocalDate): ScheduleScreenUiState {
        val now = LocalDateTime.now()
        val breakName = SchoolCalendar.breakOn(date)?.name
        val emptyReason = when {
            breakName != null -> breakName to "Выбери другой день или измени расписание."
            date.dayOfWeek.value >= 6 -> "Выходной" to "Выбери другой день или измени расписание."
            else -> "На этот день занятий нет." to "Выбери другой день или измени расписание."
        }
        return copy(
            selectedDate = date,
            now = now,
            lessons = planner?.lessonsOn(date).orEmpty(),
            emptyReasonTitle = emptyReason.first,
            emptyReasonDescription = emptyReason.second,
        )
    }

    private data class ScheduleData(
        val schoolClass: SchoolClass,
        val planner: Planner,
        val dailySchedules: List<DailySchedule>,
    )
}
