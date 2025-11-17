package com.tencongty.autobottiktok.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import android.net.Uri
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import javax.net.ssl.HostnameVerifier
import java.util.concurrent.TimeUnit
import android.util.Log

object ApiHelper {
    private const val TAG = "ApiHelper"
    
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
    
    private val client = createUnsafeOkHttpClient()

    data class ApiResult(
        val success: Boolean,
        val code: Int,
        val body: String?,
        val error: String? = null
    )

    suspend fun callApi(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        bodyJson: JSONObject? = null
    ): ApiResult = withContext(Dispatchers.IO) {
        try {
            // 1. Xây dựng body nếu có
            val requestBody = bodyJson?.let {
                it.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            }

            // 2. Xây dựng Request
            val reqBuilder = Request.Builder()
                .url(url)

            // 3. Add headers
            headers.forEach { (k, v) ->
                reqBuilder.addHeader(k, v)
            }

            // 4. Chọn method
            when (method.uppercase()) {
                "GET"    -> reqBuilder.get()
                "POST"   -> reqBuilder.post(requestBody ?: ByteArray(0).toRequestBody())
                "PUT"    -> reqBuilder.put(requestBody ?: ByteArray(0).toRequestBody())
                "DELETE" -> if (requestBody != null) reqBuilder.delete(requestBody) else reqBuilder.delete()
                else     -> throw IllegalArgumentException("Unsupported HTTP method: $method")
            }
            val request = reqBuilder.build()

            // 5. Thực thi và trả kết quả
            client.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string()
                if (resp.isSuccessful) {
                    ApiResult(true, resp.code, bodyStr)
                } else {
                    ApiResult(false, resp.code, bodyStr, "HTTP ${resp.code}")
                }
            }
        } catch (e: IOException) {
            ApiResult(false, -1, null, e.localizedMessage)
        }
    }

    /**
     * Tải file từ một URL và lưu vào thư mục cache của ứng dụng.
     * @param fileUrl URL của file cần tải.
     * @param destinationDir Thư mục để lưu file.
     * @return File object nếu thành công, null nếu thất bại.
     */
    suspend fun downloadFile(fileUrl: String, destinationDir: File): File? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(fileUrl).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    // Log lỗi hoặc xử lý lỗi
                    return@withContext null
                }

                // Tạo thư mục nếu chưa tồn tại
                if (!destinationDir.exists()) {
                    destinationDir.mkdirs()
                }

                // Tạo file đích
                val downloadedFile = File(destinationDir, Uri.parse(fileUrl).lastPathSegment ?: "temp_${System.currentTimeMillis()}")

                response.body?.byteStream()?.use { inputStream ->
                    FileOutputStream(downloadedFile).use { outputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                return@withContext downloadedFile
            }
        } catch (e: IOException) {
            e.printStackTrace()
            return@withContext null
        }
    }
}
