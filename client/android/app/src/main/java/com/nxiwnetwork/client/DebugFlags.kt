package com.nxiwnetwork.client

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object DebugFlags {
    @Volatile
    var vpnServiceDisabled: Boolean = false
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun start(context: Context) {
        val store = SettingsStore(context.applicationContext)
        scope.launch { store.debugVpnServiceDisabled.collect { vpnServiceDisabled = it } }
    }
}
