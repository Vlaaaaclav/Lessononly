package ru.lessonwidget

import android.appwidget.AppWidgetManager
import android.content.Context

data class WidgetConfiguration(
    val appWidgetId: Int,
    val type: WidgetType,
    val name: String,
    val classId: String,
    val className: String,
    val background: WidgetBackground,
)

object WidgetConfigurationRepository {
    fun load(context: Context, appWidgetId: Int): WidgetConfiguration {
        val type = WidgetRegistry.typeForWidget(context, appWidgetId)
        val schoolClass = Store.schoolClasses(context)
            .first { it.id == Store.widgetClassId(context, appWidgetId) }
        val defaultName = "${schoolClass.name} · ${WidgetRegistry.definition(type).title}"
        return WidgetConfiguration(
            appWidgetId = appWidgetId,
            type = type,
            name = Store.widgetName(context, appWidgetId).ifBlank { defaultName },
            classId = schoolClass.id,
            className = schoolClass.name,
            background = Store.widgetBackground(context, appWidgetId),
        )
    }

    fun installed(context: Context): List<WidgetConfiguration> =
        WidgetRegistry.installedWidgets(context).map { (id, _) -> load(context, id) }

    fun save(context: Context, configuration: WidgetConfiguration) {
        require(configuration.appWidgetId >= 0) { "Invalid app widget ID." }
        val actualType = WidgetRegistry.typeForWidget(context, configuration.appWidgetId)
        require(configuration.type == actualType) { "Тип установленного виджета изменить нельзя." }
        require(
            AppWidgetManager.getInstance(context)
                .getAppWidgetInfo(configuration.appWidgetId) != null,
        ) { "Виджет больше не установлен." }
        Store.saveWidgetBackground(context, configuration.appWidgetId, configuration.background)
        Store.saveWidgetClassId(context, configuration.appWidgetId, configuration.classId)
        Store.saveWidgetName(context, configuration.appWidgetId, configuration.name)
    }
}
