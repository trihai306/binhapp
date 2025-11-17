package com.tencongty.autobottiktok.repository

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.tencongty.autobottiktok.BuildConfig
import com.tencongty.autobottiktok.config.ApiConfig
import com.tencongty.autobottiktok.manager.ProxyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.NetworkInterface

/**
 * Repository class để xử lý các API calls liên quan đến tasks
 */
class TaskRepository(private val context: Context) {

    /**
     * Cập nhật trạng thái task
     * PUT https://.../api/tasks/{taskId}/status
     */
    suspend fun updateTaskStatus(
        taskId: Int,
        status: String,                 // "running" | "completed" | "failed"
        resultList: List<String>? = null,
        errorMessage: String? = null,
        bearerToken: String
    ): ApiResult = withContext(Dispatchers.IO) {
        val url = ApiConfig.buildUrl(ApiConfig.Endpoints.TASK_STATUS, "taskId" to taskId.toString())
        val body = JSONObject().apply {
            put("status", status)
            put("result", resultList?.let { JSONArray(it) } ?: JSONObject.NULL)
            put("error_message", errorMessage ?: JSONObject.NULL)
        }
        // Sử dụng ProxyManager.callHttpWithoutProxy thay vì ApiHelper.callApi
        val bodyString = body.toString()
        val requestBody = RequestBody.create("application/json".toMediaType(), bodyString)
        
        val response = ProxyManager.callHttpWithoutProxy(
            url = url,
            method = "POST",
            headers = ApiConfig.getDefaultHeaders(bearerToken),
            body = requestBody,
            tag = "UpdateTaskStatus"
        )
        
        // Convert response về ApiResult format
        if (response != null) {
            ApiResult(success = true, body = response, code = 200, error = null)
        } else {
            ApiResult(success = false, body = null, code = 500, error = "Proxy request failed")
        }
    }

    /**
     * Đăng ký thiết bị và đợi kết quả (synchronous)
     * @return true nếu đăng ký thành công, false nếu thất bại
     */
    suspend fun callRegisterDeviceAndWait(bearerToken: String?): Boolean =
        withContext(Dispatchers.IO) {
            if (bearerToken.isNullOrBlank()) {
                return@withContext false
            }

            // Lấy user_id từ SharedPreferences (đã được lưu khi login)
            val sharedPreferences = context.getSharedPreferences("MyAppPreferences", Context.MODE_PRIVATE)
            var userId = sharedPreferences.getString("UserID", "")

            // Nếu chưa có user_id, gọi API GET /api/profile để lấy
            if (userId.isNullOrBlank()) {
                val userProfileResult = ProxyManager.callHttpWithoutProxy(
                    url = ApiConfig.buildUrl(ApiConfig.Endpoints.PROFILE),
                    method = "GET",
                    headers = ApiConfig.getDefaultHeaders(bearerToken),
                    tag = "GetUserProfile"
                )

                if (userProfileResult != null) {
                    try {
                        val userJson = JSONObject(userProfileResult)
                        userId = userJson.optString("id", "")

                        if (userId.isNotEmpty()) {
                            // Lưu user_id vào SharedPreferences để sử dụng lần sau
                            sharedPreferences.edit().putString("UserID", userId).apply()
                        } else {
                            return@withContext false
                        }
                    } catch (e: Exception) {
                        return@withContext false
                    }
                } else {
                    return@withContext false
                }
            }

            val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            val osVersion = Build.VERSION.RELEASE ?: "unknown"
            val model = Build.MODEL ?: "unknown"
            val ipAddress = getLocalIpAddress() ?: "0.0.0.0"
            val ua = System.getProperty("http.agent") ?: "unknown"

            val body = JSONObject().apply {
                // Sử dụng cấu trúc JSON mới theo yêu cầu của user
                put("device_name", "$model $androidId")
                put("device_id", androidId)
                put("device_type", "mobile")
                put("platform", "Android")
                put("app_version", BuildConfig.VERSION_NAME)
                put("ip_address", ipAddress)
                put("user_agent", ua)
                put("status", "active")
                put("push_tokens", JSONArray().apply {
                    put("default_token") // Thêm một token mặc định thay vì array rỗng
                })
                // Thêm user_id để server biết thiết bị này thuộc về user nào
                put("user_id", userId)
            }

            try {
                val bodyString = body.toString()
                val requestBody = RequestBody.create("application/json".toMediaType(), bodyString)
                
                val result = ProxyManager.callHttpWithoutProxy(
                    url = ApiConfig.buildUrl(ApiConfig.Endpoints.DEVICES),
                    method = "POST",
                    headers = ApiConfig.getDefaultHeaders(bearerToken),
                    body = requestBody,
                    tag = "RegisterDeviceAndWait"
                )

                return@withContext result != null
            } catch (e: Exception) {
                return@withContext false
            }
        }

    /**
     * Gọi API /api/login-with-token, truyền vào payload { "token": "<etToken>" }
     * và trả về chuỗi Bearer token (hoặc null nếu thất bại)
     */
    suspend fun callAPIGetToken(etToken: String?): String? {
        if (etToken.isNullOrBlank()) return null

        val body = JSONObject().apply { put("token", etToken) }

        val bodyString = body.toString()
        val requestBody = RequestBody.create("application/json".toMediaType(), bodyString)
        
        val response = ProxyManager.callHttpWithoutProxy(
            url = ApiConfig.buildUrl(ApiConfig.Endpoints.LOGIN_WITH_TOKEN),
            method = "POST",
            headers = ApiConfig.getDefaultHeaders(),
            body = requestBody,
            tag = "GetToken"
        )

        return if (response != null) {
            try {
                val jsonResponse = JSONObject(response)

                // Theo response mới, token nằm ở root level
                val token = jsonResponse.optString("token", null)

                if (token != null) {
                    // Lưu thông tin user vào SharedPreferences nếu có
                    if (jsonResponse.has("user")) {
                        val user = jsonResponse.getJSONObject("user")
                        val userId = user.optString("id", "")

                        // Lưu user_id vào SharedPreferences để sử dụng sau này
                        if (userId.isNotEmpty()) {
                            val sharedPreferences =
                                context.getSharedPreferences("MyAppPreferences", Context.MODE_PRIVATE)
                            sharedPreferences.edit().putString("UserID", userId).apply()
                        }
                    }
                }

                token
            } catch (e: JSONException) {
                null
            }
        } else {
            null
        }
    }

    /**
     * Gọi API GET /api/app/devices/{device}/tasks và trả về trường "tasks" (ở dạng String) nếu thành công.
     * @param deviceId   ID thiết bị (ví dụ "527dcaad01f3053b")
     * @param bearerToken  Bearer token để xác thực
     * @return tasks String hoặc null nếu lỗi
     */
    suspend fun callAPIGetDeviceTasks(
        deviceId: String,
        bearerToken: String?
    ): String? = withContext(Dispatchers.IO) {
        if (bearerToken.isNullOrBlank()) {
            return@withContext null
        }

        val url = ApiConfig.buildUrl(ApiConfig.Endpoints.DEVICE_TASKS, "deviceId" to deviceId)

        val response = ProxyManager.callHttpWithoutProxy(
            url = url,
            method = "GET",
            headers = ApiConfig.getDefaultHeaders(bearerToken),
            tag = "GetDeviceTasks"
        )

        return@withContext if (response != null) {
            try {
                // Response có thể dạng {"success":true,"tasks":[...]} hoặc {"success":true,"tasks":"[...]"}
                val responseBody = response

                if (responseBody.isBlank()) {
                    return@withContext null
                }

                val jsonResponse = JSONObject(responseBody)
                val tasksAny = jsonResponse.opt("tasks")
                when (tasksAny) {
                    is JSONArray -> tasksAny.toString()
                    is String -> tasksAny
                    else -> null
                }
            } catch (e: JSONException) {
                null
            }
        } else {
            null
        }
    }

    // Ví dụ helper để lấy IP local (nếu cần)
    private fun getLocalIpAddress(): String? {
        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { !it.isLoopbackAddress && it.hostAddress.indexOf(':') < 0 }
                ?.hostAddress
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Data class để chứa kết quả API call
 */
data class ApiResult(
    val success: Boolean,
    val body: String?,
    val code: Int,
    val error: String?
)
