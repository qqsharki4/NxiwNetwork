package com.nxiwnetwork.client

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class VkTurnCreds(
    val username: String,
    val password: String,
    val urls: List<String>,
    val lifetime: Int
) {
    fun toCorePayload(): String {
        val json = JSONObject()
            .put("username", username)
            .put("credential", password)
            .put("urls", JSONArray(urls))
            .put("lifetime", lifetime)
        return Base64.encodeToString(json.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }
}

class VkAuthCancelledException : Exception("Вход в VK отменён")

class VkCallNotFoundException : Exception("call not found")

internal class VkAuthRequest(
    val id: Int,
    val hash: String?,
    val result: CompletableDeferred<Result<VkTurnCreds?>> = CompletableDeferred()
)

object VkAuthWebViewManager {
    private const val TAG = "VkAuthWV"
    private const val AUTH_TIMEOUT_MS = 5 * 60_000L
    private const val SILENT_AUTH_TIMEOUT_MS = 22_000L
    private const val NOTIFICATION_ID = 9002
    private const val CHANNEL_ID = "vk_auth_channel"
    private const val JS_BRIDGE = "NxiwVkAuth"
    const val EXTRA_REQUEST_ID = "requestId"

    private val sessionHosts = listOf(
        "https://vk.com",
        "https://vk.ru",
        "https://m.vk.com",
        "https://m.vk.ru",
        "https://id.vk.com",
        "https://id.vk.ru"
    )

    private val loginUrls = listOf(
        "https://m.vk.ru/login",
        "https://m.vk.ru/",
        "https://vk.ru/login"
    )

    private val authMutex = Mutex()
    private val requestIds = AtomicInteger()
    private val pending = AtomicReference<VkAuthRequest?>(null)
    private var pendingIntent: Intent? = null
    internal var activeActivity: VkAuthActivity? = null

    val isAuthPending: Boolean
        get() = authMutex.isLocked

    fun hasSession(): Boolean {
        val cookies = CookieManager.getInstance()
        return sessionHosts
            .mapNotNull { cookies.getCookie(it) }
            .flatMap { it.split(";") }
            .map { it.trim() }
            .any { it.startsWith("remixsid=") && it.length >= "remixsid=".length + 8 }
    }

    fun logout() {
        VkCalls.resetSession()
        val cookies = CookieManager.getInstance()
        cookies.removeAllCookies(null)
        cookies.flush()
    }

    suspend fun login(context: Context): Result<Unit> = withContext(Dispatchers.Main) {
        authMutex.withLock {
            runVisible(context.applicationContext, null).map { }.onSuccess { VkCalls.resetSession() }
        }
    }

    suspend fun authenticate(
        context: Context,
        hash: String,
        allowInteractive: Boolean
    ): Result<VkTurnCreds> = withContext(Dispatchers.Main) {
        authMutex.withLock {
            val appContext = context.applicationContext
            if (hasSession()) {
                val state = VkCalls.check(appContext, hash)
                if (state == VkCallState.ENDED) {
                    return@withLock Result.failure(VkCallNotFoundException())
                }
                val api = VkApiJoin.join(appContext, hash)
                if (api.isSuccess || api.exceptionOrNull() is VkCallNotFoundException) {
                    return@withLock api
                }
                var silent = joinSilently(appContext, hash)
                if (state == VkCallState.ALIVE && silent.isFailure && silent.exceptionOrNull() !is VkCallNotFoundException) {
                    silent = joinSilently(appContext, hash)
                }
                if (silent.isSuccess || silent.exceptionOrNull() is VkCallNotFoundException || !allowInteractive) {
                    return@withLock silent
                }
            }
            runVisible(appContext, hash).mapCatching { it ?: throw IllegalStateException("TURN не получены") }
        }
    }

    fun checkAndShowPending(context: Context) {
        val intent = pendingIntent
        if (intent != null && activeActivity == null) {
            context.startActivity(intent)
        }
    }

    internal fun request(id: Int): VkAuthRequest? = pending.get()?.takeIf { it.id == id }

    internal fun complete(id: Int, result: Result<VkTurnCreds?>) {
        request(id)?.result?.complete(result)
    }

    private suspend fun runVisible(context: Context, hash: String?): Result<VkTurnCreds?> {
        val request = VkAuthRequest(requestIds.incrementAndGet(), hash)
        pending.set(request)
        val intent = Intent(context, VkAuthActivity::class.java).apply {
            putExtra(EXTRA_REQUEST_ID, request.id)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        }
        pendingIntent = intent
        return try {
            if (MainActivity.isForeground) {
                context.startActivity(intent)
            } else {
                showNotification(context, intent)
            }
            withTimeoutOrNull(AUTH_TIMEOUT_MS) { request.result.await() }
                ?: Result.failure(IllegalStateException("Таймаут входа в VK"))
        } finally {
            pending.compareAndSet(request, null)
            pendingIntent = null
            notificationManager(context).cancel(NOTIFICATION_ID)
            activeActivity?.finish()
            activeActivity = null
        }
    }

    private suspend fun joinSilently(context: Context, hash: String): Result<VkTurnCreds> {
        val result = CompletableDeferred<Result<VkTurnCreds>>()
        var webView: WebView? = null
        return try {
            val view = WebView(context)
            webView = view
            val session = VkCallSession(hash) { result.complete(it) }
            configure(view, 0)
            session.attach(view)
            view.webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                    session.onPageStarted(view)
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    session.onPageFinished(view)
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    return isAppLink(request.url.toString())
                }
            }
            view.webChromeClient = WebChromeClient()
            val host = MainActivity.currentActivity?.get()?.findViewById<ViewGroup>(android.R.id.content)
            if (host != null) {
                view.alpha = 0.01f
                view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                host.addView(view, 0, FrameLayout.LayoutParams(360, 640))
            } else {
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY)
                )
                view.layout(0, 0, 360, 640)
            }
            view.onResume()
            view.loadUrl(session.currentUrl(), headers())
            try {
                withTimeoutOrNull(SILENT_AUTH_TIMEOUT_MS) { result.await() }
                    ?: Result.failure(IllegalStateException("Тихий вход: таймаут"))
            } finally {
                session.close()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Silent join failed: ${e.message}")
            Result.failure(e)
        } finally {
            webView?.let { destroy(it) }
        }
    }

    internal fun loginUrl(attempt: Int): String = loginUrls[attempt.coerceIn(0, loginUrls.lastIndex)]

    internal fun hasLoginFallback(attempt: Int): Boolean = attempt < loginUrls.lastIndex

    internal fun headers(): Map<String, String> = mapOf(
        "Accept-Language" to "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7"
    )

    internal fun isAppLink(url: String): Boolean = url.startsWith("intent://") || url.startsWith("vk://")

    internal fun bridgeName(): String = JS_BRIDGE

    @SuppressLint("SetJavaScriptEnabled")
    internal fun configure(webView: WebView, loginAttempt: Int) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            cacheMode = WebSettings.LOAD_DEFAULT
            javaScriptCanOpenWindowsAutomatically = true
            userAgentString = if (loginAttempt >= loginUrls.lastIndex) {
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            } else {
                WebSettings.getDefaultUserAgent(webView.context)
            }
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
    }

    internal fun destroy(webView: WebView) {
        runCatching {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.removeJavascriptInterface(JS_BRIDGE)
            webView.webViewClient = WebViewClient()
            webView.webChromeClient = null
            webView.destroy()
        }
    }

    private fun notificationManager(context: Context): NotificationManager {
        return context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    private fun showNotification(context: Context, intent: Intent) {
        val manager = notificationManager(context)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Вход в VK", NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            context, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancel = PendingIntent.getBroadcast(
            context, 3, Intent(context, VkAuthCancelReceiver::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Требуется вход в VK")
                .setContentText("Нажмите, чтобы продолжить подключение.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(0, "Отменить и выключить", cancel)
                .build()
        )
    }

    internal fun cancelByUser() {
        pending.get()?.result?.complete(Result.failure(VkAuthCancelledException()))
    }
}

internal class VkCallSession(
    private val hash: String,
    private val onResult: (Result<VkTurnCreds>) -> Unit
) {
    private val scope = MainScope()
    private var clickJob: Job? = null
    private var urlIndex = 0
    private val urls = listOf(
        "https://m.vk.ru/call/join/$hash",
        "https://vk.ru/call/join/$hash",
        "https://m.vk.com/call/join/$hash",
        "https://vk.com/call/join/$hash"
    )

    fun currentUrl(): String = urls[urlIndex]

    fun attach(webView: WebView) {
        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun onTurnServer(json: String) {
                parseTurnServer(json)?.let { onResult(Result.success(it)) }
            }
        }, VkAuthWebViewManager.bridgeName())
    }

    fun onPageStarted(webView: WebView) {
        clickJob?.cancel()
        webView.evaluateJavascript(INTERCEPTOR_JS, null)
    }

    fun onPageFinished(webView: WebView) {
        webView.evaluateJavascript(INTERCEPTOR_JS, null)
        webView.evaluateJavascript(PAGE_404_JS) { found ->
            if (found != "true") return@evaluateJavascript
            if (urlIndex < urls.lastIndex) {
                urlIndex++
                webView.loadUrl(currentUrl(), VkAuthWebViewManager.headers())
            } else {
                onResult(Result.failure(VkCallNotFoundException()))
            }
        }
        clickJob?.cancel()
        clickJob = scope.launch {
            for (pause in CLICK_DELAYS_MS) {
                delay(pause)
                webView.evaluateJavascript(AUTO_JOIN_JS, null)
            }
        }
    }

    fun close() {
        clickJob?.cancel()
    }

    private fun parseTurnServer(json: String): VkTurnCreds? = runCatching {
        val data = JSONObject(json)
        val urlArray = data.optJSONArray("urls") ?: JSONArray()
        val turnUrls = (0 until urlArray.length()).map { urlArray.optString(it) }.filter { it.isNotBlank() }
        val user = data.optString("username")
        val password = data.optString("credential")
        if (user.isBlank() || password.isBlank() || turnUrls.isEmpty()) {
            null
        } else {
            VkTurnCreds(user, password, turnUrls, data.optInt("lifetime", 0))
        }
    }.getOrNull()

    private companion object {
        val CLICK_DELAYS_MS = longArrayOf(300, 700, 1000, 1000, 1500, 1500, 2000, 2000, 3000, 3000)

        val INTERCEPTOR_JS = """
            (function() {
                if (window.__nxiw_vk_auth) return;
                window.__nxiw_vk_auth = true;

                function emit(text) {
                    if (!text || text.indexOf('turn_server') === -1) return;
                    try {
                        var data = JSON.parse(text);
                        var server = data.turn_server || (data.response && data.response.turn_server);
                        if (server && server.username && server.credential && server.urls) {
                            window.NxiwVkAuth.onTurnServer(JSON.stringify(server));
                        }
                    } catch (e) {}
                }

                var originalFetch = window.fetch;
                window.fetch = async function() {
                    var response = await originalFetch.apply(this, arguments);
                    try { emit(await response.clone().text()); } catch (e) {}
                    return response;
                };

                var originalSend = XMLHttpRequest.prototype.send;
                XMLHttpRequest.prototype.send = function() {
                    var xhr = this;
                    xhr.addEventListener('load', function() {
                        try { emit(xhr.responseText); } catch (e) {}
                    });
                    return originalSend.apply(this, arguments);
                };
            })();
        """.trimIndent()

        val AUTO_JOIN_JS = """
            (function() {
                if (window.__nxiw_join_clicked && Date.now() - window.__nxiw_join_clicked < 2200) return;
                var rejected = ['открыть в приложении', 'open in app', 'open in the', 'vk звонки', 'скачать приложение'];
                var wanted = [
                    ['продолжить в браузере', 100], ['continue in browser', 100],
                    ['присоединиться', 90], ['join', 90],
                    ['войти в звонок', 50], ['продолжить', 40], ['continue', 40]
                ];
                var nodes = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
                var best = null;
                var bestScore = 0;
                nodes.forEach(function(node) {
                    var text = (node.innerText || node.value || node.getAttribute('aria-label') || '')
                        .replace(/\s+/g, ' ').trim().toLowerCase();
                    if (!text || text.length > 60) return;
                    if (rejected.some(function(phrase) { return text.indexOf(phrase) !== -1; })) return;
                    wanted.forEach(function(entry) {
                        var score = text === entry[0] ? entry[1] : (text.indexOf(entry[0]) !== -1 ? entry[1] - 10 : 0);
                        if (score > bestScore) {
                            best = node;
                            bestScore = score;
                        }
                    });
                });
                if (!best) return;
                window.__nxiw_join_clicked = Date.now();
                best.click();
            })();
        """.trimIndent()

        val PAGE_404_JS = """
            (function() {
                var text = document.body ? document.body.innerText : '';
                return text.indexOf('Такой страницы нет') !== -1 || text.indexOf('Страница не найдена') !== -1;
            })();
        """.trimIndent()
    }
}

class VkAuthActivity : ComponentActivity() {
    private var requestId = 0
    private var webView: WebView? = null
    private var session: VkCallSession? = null
    private var awaitingLogin = false
    private var loginAttempt = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestId = intent.getIntExtra(VkAuthWebViewManager.EXTRA_REQUEST_ID, 0)
        val request = VkAuthWebViewManager.request(requestId)
        if (request == null) {
            finish()
            return
        }
        VkAuthWebViewManager.activeActivity = this

        session = request.hash?.let { hash ->
            VkCallSession(hash) { result ->
                runOnUiThread {
                    VkAuthWebViewManager.complete(requestId, result)
                    finish()
                }
            }
        }
        awaitingLogin = session == null || !VkAuthWebViewManager.hasSession()
        val title = if (awaitingLogin) "Войдите в аккаунт VK" else "Вход в звонок VK"

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val view = webView
                if (view != null && view.canGoBack()) view.goBack() else finish()
            }
        })

        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                title,
                                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            IconButton(onClick = { finish() }) {
                                Icon(Icons.Default.Close, contentDescription = "Закрыть")
                            }
                        }
                        AndroidView(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            factory = { context -> createWebView(context) }
                        )
                    }
                }
            }
        }
    }

    private fun createWebView(context: Context): WebView {
        val view = WebView(context)
        webView = view
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        VkAuthWebViewManager.configure(view, loginAttempt)
        session?.attach(view)
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                if (!awaitingLogin) session?.onPageStarted(view)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (awaitingLogin) {
                    checkLogin(view, url)
                    retryBrokenLogin(view)
                } else {
                    session?.onPageFinished(view)
                }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                if (awaitingLogin) checkLogin(view, url)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return VkAuthWebViewManager.isAppLink(request.url.toString())
            }
        }
        view.webChromeClient = WebChromeClient()
        val startUrl = if (awaitingLogin) {
            VkAuthWebViewManager.loginUrl(loginAttempt)
        } else {
            session?.currentUrl() ?: VkAuthWebViewManager.loginUrl(loginAttempt)
        }
        view.loadUrl(startUrl, VkAuthWebViewManager.headers())
        return view
    }

    private fun checkLogin(view: WebView, url: String?) {
        if (!awaitingLogin || !VkAuthWebViewManager.hasSession()) return
        val address = url.orEmpty().lowercase()
        val onLoginPage = (address.contains("id.vk.") && (address.contains("auth") || address.contains("login"))) ||
            address.substringBefore('?').endsWith("/login")
        if (onLoginPage) return
        awaitingLogin = false
        CookieManager.getInstance().flush()
        val call = session
        if (call == null) {
            VkAuthWebViewManager.complete(requestId, Result.success(null))
            finish()
        } else {
            view.loadUrl(call.currentUrl(), VkAuthWebViewManager.headers())
        }
    }

    private fun retryBrokenLogin(view: WebView) {
        view.evaluateJavascript(
            "(function(){return !!document.body && document.body.innerText.toLowerCase().indexOf('unknown method') !== -1;})();"
        ) { broken ->
            if (broken != "true" || !awaitingLogin || !VkAuthWebViewManager.hasLoginFallback(loginAttempt)) {
                return@evaluateJavascript
            }
            loginAttempt++
            VkAuthWebViewManager.configure(view, loginAttempt)
            view.loadUrl(VkAuthWebViewManager.loginUrl(loginAttempt), VkAuthWebViewManager.headers())
        }
    }

    override fun onDestroy() {
        session?.close()
        webView?.let { VkAuthWebViewManager.destroy(it) }
        webView = null
        if (isFinishing) {
            VkAuthWebViewManager.complete(requestId, Result.failure(VkAuthCancelledException()))
        }
        if (VkAuthWebViewManager.activeActivity === this) {
            VkAuthWebViewManager.activeActivity = null
        }
        super.onDestroy()
    }
}

class VkAuthCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        VkAuthWebViewManager.cancelByUser()
        TunnelManager.stop()
    }
}
