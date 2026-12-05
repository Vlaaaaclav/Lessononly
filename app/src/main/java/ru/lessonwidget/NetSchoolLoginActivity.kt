package ru.lessonwidget

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import ru.lessonwidget.ui.LessonlyMaterialTheme
import ru.lessonwidget.ui.NetSchoolLoginScreen
import ru.lessonwidget.ui.lessonlyPalette

internal const val EXTRA_NETSCHOOL_DEVICE_CODE = "ru.lessonwidget.NETSCHOOL_DEVICE_CODE"

class NetSchoolLoginActivity : ThemedActivity() {
    private val viewModel: NetSchoolLoginViewModel by viewModels()
    private lateinit var webView: WebView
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
                viewModel.showError("Не удалось загрузить страницу входа. Проверь интернет и повтори.")
            }
        }

        override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            errorResponse: android.webkit.WebResourceResponse?,
        ) {
            if (request?.isForMainFrame == true) {
                viewModel.showError("Портал входа ответил HTTP ${errorResponse?.statusCode ?: "ошибкой"}.")
            }
        }

        override fun onReceivedSslError(
            view: WebView?,
            handler: android.webkit.SslErrorHandler?,
            error: android.net.http.SslError?,
        ) {
            handler?.cancel()
            viewModel.showError("Не удалось проверить защищённое соединение с порталом.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = createLoginWebView()
        val restored = savedInstanceState?.let { webView.restoreState(it) != null } == true
        setContent {
            LessonlyMaterialTheme(lessonlyPalette()) {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                NetSchoolLoginScreen(
                    state = state,
                    webView = webView,
                    onBack = ::finish,
                    onRetry = ::retryLoginPage,
                )
            }
        }

        if (!restored) {
            val region = NetSchoolRegions.supported.single()
            webView.loadUrl(region.baseUrl + "authorize/login?mobile")
        }
        viewModel.startTimeout(LOGIN_TIMEOUT_MILLIS)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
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
                viewModel.showError("Портал вернул некорректный callback. Попробуй войти снова.")
            } else if (!callbackHandled) {
                callbackHandled = true
                viewModel.markLoginCompleted()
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
            viewModel.showError("Портал попытался открыть небезопасный адрес. Вход остановлен.")
            return true
        }
        return false
    }

    private fun retryLoginPage() {
        callbackHandled = false
        viewModel.beginAttempt()
        webView.reload()
        viewModel.startTimeout(LOGIN_TIMEOUT_MILLIS)
    }

    companion object {
        private const val LOGIN_TIMEOUT_MILLIS = 120_000L
    }
}
