package ru.lessonwidget.ui

import android.webkit.WebView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import ru.lessonwidget.NetSchoolLoginUiState

@Composable
fun NetSchoolLoginScreen(
    state: NetSchoolLoginUiState,
    webView: WebView,
    onBack: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = LessonlySpacing.medium, vertical = LessonlySpacing.small),
        verticalArrangement = Arrangement.spacedBy(LessonlySpacing.small),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onClick = onBack)
            Text(
                "Вход через NetSchool / ЕСИА",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Text(
            state.statusMessage,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium,
            color = if (state.isError) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        AndroidView(
            factory = { webView },
            modifier = Modifier.weight(1f),
        )
        if (state.retryVisible) {
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                Text("Перезагрузить страницу")
            }
        }
    }
}
