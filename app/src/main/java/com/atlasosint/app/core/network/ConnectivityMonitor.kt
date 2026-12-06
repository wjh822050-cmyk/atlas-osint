package com.atlasosint.app.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.atlasosint.app.core.logging.AtlasLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-lifetime monitor; ONLINE means Android reports validated internet access. */
class ConnectivityMonitor(context: Context) {
    private val manager = context.applicationContext
        .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val mutableOnline = MutableStateFlow(currentlyOnline())
    val online: StateFlow<Boolean> = mutableOnline.asStateFlow()
    @Volatile private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = refresh()
    }

    @Synchronized
    fun start() {
        if (registered) return
        refresh()
        try {
            manager.registerDefaultNetworkCallback(callback)
            registered = true
        } catch (_: SecurityException) {
            AtlasLogger.warn("connectivity_permission_missing")
            mutableOnline.value = false
        } catch (_: RuntimeException) {
            AtlasLogger.warn("connectivity_callback_registration_failed")
            mutableOnline.value = currentlyOnline()
        }
    }

    @Synchronized
    fun stop() {
        if (!registered) return
        runCatching { manager.unregisterNetworkCallback(callback) }
        registered = false
    }

    private fun refresh() {
        mutableOnline.value = currentlyOnline()
    }

    private fun currentlyOnline(): Boolean {
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
