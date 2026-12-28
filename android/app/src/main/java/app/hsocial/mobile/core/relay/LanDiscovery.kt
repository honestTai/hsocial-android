@file:Suppress("DEPRECATION")

package app.hsocial.mobile.core.relay

import android.content.Context
import android.net.*
import android.net.nsd.*
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import app.hsocial.mobile.core.store.LanAddress

class LanDiscovery(private val context: Context? = null) {
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var browser: NsdManager.DiscoveryListener? = null
    private var monitor: ConnectivityManager.NetworkCallback? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var started = false
    private var signature: String? = null
    private val services = mutableMapOf<String, Pair<String, LanAddress>>()
    val endpoints
        get() = services.values.toMap()

    var isOnWiFi = false
        private set

    var hasNetwork = true
        private set

    val satisfied
        get() = hasNetwork

    val isPathKnown
        get() = signature != null

    var networkGeneration = 0
        private set

    var onHostDiscovered: ((String) -> Unit)? = null
    var onNetworkChanged: ((Boolean) -> Unit)? = null
    var onNetworkPathChanged: ((Boolean, Boolean, Int, Boolean) -> Unit)? = null

    fun endpoint(hostId: String) = endpoints[hostId]

    fun start() {
        if (started) return
        started = true
        networkGeneration++
        val ctx = context ?: return
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val listener =
            object : ConnectivityManager.NetworkCallback() {
                fun refresh() {
                    main.post {
                        if (monitor !== this || cm == null) return@post
                        val network = cm.activeNetwork
                        val caps = cm.getNetworkCapabilities(network)
                        val wifi =
                            caps != null &&
                                (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
                        updatePath(
                            caps != null,
                            wifi,
                            "$network:$wifi:${caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)}",
                        )
                    }
                }

                override fun onAvailable(network: Network) = refresh()

                override fun onLost(network: Network) = refresh()

                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) = refresh()
            }
        monitor = listener
        runCatching {
            cm?.registerDefaultNetworkCallback(listener)
            listener.refresh()
        }.onFailure { monitor = null }
        if (cm == null || monitor == null) startDiscovery()
    }

    private fun startDiscovery() {
        if (!started || browser != null) return
        val nsd = context?.getSystemService(NsdManager::class.java) ?: return
        acquireMulticastLock()
        // Pre-34 NSD accepts only one outstanding resolution per client.
        val discovery =
            object : NsdManager.DiscoveryListener {
                val queue = linkedMapOf<String, NsdServiceInfo>()
                var resolving = false

                fun resolveNext() {
                    if (browser !== this || resolving || queue.isEmpty()) return
                    val info = queue.values.first()
                    resolving = true
                    fun complete(result: NsdServiceInfo?) {
                        main.post {
                            if (browser !== this) return@post
                            resolving = false
                            if (
                                queue.remove(info.serviceName, info) &&
                                    result != null &&
                                    (!isPathKnown || isOnWiFi)
                            ) {
                                val id = result.attributes["id"]?.decodeToString()
                                val ip = result.host?.hostAddress
                                if (!id.isNullOrBlank() && ip != null && result.port in 1..65535) {
                                    val address =
                                        LanAddress(
                                            if (':' in ip) "[$ip]:${result.port}"
                                            else "$ip:${result.port}",
                                            ip,
                                            result.port,
                                        )
                                    val previous = endpoint(id)
                                    services[info.serviceName] = id to address
                                    if (previous != address) onHostDiscovered?.invoke(id)
                                }
                            }
                            resolveNext()
                        }
                    }
                    try {
                        nsd.resolveService(
                            info,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(
                                    serviceInfo: NsdServiceInfo,
                                    errorCode: Int,
                                ) = complete(null)

                                override fun onServiceResolved(serviceInfo: NsdServiceInfo) =
                                    complete(serviceInfo)
                            },
                        )
                    } catch (_: RuntimeException) {
                        complete(null)
                    }
                }

                override fun onServiceFound(info: NsdServiceInfo) {
                    main.post {
                        if (browser !== this) return@post
                        queue[info.serviceName] = info
                        resolveNext()
                    }
                }

                override fun onServiceLost(info: NsdServiceInfo) {
                    main.post {
                        if (browser === this) {
                            queue.remove(info.serviceName)
                            services.remove(info.serviceName)
                        }
                    }
                }

                override fun onDiscoveryStarted(type: String) = Unit

                override fun onDiscoveryStopped(type: String) = Unit

                override fun onStartDiscoveryFailed(type: String, code: Int) {
                    main.post { if (browser === this) stopDiscovery() }
                }

                override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
            }
        browser = discovery
        runCatching {
            nsd.discoverServices("_hsocial._tcp.", NsdManager.PROTOCOL_DNS_SD, discovery)
        }.onFailure { stopDiscovery() }
    }

    internal fun updatePath(online: Boolean, wifi: Boolean, key: String) {
        if (!started || key == signature) return
        val first = signature == null
        signature = key
        if (!first) networkGeneration++
        hasNetwork = online
        isOnWiFi = online && wifi
        // Retire the old listener and its resolve queue even on Wi-Fi → Wi-Fi changes.
        if (!first || !isOnWiFi) stopDiscovery()
        if (isOnWiFi) startDiscovery()
        onNetworkPathChanged?.invoke(online, isOnWiFi, networkGeneration, first)
        if (online) onNetworkChanged?.invoke(isOnWiFi)
    }

    private fun stopDiscovery() {
        releaseMulticastLock()
        browser?.let {
            runCatching {
                context?.getSystemService(NsdManager::class.java)?.stopServiceDiscovery(it)
            }
        }
        browser = null
        services.clear()
    }

    fun stop() {
        started = false
        stopDiscovery()
        monitor?.let {
            runCatching {
                context
                    ?.getSystemService(ConnectivityManager::class.java)
                    ?.unregisterNetworkCallback(it)
            }
        }
        monitor = null
        signature = null
    }

    private fun acquireMulticastLock() {
        val ctx = context?.applicationContext ?: return
        runCatching {
            val lock = multicastLock ?: ctx.getSystemService(WifiManager::class.java)
                ?.createMulticastLock("hsocial-mdns")
                ?.apply { setReferenceCounted(false) }
                ?.also { multicastLock = it }
            if (lock != null && !lock.isHeld) {
                lock.acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            multicastLock?.let { if (it.isHeld) it.release() }
        }
    }
}
