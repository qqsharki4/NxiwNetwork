package com.nxiwnetwork.client

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

object VkTeams {
    private const val TAG = "VkTeams"
    const val SLOT_PREFIX = "vkteams"
    const val WORKERS_PER_SLOT = 9
    const val MIN_WORKERS = 1
    const val MAX_WORKERS = 54

    private const val TEAMS = "https://u.myteam.vmailru.net/api/v149"
    private const val OKCDN = "https://calls.okcdn.ru/fb.do"
    private const val APP_KEY = "CIAPPDKGDIHBABABA"
    private const val WIM_KEY = "ic1zmlWFTdkiTnkL"
    private const val USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val TIMEOUT_MS = 20_000
    private const val PREFS = "vk_teams_creds"
    private const val REUSE_MARGIN_MS = 30 * 60_000L
    private const val MIN_INTERVAL_MS = 1_000L
    private const val LOCKOUT_MS = 60_000L
    private const val ATTEMPTS = 3
    private const val BUDGET = 20
    private const val BUDGET_WINDOW_MS = 10 * 60_000L

    private val mutex = Mutex()
    private val servedThisRun = mutableSetOf<String>()
    private val recent = ArrayDeque<Long>()
    private var lastFetchAt = 0L
    private var lockedUntil = 0L

    fun totalWorkers(workers: Int): Int = workers.coerceIn(MIN_WORKERS, MAX_WORKERS)

    fun slots(workers: Int): List<String> {
        val count = (totalWorkers(workers) + WORKERS_PER_SLOT - 1) / WORKERS_PER_SLOT
        return (1..count).map { "$SLOT_PREFIX$it" }
    }

    fun workersPerSlot(workers: Int): Int {
        val total = totalWorkers(workers)
        val count = slots(workers).size
        return (total + count - 1) / count
    }

    fun isSlot(hash: String): Boolean = hash.startsWith(SLOT_PREFIX)

    suspend fun newRun() = mutex.withLock { servedThisRun.clear() }

    suspend fun credentials(context: Context, slot: String): Result<VkTurnCreds> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (slot !in servedThisRun) {
                loadStored(prefs.getString(slot, null))?.let {
                    servedThisRun.add(slot)
                    return@withLock Result.success(it)
                }
            }
            var lastError: Exception = IllegalStateException("VK Teams: нет ответа")
            for (attempt in 1..ATTEMPTS) {
                waitTurn(attempt)?.let { return@withLock Result.failure(it) }
                val result = runCatching { mint() }
                lastFetchAt = System.currentTimeMillis()
                recent.addLast(lastFetchAt)
                result.onSuccess { (creds, expiresAt) ->
                    prefs.edit().putString(slot, store(creds, expiresAt)).apply()
                    servedThisRun.add(slot)
                    return@withLock Result.success(creds)
                }
                val error = result.exceptionOrNull() as? Exception ?: lastError
                lastError = error
                Log.w(TAG, "attempt $attempt: ${error.message}")
                if (error.message?.contains("rate limit", true) == true) {
                    lockedUntil = System.currentTimeMillis() + LOCKOUT_MS
                    break
                }
            }
            prefs.edit().remove(slot).apply()
            Result.failure(lastError)
        }
    }

    private suspend fun waitTurn(attempt: Int): Exception? {
        val now = System.currentTimeMillis()
        if (lockedUntil > now) {
            return IllegalStateException("VK Teams: пауза после rate limit ещё ${(lockedUntil - now) / 1000} с")
        }
        while (recent.isNotEmpty() && now - recent.first() > BUDGET_WINDOW_MS) recent.removeFirst()
        if (recent.size >= BUDGET) {
            return IllegalStateException("VK Teams: слишком много регистраций за 10 минут")
        }
        val wait = if (attempt > 1) (attempt - 1) * 1_000L else MIN_INTERVAL_MS - (now - lastFetchAt)
        if (wait > 0) delay(wait)
        return null
    }

    private fun mint(): Pair<VkTurnCreds, Long> {
        val deviceId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis() / 1000

        val guest = post(
            "guest", "$TEAMS/rapi/auth/guest", "application/json",
            JSONObject()
                .put("reqId", "78200-$now")
                .put("params", JSONObject().put("name", "Guest").put("scopes", JSONArray().put("calls/probe")))
                .toString()
        )
        val token = find(guest, "token") as? String ?: throw step("guest", guest)
        val sn = find(guest, "sn") as? String ?: throw step("guest", guest)

        val session = post(
            "startSession", "$TEAMS/wim/aim/startSession", FORM,
            form(
                "ts" to now.toString(),
                "a" to token,
                "userSn" to sn,
                "k" to WIM_KEY,
                "view" to "online",
                "clientName" to "webVKTeams",
                "language" to "en-US",
                "deviceId" to deviceId,
                "sessionTimeout" to "2592000",
                "assertCaps" to "094613584C7F11D18222444553540000,0946135C4C7F11D18222444553540000",
                "events" to "myInfo,presence,webrtcMsg"
            )
        )
        val aimsid = find(session, "aimsid") as? String ?: throw step("startSession", session)

        val callsToken = post(
            "getAuthToken", "$TEAMS/rapi/okcalls/getAuthToken", "application/json",
            JSONObject().put("reqId", "10711-$now").put("aimsid", aimsid).toString(),
            mapOf("X-Teams-Aimsid" to aimsid)
        )
        val authToken = find(callsToken, "token") as? String ?: throw step("getAuthToken", callsToken)

        val login = post(
            "anonymLogin", OKCDN, FORM,
            form(
                "method" to "auth.anonymLogin",
                "application_key" to APP_KEY,
                "format" to "JSON",
                "session_data" to JSONObject()
                    .put("version", 3)
                    .put("device_id", deviceId)
                    .put("client_version", "1.1")
                    .put("client_type", "SDK_JS")
                    .put("auth_token", authToken)
                    .toString()
            )
        )
        val sessionKey = find(login, "session_key") as? String ?: throw step("anonymLogin", login)

        val call = post(
            "startConversation", OKCDN, FORM,
            form(
                "method" to "vchat.startConversation",
                "application_key" to APP_KEY,
                "format" to "JSON",
                "session_key" to sessionKey,
                "anonymToken" to authToken,
                "conversationId" to UUID.randomUUID().toString(),
                "isVideo" to "false",
                "protocolVersion" to "6",
                "createJoinLink" to "true"
            )
        )
        val creds = VkApiJoin.parseTurn(find(call, "turn_server") as? JSONObject)
            ?: throw step("startConversation", call)
        val expiresAt = creds.username.substringBefore(':').toLongOrNull()?.times(1000)
            ?: (System.currentTimeMillis() + 8 * 3_600_000L)
        val lifetime = ((expiresAt - System.currentTimeMillis()) / 1000).coerceAtLeast(60).toInt()
        return creds.copy(lifetime = lifetime) to expiresAt
    }

    private fun store(creds: VkTurnCreds, expiresAt: Long): String = JSONObject()
        .put("username", creds.username)
        .put("credential", creds.password)
        .put("urls", JSONArray(creds.urls))
        .put("expires_at", expiresAt)
        .toString()

    private fun loadStored(raw: String?): VkTurnCreds? {
        raw ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val expiresAt = json.getLong("expires_at")
            val left = expiresAt - System.currentTimeMillis()
            if (left < REUSE_MARGIN_MS) return null
            val urls = json.getJSONArray("urls").let { arr -> (0 until arr.length()).map { arr.getString(it) } }
            VkTurnCreds(json.getString("username"), json.getString("credential"), urls, (left / 1000).toInt())
        }.getOrNull()
    }

    private fun find(node: Any?, key: String): Any? {
        when (node) {
            is JSONObject -> {
                val direct = node.opt(key)
                if (direct != null && direct != JSONObject.NULL && direct.toString().isNotEmpty()) return direct
                for (name in node.keys()) find(node.opt(name), key)?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) find(node.opt(i), key)?.let { return it }
        }
        return null
    }

    private const val FORM = "application/x-www-form-urlencoded"

    private fun form(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

    private fun step(name: String, reply: JSONObject): Exception {
        val error = reply.optJSONObject("error")
        val code = error?.optInt("error_code") ?: reply.optInt("error_code")
        val message = error?.optString("error_msg") ?: reply.optString("error_msg")
        val status = reply.optJSONObject("status")?.optInt("code")
            ?: reply.optJSONObject("response")?.optInt("statusCode")
        val detail = listOf(
            code.takeIf { it != 0 }?.toString(),
            message.takeIf { !it.isNullOrBlank() },
            status?.takeIf { it != 0 }?.let { "status $it" }
        ).filterNotNull().joinToString(" ").ifBlank { "неожиданный ответ" }
        return IllegalStateException("VK Teams $name: ${VkApiJoin.scrub(detail).take(120)}")
    }

    private fun post(
        name: String,
        url: String,
        contentType: String,
        body: String,
        headers: Map<String, String> = emptyMap()
    ): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Content-Type", contentType)
            setRequestProperty("Origin", "https://myteam.mail.ru")
            setRequestProperty("Referer", "https://myteam.mail.ru/")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code < 400) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return runCatching { JSONObject(text) }
                .getOrElse { throw IllegalStateException("VK Teams $name: HTTP $code, ответ не JSON") }
        } finally {
            connection.disconnect()
        }
    }
}
