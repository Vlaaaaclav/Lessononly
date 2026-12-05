package ru.lessonwidget

import android.content.Context

private fun Context.appearance() = Store.appAppearance(this)

fun Context.isDarkUi(): Boolean = appearance().darkMode

fun Context.uiAccent(): Int = if (appearance().accentIndex == 0) {
    getColor(if (isDarkUi()) R.color.lessonly_dark_primary else R.color.lessonly_light_primary)
} else {
    AppAppearance.accents.getOrElse(appearance().accentIndex) {
        getColor(if (isDarkUi()) R.color.lessonly_dark_primary else R.color.lessonly_light_primary)
    }
}

fun Context.uiText(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_on_surface else R.color.lessonly_light_on_surface)

fun Context.uiMutedText(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_on_surface_variant else R.color.lessonly_light_on_surface_variant)

fun Context.uiBackground(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_background else R.color.lessonly_light_background)

fun Context.uiSurface(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_surface else R.color.lessonly_light_surface)

fun Context.uiSurfaceHigh(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_surface_high else R.color.lessonly_light_surface_high)

fun Context.uiOutline(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_outline else R.color.lessonly_light_outline)

fun Context.uiPrimaryContainer(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_primary_container else R.color.lessonly_light_primary_container)

fun Context.uiError(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_error else R.color.lessonly_light_error)

fun Context.uiSuccess(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_success else R.color.lessonly_light_success)

fun Context.uiWarning(): Int =
    getColor(if (isDarkUi()) R.color.lessonly_dark_warning else R.color.lessonly_light_warning)

enum class MainSection(val title: String, val iconRes: Int) {
    HOME("Главная", R.drawable.ic_nav_home),
    SCHEDULE("Расписание", R.drawable.ic_nav_schedule_asset),
    DIARY("Дневник", R.drawable.ic_nav_diary_asset),
    MORE("Ещё", R.drawable.ic_nav_more),
}
