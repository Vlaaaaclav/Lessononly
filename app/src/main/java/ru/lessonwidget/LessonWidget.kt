package ru.lessonwidget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.time.LocalDateTime

class LessonWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = Store.planner(context).compute(LocalDateTime.now())
        val style = Store.widgetStyle(context)
        val (from, to) = style.gradient()
        val background = WidgetBackground.create(from, to)
        provideContent { WidgetContent(state, style, background) }
    }
}

/** Фон виджета: градиент со скруглением, рисуется в картинку и растягивается под размер виджета. */
object WidgetBackground {
    fun create(startColor: Int, endColor: Int): Bitmap {
        val width = 640
        val height = 320
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), startColor, endColor, Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), 48f, 48f, paint)
        return bitmap
    }
}

private fun size(base: Float, scale: Float): TextUnit = (base * scale).sp

@Composable
private fun WidgetContent(state: ScheduleState, style: WidgetStyle, background: Bitmap) {
    val primary = state.primary
    val main = ColorProvider(Color(style.textColor()))
    val dim = ColorProvider(Color(style.dimTextColor()))
    val k = style.textScale
    val context = LocalContext.current

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
    ) {
        Image(
            provider = ImageProvider(background),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxSize(),
        )

        Row(
            modifier = GlanceModifier.fillMaxSize().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (primary == null) {
                Text(
                    text = "Уроков больше нет",
                    style = TextStyle(color = main, fontSize = size(18f, k), fontWeight = FontWeight.Bold),
                )
                return@Row
            }

            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = when {
                        state.isBreak -> "ПЕРЕМЕНА"
                        state.primaryIsNoLesson -> "СЕЙЧАС УРОКА НЕТ"
                        state.primaryIsCurrent -> "СЕЙЧАС"
                        else -> "СЛЕДУЮЩИЙ УРОК"
                    },
                    style = TextStyle(color = dim, fontSize = size(10f, k), fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = if (state.isBreak) "Перемена" else primary.displayName,
                    style = TextStyle(color = main, fontSize = size(16f, k), fontWeight = FontWeight.Bold),
                    maxLines = 2,
                )
                Spacer(GlanceModifier.height(4.dp))
                if (state.isBreak) {
                    Text(
                        text = "${minutesLabel(state.phaseDurationMinutes ?: 0)} · до ${state.phaseEnd?.let { formatTime(it.toLocalTime()) }.orEmpty()}",
                        style = TextStyle(color = main, fontSize = size(16f, k), fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                } else {
                    Text(
                        text = primary.timeRange,
                        style = TextStyle(color = main, fontSize = size(22f, k), fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }
                state.remainingMinutes?.let { remaining ->
                    Text(
                        text = if (state.primaryIsCurrent || state.primaryIsNoLesson) {
                            "До конца: ${minutesLabel(remaining)}"
                        } else {
                            "Осталось: ${minutesLabel(remaining)}"
                        },
                        style = TextStyle(color = dim, fontSize = size(12f, k)),
                        maxLines = 1,
                    )
                }
                Text(
                    text = state.dayLabel,
                    style = TextStyle(color = dim, fontSize = size(12f, k)),
                    maxLines = 1,
                )
            }

            if (state.isBreak) {
                Spacer(GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = "СЛЕДУЮЩИЙ УРОК",
                        style = TextStyle(color = dim, fontSize = size(10f, k), fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(6.dp))
                    Text(
                        text = primary.displayName,
                        style = TextStyle(color = main, fontSize = size(13f, k), fontWeight = FontWeight.Bold),
                        maxLines = 2,
                    )
                    Text(
                        text = primary.timeRange,
                        style = TextStyle(color = dim, fontSize = size(11f, k)),
                        maxLines = 1,
                    )
                }
            } else if ((style.showLater || state.primaryIsNoLesson) && state.later.isNotEmpty()) {
                Spacer(GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = "ДАЛЬШЕ",
                        style = TextStyle(color = dim, fontSize = size(10f, k), fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    state.later.forEach { lesson ->
                        Spacer(GlanceModifier.height(6.dp))
                        Text(
                            text = lesson.displayName,
                            style = TextStyle(color = main, fontSize = size(13f, k), fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            modifier = GlanceModifier.fillMaxWidth(),
                        )
                        Text(
                            text = lesson.timeRange,
                            style = TextStyle(color = dim, fontSize = size(11f, k)),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}