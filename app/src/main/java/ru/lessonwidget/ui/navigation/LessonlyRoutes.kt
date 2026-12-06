package ru.lessonwidget.ui.navigation

import android.net.Uri
import ru.lessonwidget.MainSection

object LessonlyRoutes {
    const val HOME_GRAPH = "home_graph"
    const val SCHEDULE_GRAPH = "schedule_graph"
    const val DIARY_GRAPH = "diary_graph"
    const val MORE_GRAPH = "more_graph"

    const val HOME = "home"
    const val SCHEDULE = "schedule"
    const val DIARY = "diary"
    const val MORE = "more"
    const val CLASS_PICKER = "class_picker"
    const val SETTINGS = "settings?category={category}"
    const val SCHEDULE_PROFILES = "schedule_profiles"
    const val SCHEDULE_EDIT = "schedule_edit/{classId}"
    const val SCHEDULE_COPY = "schedule_copy"
    const val DAILY_SCHEDULE = "daily_schedule/{classId}"
    const val DAY_SCHEDULE = "day_schedule/{date}/{classId}"
    const val EVENTS = "events"
    const val WIDGET_CATALOG = "widget_catalog"
    const val NOTIFICATIONS = "notifications"
    const val NETSCHOOL = "netschool"

    const val ARG_CATEGORY = "category"
    const val ARG_CLASS_ID = "classId"
    const val ARG_DATE = "date"

    fun graph(section: MainSection): String = when (section) {
        MainSection.HOME -> HOME_GRAPH
        MainSection.SCHEDULE -> SCHEDULE_GRAPH
        MainSection.DIARY -> DIARY_GRAPH
        MainSection.MORE -> MORE_GRAPH
    }

    fun settings(category: String? = null): String =
        category?.let { "settings?$ARG_CATEGORY=${Uri.encode(it)}" } ?: "settings"

    fun scheduleEdit(classId: String): String =
        "schedule_edit/${Uri.encode(classId)}"

    fun dailySchedule(classId: String): String =
        "daily_schedule/${Uri.encode(classId)}"

    fun daySchedule(date: String, classId: String): String =
        "day_schedule/${Uri.encode(date)}/${Uri.encode(classId)}"
}
