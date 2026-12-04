package ru.lessonwidget

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NetSchoolActivity : ThemedActivity() {
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var repository: NetSchoolAuthRepository
    private lateinit var content: LinearLayout
    private var callbackHandled = false
    private var isLoading = false
    private var isAuthenticated = false
    private var statusMessage = ""
    private var profiles: List<NetSchoolProfile> = emptyList()
    private var session: NetSchoolSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = NetSchoolAuthRepository(applicationContext)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(20))
            setBackgroundColor(uiBackground())
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(uiBackground())
            addView(content, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        })
        render()
        restoreSession()
    }

    override fun onDestroy() {
        activityScope.cancel()
        super.onDestroy()
    }

    private fun restoreSession() {
        isLoading = true
        statusMessage = "Проверяем сохранённую сессию…"
        render()
        activityScope.launch {
            try {
                val restored = repository.restoreProfiles()
                session = repository.currentSession()
                profiles = restored.orEmpty()
                isAuthenticated = restored != null
                statusMessage = if (restored == null) {
                    "Войди через портал NetSchool, чтобы подключить аккаунт."
                } else {
                    profileStatus()
                }
                if (isAuthenticated) maybeChooseProfile()
            } catch (e: NetSchoolAuthException) {
                isAuthenticated = false
                session = try {
                    repository.currentSession()
                } catch (_: NetSchoolAuthException) {
                    null
                }
                statusMessage = e.message ?: "Не удалось восстановить сессию."
            } finally {
                isLoading = false
                render()
            }
        }
    }

    private fun beginLogin() {
        callbackHandled = false
        startActivityForResult(
            Intent(this, NetSchoolLoginActivity::class.java),
            REQUEST_NETSCHOOL_LOGIN,
        )
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_NETSCHOOL_LOGIN) return
        if (resultCode == RESULT_OK) {
            val deviceCode = data?.getIntExtra(EXTRA_NETSCHOOL_DEVICE_CODE, 0) ?: 0
            if (deviceCode > 0) {
                onDeviceCode(deviceCode)
            } else {
                statusMessage = "Не удалось получить подтверждение от портала."
                render()
            }
        } else if (session == null) {
            statusMessage = "Вход отменён."
            render()
        }
    }

    private fun onDeviceCode(deviceCode: Int) {
        if (callbackHandled) return
        callbackHandled = true
        isLoading = true
        statusMessage = "Проверяем вход…"
        render()
        activityScope.launch {
            try {
                profiles = repository.completeLogin(deviceCode)
                session = repository.currentSession()
                isAuthenticated = true
                statusMessage = profileStatus()
                maybeChooseProfile()
            } catch (e: NetSchoolAuthException) {
                isAuthenticated = false
                statusMessage = e.message ?: "Не удалось выполнить вход."
            } finally {
                isLoading = false
                render()
            }
        }
    }

    private fun maybeChooseProfile() {
        if (profiles.isEmpty()) {
            statusMessage = "Вход выполнен, но для аккаунта не найден профиль ученика."
            return
        }
        val selected = session?.selectedProfileId
        val selectedProfile = profiles.firstOrNull { it.id == selected }
        if (selectedProfile != null) {
            statusMessage = "Подключено: ${selectedProfile.displayName}"
            return
        }
        if (profiles.size == 1) {
            selectProfile(profiles.single())
            return
        }
        LessonlyDialogs.selection(
            this,
            "Выбери профиль ученика",
            profiles.map(NetSchoolProfile::displayName),
            onCancelled = {
                statusMessage = "Вход выполнен. Выбери профиль ученика, чтобы продолжить."
                render()
            },
        ) { index ->
            selectProfile(profiles[index])
        }
    }

    private fun selectProfile(profile: NetSchoolProfile) {
        isLoading = true
        statusMessage = "Сохраняем профиль…"
        render()
        activityScope.launch {
            try {
                repository.selectProfile(profile.id)
                session = repository.currentSession()
                statusMessage = "Подключено: ${profile.displayName}"
            } catch (e: NetSchoolAuthException) {
                statusMessage = e.message ?: "Не удалось сохранить выбранный профиль."
            } finally {
                isLoading = false
                render()
            }
        }
    }

    private fun logout() {
        LessonlyDialogs.confirm(
            this,
            "Отключить NetSchool?",
            "Сохранённые токены будут удалены с устройства.",
            "Отключить",
        ) {
            activityScope.launch {
                isLoading = true
                statusMessage = "Удаляем сессию…"
                render()
                try {
                    repository.logout()
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    profiles = emptyList()
                    session = null
                    isAuthenticated = false
                    statusMessage = "Аккаунт отключён."
                } catch (e: NetSchoolAuthException) {
                    statusMessage = e.message ?: "Не удалось удалить сессию."
                } finally {
                    isLoading = false
                    render()
                }
            }
        }
    }

    private fun render() {
        if (isDestroyed) return
        content.removeAllViews()
        content.addView(
            screenHeader("NetSchool", "Региональная авторизация и профиль ученика") { finish() },
        )
        val region = NetSchoolRegions.supported.single()
        content.addView(card().apply {
            addView(label("Регион", 12f).apply { setTextColor(uiMutedText()) })
            addView(label(region.name, 16f, bold = true, topDp = 4))
            addView(label(statusMessage, 13f, topDp = 12))
        })

        if (isLoading) {
            content.addView(label("Пожалуйста, подожди…", 12f, topDp = 12).apply {
                setTextColor(uiMutedText())
            })
        } else if (isAuthenticated) {
            if (profiles.isNotEmpty() && profiles.none {
                    it.id == session?.selectedProfileId
                }
            ) {
                content.addView(actionButton("Выбрать профиль ученика") { maybeChooseProfile() })
            }
            if (session?.selectedProfileId != null) {
                content.addView(actionButton("Открыть дневник NetSchool") {
                    startActivity(
                        android.content.Intent(this, MainActivity::class.java)
                            .putExtra(MainActivity.EXTRA_SECTION, MainSection.DIARY.ordinal)
                            .addFlags(
                                android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            ),
                    )
                })
            }
            content.addView(actionButton("Отключить аккаунт") { logout() })
        } else if (session != null) {
            content.addView(actionButton("Повторить подключение") { restoreSession() })
            content.addView(actionButton("Войти в другой аккаунт") { beginLogin() })
        } else {
            content.addView(actionButton("Войти через NetSchool / ЕСИА") { beginLogin() })
        }

        content.addView(label(
            "Оценки, итоги, предметы и домашние задания загружаются после выбора профиля.",
            12f,
            topDp = 16,
        ).apply { setTextColor(uiMutedText()) })
    }

    private fun profileStatus(): String {
        val profile = profiles.firstOrNull { it.id == session?.selectedProfileId }
        return when {
            profile != null -> "Подключено: ${profile.displayName}"
            profiles.size == 1 -> "Вход выполнен. Выбираем профиль…"
            profiles.size > 1 -> "Вход выполнен. Выбери профиль ученика."
            else -> "Вход выполнен, профиль ученика не найден."
        }
    }

    companion object {
        private const val REQUEST_NETSCHOOL_LOGIN = 1201
    }
}
