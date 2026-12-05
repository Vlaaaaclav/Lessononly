package ru.lessonwidget

import java.time.LocalDateTime

internal fun widgetCountdownTarget(
    planner: Planner,
    state: ScheduleState,
    now: LocalDateTime,
): LocalDateTime {
    state.phaseEnd?.let { return it }
    val primary = state.primary ?: return now.toLocalDate().plusDays(1).atStartOfDay()

    return (0L..7L)
        .map { now.toLocalDate().plusDays(it) }
        .firstNotNullOfOrNull { date ->
            planner.lessonsOn(date)
                .firstOrNull { it == primary }
                ?.let { date.atTime(it.start) }
                ?.takeIf { it.isAfter(now) }
        }
        ?: now.toLocalDate().plusDays(1).atStartOfDay()
}
