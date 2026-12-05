package ru.lessonwidget.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.lessonwidget.BuildConfig
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL

class UpdateRepository(
    private val releasesApiUrl: String = BuildConfig.UPDATE_RELEASES_API_URL,
) {
    suspend fun fetch(): UpdateInfo = withContext(Dispatchers.IO) {
        try {
            val release = fetchJson(releasesApiUrl, githubApi = true)
            val body = release.optString("body", "")
            if (metadataPattern.containsMatchIn(body)) {
                parseRelease(release)
            } else {
                val tag = release.optString("tag_name", "").trim()
                val legacyUrl = release.optJSONArray("assets")
                    ?.findAssetUrl("latest.json")
                    ?: throw UpdateException("В релизе отсутствуют данные обновления.")
                if (!isTrustedAssetUrl(legacyUrl, tag, "latest.json")) {
                    throw UpdateException("Ссылка на манифест обновления небезопасна.")
                }
                parseLegacyManifest(fetchJson(legacyUrl))
            }
        } catch (error: java.net.SocketTimeoutException) {
            throw UpdateException("Превышено время ожидания сервера.")
        } catch (error: java.net.UnknownHostException) {
            throw UpdateException("Нет подключения к интернету.")
        } catch (error: UpdateException) {
            throw error
        } catch (error: Exception) {
            throw UpdateException("Некорректный ответ сервера обновлений.")
        }
    }

    internal fun parseRelease(json: JSONObject): UpdateInfo {
        val tag = json.optString("tag_name").trim()
        val versionName = tag.removePrefix("v")
        val releaseDate = json.optString("published_at").trim()
        val body = json.optString("body", "")
        val metadata = metadataPattern.find(body)
            ?: throw UpdateException("Описание релиза не содержит метаданные обновления.")
        val versionCode = metadata.groupValues[1].toIntOrNull()
        val minSupported = metadata.groupValues[2].toIntOrNull()
        val mandatory = metadata.groupValues[3].toBooleanStrictOrNull()
        val sha256 = metadata.groupValues[4].lowercase()
        val apkUrl = json.optJSONArray("assets")?.findAssetUrl("lessonly-release.apk").orEmpty()

        if (versionName.isBlank() || releaseDate.isBlank() ||
            versionCode == null || minSupported == null || mandatory == null
        ) {
            throw UpdateException("Описание релиза содержит некорректные данные обновления.")
        }
        if (!isTrustedAssetUrl(apkUrl, tag, "lessonly-release.apk")) {
            throw UpdateException("Ссылка на APK не является безопасной ссылкой GitHub Releases.")
        }
        if (!Regex("^[0-9a-f]{64}$").matches(sha256)) {
            throw UpdateException("SHA-256 в описании релиза указан некорректно.")
        }
        if (versionCode <= 0 || minSupported < 0) {
            throw UpdateException("Коды версий указаны некорректно.")
        }
        return UpdateInfo(
            versionName = versionName,
            versionCode = versionCode,
            releaseDate = releaseDate,
            apkUrl = apkUrl,
            sha256 = sha256,
            releaseNotes = releaseNotes(body.removeRange(metadata.range)),
            minSupportedVersionCode = minSupported,
            mandatory = mandatory,
        )
    }

    internal fun parseLegacyManifest(json: JSONObject): UpdateInfo {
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

    private fun fetchJson(url: String, githubApi: Boolean = false): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            if (githubApi) setRequestProperty("User-Agent", "Lessonly-Android")
        }
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                throw UpdateException("Релиз обновления не найден.")
            }
            if (code == HttpURLConnection.HTTP_FORBIDDEN) {
                throw UpdateException("GitHub ограничил запрос обновлений. Попробуйте позже.")
            }
            if (code in 500..599) {
                throw UpdateException("Сервер обновлений временно недоступен.")
            }
            if (code !in 200..299) {
                throw UpdateException("Не удалось получить обновление (HTTP $code).")
            }
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONArray.findAssetUrl(name: String): String? {
        for (index in 0 until length()) {
            val asset = optJSONObject(index) ?: continue
            if (asset.optString("name") == name) {
                return asset.optString("browser_download_url").trim().takeIf(String::isNotBlank)
            }
        }
        return null
    }

    private fun isTrustedAssetUrl(url: String, tag: String, assetName: String): Boolean {
        return try {
            val parsed = URL(url)
            parsed.protocol == "https" &&
                parsed.host == "github.com" &&
                parsed.path == "/Vlaaaaclav/Lessononly/releases/download/$tag/$assetName" &&
                parsed.query == null &&
                parsed.ref == null
        } catch (_: MalformedURLException) {
            false
        }
    }

    private fun releaseNotes(body: String): List<String> = body
        .lineSequence()
        .map(String::trim)
        .filter { line ->
            line.isNotBlank() &&
                !line.startsWith("#") &&
                !line.startsWith("**Full Changelog**") &&
                !line.startsWith("<!-- lessonly-update")
        }
        .map { line -> line.replace(Regex("^[-*+]\\s+"), "").trim() }
        .filter(String::isNotBlank)
        .toList()

    private companion object {
        val metadataPattern = Regex(
            """<!--\s*lessonly-update\s+versionCode=(\d+)\s+minSupportedVersionCode=(\d+)\s+mandatory=(true|false)\s+sha256=([0-9a-f]{64})\s*-->""",
            RegexOption.IGNORE_CASE,
        )
    }
}

class UpdateException(message: String) : Exception(message)
