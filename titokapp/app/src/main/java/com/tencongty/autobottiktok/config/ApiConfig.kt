package com.tencongty.autobottiktok.config

/**
 * Cấu hình API cho ứng dụng
 * Quản lý base URL và các endpoints
 */
object ApiConfig {
    
    // Base URL cho API - Tạm thời sử dụng domain cũ để test
    const val BASE_URL = "https://api.lionsoftware.vn"
    
    // API Endpoints
    object Endpoints {
        // Authentication
        const val LOGIN_WITH_TOKEN = "/api/login-with-token"
        const val PROFILE = "/api/profile"
        
        // Device Management
        const val DEVICES = "/api/app/devices"
        const val DEVICE_TASKS = "/api/app/devices/{deviceId}/tasks"
        
        // Task Management
        const val TASK_STATUS = "/api/app/tasks/{taskId}/status"
        
        // Facebook Account Management
        const val FACEBOOK_ACCOUNT_UPDATE = "/api/app/devices/{deviceId}/facebook-accounts/{facebookAccountId}"
        
        // Content Management
        const val REMOVE_CONTENTS = "/api/content-groups/{contentGroupId}/remove-contents"
    }
    
    /**
     * Tạo URL đầy đủ từ endpoint
     */
    fun buildUrl(endpoint: String): String {
        return BASE_URL + endpoint
    }
    
    /**
     * Tạo URL với parameters
     */
    fun buildUrl(endpoint: String, vararg params: kotlin.Pair<String, String>): String {
        var url = BASE_URL + endpoint
        params.forEach { (key, value) ->
            url = url.replace("{$key}", value)
        }
        return url
    }
    
    /**
     * Headers mặc định cho API calls
     */
    fun getDefaultHeaders(bearerToken: String? = null): Map<String, String> {
        val headers = mutableMapOf<String, String>()
        headers["Accept"] = "application/json"
        headers["Content-Type"] = "application/json"
        
        bearerToken?.let {
            headers["Authorization"] = "Bearer $it"
        }
        
        return headers
    }
}
