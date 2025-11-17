// file: AuthService.kt
package com.tencongty.autobottiktok.websocket

import android.util.Log
import com.tencongty.autobottiktok.config.PusherConfig
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import javax.net.ssl.HostnameVerifier
import java.util.concurrent.TimeUnit

// file: AuthService.kt
// file: AuthService.kt
object AuthService {
    private const val TAG = "AuthService"
    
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
                .sslSocketFactory(sslSocketFactory, trustAllCerts[0] as X509TrustManager)
                .hostnameVerifier(HostnameVerifier { _, _ -> true })
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create unsafe client, using default: ${e.message}")
            OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
    
    private val httpClient = createUnsafeOkHttpClient()

    fun getAuthHeader(
        bearerToken: String,
        channelName: String,
        socketId: String
    ): String? {
        // Sử dụng endpoint mới /api/broadcasting/auth như Laravel Broadcasting
        val url = PusherConfig.getAuthUrl()
        Log.d(TAG, "🔐 Auth URL = $url")
        Log.d(TAG, "📡 Channel: $channelName, Socket ID: $socketId")

        // JSON payload như Laravel Broadcasting mong đợi
        val payload = JSONObject().apply {
            put("socket_id", socketId)
            put("channel_name", channelName)
        }.toString()

        val body = payload
            .toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())

        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $bearerToken")
            .addHeader("Accept", "application/json")
            .addHeader("Content-Type", "application/json")
            .post(body)
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                Log.d(TAG, "🔐 Auth HTTP ${resp.code} → $text")
                
                if (!resp.isSuccessful) {
                    Log.e(TAG, "❌ Auth failed with HTTP ${resp.code}")
                    return null
                }
                
                // Parse response từ Laravel Broadcasting
                val jsonResponse = JSONObject(text)
                val auth = jsonResponse.optString("auth", null)
                
                if (auth != null) {
                    Log.d(TAG, "✅ Auth successful for channel $channelName")
                    Log.d(TAG, "🔑 Auth signature: ${auth.take(20)}...")
                } else {
                    Log.w(TAG, "⚠️ No auth field in response")
                    Log.d(TAG, "🔍 Response keys: ${jsonResponse.keys().asSequence().toList()}")
                }
                
                auth
            }
        } catch (ex: Exception) {
            Log.e(TAG, "❌ Auth exception:", ex)
            null
        }
    }
}


