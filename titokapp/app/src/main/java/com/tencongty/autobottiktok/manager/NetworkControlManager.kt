package com.tencongty.autobottiktok.manager

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log

/**
 * NetworkControlManager - Chỉ để đọc trạng thái mạng (không điều khiển)
 * Dùng cho việc hiển thị status trong UI
 */
object NetworkControlManager {
    private const val TAG = "NetworkControlManager"
    
    /**
     * Kiểm tra trạng thái Mobile Data hiện tại (chỉ đọc)
     */
    fun isMobileDataEnabled(context: Context): Boolean {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Android 8.0+ - Kiểm tra active network
                val activeNetworkInfo = connectivityManager.activeNetworkInfo
                val isMobileActive = activeNetworkInfo?.type == ConnectivityManager.TYPE_MOBILE && activeNetworkInfo.isConnected
                Log.d(TAG, "Mobile data enabled (API 26+): $isMobileActive")
                isMobileActive
            } else {
                // Android < 8.0 - Sử dụng Settings.Global để đọc
                val mobileDataEnabled = Settings.Global.getInt(
                    context.contentResolver,
                    "mobile_data", 1
                ) == 1
                Log.d(TAG, "Mobile data enabled (Legacy): $mobileDataEnabled")
                mobileDataEnabled
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking mobile data status: ${e.message}")
            false
        }
    }
    
    /**
     * Lấy thông tin mạng hiện tại (chỉ đọc)
     */
    fun getNetworkInfo(context: Context): String {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val activeNetwork = connectivityManager.activeNetworkInfo
            
            if (activeNetwork == null) {
                "Không có kết nối mạng"
            } else {
                val typeName = when (activeNetwork.type) {
                    ConnectivityManager.TYPE_WIFI -> "WiFi"
                    ConnectivityManager.TYPE_MOBILE -> "Mobile Data (${activeNetwork.subtypeName})"
                    else -> "Khác (${activeNetwork.typeName})"
                }
                "Kết nối: $typeName, Trạng thái: ${if (activeNetwork.isConnected) "Đã kết nối" else "Không kết nối"}"
            }
        } catch (e: Exception) {
            "Lỗi khi lấy thông tin mạng: ${e.message}"
        }
    }
}
