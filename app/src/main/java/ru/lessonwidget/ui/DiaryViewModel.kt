package ru.lessonwidget.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lessonwidget.NetSchoolAuthException
import ru.lessonwidget.NetSchoolAuthRepository
import ru.lessonwidget.NetSchoolDashboardResult
import ru.lessonwidget.NetSchoolDataException
import ru.lessonwidget.NetSchoolDataRepository
import ru.lessonwidget.NetSchoolGradeEntry
import ru.lessonwidget.NetSchoolHomeworkEntry
import ru.lessonwidget.NetSchoolInvalidSessionException
import ru.lessonwidget.NetSchoolNetworkException
import ru.lessonwidget.NetSchoolProfileNotSelectedException
import ru.lessonwidget.ClassScheduleRepository
import ru.lessonwidget.ScheduleImportEngine
import ru.lessonwidget.ScheduleImportSource
import ru.lessonwidget.ScheduleImportStrategy
import ru.lessonwidget.Store

data class DiaryGrade(
    val lesson: ru.lessonwidget.NetSchoolLesson,
    val assignment: ru.lessonwidget.NetSchoolAssignment,
)

data class DiaryHomework(
    val lesson: ru.lessonwidget.NetSchoolLesson,
    val assignment: ru.lessonwidget.NetSchoolAssignment,
)

enum class DiaryTab(val title: String) {
    OVERVIEW("Оценки"),
    RESULTS("Четверти"),
    HOMEWORK("ДЗ"),
    SUBJECTS("Успеваемость"),
}

enum class DiaryHomeworkFilter(val title: String) {
    ALL("Все"),
    TODAY("Сегодня"),
    UPCOMING("Предстоящие"),
    OVERDUE("Просроченные"),
    COMPLETED("Выполненные"),
}

data class DiaryUiState(
    val result: NetSchoolDashboardResult? = null,
    val profileId: Int? = null,
    val isLoading: Boolean = false,
    val needsConnection: Boolean = false,
    val error: String? = null,
    val localStatusError: String? = null,
    val tab: DiaryTab = DiaryTab.OVERVIEW,
    val schoolYearId: Int? = null,
    val termId: Int? = null,
    val gradeSubjectId: Int? = null,
    val gradeType: String? = null,
    val newestGradesFirst: Boolean = true,
    val homeworkFilter: DiaryHomeworkFilter = DiaryHomeworkFilter.ALL,
    val showingAllGrades: Boolean = false,
    val gradeDetailsFromAllGrades: Boolean = false,
    val selectedSubjectId: Int? = null,
    val selectedGrade: DiaryGrade? = null,
    val completedHomeworkKeys: Set<String> = emptySet(),
    val updatingHomeworkKeys: Set<String> = emptySet(),
    val scheduleImportStatus: String? = null,
)

sealed interface DiaryEvent {
    data object Refresh : DiaryEvent
    data class SelectTab(val tab: DiaryTab) : DiaryEvent
    data class SelectSchoolYear(val id: Int) : DiaryEvent
    data class SelectTerm(val id: Int?) : DiaryEvent
    data object ShowAllGrades : DiaryEvent
    data object HideAllGrades : DiaryEvent
    data class SelectGradeSubject(val id: Int?) : DiaryEvent
    data class SelectGradeType(val type: String?) : DiaryEvent
    data object ToggleGradeSort : DiaryEvent
    data class SelectHomeworkFilter(val filter: DiaryHomeworkFilter) : DiaryEvent
    data class SelectSubject(val id: Int?) : DiaryEvent
    data class SelectGrade(val grade: DiaryGrade) : DiaryEvent
    data object Back : DiaryEvent
    data class SetHomeworkCompleted(val key: String, val completed: Boolean) : DiaryEvent
}

class DiaryViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = NetSchoolDataRepository(
        application.applicationContext,
        NetSchoolAuthRepository(application.applicationContext),
    )
    private val mutableState = MutableStateFlow(DiaryUiState())
    val state: StateFlow<DiaryUiState> = mutableState.asStateFlow()

    init {
        refresh()
    }

    fun onEvent(event: DiaryEvent) {
        when (event) {
            DiaryEvent.Refresh -> refresh()
            is DiaryEvent.SelectTab -> mutableState.value = mutableState.value.copy(
                tab = event.tab,
                selectedGrade = null,
                selectedSubjectId = null,
                showingAllGrades = false,
            )
            is DiaryEvent.SelectSchoolYear -> selectSchoolYear(event.id)
            is DiaryEvent.SelectTerm -> mutableState.value =
                mutableState.value.copy(termId = event.id)
            DiaryEvent.ShowAllGrades -> mutableState.value = mutableState.value.copy(
                showingAllGrades = true,
                selectedSubjectId = null,
                tab = DiaryTab.OVERVIEW,
                selectedGrade = null,
            )
            DiaryEvent.HideAllGrades -> mutableState.value =
                mutableState.value.copy(showingAllGrades = false)
            is DiaryEvent.SelectGradeSubject -> mutableState.value =
                mutableState.value.copy(gradeSubjectId = event.id)
            is DiaryEvent.SelectGradeType -> mutableState.value =
                mutableState.value.copy(gradeType = event.type)
            DiaryEvent.ToggleGradeSort -> mutableState.value = mutableState.value.copy(
                newestGradesFirst = !mutableState.value.newestGradesFirst,
            )
            is DiaryEvent.SelectHomeworkFilter -> mutableState.value =
                mutableState.value.copy(homeworkFilter = event.filter)
            is DiaryEvent.SelectSubject -> mutableState.value =
                mutableState.value.copy(selectedSubjectId = event.id)
            is DiaryEvent.SelectGrade -> {
                val current = mutableState.value
                mutableState.value = current.copy(
                    selectedGrade = event.grade,
                    gradeDetailsFromAllGrades = current.showingAllGrades,
                )
            }
            DiaryEvent.Back -> navigateBack()
            is DiaryEvent.SetHomeworkCompleted -> updateHomeworkCompletion(
                event.key,
                event.completed,
            )
        }
    }

    fun importScheduleFromNetSchool(strategy: ScheduleImportStrategy) {
        viewModelScope.launch {
            try {
                val status = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val classId = Store.selectedClassId(context)
                    val data = ClassScheduleRepository.schedule(context, classId)
                    val result = repository.loadDashboard()
                    val candidate = ScheduleImportEngine.candidateFromNetSchool(
                        result.dashboard.lessons,
                        classId,
                        data.plan,
                    )
                    val preview = ScheduleImportEngine.preview(data, candidate, strategy)
                    preview.validationIssue?.let { throw IllegalArgumentException(it) }
                    val applied = ScheduleImportEngine.apply(data, preview, strategy)
                    Store.saveLocalSchedulePlan(context, applied.plan, classId)
                    val issues = (preview.duplicateIssues + preview.conflictIssues + preview.orderIssues)
                        .take(5)
                        .joinToString("\n")
                    if (issues.isNotBlank()) {
                        "Импорт выполнен с замечаниями:\n$issues"
                    } else {
                        "Расписание импортировано из NetSchool."
                    }
                }
                mutableState.update { it.copy(scheduleImportStatus = status) }
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(
                        scheduleImportStatus = error.message ?: "Не удалось импортировать расписание из NetSchool.",
                    )
                }
            }
        }
    }

    fun refresh() {
        if (mutableState.value.isLoading) return
        val requestedYear = mutableState.value.schoolYearId
        mutableState.value = mutableState.value.copy(
            isLoading = true,
            error = null,
            localStatusError = null,
        )
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    repository.loadDashboard(schoolYearId = requestedYear)
                }
                val profileId = result.profileId ?: throw NetSchoolProfileNotSelectedException()
                val completed = try {
                    withContext(Dispatchers.IO) {
                        repository.completedHomeworkKeys(profileId)
                    }.also {
                        mutableState.value = mutableState.value.copy(localStatusError = null)
                    }
                } catch (e: NetSchoolDataException) {
                    mutableState.value = mutableState.value.copy(
                        localStatusError = e.message
                            ?: "Не удалось прочитать локальные отметки заданий.",
                    )
                    mutableState.value.completedHomeworkKeys
                }
                val current = mutableState.value
                val dashboard = result.dashboard
                mutableState.value = current.copy(
                    result = result,
                    profileId = profileId,
                    schoolYearId = dashboard.selectedYearId,
                    termId = current.termId
                        ?.takeIf { id -> dashboard.terms.any { it.id == id } }
                        ?: dashboard.selectedTermId,
                    completedHomeworkKeys = completed,
                    needsConnection = false,
                    error = null,
                )
            } catch (e: NetSchoolAuthException) {
                val needsConnection = e is NetSchoolInvalidSessionException ||
                    e is NetSchoolProfileNotSelectedException
                mutableState.value = mutableState.value.copy(
                    error = e.message ?: "Не удалось загрузить данные NetSchool.",
                    needsConnection = needsConnection,
                    result = if (needsConnection) null else mutableState.value.result,
                )
            } finally {
                mutableState.value = mutableState.value.copy(isLoading = false)
            }
        }
    }

    private fun selectSchoolYear(id: Int) {
        val current = mutableState.value
        if (id == current.schoolYearId || current.isLoading) return
        mutableState.value = current.copy(
            schoolYearId = id,
            termId = null,
            gradeSubjectId = null,
            gradeType = null,
            selectedSubjectId = null,
            selectedGrade = null,
        )
        refresh()
    }

    private fun navigateBack() {
        val current = mutableState.value
        mutableState.value = when {
            current.selectedGrade != null -> current.copy(
                selectedGrade = null,
                showingAllGrades = current.gradeDetailsFromAllGrades,
            )
            current.selectedSubjectId != null -> current.copy(selectedSubjectId = null)
            else -> current
        }
    }

    private fun updateHomeworkCompletion(key: String, completed: Boolean) {
        val current = mutableState.value
        val profileId = current.profileId ?: return
        if (key in current.updatingHomeworkKeys ||
            (key in current.completedHomeworkKeys) == completed
        ) return
        mutableState.value = current.copy(
            updatingHomeworkKeys = current.updatingHomeworkKeys + key,
        )
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    repository.setHomeworkCompleted(profileId, key, completed)
                }
                val latest = mutableState.value
                mutableState.value = latest.copy(
                    completedHomeworkKeys = if (completed) {
                        latest.completedHomeworkKeys + key
                    } else {
                        latest.completedHomeworkKeys - key
                    },
                    localStatusError = null,
                    error = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: NetSchoolAuthException) {
                mutableState.value = mutableState.value.copy(
                    localStatusError = e.message
                        ?: "Не удалось сохранить отметку на устройстве.",
                )
            } finally {
                mutableState.value = mutableState.value.copy(
                    updatingHomeworkKeys = mutableState.value.updatingHomeworkKeys - key,
                )
            }
        }
    }
}

internal fun NetSchoolGradeEntry.asDiaryGrade() = DiaryGrade(lesson, assignment)

internal fun NetSchoolHomeworkEntry.asDiaryHomework() = DiaryHomework(lesson, assignment)
