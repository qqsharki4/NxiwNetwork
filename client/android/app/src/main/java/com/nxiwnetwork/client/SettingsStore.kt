package com.nxiwnetwork.client

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    
    companion object {
        private val Context.dataStore by preferencesDataStore("settings")
        private val PEER = stringPreferencesKey("peer")
        private val VK_HASHES = stringPreferencesKey("vk_hashes")
        private val SECONDARY_VK_HASH = stringPreferencesKey("secondary_vk_hash")
        private val WORKERS_PER_HASH = intPreferencesKey("workers_per_hash")
        private val PROTOCOL = stringPreferencesKey("protocol")
        private val LISTEN_PORT = intPreferencesKey("listen_port")
        private val LISTEN_PORT_MODE = stringPreferencesKey("listen_port_mode")
        private val LISTEN_PORT_FALLBACK = booleanPreferencesKey("listen_port_fallback")
        private val SNI = stringPreferencesKey("sni")
        private val USER_AGENT = stringPreferencesKey("user_agent")
        private val DEPLOY_IP = stringPreferencesKey("deploy_ip")
        private val DEPLOY_LOGIN = stringPreferencesKey("deploy_login")
        private val DEPLOY_PASSWORD = stringPreferencesKey("deploy_password")
        private val DEPLOY_SSH_PORT = stringPreferencesKey("deploy_ssh_port")
        private val EXCLUDED_APPS = stringPreferencesKey("excluded_apps")
        private val ROUTING_ENABLED = booleanPreferencesKey("routing_enabled")
        private val SHOW_SYSTEM_APPS = booleanPreferencesKey("show_system_apps")
        private val CONNECTION_PASSWORD = stringPreferencesKey("connection_password")
        private val DEPLOY_MAIN_PASSWORD = stringPreferencesKey("deploy_main_password")
        private val DEPLOY_ADMIN_ID = stringPreferencesKey("deploy_admin_id")
        private val DEPLOY_BOT_TOKEN = stringPreferencesKey("deploy_bot_token")
        private val CAPTCHA_MODE = stringPreferencesKey("captcha_mode") 
        private val CAPTCHA_SOLVE_METHOD = stringPreferencesKey("captcha_solve_method") 
        private val IS_WHITELIST = booleanPreferencesKey("is_whitelist")
        private val THEME_MODE = stringPreferencesKey("theme_mode") 
        private val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color") 
        private val SAVED_SERVERS = stringPreferencesKey("saved_servers_list")
        private val SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
        private val AUTO_CONNECT_ON_BOOT = booleanPreferencesKey("auto_connect_boot")
        private val CUSTOM_DNS = stringPreferencesKey("custom_dns")
        private val WRAP_TRANSPORT = booleanPreferencesKey("wrap_transport")
        private val OBFS_MODE = stringPreferencesKey("obfs_mode")
        private val TRAFFIC_FINGERPRINT = stringPreferencesKey("traffic_fingerprint")
        private val WIFI_HIGH_PERFORMANCE = booleanPreferencesKey("wifi_high_performance")
        private val CLIENT_KEEPALIVE_SECONDS = intPreferencesKey("client_keepalive_seconds")
        private val CORE_BACKEND = stringPreferencesKey("core_backend")
        private val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
        private val UPDATE_SKIPPED_BY_CHANNEL = stringPreferencesKey("update_skipped_by_channel")
        private val UPDATE_LATER_UNTIL_BY_CHANNEL = stringPreferencesKey("update_later_until_by_channel")
        private val REMOTE_CHANGELOG_SEEN_BY_CHANNEL = stringPreferencesKey("remote_changelog_seen_by_channel")
        private val STARTUP_CHANGELOG_SEEN_BY_CHANNEL = stringPreferencesKey("startup_changelog_seen_by_channel")
        private val LAST_INSTALLED_VERSION_BY_CHANNEL = stringPreferencesKey("last_installed_version_by_channel")
        private val UPDATE_LAST_STATUS = stringPreferencesKey("update_last_status")
        private val UPDATE_LAST_CHECK_AT = stringPreferencesKey("update_last_check_at")
        private val UPDATE_RATE_LIMIT_UNTIL = stringPreferencesKey("update_rate_limit_until")
        private val UPDATE_AVAILABLE_CACHE = stringPreferencesKey("update_available_cache")
        private val DIAGNOSTICS_ENABLED = booleanPreferencesKey("diagnostics_enabled")
        private val DIAGNOSTICS_PROCESS_METRICS = booleanPreferencesKey("diagnostics_process_metrics")
        private val DIAGNOSTICS_TRAFFIC_METRICS = booleanPreferencesKey("diagnostics_traffic_metrics")
        private val DIAGNOSTICS_BATTERY_METRICS = booleanPreferencesKey("diagnostics_battery_metrics")
        private val DASHBOARD_WIDGETS = stringPreferencesKey("dashboard_widgets")
        private val DASHBOARD_NODE_WIDGET_MIGRATED = booleanPreferencesKey("dashboard_node_widget_migrated")
        private val CORE_TRAFFIC_METRICS_UI = booleanPreferencesKey("core_traffic_metrics_ui")
        private val PING_METRICS_UI = booleanPreferencesKey("ping_metrics_ui")
        private val ANDROID_PING_HOME_INTERVAL_MS = intPreferencesKey("android_ping_home_interval_ms")
        private val ANDROID_PING_BACKGROUND_INTERVAL_MS = intPreferencesKey("android_ping_background_interval_ms")
        private val SPEED_METRIC_MODE = stringPreferencesKey("speed_metric_mode")
        private val GRAPH_SPEED_METRIC_MODE = stringPreferencesKey("graph_speed_metric_mode")
        private val MANUAL_CAPTCHA_OVERLAY = booleanPreferencesKey("manual_captcha_overlay")
        private val DISABLE_RUNTIME_WORKER_APPLY = booleanPreferencesKey("disable_runtime_worker_apply")
        private val SUPPRESS_BATTERY_OPTIMIZATION_PROMPT = booleanPreferencesKey("suppress_battery_optimization_prompt")
        const val DEFAULT_DASHBOARD_WIDGETS = "NODE,CONTROL,PING,SESSION,WORKERS,SPEED,GRAPH"
        const val DEFAULT_SPEED_METRIC_MODE = "total"
        const val DEFAULT_TRAFFIC_FINGERPRINT = "auto"
        const val DEFAULT_CAPTCHA_SOLVE_METHOD = "manual"
        const val DEFAULT_ANDROID_PING_HOME_INTERVAL_MS = 1_600
        const val DEFAULT_ANDROID_PING_BACKGROUND_INTERVAL_MS = 5 * 60 * 1000
        const val MIN_ANDROID_PING_HOME_INTERVAL_MS = 500
        const val MAX_ANDROID_PING_HOME_INTERVAL_MS = 10_000
        const val MIN_ANDROID_PING_BACKGROUND_INTERVAL_MS = 60 * 1000
        const val MAX_ANDROID_PING_BACKGROUND_INTERVAL_MS = 30 * 60 * 1000
        private val SPEED_METRIC_MODES = setOf("total", "up", "down")
        private val TRAFFIC_FINGERPRINTS = setOf("auto", "chrome", "safari", "firefox")
        private val CAPTCHA_SOLVE_METHODS = setOf("manual", "call", "account", "teams")
        const val DEFAULT_VK_ACCOUNT_WORKERS_PER_HASH = 8
        const val MAX_VK_ACCOUNT_WORKERS_PER_HASH = 10
        private val VK_ACCOUNT_WORKERS_PER_HASH = intPreferencesKey("vk_account_workers_per_hash")
        private val WORKERS_BY_MODE = stringPreferencesKey("workers_by_mode")
        private val OBFS_VIDEO_NODES = stringPreferencesKey("obfs_video_nodes")
        const val MAX_WORKERS = 72
        const val DEFAULT_TEAMS_WORKERS = 27

        fun workersLimitFor(method: String, linkCount: Int): Int = when (method) {
            "teams" -> VkTeams.MAX_WORKERS
            "account" -> MAX_VK_ACCOUNT_WORKERS_PER_HASH * linkCount.coerceIn(1, 3)
            else -> MAX_WORKERS
        }
	
        // НОВЫЙ КЛЮЧ ДЛЯ MTU
        private val CUSTOM_MTU = intPreferencesKey("custom_mtu")
		private val CUSTOM_DNS_IP = stringPreferencesKey("custom_dns_ip")
        private val NODE_DNS = stringPreferencesKey("node_dns")
        private val NODE_DNS_IP = stringPreferencesKey("node_dns_ip")
        private val ORB_STYLE = stringPreferencesKey("orb_style")
        private val DEBUG_VPN_SERVICE_DISABLED = booleanPreferencesKey("debug_vpn_service_disabled")
        private val SWIPE_BETWEEN_TABS = booleanPreferencesKey("swipe_between_tabs")
        private val NODE_LAST_IPS = stringPreferencesKey("node_last_ips")
    }

    private val dataStore = appContext.dataStore

    val peer: Flow<String> = dataStore.data.map { it[PEER] ?: "" }
    val vkHashes: Flow<String> = dataStore.data.map { it[VK_HASHES] ?: "" }
    val secondaryVkHash: Flow<String> = dataStore.data.map { it[SECONDARY_VK_HASH] ?: "" }
    val workersPerHash: Flow<Int> = dataStore.data.map { it[WORKERS_PER_HASH] ?: 12 }
    val protocol: Flow<String> = dataStore.data.map { it[PROTOCOL] ?: "udp" }
    val listenPort: Flow<Int> = dataStore.data.map { it[LISTEN_PORT] ?: 9000 }
    suspend fun saveListenPort(port: Int) { dataStore.edit { prefs -> prefs[LISTEN_PORT] = port.coerceIn(1024, 65535) } }
    val listenPortMode: Flow<String> = dataStore.data.map { if (it[LISTEN_PORT_MODE] == "custom") "custom" else "auto" }
    suspend fun saveListenPortMode(mode: String) { dataStore.edit { prefs -> prefs[LISTEN_PORT_MODE] = if (mode == "custom") "custom" else "auto" } }
    val listenPortFallback: Flow<Boolean> = dataStore.data.map { it[LISTEN_PORT_FALLBACK] ?: true }
    suspend fun saveListenPortFallback(enabled: Boolean) { dataStore.edit { prefs -> prefs[LISTEN_PORT_FALLBACK] = enabled } }
    val sni: Flow<String> = dataStore.data.map { it[SNI] ?: "" }
    val userAgent: Flow<String> = dataStore.data.map { it[USER_AGENT] ?: "" }
    val deployIp: Flow<String> = dataStore.data.map { it[DEPLOY_IP] ?: "" }
    val deployLogin: Flow<String> = dataStore.data.map { it[DEPLOY_LOGIN] ?: "" }
    val deployPassword: Flow<String> = dataStore.data.map { it[DEPLOY_PASSWORD] ?: "" }
    val deploySshPort: Flow<String> = dataStore.data.map { it[DEPLOY_SSH_PORT] ?: "" }
    val excludedApps: Flow<String> = dataStore.data.map { it[EXCLUDED_APPS] ?: "" }
    val routingEnabled: Flow<Boolean> = dataStore.data.map { it[ROUTING_ENABLED] ?: true }
    val showSystemApps: Flow<Boolean> = dataStore.data.map { it[SHOW_SYSTEM_APPS] ?: false }
    val connectionPassword: Flow<String> = dataStore.data.map { it[CONNECTION_PASSWORD] ?: "" }
    val deployMainPassword: Flow<String> = dataStore.data.map { it[DEPLOY_MAIN_PASSWORD] ?: "" }
    val deployAdminId: Flow<String> = dataStore.data.map { it[DEPLOY_ADMIN_ID] ?: "" }
    val deployBotToken: Flow<String> = dataStore.data.map { it[DEPLOY_BOT_TOKEN] ?: "" }
    val captchaMode: Flow<String> = dataStore.data.map {
        normalizeCaptchaMode(
            mode = it[CAPTCHA_MODE],
            method = it[CAPTCHA_SOLVE_METHOD]
        )
    }
    val captchaSolveMethod: Flow<String> = dataStore.data.map {
        normalizeCaptchaSolveMethod(
            method = it[CAPTCHA_SOLVE_METHOD],
            mode = it[CAPTCHA_MODE]
        )
    }
    val isWhitelist: Flow<Boolean> = dataStore.data.map { it[IS_WHITELIST] ?: false }
    val themeMode: Flow<String> = dataStore.data.map { it[THEME_MODE] ?: "system" }
    val useDynamicColor: Flow<Boolean> = dataStore.data.map { it[USE_DYNAMIC_COLOR] ?: true }
    val savedServersJson: Flow<String> = dataStore.data.map { it[SAVED_SERVERS] ?: "[]" }
    val selectedServerId: Flow<String> = dataStore.data.map { it[SELECTED_SERVER_ID] ?: "" }
    val autoConnectOnBoot: Flow<Boolean> = dataStore.data.map { it[AUTO_CONNECT_ON_BOOT] ?: false }
    val customDns: Flow<String> = dataStore.data.map { it[CUSTOM_DNS] ?: "default" }
    val wrapTransport: Flow<Boolean> = dataStore.data.map { it[WRAP_TRANSPORT] ?: false }
    val trafficFingerprint: Flow<String> = dataStore.data.map { normalizeTrafficFingerprint(it[TRAFFIC_FINGERPRINT]) }
    val wifiHighPerformance: Flow<Boolean> = dataStore.data.map { it[WIFI_HIGH_PERFORMANCE] ?: true }
    val clientKeepaliveSeconds: Flow<Int> = dataStore.data.map { it[CLIENT_KEEPALIVE_SECONDS] ?: 10 }
    val coreBackend: Flow<String> = dataStore.data.map { CoreBackend.normalize(it[CORE_BACKEND]) }
    val updateChannel: Flow<String> = dataStore.data.map { it[UPDATE_CHANNEL] ?: "stable" }
    val updateLastStatus: Flow<String> = dataStore.data.map { it[UPDATE_LAST_STATUS] ?: "Обновления еще не проверялись" }
    val updateLastCheckAt: Flow<Long> = dataStore.data.map { it[UPDATE_LAST_CHECK_AT]?.toLongOrNull() ?: 0L }
    val updateRateLimitUntil: Flow<Long> = dataStore.data.map { it[UPDATE_RATE_LIMIT_UNTIL]?.toLongOrNull() ?: 0L }
    val diagnosticsEnabled: Flow<Boolean> = dataStore.data.map { it[DIAGNOSTICS_ENABLED] ?: false }
    val diagnosticsProcessMetrics: Flow<Boolean> = dataStore.data.map { it[DIAGNOSTICS_PROCESS_METRICS] ?: true }
    val diagnosticsTrafficMetrics: Flow<Boolean> = dataStore.data.map { it[DIAGNOSTICS_TRAFFIC_METRICS] ?: true }
    val diagnosticsBatteryMetrics: Flow<Boolean> = dataStore.data.map { it[DIAGNOSTICS_BATTERY_METRICS] ?: true }
    val dashboardWidgets: Flow<String> = dataStore.data.map { it[DASHBOARD_WIDGETS] ?: DEFAULT_DASHBOARD_WIDGETS }
    val dashboardNodeWidgetMigrated: Flow<Boolean> = dataStore.data.map { it[DASHBOARD_NODE_WIDGET_MIGRATED] ?: false }
    val coreTrafficMetricsUi: Flow<Boolean> = dataStore.data.map { it[CORE_TRAFFIC_METRICS_UI] ?: true }
    val pingMetricsUi: Flow<Boolean> = dataStore.data.map { it[PING_METRICS_UI] ?: true }
    val androidPingHomeIntervalMs: Flow<Int> = dataStore.data.map {
        (it[ANDROID_PING_HOME_INTERVAL_MS] ?: DEFAULT_ANDROID_PING_HOME_INTERVAL_MS)
            .coerceIn(MIN_ANDROID_PING_HOME_INTERVAL_MS, MAX_ANDROID_PING_HOME_INTERVAL_MS)
    }
    val androidPingBackgroundIntervalMs: Flow<Int> = dataStore.data.map {
        (it[ANDROID_PING_BACKGROUND_INTERVAL_MS] ?: DEFAULT_ANDROID_PING_BACKGROUND_INTERVAL_MS)
            .coerceIn(MIN_ANDROID_PING_BACKGROUND_INTERVAL_MS, MAX_ANDROID_PING_BACKGROUND_INTERVAL_MS)
    }
    val speedMetricMode: Flow<String> = dataStore.data.map { normalizeSpeedMetricMode(it[SPEED_METRIC_MODE]) }
    val graphSpeedMetricMode: Flow<String> = dataStore.data.map { normalizeSpeedMetricMode(it[GRAPH_SPEED_METRIC_MODE]) }
    val manualCaptchaOverlay: Flow<Boolean> = dataStore.data.map { it[MANUAL_CAPTCHA_OVERLAY] ?: false }
    val disableRuntimeWorkerApply: Flow<Boolean> = dataStore.data.map { it[DISABLE_RUNTIME_WORKER_APPLY] ?: false }
    val suppressBatteryOptimizationPrompt: Flow<Boolean> = dataStore.data.map { it[SUPPRESS_BATTERY_OPTIMIZATION_PROMPT] ?: false }
	
    // НОВЫЙ FLOW ДЛЯ MTU (0 = Авто)
    val customMtu: Flow<Int> = dataStore.data.map { it[CUSTOM_MTU] ?: 0 }

  
    val customDnsIp: Flow<String> = dataStore.data.map { it[CUSTOM_DNS_IP] ?: "1.1.1.1" }
    suspend fun saveCustomDnsIp(ip: String) { dataStore.edit { prefs -> prefs[CUSTOM_DNS_IP] = ip } }
    val nodeDns: Flow<String> = dataStore.data.map { it[NODE_DNS] ?: "system" }
    suspend fun saveNodeDns(dns: String) { dataStore.edit { prefs -> prefs[NODE_DNS] = dns } }
    val nodeDnsIp: Flow<String> = dataStore.data.map { it[NODE_DNS_IP] ?: "" }
    suspend fun saveNodeDnsIp(ip: String) { dataStore.edit { prefs -> prefs[NODE_DNS_IP] = ip } }
    val orbStyle: Flow<String> = dataStore.data.map { it[ORB_STYLE] ?: "wave" }
    suspend fun saveOrbStyle(style: String) { dataStore.edit { prefs -> prefs[ORB_STYLE] = style } }
    val debugVpnServiceDisabled: Flow<Boolean> = dataStore.data.map { it[DEBUG_VPN_SERVICE_DISABLED] ?: false }
    suspend fun saveDebugVpnServiceDisabled(disabled: Boolean) { dataStore.edit { prefs -> prefs[DEBUG_VPN_SERVICE_DISABLED] = disabled } }
    val swipeBetweenTabs: Flow<Boolean> = dataStore.data.map { it[SWIPE_BETWEEN_TABS] ?: true }
    suspend fun saveSwipeBetweenTabs(enabled: Boolean) { dataStore.edit { prefs -> prefs[SWIPE_BETWEEN_TABS] = enabled } }
    suspend fun lastNodeIp(host: String): String {
        val raw = dataStore.data.first()[NODE_LAST_IPS] ?: return ""
        return runCatching { JSONObject(raw).optString(host.trim().lowercase()) }.getOrDefault("")
    }
    suspend fun saveLastNodeIp(host: String, ip: String) {
        val key = host.trim().lowercase()
        if (key.isEmpty() || ip.isBlank()) return
        dataStore.edit { prefs ->
            val known = prefs[NODE_LAST_IPS]?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
            if (known.optString(key) != ip) prefs[NODE_LAST_IPS] = known.put(key, ip).toString()
        }
    }
    suspend fun saveThemeMode(mode: String) { dataStore.edit { prefs -> prefs[THEME_MODE] = mode } }
    suspend fun saveDynamicColor(enabled: Boolean) { dataStore.edit { prefs -> prefs[USE_DYNAMIC_COLOR] = enabled } }
    suspend fun saveServersList(jsonArrayString: String) { dataStore.edit { prefs -> prefs[SAVED_SERVERS] = jsonArrayString } }
    suspend fun saveSelectedServerId(id: String) { dataStore.edit { prefs -> prefs[SELECTED_SERVER_ID] = id } }
    suspend fun save(peer: String, vkHashes: String, secondaryVkHash: String, workersPerHash: Int, protocol: String, listenPort: Int, sni: String = "") {
        dataStore.edit { prefs -> prefs[PEER] = peer; prefs[VK_HASHES] = normalizeVkHashList(vkHashes); prefs[SECONDARY_VK_HASH] = normalizeVkHashInput(secondaryVkHash); prefs[WORKERS_PER_HASH] = workersPerHash; prefs[PROTOCOL] = protocol; prefs[LISTEN_PORT] = listenPort; prefs[SNI] = sni }
    }
    suspend fun saveVkHashes(vkHashes: String) { dataStore.edit { prefs -> prefs[VK_HASHES] = normalizeVkHashList(vkHashes) } }
    val vkAccountWorkersPerHash: Flow<Int> = dataStore.data.map {
        (it[VK_ACCOUNT_WORKERS_PER_HASH] ?: DEFAULT_VK_ACCOUNT_WORKERS_PER_HASH).coerceIn(1, MAX_VK_ACCOUNT_WORKERS_PER_HASH)
    }
    suspend fun switchWorkersMode(from: String, to: String, linkCount: Int): Int {
        var result = 1
        dataStore.edit { prefs ->
            val saved = runCatching { JSONObject(prefs[WORKERS_BY_MODE] ?: "{}") }.getOrElse { JSONObject() }
            val current = prefs[WORKERS_PER_HASH] ?: 12
            saved.put(from, current)
            val fallback = when (to) {
                "teams" -> DEFAULT_TEAMS_WORKERS
                "account" -> (prefs[VK_ACCOUNT_WORKERS_PER_HASH] ?: DEFAULT_VK_ACCOUNT_WORKERS_PER_HASH) * linkCount.coerceIn(1, 3)
                else -> current
            }
            result = saved.optInt(to, fallback).coerceIn(1, workersLimitFor(to, linkCount))
            saved.put(to, result)
            prefs[WORKERS_BY_MODE] = saved.toString()
            prefs[WORKERS_PER_HASH] = result
        }
        return result
    }
    suspend fun obfsVideoSupport(peer: String): Boolean? {
        val map = runCatching { JSONObject(dataStore.data.first()[OBFS_VIDEO_NODES] ?: "{}") }.getOrElse { JSONObject() }
        return if (map.has(peer)) map.optBoolean(peer) else null
    }
    suspend fun saveObfsVideoSupport(peer: String, supported: Boolean) {
        dataStore.edit { prefs ->
            val map = runCatching { JSONObject(prefs[OBFS_VIDEO_NODES] ?: "{}") }.getOrElse { JSONObject() }
            if (map.has(peer) && map.optBoolean(peer) == supported) return@edit
            map.put(peer, supported)
            prefs[OBFS_VIDEO_NODES] = map.toString()
        }
    }
    suspend fun saveVkAccountWorkersPerHash(value: Int) {
        dataStore.edit { prefs -> prefs[VK_ACCOUNT_WORKERS_PER_HASH] = value.coerceIn(1, MAX_VK_ACCOUNT_WORKERS_PER_HASH) }
    }
    suspend fun replaceVkHashes(dead: Collection<String>, fresh: List<String>) {
        dataStore.edit { prefs ->
            val queue = ArrayDeque(fresh)
            fun replace(current: String): String = normalizeVkHashList(current)
                .split(",")
                .filter { it.isNotEmpty() }
                .mapNotNull { if (it in dead) queue.removeFirstOrNull() else it }
                .joinToString(",")
            prefs[VK_HASHES] = replace(prefs[VK_HASHES].orEmpty())
            prefs[SECONDARY_VK_HASH] = replace(prefs[SECONDARY_VK_HASH].orEmpty())
        }
    }
    suspend fun saveWorkersPerHash(workersPerHash: Int) { dataStore.edit { prefs -> prefs[WORKERS_PER_HASH] = workersPerHash.coerceIn(1, 72) } }
    suspend fun saveProtocol(protocol: String) { dataStore.edit { prefs -> prefs[PROTOCOL] = if (protocol == "tcp") "tcp" else "udp" } }
    suspend fun saveUserAgent(ua: String) { dataStore.edit { prefs -> prefs[USER_AGENT] = ua } }
    suspend fun saveDeploy(ip: String, login: String, pass: String, sshPort: String) { dataStore.edit { prefs -> prefs[DEPLOY_IP] = ip; prefs[DEPLOY_LOGIN] = login; prefs[DEPLOY_PASSWORD] = pass; prefs[DEPLOY_SSH_PORT] = sshPort } }
    suspend fun saveExcludedApps(packages: String) { dataStore.edit { prefs -> prefs[EXCLUDED_APPS] = packages } }
    suspend fun saveRoutingEnabled(enabled: Boolean) { dataStore.edit { prefs -> prefs[ROUTING_ENABLED] = enabled } }
    suspend fun saveShowSystemApps(enabled: Boolean) { dataStore.edit { prefs -> prefs[SHOW_SYSTEM_APPS] = enabled } }
    suspend fun saveConnectionPassword(password: String) { dataStore.edit { prefs -> prefs[CONNECTION_PASSWORD] = password } }
    suspend fun saveDeploySecrets(mainPass: String, adminId: String, botToken: String, sshPort: String) { dataStore.edit { prefs -> prefs[DEPLOY_MAIN_PASSWORD] = mainPass; prefs[DEPLOY_ADMIN_ID] = adminId; prefs[DEPLOY_BOT_TOKEN] = botToken; prefs[DEPLOY_SSH_PORT] = sshPort } }
    suspend fun saveCaptchaMode(mode: String) {
        dataStore.edit { prefs ->
            val normalizedMode = normalizeCaptchaMode(mode = mode, method = prefs[CAPTCHA_SOLVE_METHOD])
            prefs[CAPTCHA_MODE] = normalizedMode
            prefs[CAPTCHA_SOLVE_METHOD] = normalizeCaptchaSolveMethod(
                method = prefs[CAPTCHA_SOLVE_METHOD],
                mode = normalizedMode
            )
        }
    }
    suspend fun saveCaptchaSolveMethod(method: String) {
        dataStore.edit { prefs ->
            val normalizedMethod = normalizeCaptchaSolveMethod(method = method, mode = prefs[CAPTCHA_MODE])
            prefs[CAPTCHA_SOLVE_METHOD] = normalizedMethod
            prefs[CAPTCHA_MODE] = normalizeCaptchaMode(mode = prefs[CAPTCHA_MODE], method = normalizedMethod)
        }
    }
    suspend fun saveIsWhitelist(enabled: Boolean) { dataStore.edit { prefs -> prefs[IS_WHITELIST] = enabled } }
    suspend fun saveExceptionsMode(packages: String, isWhitelist: Boolean) { dataStore.edit { prefs -> prefs[EXCLUDED_APPS] = packages; prefs[IS_WHITELIST] = isWhitelist } }
    suspend fun saveAutoConnect(enabled: Boolean) { dataStore.edit { prefs -> prefs[AUTO_CONNECT_ON_BOOT] = enabled } }
    suspend fun saveCustomDns(dns: String) { dataStore.edit { prefs -> prefs[CUSTOM_DNS] = dns } }
    suspend fun saveWrapTransport(enabled: Boolean) { dataStore.edit { prefs -> prefs[WRAP_TRANSPORT] = enabled } }
    val obfsMode: Flow<String> = dataStore.data.map { if (it[OBFS_MODE] == "video") "video" else "audio" }
    suspend fun saveObfsMode(mode: String) { dataStore.edit { prefs -> prefs[OBFS_MODE] = if (mode == "video") "video" else "audio" } }
    suspend fun saveTrafficFingerprint(fingerprint: String) { dataStore.edit { prefs -> prefs[TRAFFIC_FINGERPRINT] = normalizeTrafficFingerprint(fingerprint) } }
    suspend fun saveWifiHighPerformance(enabled: Boolean) { dataStore.edit { prefs -> prefs[WIFI_HIGH_PERFORMANCE] = enabled } }
    suspend fun saveClientKeepaliveSeconds(seconds: Int) { dataStore.edit { prefs -> prefs[CLIENT_KEEPALIVE_SECONDS] = seconds.coerceIn(5, 60) } }
    suspend fun saveCoreBackend(backend: String) { dataStore.edit { prefs -> prefs[CORE_BACKEND] = CoreBackend.normalize(backend) } }
    suspend fun saveUpdateChannel(channel: String) {
        val normalized = when (channel.lowercase()) {
            "pre", "dev" -> channel.lowercase()
            else -> "stable"
        }
        dataStore.edit { prefs -> prefs[UPDATE_CHANNEL] = normalized }
    }
    suspend fun getSkippedUpdateTag(channel: String): String = readStringMap(UPDATE_SKIPPED_BY_CHANNEL).optString(normalizeUpdateChannel(channel), "")
    suspend fun saveSkippedUpdateTag(channel: String, tag: String) { updateStringMap(UPDATE_SKIPPED_BY_CHANNEL, channel, tag) }
    suspend fun getUpdateLaterUntil(channel: String): Long = readStringMap(UPDATE_LATER_UNTIL_BY_CHANNEL).optLong(normalizeUpdateChannel(channel), 0L)
    suspend fun saveUpdateLaterUntil(channel: String, untilMillis: Long) { updateStringMap(UPDATE_LATER_UNTIL_BY_CHANNEL, channel, untilMillis.toString()) }
    suspend fun getRemoteChangelogSeenKey(channel: String): String = readStringMap(REMOTE_CHANGELOG_SEEN_BY_CHANNEL).optString(normalizeUpdateChannel(channel), "")
    suspend fun saveRemoteChangelogSeenKey(channel: String, key: String) { updateStringMap(REMOTE_CHANGELOG_SEEN_BY_CHANNEL, channel, key) }
    suspend fun getStartupChangelogSeenKey(channel: String): String = readStringMap(STARTUP_CHANGELOG_SEEN_BY_CHANNEL).optString(normalizeUpdateChannel(channel), "")
    suspend fun saveStartupChangelogSeenKey(channel: String, key: String) { updateStringMap(STARTUP_CHANGELOG_SEEN_BY_CHANNEL, channel, key) }
    suspend fun getLastInstalledVersion(channel: String): String = readStringMap(LAST_INSTALLED_VERSION_BY_CHANNEL).optString(normalizeUpdateChannel(channel), "")
    suspend fun saveLastInstalledVersion(channel: String, versionName: String) { updateStringMap(LAST_INSTALLED_VERSION_BY_CHANNEL, channel, versionName) }
    suspend fun saveUpdateCheckStatus(status: String, checkedAtMillis: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[UPDATE_LAST_STATUS] = status
            prefs[UPDATE_LAST_CHECK_AT] = checkedAtMillis.toString()
        }
    }
    suspend fun saveUpdateStatus(status: String) { dataStore.edit { prefs -> prefs[UPDATE_LAST_STATUS] = status } }
    suspend fun getUpdateRateLimitUntil(): Long = dataStore.data.first()[UPDATE_RATE_LIMIT_UNTIL]?.toLongOrNull() ?: 0L
    suspend fun saveUpdateRateLimitUntil(untilMillis: Long) { dataStore.edit { prefs -> prefs[UPDATE_RATE_LIMIT_UNTIL] = untilMillis.toString() } }
    suspend fun saveDiagnosticsEnabled(enabled: Boolean) { dataStore.edit { prefs -> prefs[DIAGNOSTICS_ENABLED] = enabled } }
    suspend fun saveDiagnosticsProcessMetrics(enabled: Boolean) { dataStore.edit { prefs -> prefs[DIAGNOSTICS_PROCESS_METRICS] = enabled } }
    suspend fun saveDiagnosticsTrafficMetrics(enabled: Boolean) { dataStore.edit { prefs -> prefs[DIAGNOSTICS_TRAFFIC_METRICS] = enabled } }
    suspend fun saveDiagnosticsBatteryMetrics(enabled: Boolean) { dataStore.edit { prefs -> prefs[DIAGNOSTICS_BATTERY_METRICS] = enabled } }
    suspend fun saveDashboardWidgets(widgets: String) { dataStore.edit { prefs -> prefs[DASHBOARD_WIDGETS] = widgets } }
    suspend fun saveDashboardNodeWidgetMigrated(migrated: Boolean) { dataStore.edit { prefs -> prefs[DASHBOARD_NODE_WIDGET_MIGRATED] = migrated } }
    suspend fun saveCoreTrafficMetricsUi(enabled: Boolean) { dataStore.edit { prefs -> prefs[CORE_TRAFFIC_METRICS_UI] = enabled } }
    suspend fun savePingMetricsUi(enabled: Boolean) { dataStore.edit { prefs -> prefs[PING_METRICS_UI] = enabled } }
    suspend fun saveAndroidPingHomeIntervalMs(intervalMs: Int) {
        dataStore.edit { prefs ->
            prefs[ANDROID_PING_HOME_INTERVAL_MS] = intervalMs.coerceIn(
                MIN_ANDROID_PING_HOME_INTERVAL_MS,
                MAX_ANDROID_PING_HOME_INTERVAL_MS
            )
        }
    }
    suspend fun saveAndroidPingBackgroundIntervalMs(intervalMs: Int) {
        dataStore.edit { prefs ->
            prefs[ANDROID_PING_BACKGROUND_INTERVAL_MS] = intervalMs.coerceIn(
                MIN_ANDROID_PING_BACKGROUND_INTERVAL_MS,
                MAX_ANDROID_PING_BACKGROUND_INTERVAL_MS
            )
        }
    }
    suspend fun saveSpeedMetricMode(mode: String) { dataStore.edit { prefs -> prefs[SPEED_METRIC_MODE] = normalizeSpeedMetricMode(mode) } }
    suspend fun saveGraphSpeedMetricMode(mode: String) { dataStore.edit { prefs -> prefs[GRAPH_SPEED_METRIC_MODE] = normalizeSpeedMetricMode(mode) } }
    suspend fun saveManualCaptchaOverlay(enabled: Boolean) { dataStore.edit { prefs -> prefs[MANUAL_CAPTCHA_OVERLAY] = enabled } }
    suspend fun saveDisableRuntimeWorkerApply(enabled: Boolean) { dataStore.edit { prefs -> prefs[DISABLE_RUNTIME_WORKER_APPLY] = enabled } }
    suspend fun saveSuppressBatteryOptimizationPrompt(enabled: Boolean) { dataStore.edit { prefs -> prefs[SUPPRESS_BATTERY_OPTIMIZATION_PROMPT] = enabled } }
    suspend fun getCachedAvailableUpdates(): List<AvailableUpdate> {
        return ReleaseUpdater.decodeAvailableUpdates(dataStore.data.first()[UPDATE_AVAILABLE_CACHE].orEmpty())
    }
    suspend fun hasCachedAvailableUpdates(): Boolean {
        return dataStore.data.first().contains(UPDATE_AVAILABLE_CACHE)
    }
    suspend fun saveCachedAvailableUpdates(updates: List<AvailableUpdate>) {
        dataStore.edit { prefs -> prefs[UPDATE_AVAILABLE_CACHE] = ReleaseUpdater.encodeAvailableUpdates(updates) }
    }

    // НОВАЯ ФУНКЦИЯ СОХРАНЕНИЯ MTU
    suspend fun saveCustomMtu(mtu: Int) { dataStore.edit { prefs -> prefs[CUSTOM_MTU] = mtu } }

    private fun normalizeCaptchaSolveMethod(method: String?, mode: String?): String {
        val normalized = method?.trim()?.lowercase().orEmpty()
        return when {
            normalized in CAPTCHA_SOLVE_METHODS -> normalized
            mode?.trim()?.lowercase() == "call" -> "call"
            mode?.trim()?.lowercase() == "account" -> "account"
            mode?.trim()?.lowercase() == "teams" -> "teams"
            else -> DEFAULT_CAPTCHA_SOLVE_METHOD
        }
    }

    private fun normalizeCaptchaMode(mode: String?, method: String?): String {
        return when (mode?.trim()?.lowercase()) {
            "call" -> "call"
            "wv" -> "wv"
            "account" -> "account"
            "teams" -> "teams"
            else -> when (normalizeCaptchaSolveMethod(method, mode)) {
                "call" -> "call"
                "account" -> "account"
                "teams" -> "teams"
                else -> "wv"
            }
        }
    }

    private suspend fun readStringMap(key: androidx.datastore.preferences.core.Preferences.Key<String>): JSONObject {
        return runCatching { JSONObject(dataStore.data.first()[key] ?: "{}") }.getOrElse { JSONObject() }
    }

    private suspend fun updateStringMap(key: androidx.datastore.preferences.core.Preferences.Key<String>, channel: String, value: String) {
        dataStore.edit { prefs ->
            val current = runCatching { JSONObject(prefs[key] ?: "{}") }.getOrElse { JSONObject() }
            current.put(normalizeUpdateChannel(channel), value)
            prefs[key] = current.toString()
        }
    }

    private fun normalizeUpdateChannel(channel: String): String {
        return when (channel.lowercase()) {
            "pre", "dev" -> channel.lowercase()
            else -> "stable"
        }
    }

    private fun normalizeSpeedMetricMode(mode: String?): String {
        val normalized = mode?.lowercase().orEmpty()
        return if (normalized in SPEED_METRIC_MODES) normalized else DEFAULT_SPEED_METRIC_MODE
    }

    private fun normalizeTrafficFingerprint(fingerprint: String?): String {
        val normalized = fingerprint?.lowercase().orEmpty()
        return if (normalized in TRAFFIC_FINGERPRINTS) normalized else DEFAULT_TRAFFIC_FINGERPRINT
    }
}

private val DNS_SEPARATOR_REGEX = Regex("[,;\\s]+")
private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")

internal fun normalizeCustomDnsList(raw: String): String {
    val parts = raw.split(DNS_SEPARATOR_REGEX).filter { it.isNotEmpty() }
    if (parts.isEmpty() || parts.any { !IPV4_REGEX.matches(it) }) return ""
    return parts.distinct().joinToString(",")
}