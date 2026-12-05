package ru.lessonwidget.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.lessonwidget.AppSettings
import java.io.File
import java.time.Instant
import androidx.work.WorkManager

data class UpdateUiState(
    val checkState: UpdateCheckState = UpdateCheckState.Idle,
    val downloadState: ApkDownloadState = ApkDownloadState(),
    val installedVersionName: String = "",
    val installedVersionCode: Int = 0,
    val lastCheckTime: String = "",
    val autoCheckEnabled: Boolean = true,
    val checkedApk: File? = null,
)

class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val manager = UpdateManager(application)
    private val downloader = ApkDownloader(application)
    private val validator = ApkValidator(application)
    private val installer = ApkInstaller(application)
    private var downloadJob: Job? = null

    private val _state = MutableStateFlow(loadInitialState(application))
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            manager.checkState.collect { check ->
                _state.update { it.copy(checkState = check) }
            }
        }
        viewModelScope.launch {
            downloader.state.collect { download ->
                _state.update { it.copy(downloadState = download) }
            }
        }
    }

    fun check(force: Boolean = true) {
        viewModelScope.launch {
            try {
                val result = manager.check(force)
                AppSettings.put(getApplication(), "update_last_check", Instant.now().toString())
                _state.update {
                    it.copy(
                        lastCheckTime = Instant.now().toString(),
                        checkedApk = null,
                    )
                }
                if (result is UpdateResult.Available) {
                    AppSettings.put(getApplication(), "update_available_version", result.info.versionCode.toString())
                }
            } catch (_: Exception) {
            }
        }
    }

    fun download() {
        val info = (_state.value.checkState as? UpdateCheckState.Available)?.info ?: return
        downloadJob?.cancel()
        _state.update { it.copy(downloadState = ApkDownloadState(downloading = true)) }
        downloadJob = viewModelScope.launch {
            try {
                val file = downloader.download(info)
                validator.validate(file, info)
                _state.update { it.copy(checkedApk = file) }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        downloadState = ApkDownloadState(
                            error = error.message ?: "Не удалось загрузить или проверить APK.",
                        ),
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloader.cancel()
        downloadJob?.cancel()
    }

    fun install() {
        val file = _state.value.checkedApk ?: return
        installer.install(file)
    }

    fun refreshInstalledVersion() {
        val context = getApplication<Application>()
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
            packageInfo.longVersionCode.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode
        }
        val installedVersionName = packageInfo.versionName.orEmpty()
        val availableInfo = (_state.value.checkState as? UpdateCheckState.Available)?.info
        val updateInstalled = availableInfo != null && versionCode >= availableInfo.versionCode

        _state.update { current ->
            current.copy(
                installedVersionName = installedVersionName,
                installedVersionCode = versionCode,
                checkState = if (updateInstalled) UpdateCheckState.UpToDate else current.checkState,
                downloadState = if (updateInstalled) ApkDownloadState() else current.downloadState,
                checkedApk = if (updateInstalled) null else current.checkedApk,
            )
        }
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        AppSettings.put(getApplication(), "update_auto_check", enabled)
        if (enabled) {
            val request = androidx.work.PeriodicWorkRequestBuilder<UpdateWorker>(12, java.util.concurrent.TimeUnit.HOURS)
                .setConstraints(
                    androidx.work.Constraints.Builder()
                        .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(getApplication()).enqueueUniquePeriodicWork(
                "lessonly_update_check",
                androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } else {
            WorkManager.getInstance(getApplication()).cancelUniqueWork("lessonly_update_check")
        }
        _state.update { it.copy(autoCheckEnabled = enabled) }
    }

    fun dismissAvailableVersion(info: UpdateInfo) {
        if (!info.mandatory) {
            AppSettings.put(getApplication(), "update_dismissed_version", info.versionCode.toString())
            _state.update { it.copy(checkState = UpdateCheckState.Idle) }
        }
    }

    private fun loadInitialState(context: Application): UpdateUiState {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
            packageInfo.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode
        }
        return UpdateUiState(
            installedVersionName = packageInfo.versionName.orEmpty(),
            installedVersionCode = versionCode,
            lastCheckTime = AppSettings.string(context, "update_last_check", ""),
            autoCheckEnabled = AppSettings.boolean(context, "update_auto_check", true),
        )
    }
}
