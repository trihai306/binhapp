// --------------------
// ProxyManager.kt
// --------------------
package com.tencongty.autobottiktok.manager

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.Credentials
import org.json.JSONObject
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import javax.net.ssl.HostnameVerifier
import java.util.concurrent.TimeUnit

/**
 * Quản lý proxy và thực thi HTTP requests chung cho toàn ứng dụng.
 *
 * - Hỗ trợ lấy proxy từ API WWProxy hoặc cấu hình thủ công.
 * - Log chi tiết và retry khi proxy không khả dụng.
 * - Thay đổi IP tự động khi mạng bật lại.
 */
object ProxyManager {
    private const val TAG = "ProxyManager"
    private const val USER_API_KEY = "UK-7a7bceb9-b108-4a24-918b-cff78c85a6ba"

    private var currentProxy: ProxyInfo? = null
    private var manualProxy: ProxyInfo? = null

    data class ProxyInfo(
        val ip: String,
        val port: Int,
        val username: String? = null,
        val password: String? = null
    )

    /**
     * Cấu hình proxy thủ công với chuỗi "IP:PORT" hoặc "IP:PORT:USER:PASS".
     */
    fun setManualProxy(proxyStr: String) {
        manualProxy = try {
            val parts = proxyStr.split(":")
            when (parts.size) {
                2 -> ProxyInfo(parts[0], parts[1].toInt())
                4 -> ProxyInfo(parts[0], parts[1].toInt(), parts[2], parts[3])
                else -> throw IllegalArgumentException("Định dạng proxy không hợp lệ: $proxyStr")
            }.also { info ->
                Log.d(TAG, "Manual proxy set: ${info.ip}:${info.port}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Invalid manual proxy: ${e.message}")
            null
        }
    }

    /**
     * Xóa cache proxy để ép fetch mới lần sau.
     */
    fun clearCache() {
        currentProxy = null
        Log.d(TAG, "Proxy cache cleared")
    }
    
    /**
     * Xóa manual proxy và reset về chế độ không proxy
     */
    fun clearManualProxy() {
        manualProxy = null
        currentProxy = null
        Log.d(TAG, "Manual proxy cleared - reset to no proxy mode")
    }

    // ---------- Network Listener ----------------

    private lateinit var connectivityManager: ConnectivityManager
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            Log.d(TAG, "Network available → clearing proxy cache & prefetching new proxy")
            clearCache()

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val caps = connectivityManager.getNetworkCapabilities(network)
                    val isCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true

                    Log.d(TAG, "Network available. Cellular(4G) = $isCellular")

                    CoroutineScope(Dispatchers.IO).launch {
                        if (isCellular) {
                            // Khi 4G bật → lấy proxy mới hoặc dùng manual
                            clearCache()
                            val newProxy = getValidProxy()
                            currentProxy = newProxy
                            Log.d(TAG, "✅ Updated proxy for 4G: ${newProxy?.ip ?: "using device IP"}")
                        } else {
                            // Không phải 4G → reset proxy, dùng IP mặc định
                            clearCache()
                            currentProxy = null
                            Log.d(TAG, "🔄 Not 4G → using device IP")
                        }
                    }

                } catch (e: Exception) {
                    Log.e(TAG, "Prefetch proxy failed: ${e.localizedMessage}")
                }
            }
        }

        override fun onLost(network: Network) {
            Log.d(TAG, "Network lost")
        }
    }

    /**
     * Khởi tạo listener để lắng nghe sự kiện mạng.
     * Gọi 1 lần tại Application.onCreate().
     */
    @RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    fun initNetworkListener(context: Context) {
        connectivityManager =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        connectivityManager.registerNetworkCallback(request, networkCallback)
        Log.d(TAG, "Network listener registered")
    }

    /**
     * Giải phóng listener, gọi tại Application.onTerminate() để tránh leak.
     */
    @RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    fun releaseNetworkListener() {
        if (::connectivityManager.isInitialized) {
            connectivityManager.unregisterNetworkCallback(networkCallback)
            Log.d(TAG, "Network listener unregistered")
        }
    }

    // ---------- Proxy Fetching Logic ----------------

    private suspend fun getValidProxy(): ProxyInfo? = withContext(Dispatchers.IO) {
        // 1️⃣ Nếu manual proxy hợp lệ → dùng luôn
        manualProxy?.takeIf { it.ip.isNotBlank() && it.port > 0 }?.let {
            Log.d(TAG, "✅ Using manual proxy: ${it.ip}:${it.port}")
            return@withContext it
        } ?: Log.w(TAG, "⚠️ Manual proxy is not set or invalid, fallback to device IP (4G/WiFi)")

        // 2️⃣ Không có manual → dùng IP mặc định (4G)
        return@withContext null
    }



    private suspend fun fetchNewProxy(): ProxyInfo? = withContext(Dispatchers.IO) {
        val url = "https://wwproxy.com/api/client/proxy/available?key=$USER_API_KEY&provinceId=-1"
        Log.d(TAG, "Requesting proxy from $url")
        createUnsafeOkHttpClient().newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
            Log.d(TAG, "WWProxy response: HTTP ${resp.code}")
            if (!resp.isSuccessful) return@withContext null
            val jo = JSONObject(resp.body?.string().orEmpty())
            if (jo.optString("status") != "OK") return@withContext null
            val data = jo.getJSONObject("data")
            val parts = data.getString("proxy").split(":")
            return@withContext when (parts.size) {
                2 -> ProxyInfo(parts[0], parts[1].toInt())
                4 -> ProxyInfo(parts[0], parts[1].toInt(), parts[2], parts[3])
                else -> null
            }
        }
    }

    private suspend fun fetchCurrentProxy(): ProxyInfo? = withContext(Dispatchers.IO) {
        val url = "https://wwproxy.com/api/client/proxy/current?key=$USER_API_KEY"
        Log.d(TAG, "Fetching current proxy from $url")
        try {
            createUnsafeOkHttpClient().newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val jo = JSONObject(resp.body?.string().orEmpty())
                if (jo.optString("status") != "OK") return@withContext null
                val data = jo.getJSONObject("data")
                val parts = data.optString("proxy").split(":")
                return@withContext when (parts.size) {
                    2 -> ProxyInfo(parts[0], parts[1].toInt())
                    4 -> ProxyInfo(parts[0], parts[1].toInt(), parts[2], parts[3])
                    else -> null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch current proxy: ${e.message}")
            return@withContext null
        }
    }

    /**
     * Tạo unsafe OkHttpClient bỏ qua SSL validation
     */
    private fun createUnsafeOkHttpClient(): OkHttpClient {
        return try {
            // Create a trust manager that accepts all certificates
            val trustAllCerts = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            })

            // Install the all-trusting trust manager
            val sslContext = SSLContext.getInstance("SSL")
            sslContext.init(null, trustAllCerts, java.security.SecureRandom())

            // Create an ssl socket factory with our all-trusting manager
            val sslSocketFactory = sslContext.socketFactory

            OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY) // Explicitly no proxy
                .sslSocketFactory(sslSocketFactory, trustAllCerts[0] as X509TrustManager)
                .hostnameVerifier(HostnameVerifier { _, _ -> true })
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create unsafe client, using default: ${e.message}")
            OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }

    /**
     * Gọi HTTP không sử dụng proxy, retry 2 lần khi thất bại.
     * Bỏ qua SSL validation để tránh certificate errors.
     */
    @Throws(IOException::class)
    suspend fun callHttpWithoutProxy(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: RequestBody? = null,
        tag: String = "HttpCall"
    ): String? = withContext(Dispatchers.IO) {
        repeat(2) { attempt ->
            try {
                Log.d(tag, "[$attempt] Making HTTP request without proxy to: $url")
                
                val client = createUnsafeOkHttpClient()
                val reqBuilder = Request.Builder().url(url)

                if (method.equals("GET", ignoreCase = true)) reqBuilder.get()
                else reqBuilder.method(method.uppercase(), body)

                headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }

                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(tag, "[$attempt] HTTP ${resp.code} for $url")
                        throw IOException("HTTP ${resp.code}")
                    }
                    Log.d(tag, "[$attempt] Success: ${resp.code} for $url")
                    return@withContext resp.body?.string()
                }

            } catch (e: Exception) {
                Log.e(tag, "[$attempt] Request failed: ${e.localizedMessage}")
                if (attempt == 1) {
                    // Last attempt failed
                    Log.e(tag, "All attempts failed for $url")
                }
            }
        }
        Log.e(tag, "All HTTP attempts failed for $url")
        null
    }


    /**
     * Extension để cấu hình Proxy vào OkHttpClient.Builder
     */
    private fun OkHttpClient.Builder.applyProxy(proxyInfo: ProxyInfo): OkHttpClient.Builder {
        val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(proxyInfo.ip, proxyInfo.port))
        this.proxy(proxy)
        proxyInfo.username?.let { user ->
            this.proxyAuthenticator { _, response ->
                val cred = Credentials.basic(user, proxyInfo.password ?: "")
                response.request.newBuilder().header("Proxy-Authorization", cred).build()
            }
        }
        return this
    }
}
