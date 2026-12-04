package ru.lessonwidget

import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class NetSchoolActivity : ThemedActivity() {
    private lateinit var repository: NetSchoolAuthRepository
    private lateinit var content: LinearLayout
    private var webView: WebView? = null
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
            setPadding(dp(18), dp(18), dp(18), dp(24))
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
        webView?.apply {
            stopLoading()
            webChromeClient = null
            webViewClient = WebViewClient()
            destroy()
        }
        webView = null
        super.onDestroy()
    }

    private fun restoreSession() {
        isLoading = true
        statusMessage = "Проверяем сохранённую сессию…"
        render()
        lifecycleScope.launch {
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
                statusMessage = e.message ?: "Не удалось восстановить сессию."
            } finally {
                isLoading = false
                render()
            }
        }
    }

    private fun beginLogin() {
        val region = NetSchoolRegions.supported.single()
        isLoading = false
        isAuthenticated = false
        statusMessage = "Войди на странице регионального портала."
        val loginView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.safeBrowsingEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val url = request?.url?.toString() ?: return true
                    if (request.url.scheme.equals("irtech", ignoreCase = true)) {
                        val deviceCode = parseNetSchoolDeviceCode(url)
                        if (deviceCode == null) {
                            statusMessage = "Портал вернул некорректный callback. Попробуй войти снова."
                            webView?.visibility = View.GONE
                            render()
                        } else {
                            onDeviceCode(deviceCode)
                        }
                        return true
                    }
                    return !request.url.scheme.equals("https", ignoreCase = true)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: android.webkit.WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) {
                        statusMessage = "Не удалось загрузить страницу входа. Проверь интернет и повтори."
                        render()
                    }
                }
            }
        }
        webView = loginView
        render()
        loginView.loadUrl(region.baseUrl + "authorize/login?mobile")
    }

    private fun onDeviceCode(deviceCode: Int) {
        webView?.visibility = View.GONE
        isLoading = true
        statusMessage = "Проверяем вход…"
        render()
        lifecycleScope.launch {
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
                webView?.apply {
                    stopLoading()
                    destroy()
                }
                webView = null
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
        AlertDialog.Builder(this)
            .setTitle("Выбери профиль ученика")
            .setItems(profiles.map(NetSchoolProfile::displayName).toTypedArray()) { _, index ->
                selectProfile(profiles[index])
            }
            .setOnCancelListener {
                statusMessage = "Вход выполнен. Выбери профиль ученика, чтобы продолжить."
                render()
            }
            .show()
    }

    private fun selectProfile(profile: NetSchoolProfile) {
        isLoading = true
        statusMessage = "Сохраняем профиль…"
        render()
        lifecycleScope.launch {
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
        AlertDialog.Builder(this)
            .setTitle("Отключить NetSchool?")
            .setMessage("Сохранённые токены будут удалены с устройства.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Отключить") { _, _ ->
                lifecycleScope.launch {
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
            .show()
    }

    private fun render() {
        content.removeAllViews()
        content.addView(screenHeader("NetSchool", "Региональная авторизация и профиль ученика"))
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
            content.addView(actionButton("Отключить аккаунт") { logout() })
        } else {
            content.addView(actionButton("Войти через NetSchool / ЕСИА") { beginLogin() })
        }

        webView?.takeIf { it.parent == null }?.let { loginView ->
            content.addView(loginView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(560),
            ).apply {
                topMargin = dp(12)
            })
            content.addView(actionButton("Отмена") {
                loginView.stopLoading()
                loginView.destroy()
                webView = null
                statusMessage = "Вход отменён."
                render()
            })
        }
        content.addView(label(
            "Подключение пока используется только для входа и выбора профиля. " +
                "Оценки и домашние задания ещё не синхронизируются.",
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
}
