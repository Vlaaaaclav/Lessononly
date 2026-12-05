package ru.lessonwidget.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ru.lessonwidget.R
import java.util.Locale

@Composable
fun LessonlyAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.large,
        tonalElevation = 8.dp,
    )
}

@Composable
fun SubjectIcon(
    subjectName: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 24.dp,
    tint: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
) {
    val iconRes = subjectIconRes(subjectName)
    val iconTint = if (tint == androidx.compose.ui.graphics.Color.Unspecified) {
        MaterialTheme.colorScheme.onSurface
    } else {
        tint
    }
    if (iconRes == 0) {
        Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
            Text(
                text = subjectName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "•",
                color = iconTint,
                style = MaterialTheme.typography.titleMedium,
            )
        }
        return
    }
    Icon(
        painter = painterResource(iconRes),
        contentDescription = null,
        modifier = modifier.size(size),
        tint = iconTint,
    )
}

fun subjectIconRes(subjectName: String): Int {
    val normalized = subjectName.lowercase(Locale.forLanguageTag("ru"))
        .replace(Regex("[^а-яa-zё]+"), " ")
    return when {
        "геометр" in normalized -> R.drawable.ic_subject_geometry
        "математ" in normalized || "алгебр" in normalized -> R.drawable.ic_subject_math
        "вероят" in normalized || "статист" in normalized -> R.drawable.ic_subject_probability
        "русск" in normalized || "родной язык" in normalized -> R.drawable.ic_subject_russian
        "литератур" in normalized -> R.drawable.ic_subject_literature
        "англий" in normalized || "немец" in normalized || "француз" in normalized ||
            "иностран" in normalized -> R.drawable.ic_subject_foreign_language
        "информат" in normalized || "программ" in normalized || "компьютер" in normalized ->
            R.drawable.ic_subject_computer_science
        "физкультур" in normalized || "физкульт" in normalized ->
            R.drawable.ic_subject_physical_education
        "физик" in normalized -> R.drawable.ic_subject_physics
        "хими" in normalized -> R.drawable.ic_subject_chemistry
        "биологи" in normalized || "биолог" in normalized -> R.drawable.ic_subject_biology
        "географ" in normalized -> R.drawable.ic_subject_geography
        "истори" in normalized || "общество" in normalized || "право" in normalized ->
            R.drawable.ic_subject_history
        "обществозн" in normalized || "социаль" in normalized -> R.drawable.ic_subject_social_studies
        "технолог" in normalized || "труд" in normalized -> R.drawable.ic_subject_technology
        "музык" in normalized -> R.drawable.ic_subject_music
        "изобраз" in normalized || "рисован" in normalized || "черчени" in normalized ||
            "мхк" in normalized || "искусств" in normalized -> R.drawable.ic_subject_art
        "обзр" in normalized || "обж" in normalized || "безопас" in normalized || "жизн" in normalized ->
            R.drawable.ic_subject_life_safety
        "разговор" in normalized || "важн" in normalized || "разговорах о важном" in normalized ->
            R.drawable.ic_subject_important_talks
        "горизонт" in normalized ||
            ("мир" in normalized && ("окружа" in normalized || "я в" in normalized)) ->
            R.drawable.ic_subject_my_horizons
        "классн" in normalized || "линейк" in normalized -> R.drawable.ic_subject_class_hour
        else -> 0
    }
}

@Composable
fun ActionMarker(
    marker: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 36.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(
                MaterialTheme.colorScheme.surfaceVariant,
                RoundedCornerShape(LessonlyCorners.medium),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = marker,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
        )
    }
}

@Composable
fun CenteredGlyph(
    glyph: String,
    modifier: Modifier = Modifier,
) {
    if (glyph == "‹") {
        Icon(
            painter = painterResource(R.drawable.ic_arrow_left),
            contentDescription = null,
            modifier = modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    } else if (glyph == "›") {
        Icon(
            painter = painterResource(R.drawable.ic_arrow_right),
            contentDescription = null,
            modifier = modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    } else {
        Box(modifier = modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Text(glyph, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
fun BackButton(onClick: () -> Unit, label: String = "Назад") {
    IconButton(
        onClick = onClick,
        modifier = Modifier.semantics { this.contentDescription = label },
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_arrow_left),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = LessonlySpacing.small, bottom = 2.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
}

@Composable
fun SettingsItem(
    marker: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionMarker(marker, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CenteredGlyph("›")
        }
    }
}

@Composable
fun EmptyState(title: String, description: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(LessonlySpacing.medium),
            verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun LoadingState(message: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(LessonlySpacing.medium),
        horizontalArrangement = Arrangement.spacedBy(LessonlySpacing.regular),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(message, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ErrorState(message: String, modifier: Modifier = Modifier) {
    Text(
        text = message,
        modifier = modifier
            .fillMaxWidth()
            .padding(LessonlySpacing.medium),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}
