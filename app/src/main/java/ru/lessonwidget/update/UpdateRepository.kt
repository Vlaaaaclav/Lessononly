package ru.lessonwidget.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.lessonwidget.BuildConfig
import java.net.HttpURLConnection
import java.net.URL

class UpdateRepository(
    private val manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL,
) {
    suspend fun fetch(): UpdateInfo = withContext(Dispatchers.IO) {
        val connection = (URL(manifestUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) throw UpdateException("Файл обновлений не найден.")
            if (code == HttpURLConnection.HTTP_FORBIDDEN) throw UpdateException("Сервер отклонил запрос.")
            if (code in 500..599) throw UpdateException("Сервер обновлений временно недоступен.")
            if (code !in 200..299) throw UpdateException("Не удалось получить обновление (HTTP $code).")
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parse(JSONObject(text))
        } catch (error: java.net.SocketTimeoutException) {
            throw UpdateException("Превышено время ожидания сервера.")
        } catch (error: java.net.UnknownHostException) {
            throw UpdateException("Нет подключения к интернету.")
        } catch (error: UpdateException) {
            throw error
        } catch (error: Exception) {
            throw UpdateException("Некорректный ответ сервера обновлений.")
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(json: JSONObject): UpdateInfo {
        val versionName = json.optString("versionName").trim()
        val versionCode = json.opt("versionCode")
        val releaseDate = json.optString("releaseDate").trim()
        val apkUrl = json.optString("apkUrl").trim()
        val sha256 = json.optString("sha256").trim().replace(":", "").lowercase()
        val minSupported = json.opt("minSupportedVersionCode")
        val mandatory = json.opt("mandatory")
        val notes = json.opt("releaseNotes")

        if (versionName.isBlank() || versionCode !is Number ||
            releaseDate.isBlank() || apkUrl.isBlank() || sha256.isBlank() ||
            minSupported !is Number || mandatory !is Boolean || notes !is JSONArray
        ) {
            throw UpdateException("Манифест обновления содержит некорректные или отсутствующие поля.")
        }
        if (!Regex("^https://github\\.com/[^/]+/[^/]+/releases/download/.+\\.apk$")
                .matches(apkUrl)
        ) {
            throw UpdateException("Ссылка на APK не является безопасной ссылкой GitHub Releases.")
        }
        if (!Regex("^[0-9a-f]{64}$").matches(sha256)) {
            throw UpdateException("SHA-256 в манифесте указан некорректно.")
        }
        val releaseNotes = buildList {
            for (index in 0 until notes.length()) {
                val note = notes.opt(index)
                if (note is String && note.isNotBlank()) add(note)
            }
        }
        val code = versionCode.toInt()
        val minCode = minSupported.toInt()
        if (code <= 0 || minCode < 0) throw UpdateException("Коды версий указаны некорректно.")
        return UpdateInfo(
            versionName = versionName,
            versionCode = code,
            releaseDate = releaseDate,
            apkUrl = apkUrl,
            sha256 = sha256,
            releaseNotes = releaseNotes,
            minSupportedVersionCode = minCode,
            mandatory = mandatory,
        )
    }
}

class UpdateException(message: String) : Exception(message)
