package ru.lessonwidget.update

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class ApkDownloader(private val context: Context) {
    private val _state = MutableStateFlow(ApkDownloadState())
    val state: StateFlow<ApkDownloadState> = _state
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    suspend fun download(info: UpdateInfo): File = withContext(Dispatchers.IO) {
        cancelled = false
        val dir = File(context.filesDir, "updates").apply { mkdirs() }
        val file = File(dir, "lessonly-update.apk")
        file.delete()
        val connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            requestMethod = "GET"
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw UpdateException("Не удалось загрузить APK (HTTP $code).")
            val total = connection.contentLengthLong.coerceAtLeast(-1)
            _state.value = ApkDownloadState(downloading = true, totalBytes = total)
            var received = 0L
            connection.inputStream.use { input ->
                FileOutputStream(file).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        ensureActive()
                        if (cancelled) throw UpdateException("Загрузка отменена.")
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        received += read
                        val percent = if (total > 0) ((received * 100) / total).toInt().coerceIn(0, 100) else 0
                        _state.value = ApkDownloadState(
                            downloading = true,
                            downloadedBytes = received,
                            totalBytes = total,
                            percent = percent,
                        )
                    }
                    output.fd.sync()
                }
            }
            val sha256 = sha256(file)
            if (sha256 != info.sha256) {
                file.delete()
                throw UpdateException("Хеш загруженного APK не совпадает. Файл удалён.")
            }
            _state.value = ApkDownloadState(
                downloading = false,
                downloadedBytes = received,
                totalBytes = total,
                percent = 100,
            )
            file
        } catch (error: java.net.SocketTimeoutException) {
            file.delete()
            val message = "Соединение прервалось во время загрузки."
            _state.value = ApkDownloadState(error = message)
            throw UpdateException(message)
        } catch (error: java.net.UnknownHostException) {
            file.delete()
            val message = "Нет подключения к интернету."
            _state.value = ApkDownloadState(error = message)
            throw UpdateException(message)
        } catch (error: UpdateException) {
            if (file.exists() && error.message != "Загрузка отменена.") file.delete()
            _state.value = ApkDownloadState(error = error.message)
            throw error
        } catch (error: Exception) {
            file.delete()
            val message = "Не удалось загрузить APK."
            _state.value = ApkDownloadState(error = message)
            throw UpdateException(message)
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte ->
            "%02x".format(byte.toInt() and 0xff)
        }
    }
}
