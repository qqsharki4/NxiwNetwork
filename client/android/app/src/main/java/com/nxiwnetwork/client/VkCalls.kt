package com.nxiwnetwork.client

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

enum class VkCallState {
    ALIVE,
    ENDED,
    UNKNOWN
}

object VkCalls {
    private const val TAG = "VkCalls"
    private const val API_HOST = "https://api.vk.ru/method"
    private const val API_VERSION = "5.199"
    private const val WEB_APP_ID = "6287487"
    private const val TIMEOUT_MS = 8_000
    private const val TOKEN_TTL_MS = 30 * 60_000L
    private const val TOKEN_RETRY_MS = 5 * 60_000L

    @Volatile private var cachedToken: String? = null
    @Volatile private var cachedTokenAt = 0L
    @Volatile private var tokenFailedAt = 0L
    private val endedCalls = ConcurrentHashMap.newKeySet<String>()

    fun resetSession() {
        cachedToken = null
        cachedTokenAt = 0L
        tokenFailedAt = 0L
    }

    fun markEnded(hash: String) {
        endedCalls.add(hash)
    }

    fun forget(hashes: Collection<String>) {
        endedCalls.removeAll(hashes.toSet())
    }

    suspend fun check(context: Context, hash: String): VkCallState = withContext(Dispatchers.IO) {
        if (hash in endedCalls) return@withContext VkCallState.ENDED
        if (!VkAuthWebViewManager.hasSession()) return@withContext VkCallState.UNKNOWN
        val token = token(context.applicationContext) ?: return@withContext VkCallState.UNKNOWN
        val state = runCatching {
            classify(
                get(
                    "$API_HOST/messages.getCallPreview?v=$API_VERSION" +
                        "&access_token=${encode(token)}" +
                        "&link=${encode("https://vk.com/call/join/$hash")}"
                )
            )
        }.getOrElse {
            Log.w(TAG, "getCallPreview: ${it.javaClass.simpleName}")
            VkCallState.UNKNOWN
        }
        if (state == VkCallState.ENDED) endedCalls.add(hash)
        state
    }

    suspend fun createCalls(context: Context, count: Int): Result<List<String>> = withContext(Dispatchers.IO) {
        if (!VkAuthWebViewManager.hasSession()) {
            return@withContext Result.failure(IllegalStateException("Сначала войдите в аккаунт VK"))
        }
        val token = token(context.applicationContext)
            ?: return@withContext Result.failure(IllegalStateException("Не удалось получить токен VK. Войдите в VK заново."))
        val hashes = mutableListOf<String>()
        try {
            repeat(count) { index ->
                if (index > 0) delay(2_000)
                hashes.add(startCallWithRetry(token))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (hashes.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("VK не создал звонок: ${e.message}"))
            }
        }
        Result.success(hashes)
    }

    private suspend fun startCallWithRetry(token: String): String {
        val pauses = longArrayOf(4_000, 8_000)
        var attempt = 0
        while (true) {
            try {
                return startCall(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val retryable = e.message?.contains("Internal server error", ignoreCase = true) == true
                if (!retryable || attempt >= pauses.size) throw e
                delay(pauses[attempt++])
            }
        }
    }

    private fun startCall(token: String): String {
        val json = JSONObject(get("$API_HOST/calls.start?v=$API_VERSION&access_token=${encode(token)}"))
        json.optJSONObject("error")?.let {
            throw IllegalStateException(it.optString("error_msg", "ошибка VK API"))
        }
        val link = json.optJSONObject("response")?.optString("join_link").orEmpty()
        val hash = normalizeVkHashInput(link)
        if (hash.length < 16) throw IllegalStateException("VK вернул некорректную ссылку на звонок")
        return hash
    }

    private fun classify(body: String): VkCallState {
        val json = JSONObject(body)
        val error = json.optJSONObject("error")
        if (error == null) {
            return if (json.has("response")) VkCallState.ALIVE else VkCallState.UNKNOWN
        }
        val code = error.optInt("error_code")
        val message = error.optString("error_msg")
        if (code == 5) {
            cachedToken = null
            return VkCallState.UNKNOWN
        }
        val ended = code == 951 || code == 954 || code in 9000..9004 ||
            message.contains("call not found", true) ||
            message.contains("finished", true) ||
            message.contains("ended", true)
        return if (ended) VkCallState.ENDED else VkCallState.UNKNOWN
    }

    @Synchronized
    private fun token(context: Context): String? {
        val now = System.currentTimeMillis()
        cachedToken?.let { if (now - cachedTokenAt < TOKEN_TTL_MS) return it }
        if (now - tokenFailedAt < TOKEN_RETRY_MS) return null
        val fresh = runCatching { webToken(context) }
            .onFailure { Log.w(TAG, "web_token: ${it.javaClass.simpleName}") }
            .getOrNull()
        if (fresh != null) {
            cachedToken = fresh
            cachedTokenAt = System.currentTimeMillis()
        } else {
            tokenFailedAt = System.currentTimeMillis()
        }
        return fresh
    }

    private fun webToken(context: Context): String? {
        val userAgent = WebSettings.getDefaultUserAgent(context)
        for (domain in listOf("vk.ru", "vk.com")) {
            val cookies = CookieManager.getInstance().getCookie("https://login.$domain/").orEmpty()
            if (cookies.isBlank()) continue
            val connection = open("https://login.$domain/?act=web_token")
            try {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                connection.setRequestProperty("Cookie", cookies)
                connection.setRequestProperty("User-Agent", userAgent)
                connection.setRequestProperty("Origin", "https://$domain")
                connection.setRequestProperty("Referer", "https://$domain/")
                connection.outputStream.use {
                    it.write("version=1&app_id=$WEB_APP_ID&access_token=".toByteArray(Charsets.UTF_8))
                }
                val token = JSONObject(read(connection)).optJSONObject("data")?.optString("access_token")
                if (!token.isNullOrBlank()) return token
            } finally {
                connection.disconnect()
            }
        }
        return null
    }

    private fun get(url: String): String {
        val connection = open(url)
        return try {
            read(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection {
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = false
        }
    }

    private fun read(connection: HttpURLConnection): String {
        val stream = if (connection.responseCode < 400) connection.inputStream else connection.errorStream
        return stream?.bufferedReader()?.use { it.readText() }.orEmpty()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
