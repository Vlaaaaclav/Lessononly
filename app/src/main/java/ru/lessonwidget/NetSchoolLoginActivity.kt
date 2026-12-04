package ru.lessonwidget

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val EXTRA_NETSCHOOL_DEVICE_CODE = "ru.lessonwidget.NETSCHOOL_DEVICE_CODE"

class NetSchoolLoginActivity : ThemedActivity() {
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var webView: WebView
    private lateinit var statusLabel: TextView
    private lateinit var retryButton: Button
    private var loginTimeoutJob: Job? = null
    private var callbackHandled = false

    private val loginWebViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean = handleLoginNavigation(request?.url?.toString())

        @Suppress("DEPRECATION")
        override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
            handleLoginNavigation(url)

        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
            if (url?.startsWith("irtech:", ignoreCase = true) == true) {
                handleLoginNavigation(url)
                view?.stopLoading()
            }
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: android.webkit.WebResourceError?,
        ) {
            if (request?.isForMainFrame == true) {
                showError("Не удалось загрузить страницу входа. Проверь интернет и повтори.")
            }
        }

        override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            errorResponse: android.webkit.WebResourceResponse?,
        ) {
            if (request?.isForMainFrame == true) {
                showError("Портал входа ответил HTTP ${errorResponse?.statusCode ?: "ошибкой"}.")
            }
        }

        override fun onReceivedSslError(
            view: WebView?,
            handler: android.webkit.SslErrorHandler?,
            error: android.net.http.SslError?,
        ) {
            handler?.cancel()
            showError("Не удалось проверить защищённое соединение с порталом.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            setBackgroundColor(uiBackground())
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(
                label("Вход через NetSchool / ЕСИА", 18f, bold = true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(actionButton("Отмена") { finish() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            })
        }
        root.addView(toolbar)

        statusLabel = label("Выполни вход на странице NetSchool или Госуслуг.", 13f, topDp = 4)
            .apply { setTextColor(uiMutedText()) }
        root.addView(statusLabel)

        webView = createLoginWebView()
        root.addView(webView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f,
        ).apply {
            topMargin = dp(8)
        })

        retryButton = actionButton("Перезагрузить страницу") { retryLoginPage() }.apply {
            visibility = View.GONE
        }
        root.addView(retryButton)
        setContentView(root)

        val restored = savedInstanceState?.let { webView.restoreState(it) != null } == true
        if (!restored) {
            val region = NetSchoolRegions.supported.single()
            webView.loadUrl(region.baseUrl + "authorize/login?mobile")
        }
        startLoginTimeout()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        loginTimeoutJob?.cancel()
        activityScope.cancel()
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }

    private fun createLoginWebView(): WebView = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.loadsImagesAutomatically = true
        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.safeBrowsingEnabled = true
        webViewClient = loginWebViewClient
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    }

    private fun handleLoginNavigation(rawUrl: String?): Boolean {
        val url = rawUrl ?: return true
        val uri = android.net.Uri.parse(url)
        if (uri.scheme?.equals("irtech", ignoreCase = true) == true) {
            val deviceCode = parseNetSchoolDeviceCode(url)
            if (deviceCode == null) {
                showError("Портал вернул некорректный callback. Попробуй войти снова.")
            } else if (!callbackHandled) {
                callbackHandled = true
                loginTimeoutJob?.cancel()
                setResult(
                    RESULT_OK,
                    Intent().putExtra(EXTRA_NETSCHOOL_DEVICE_CODE, deviceCode),
                )
                finish()
            }
            return true
        }
        if (url == "about:blank") return false
        if (!isAllowedNetSchoolAuthNavigation(url)) {
            showError("Портал попытался открыть небезопасный адрес. Вход остановлен.")
            return true
        }
        return false
    }

    private fun startLoginTimeout() {
        loginTimeoutJob?.cancel()
        loginTimeoutJob = activityScope.launch {
            delay(LOGIN_TIMEOUT_MILLIS)
            if (!callbackHandled) {
                showError("Портал не завершил вход и не вернул callback. " +
                    "Проверь интернет или перезагрузи страницу.")
            }
        }
    }

    private fun retryLoginPage() {
        callbackHandled = false
        statusLabel.text = "Выполни вход на странице NetSchool или Госуслуг."
        retryButton.visibility = View.GONE
        webView.reload()
        startLoginTimeout()
    }

    private fun showError(message: String) {
        statusLabel.text = message
        retryButton.visibility = View.VISIBLE
    }

    companion object {
        private const val LOGIN_TIMEOUT_MILLIS = 120_000L
    }
}
