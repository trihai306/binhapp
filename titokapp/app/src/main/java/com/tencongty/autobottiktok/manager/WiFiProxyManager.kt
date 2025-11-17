package com.tencongty.autobottiktok.manager

import android.content.Context
import android.provider.Settings
import android.util.Log

/**
 * WiFiProxyManager - Quản lý cấu hình proxy cho WiFi
 * Sử dụng Settings.Global để cấu hình proxy hệ thống
 */
class WiFiProxyManager(private val context: Context) {
    
    companion object {
        private const val TAG = "WiFiProxyManager"
    }
    
    /**
     * Cấu hình proxy cho WiFi hiện tại
     * @param proxyHost Địa chỉ IP proxy server
     * @param proxyPort Port của proxy server
     * @param bypassList Danh sách host không dùng proxy (cách nhau bởi dấu phẩy)
     */
    fun setWiFiProxy(proxyHost: String, proxyPort: Int, bypassList: String = "") {
        try {
            Log.d(TAG, "🔧 Bắt đầu cấu hình proxy WiFi: $proxyHost:$proxyPort")
            
            // 1. Cấu hình proxy chính
            val proxyString = "$proxyHost:$proxyPort"
            val result = Settings.Global.putString(
                context.contentResolver,
                Settings.Global.HTTP_PROXY,
                proxyString
            )
            
            if (result) {
                Log.d(TAG, "✅ Đã cấu hình HTTP_PROXY: $proxyString")
            } else {
                Log.e(TAG, "❌ Không thể cấu hình HTTP_PROXY")
            }
            
            // 2. Thiết lập bypass list (các host không dùng proxy)
            if (bypassList.isNotEmpty()) {
                val bypassResult = Settings.Global.putString(
                    context.contentResolver,
                    "global_http_proxy_exclusion_list",
                    bypassList
                )
                
                if (bypassResult) {
                    Log.d(TAG, "✅ Đã cấu hình bypass list: $bypassList")
                } else {
                    Log.e(TAG, "❌ Không thể cấu hình bypass list")
                }
            }
            
            // 3. Kiểm tra lại cấu hình
            val currentProxy = getCurrentProxy()
            Log.d(TAG, "🔍 Proxy hiện tại: $currentProxy")
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi cấu hình proxy: ${e.message}")
        }
    }
    
    /**
     * Tắt proxy WiFi
     */
    fun disableWiFiProxy() {
        try {
            Log.d(TAG, "🔧 Bắt đầu tắt proxy WiFi")
            
            // 1. Xóa cấu hình proxy
            val result = Settings.Global.putString(
                context.contentResolver,
                Settings.Global.HTTP_PROXY,
                ""
            )
            
            if (result) {
                Log.d(TAG, "✅ Đã xóa cấu hình HTTP_PROXY")
            } else {
                Log.e(TAG, "❌ Không thể xóa cấu hình HTTP_PROXY")
            }
            
            // 2. Xóa bypass list
            val bypassResult = Settings.Global.putString(
                context.contentResolver,
                "global_http_proxy_exclusion_list",
                ""
            )
            
            if (bypassResult) {
                Log.d(TAG, "✅ Đã xóa bypass list")
            } else {
                Log.e(TAG, "❌ Không thể xóa bypass list")
            }
            
            // 3. Kiểm tra lại
            val currentProxy = getCurrentProxy()
            Log.d(TAG, "🔍 Proxy sau khi tắt: $currentProxy")
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi tắt proxy: ${e.message}")
        }
    }
    
    /**
     * Kiểm tra trạng thái proxy hiện tại
     */
    fun getCurrentProxy(): String? {
        return try {
            val proxy = Settings.Global.getString(context.contentResolver, Settings.Global.HTTP_PROXY)
            Log.d(TAG, "🔍 Current proxy: $proxy")
            proxy
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi đọc proxy: ${e.message}")
            null
        }
    }
    
    /**
     * Kiểm tra xem proxy có đang được cấu hình không
     */
    fun isProxyEnabled(): Boolean {
        val currentProxy = getCurrentProxy()
        return !currentProxy.isNullOrBlank()
    }
    
    /**
     * Lấy thông tin proxy hiện tại dưới dạng object
     */
    fun getProxyInfo(): ProxyInfo? {
        val currentProxy = getCurrentProxy()
        if (currentProxy.isNullOrBlank()) {
            return null
        }
        
        return try {
            val parts = currentProxy.split(":")
            if (parts.size >= 2) {
                ProxyInfo(
                    host = parts[0],
                    port = parts[1].toIntOrNull() ?: 8080
                )
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi parse proxy info: ${e.message}")
            null
        }
    }
    
    /**
     * Data class chứa thông tin proxy
     */
    data class ProxyInfo(
        val host: String,
        val port: Int
    ) {
        override fun toString(): String {
            return "$host:$port"
        }
    }
}
