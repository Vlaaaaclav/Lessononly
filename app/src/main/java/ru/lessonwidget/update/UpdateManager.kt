package ru.lessonwidget.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import ru.lessonwidget.BuildConfig

class UpdateManager(
    private val context: Context,
    private val repository: UpdateRepository = UpdateRepository(),
) {
    private val _checkState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val checkState: StateFlow<UpdateCheckState> = _checkState

    private var inCheck = false

    suspend fun check(force: Boolean = false): UpdateResult {
        if (inCheck) return UpdateResult.UpToDate
        inCheck = true
        _checkState.value = UpdateCheckState.Checking
        try {
            val result = withContext(Dispatchers.IO) {
                val info = repository.fetch()
                val installedCode = currentVersionCode()
                when {
                    installedCode < info.minSupportedVersionCode -> UpdateResult.Unsupported
                    info.versionCode > installedCode -> UpdateResult.Available(info)
                    else -> UpdateResult.UpToDate
                }
            }
            _checkState.value = when (result) {
                is UpdateResult.Available -> UpdateCheckState.Available(result.info)
                UpdateResult.UpToDate -> UpdateCheckState.UpToDate
                UpdateResult.Unsupported -> UpdateCheckState.Unsupported
            }
            return result
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val message = error.message ?: "Не удалось проверить обновления."
            _checkState.value = UpdateCheckState.Error(message)
            throw error
        } finally {
            inCheck = false
        }
    }

    private fun currentVersionCode(): Int {
        val packageInfo: PackageInfo = if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        return if (android.os.Build.VERSION.SDK_INT >= 28) {
            packageInfo.longVersionCode.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode
        }
    }
}
