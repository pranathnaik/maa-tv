package com.maatv.tv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Finds the TV again after the router gave it a new address. An Android TV with network
 * debugging on announces itself on the Wi-Fi as "adb-<serial>" (service type _adb._tcp),
 * so we look for the service carrying the serial we saved when we first connected.
 */
class TvFinder(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager

    /** The TV's current address, or null if it doesn't answer within [timeoutMs]. */
    suspend fun find(serial: String, timeoutMs: Long = 8000): String? = withContext(Dispatchers.IO) {
        val found = CompletableDeferred<String?>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                if (!info.serviceName.startsWith("adb-$serial")) return
                @Suppress("DEPRECATION")
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        resolved.host?.hostAddress?.let { found.complete(it) }
                    }
                    override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                        Log.w(TAG, "resolve failed: $error")
                    }
                })
            }
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, error: Int) { found.complete(null) }
            override fun onStopDiscoveryFailed(type: String, error: Int) {}
        }
        try {
            nsd.discoverServices("_adb._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
            withTimeoutOrNull(timeoutMs) { found.await() }
        } catch (e: Exception) {
            Log.w(TAG, "discovery failed", e)
            null
        } finally {
            try { nsd.stopServiceDiscovery(listener) } catch (_: Exception) {}
        }
    }

    private companion object { const val TAG = "TvFinder" }
}
