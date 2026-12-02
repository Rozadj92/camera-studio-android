package hu.camerastudio.phone

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

object LanServerDiscovery {

    private val lanTrustManagers = arrayOf<TrustManager>(object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    })

    private val lanSslContext: SSLContext by lazy {
        SSLContext.getInstance("TLS").apply {
            init(null, lanTrustManagers, SecureRandom())
        }
    }

    suspend fun probeHealth(host: String, port: Int, timeoutMs: Int = 900): Boolean = withContext(Dispatchers.IO) {
        if (!AppConfig.isPrivateLanHost(host) && !AppConfig.TRUST_SELF_SIGNED_LAN) {
            return@withContext false
        }
        var connection: HttpsURLConnection? = null
        try {
            val url = URL("https://$host:$port/api/health")
            connection = (url.openConnection() as HttpsURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                if (AppConfig.TRUST_SELF_SIGNED_LAN && AppConfig.isPrivateLanHost(host)) {
                    sslSocketFactory = lanSslContext.socketFactory
                    hostnameVerifier = HostnameVerifier { hostname, _ ->
                        AppConfig.isPrivateLanHost(hostname)
                    }
                }
            }
            connection.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun discoverOnLocalSubnet(context: Context, port: Int, preferredHost: String): String? {
        if (preferredHost.isNotBlank() && probeHealth(preferredHost, port, timeoutMs = 1100)) {
            return preferredHost
        }
        if (!AppConfig.AUTO_DISCOVER_LAN) return null

        val localIp = getWifiIpv4Address(context) ?: return null
        val prefix = localIp.substringBeforeLast(".")
        if (prefix.isBlank()) return null

        return coroutineScope {
            val candidates = (1..254).map { "$prefix.$it" }
            val batchSize = 32
            for (chunk in candidates.chunked(batchSize)) {
                val results = chunk.map { ip ->
                    async {
                        if (probeHealth(ip, port, timeoutMs = 450)) ip else null
                    }
                }.awaitAll()
                val found = results.firstOrNull { it != null }
                if (found != null) return@coroutineScope found
            }
            null
        }
    }

    private fun getWifiIpv4Address(context: Context): String? {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(network)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                val props = cm.getLinkProperties(network)
                val wifiIp = props?.linkAddresses
                    ?.map { it.address }
                    ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                    ?.hostAddress
                if (!wifiIp.isNullOrBlank()) return wifiIp
            }
        } catch (_: Exception) {
        }

        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { addr ->
                    addr is Inet4Address && !addr.isLoopbackAddress && AppConfig.isPrivateLanHost(addr.hostAddress ?: "")
                }?.hostAddress
        } catch (_: Exception) {
            null
        }
    }
}
