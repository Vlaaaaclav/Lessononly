package ru.lessonwidget

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRefreshReceiverTest {
    @Test
    fun acceptsEveryRegisteredAction() {
        val updateActions = listOf(
            WidgetRefreshReceiver.ACTION_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )

        updateActions.forEach { action ->
            assertEquals(true, WidgetRefreshReceiver.shouldUpdateWidgetsForAction(action))
        }
        assertEquals(
            false,
            WidgetRefreshReceiver.shouldUpdateWidgetsForAction(WidgetRefreshReceiver.ACTION_SCHEDULE),
        )
    }

    @Test
    fun rejectsUnknownAndMissingActions() {
        assertNull(WidgetRefreshReceiver.shouldUpdateWidgetsForAction("ru.lessonwidget.UNKNOWN"))
        assertNull(WidgetRefreshReceiver.shouldUpdateWidgetsForAction(null))
    }
}
