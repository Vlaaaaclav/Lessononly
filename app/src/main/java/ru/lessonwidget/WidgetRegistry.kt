package ru.lessonwidget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

enum class WidgetType {
    SCHEDULE,
    CURRENT_LESSON,
    NEXT_LESSON,
    DAY_AGENDA,
    WEEK_OVERVIEW,
    WEEK_SCHEDULE,
    EVENTS,
}

data class WidgetTypeDefinition(
    val type: WidgetType,
    val title: String,
    val description: String,
    val providerClassName: String,
)

object WidgetRegistry {
    val definitions = listOf(
        WidgetTypeDefinition(
            WidgetType.SCHEDULE,
            "Расписание",
            "Текущее состояние, следующий урок и прогресс дня.",
            "ru.lessonwidget.LessonWidgetProvider",
        ),
        WidgetTypeDefinition(
            WidgetType.CURRENT_LESSON,
            "Текущий урок",
            "Предмет, кабинет и время до конца занятия или перемены.",
            "ru.lessonwidget.CurrentLessonWidgetProvider",
        ),
        WidgetTypeDefinition(
            WidgetType.NEXT_LESSON,
            "Следующий урок",
            "Ближайшее занятие и обратный отсчёт до его начала.",
            "ru.lessonwidget.NextLessonWidgetProvider",
        ),
        WidgetTypeDefinition(
            WidgetType.DAY_AGENDA,
            "Расписание на день",
            "Список занятий выбранного класса на сегодня.",
            "ru.lessonwidget.DayAgendaWidgetProvider",
        ),
        WidgetTypeDefinition(
            WidgetType.WEEK_OVERVIEW,
            "Обзор недели",
            "Количество занятий по дням и общая нагрузка.",
            "ru.lessonwidget.WeekOverviewWidgetProvider",
        ),
        WidgetTypeDefinition(
            WidgetType.WEEK_SCHEDULE,
            "Расписание на неделю",
            "Предметы и время занятий на каждый учебный день.",
            "ru.lessonwidget.WeekScheduleWidgetProvider",
        ),
        WidgetTypeDefinition(
            WidgetType.EVENTS,
            "События",
            "Ближайшие дополнительные занятия и мероприятия.",
            "ru.lessonwidget.EventsWidgetProvider",
        ),
    )

    fun definition(type: WidgetType): WidgetTypeDefinition =
        definitions.first { it.type == type }

    fun typeForProvider(className: String?): WidgetType {
        val providerClassName = requireNotNull(className) {
            "App widget provider is unavailable."
        }
        return definitions.firstOrNull { it.providerClassName == providerClassName }?.type
            ?: throw IllegalArgumentException("Unsupported app widget provider: $providerClassName")
    }

    fun typeForWidget(context: Context, appWidgetId: Int): WidgetType {
        require(appWidgetId >= 0) { "Invalid app widget ID." }
        val appWidgetInfo = AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)
            ?: throw IllegalArgumentException("App widget $appWidgetId is not installed.")
        return typeForProvider(appWidgetInfo.provider?.className)
    }

    fun providerComponent(context: Context, type: WidgetType): ComponentName =
        ComponentName(context, definition(type).providerClassName)

    fun installedWidgets(context: Context): List<Pair<Int, WidgetType>> {
        val manager = AppWidgetManager.getInstance(context)
        return definitions.flatMap { definition ->
            manager.getAppWidgetIds(
                ComponentName(context, definition.providerClassName),
            ).map { id -> id to definition.type }
        }
    }
}
