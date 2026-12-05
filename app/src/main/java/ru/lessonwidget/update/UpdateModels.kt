package ru.lessonwidget.update

data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val releaseDate: String,
    val apkUrl: String,
    val sha256: String,
    val releaseNotes: List<String>,
    val minSupportedVersionCode: Int,
    val mandatory: Boolean,
)

sealed interface UpdateResult {
    data object UpToDate : UpdateResult
    data object Unsupported : UpdateResult
    data class Available(val info: UpdateInfo) : UpdateResult
}

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class Available(val info: UpdateInfo) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data object Unsupported : UpdateCheckState
}

data class ApkDownloadState(
    val downloading: Boolean = false,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = -1,
    val percent: Int = 0,
    val error: String? = null,
)
