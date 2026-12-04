package ru.lessonwidget

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class NetSchoolRegion(
    val name: String,
    val baseUrl: String,
)

data class NetSchoolProfile(
    val id: Int,
    val displayName: String,
)

data class NetSchoolSession(
    val region: NetSchoolRegion,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
    val selectedProfileId: Int?,
)

sealed class NetSchoolAuthException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class NetSchoolNetworkException(cause: IOException) :
    NetSchoolAuthException("Не удалось связаться с NetSchool. Проверь подключение к интернету.", cause)

class NetSchoolServerException(val statusCode: Int) :
    NetSchoolAuthException("Сервер NetSchool вернул ошибку (HTTP $statusCode).")

class NetSchoolInvalidSessionException :
    NetSchoolAuthException("Сессия NetSchool истекла. Войди снова.")

class NetSchoolProfileNotSelectedException :
    NetSchoolAuthException("Сначала выбери профиль ученика в NetSchool.")

class NetSchoolInvalidResponseException(cause: Throwable? = null) :
    NetSchoolAuthException("NetSchool вернул ответ, который приложение не смогло обработать.", cause)

class NetSchoolStorageException(cause: Throwable) :
    NetSchoolAuthException("Не удалось безопасно прочитать или сохранить данные NetSchool.", cause)

class NetSchoolClientCredentialMissingException :
    NetSchoolAuthException("Не настроены параметры авторизации NetSchool.")

object NetSchoolRegions {
    val supported = listOf(
        NetSchoolRegion("Алтайский край", "https://netschool.edu22.info/"),
    )
}

internal fun parseNetSchoolDeviceCode(callbackUrl: String): Int? {
    val callback = try {
        URI(callbackUrl)
    } catch (_: URISyntaxException) {
        return null
    } catch (_: IllegalArgumentException) {
        return null
    }
    if (callback.scheme?.equals("irtech", ignoreCase = true) != true ||
        callback.rawQuery.isNullOrEmpty() || callback.rawUserInfo != null
    ) {
        return null
    }
    val codes = callback.rawQuery.split('&').mapNotNull { parameter ->
        val parts = parameter.split('=', limit = 2)
        val name = try {
            URLDecoder.decode(parts[0], StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (name != "pincode") return@mapNotNull null
        if (parts.size != 2) return null
        try {
            URLDecoder.decode(parts[1], StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            return null
        }
    }
    if (codes.size != 1 || codes.single().isBlank() ||
        codes.single().any { !it.isDigit() }
    ) {
        return null
    }
    return codes.single().toIntOrNull()?.takeIf { it > 0 }
}

internal fun isAllowedNetSchoolAuthNavigation(rawUrl: String): Boolean {
    val url = try {
        URI(rawUrl)
    } catch (_: URISyntaxException) {
        return false
    } catch (_: IllegalArgumentException) {
        return false
    }
    if (url.host.isNullOrBlank()) return false
    return url.scheme?.equals("https", ignoreCase = true) == true &&
        url.rawUserInfo == null
}

class NetSchoolCredentialStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    @Synchronized
    fun read(): NetSchoolSession? {
        val encrypted = preferences.getString(KEY_CIPHERTEXT, null) ?: return null
        val encodedIv = preferences.getString(KEY_IV, null)
            ?: throw NetSchoolStorageException(IllegalStateException("Missing encrypted session IV"))
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, Base64.decode(encodedIv, Base64.NO_WRAP)),
            )
            val json = JSONObject(
                String(
                    cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)),
                    StandardCharsets.UTF_8,
                ),
            )
            val region = NetSchoolRegion(
                name = json.getString("region_name"),
                baseUrl = validateRegionUrl(json.getString("region_url")),
            )
            NetSchoolSession(
                region = region,
                accessToken = json.getString("access_token"),
                refreshToken = json.getString("refresh_token"),
                expiresAtMillis = json.getLong("expires_at"),
                selectedProfileId = json.optInt("selected_profile_id")
                    .takeUnless { json.isNull("selected_profile_id") || it == 0 },
            ).also {
                if (it.accessToken.isBlank() || it.refreshToken.isBlank()) {
                    throw IllegalStateException("Empty token in encrypted session")
                }
            }
        } catch (e: GeneralSecurityException) {
            throw NetSchoolStorageException(e)
        } catch (e: IOException) {
            throw NetSchoolStorageException(e)
        } catch (e: IllegalArgumentException) {
            throw NetSchoolStorageException(e)
        } catch (e: IllegalStateException) {
            throw NetSchoolStorageException(e)
        } catch (e: JSONException) {
            throw NetSchoolStorageException(e)
        }
    }

    @Synchronized
    fun save(session: NetSchoolSession) {
        val json = JSONObject()
            .put("region_name", session.region.name)
            .put("region_url", validateRegionUrl(session.region.baseUrl))
            .put("access_token", session.accessToken)
            .put("refresh_token", session.refreshToken)
            .put("expires_at", session.expiresAtMillis)
            .put("selected_profile_id", session.selectedProfileId)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = Base64.encodeToString(
                cipher.doFinal(json.toString().toByteArray(StandardCharsets.UTF_8)),
                Base64.NO_WRAP,
            )
            val encodedIv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            if (!preferences.edit()
                    .putString(KEY_CIPHERTEXT, encrypted)
                    .putString(KEY_IV, encodedIv)
                    .commit()
            ) {
                throw IllegalStateException("Could not persist encrypted session")
            }
        } catch (e: GeneralSecurityException) {
            throw NetSchoolStorageException(e)
        } catch (e: IOException) {
            throw NetSchoolStorageException(e)
        } catch (e: IllegalStateException) {
            throw NetSchoolStorageException(e)
        }
    }

    @Synchronized
    fun clear() {
        if (!preferences.edit().clear().commit()) {
            throw NetSchoolStorageException(IllegalStateException("Could not clear encrypted session"))
        }
    }

    @Synchronized
    fun encryptCachePayload(value: String): String {
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            JSONObject()
                .put("format", CACHE_FORMAT)
                .put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .put(
                    "data",
                    Base64.encodeToString(
                        cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8)),
                        Base64.NO_WRAP,
                    ),
                )
                .toString()
        } catch (e: GeneralSecurityException) {
            throw NetSchoolStorageException(e)
        } catch (e: IOException) {
            throw NetSchoolStorageException(e)
        } catch (e: IllegalArgumentException) {
            throw NetSchoolStorageException(e)
        } catch (e: IllegalStateException) {
            throw NetSchoolStorageException(e)
        } catch (e: JSONException) {
            throw NetSchoolStorageException(e)
        }
    }

    @Synchronized
    fun decryptCachePayload(value: String): String {
        return try {
            val envelope = JSONObject(value)
            require(envelope.getString("format") == CACHE_FORMAT) {
                "Unknown NetSchool cache format"
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(
                    GCM_TAG_LENGTH_BITS,
                    Base64.decode(envelope.getString("iv"), Base64.NO_WRAP),
                ),
            )
            String(
                cipher.doFinal(Base64.decode(envelope.getString("data"), Base64.NO_WRAP)),
                StandardCharsets.UTF_8,
            )
        } catch (e: GeneralSecurityException) {
            throw NetSchoolStorageException(e)
        } catch (e: IOException) {
            throw NetSchoolStorageException(e)
        } catch (e: IllegalArgumentException) {
            throw NetSchoolStorageException(e)
        } catch (e: JSONException) {
            throw NetSchoolStorageException(e)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey()
        }
    }

    private fun validateRegionUrl(value: String): String {
        val url = URL(value)
        require(url.protocol == "https" && url.host == "netschool.edu22.info") {
            "Unsupported NetSchool region URL"
        }
        return value
    }

    companion object {
        private const val PREFERENCES_NAME = "netschool_credentials"
        private const val KEY_CIPHERTEXT = "encrypted_session"
        private const val KEY_IV = "session_iv"
        private const val KEY_ALIAS = "lessonly_netschool_session"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val CACHE_FORMAT = "lessonly-netschool-cache-v1"
    }
}

class NetSchoolAuthRepository(context: Context) {
    private val appContext = context.applicationContext
    private val credentials = NetSchoolCredentialStore(appContext)
    private val api = NetSchoolApi()

    fun currentSession(): NetSchoolSession? = credentials.read()

    suspend fun completeLogin(deviceCode: Int): List<NetSchoolProfile> =
        withContext(Dispatchers.IO) {
            require(deviceCode > 0) { "Код входа NetSchool некорректен." }
            val region = NetSchoolRegions.supported.single()
            val session = api.exchangeDeviceCode(deviceCode).toSession(region)
            credentials.save(session)
            loadProfiles(session)
        }

    suspend fun restoreProfiles(): List<NetSchoolProfile>? =
        withContext(Dispatchers.IO) {
            val session = credentials.read() ?: return@withContext null
            loadProfiles(session)
        }

    suspend fun selectProfile(profileId: Int) =
        withContext(Dispatchers.IO) {
            require(profileId > 0) { "Профиль NetSchool некорректен." }
            val session = credentials.read()
                ?: throw NetSchoolInvalidSessionException()
            credentials.save(session.copy(selectedProfileId = profileId))
        }

    suspend fun logout() =
        withContext(Dispatchers.IO) {
            credentials.clear()
            DatabaseStore.clearNetSchoolCache(appContext)
            DatabaseStore.clearNetSchoolHomeworkStatuses(appContext)
        }

    internal suspend fun <T> withAuthorizedSession(
        block: (NetSchoolSession) -> T,
    ): T = withContext(Dispatchers.IO) {
        var session = credentials.read() ?: throw NetSchoolInvalidSessionException()
        if (session.selectedProfileId == null) throw NetSchoolProfileNotSelectedException()
        if (session.expiresAtMillis <= System.currentTimeMillis() + TOKEN_REFRESH_SKEW_MILLIS) {
            session = refreshOrExpire(session)
        }
        try {
            block(session)
        } catch (e: NetSchoolServerException) {
            if (e.statusCode != 401) throw e
            val refreshed = refreshOrExpire(session)
            try {
                block(refreshed)
            } catch (retryError: NetSchoolServerException) {
                if (retryError.statusCode == 401) {
                    credentials.clear()
                    throw NetSchoolInvalidSessionException()
                }
                throw retryError
            }
        }
    }

    internal fun encryptCachePayload(value: String): String = credentials.encryptCachePayload(value)

    internal fun decryptCachePayload(value: String): String = credentials.decryptCachePayload(value)

    private fun loadProfiles(initialSession: NetSchoolSession): List<NetSchoolProfile> {
        var session = initialSession
        if (session.expiresAtMillis <= System.currentTimeMillis() + TOKEN_REFRESH_SKEW_MILLIS) {
            session = refreshOrExpire(session)
        }
        return try {
            api.getProfiles(session)
        } catch (e: NetSchoolServerException) {
            if (e.statusCode != 401) throw e
            session = refreshOrExpire(session)
            try {
                api.getProfiles(session)
            } catch (retryError: NetSchoolServerException) {
                if (retryError.statusCode == 401) {
                    credentials.clear()
                    throw NetSchoolInvalidSessionException()
                }
                throw retryError
            }
        }
    }

    private fun refreshOrExpire(session: NetSchoolSession): NetSchoolSession =
        try {
            api.refresh(session).toSession(session.region, session.selectedProfileId).also(credentials::save)
        } catch (e: NetSchoolServerException) {
            if (e.statusCode == 400 || e.statusCode == 401) {
                credentials.clear()
                throw NetSchoolInvalidSessionException()
            }
            throw e
        }

    private fun TokenResponse.toSession(
        region: NetSchoolRegion,
        selectedProfileId: Int? = null,
    ): NetSchoolSession {
        val expiresAtMillis = try {
            Math.addExact(
                System.currentTimeMillis(),
                Math.multiplyExact(expiresInSeconds, 1_000L),
            )
        } catch (e: ArithmeticException) {
            throw NetSchoolInvalidResponseException(e)
        }
        return NetSchoolSession(
            region = region,
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtMillis = expiresAtMillis,
            selectedProfileId = selectedProfileId,
        )
    }

    companion object {
        private const val TOKEN_REFRESH_SKEW_MILLIS = 60_000L
    }
}

internal data class TokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
)

internal class NetSchoolApi {
    fun exchangeDeviceCode(deviceCode: Int): TokenResponse = tokenRequest(
        mapOf(
            "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
            "device_code" to deviceCode.toString(),
            "client_id" to "parent-mobile",
            "client_secret" to clientSecret(),
        ),
    )

    fun refresh(session: NetSchoolSession): TokenResponse = tokenRequest(
        mapOf(
            "grant_type" to "refresh_token",
            "refresh_token" to session.refreshToken,
            "client_id" to "parent-mobile",
            "client_secret" to clientSecret(),
        ),
    )

    fun getProfiles(session: NetSchoolSession): List<NetSchoolProfile> {
        val profiles = try {
            getArray(session, "api/mobile/users", listOf("v" to "2")).let { array ->
                (0 until array.length()).map { index ->
                    val json = array.getJSONObject(index)
                    val id = json.getInt("id")
                    if (id <= 0) throw JSONException("Invalid profile id")
                    val name = listOf(
                        json.optString("firstName"),
                        json.optString("nickName"),
                    ).firstOrNull(String::isNotBlank)
                        ?: json.optString("loginName").takeIf(String::isNotBlank)
                        ?: "Ученик $id"
                    NetSchoolProfile(id, name)
                }
            }
        } catch (e: JSONException) {
            throw NetSchoolInvalidResponseException(e)
        }
        return profiles
    }

    fun getArray(
        session: NetSchoolSession,
        path: String,
        query: List<Pair<String, String>>,
    ): JSONArray {
        val queryString = query.joinToString("&") { (key, value) ->
            "${formEncode(key)}=${formEncode(value)}"
        }
        val url = URL(
            session.region.baseUrl.trimEnd('/') + "/" + path.trimStart('/') +
                if (queryString.isEmpty()) "" else "?$queryString",
        )
        return try {
            JSONArray(request(url, "GET", "Bearer ${session.accessToken}"))
        } catch (e: JSONException) {
            throw NetSchoolInvalidResponseException(e)
        }
    }

    private fun tokenRequest(fields: Map<String, String>): TokenResponse {
        val body = fields.entries.joinToString("&") { (key, value) ->
            "${formEncode(key)}=${formEncode(value)}"
        }
        val response = request(
            URL(TOKEN_ENDPOINT),
            "POST",
            body = body,
        )
        return try {
            val json = JSONObject(response)
            val accessToken = json.getString("access_token")
            val refreshToken = json.getString("refresh_token")
            val expiresIn = json.getLong("expires_in")
            if (accessToken.isBlank() || refreshToken.isBlank() || expiresIn <= 0) {
                throw JSONException("Invalid token response values")
            }
            TokenResponse(accessToken, refreshToken, expiresIn)
        } catch (e: JSONException) {
            throw NetSchoolInvalidResponseException(e)
        }
    }

    private fun request(
        url: URL,
        method: String,
        authorization: String? = null,
        body: String? = null,
    ): String {
        if (url.protocol != "https") {
            throw NetSchoolInvalidResponseException(IllegalArgumentException("HTTPS is required"))
        }
        val connection = try {
            (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = REQUEST_TIMEOUT_MILLIS
                readTimeout = REQUEST_TIMEOUT_MILLIS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-store")
                authorization?.let { setRequestProperty("Authorization", it) }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
                }
            }
        } catch (e: IOException) {
            throw NetSchoolNetworkException(e)
        }

        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw NetSchoolServerException(status)
            return response
        } catch (e: IOException) {
            throw NetSchoolNetworkException(e)
        } finally {
            connection.disconnect()
        }
    }

    private fun formEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun clientSecret(): String =
        BuildConfig.NETSCHOOL_CLIENT_SECRET.takeIf(String::isNotBlank)
            ?: throw NetSchoolClientCredentialMissingException()

    companion object {
        private const val TOKEN_ENDPOINT = "https://identity.ir-tech.ru/connect/token"
        private const val REQUEST_TIMEOUT_MILLIS = 15_000
    }
}
