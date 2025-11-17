package com.tencongty.autobottiktok.manager

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException

/**
 * InstallPermissionManager - Quản lý quyền cài đặt APK và xử lý lifecycle
 * 
 * Workflow:
 * 1. Check quyền install packages
 * 2. Lưu trạng thái pending update khi cần permission
 * 3. Tự động tiếp tục update khi user quay lại với permission granted
 */
class InstallPermissionManager(private val context: Context) {
    
    companion object {
        private const val TAG = "InstallPermissionManager"
        private const val PREFS_NAME = "install_permission_prefs"
        private const val KEY_PENDING_UPDATE = "pending_update"
        private const val KEY_WAITING_FOR_PERMISSION = "waiting_for_permission"
        private const val KEY_LAST_CHECK_TIME = "last_check_time"
    }
    
    private val sharedPrefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()
    
    /**
     * Kiểm tra quyền cài đặt từ unknown sources
     */
    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            // Android < 8.0 không cần permission riêng
            true
        }
    }
    
    /**
     * Mở Settings để user cấp quyền
     */
    fun openInstallUnknownAppsSettings() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            
            context.startActivity(intent)
            Log.d(TAG, "🔓 Opened install unknown apps settings")
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error opening install settings", e)
            
            // Fallback: mở Settings general
            try {
                val fallbackIntent = Intent(Settings.ACTION_APPLICATION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
            } catch (e2: Exception) {
                Log.e(TAG, "❌ Error opening fallback settings", e2)
            }
        }
    }
    
    /**
     * Lưu trạng thái pending update
     */
    fun savePendingUpdate(updateInfo: UpdateInfo) {
        try {
            val updateJson = gson.toJson(updateInfo)
            
            sharedPrefs.edit().apply {
                putString(KEY_PENDING_UPDATE, updateJson)
                putBoolean(KEY_WAITING_FOR_PERMISSION, true)
                putLong(KEY_LAST_CHECK_TIME, System.currentTimeMillis())
                apply()
            }
            
            Log.d(TAG, "💾 Saved pending update: ${updateInfo.latestVersion}")
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error saving pending update", e)
        }
    }
    
    /**
     * Lấy thông tin pending update
     */
    fun getPendingUpdate(): UpdateInfo? {
        return try {
            val updateJson = sharedPrefs.getString(KEY_PENDING_UPDATE, null)
            val isWaiting = sharedPrefs.getBoolean(KEY_WAITING_FOR_PERMISSION, false)
            
            if (updateJson != null && isWaiting) {
                gson.fromJson(updateJson, UpdateInfo::class.java)
            } else {
                null
            }
            
        } catch (e: JsonSyntaxException) {
            Log.e(TAG, "❌ Error parsing pending update JSON", e)
            clearPendingUpdate()
            null
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error getting pending update", e)
            null
        }
    }
    
    /**
     * Xóa trạng thái pending update
     */
    fun clearPendingUpdate() {
        sharedPrefs.edit().apply {
            remove(KEY_PENDING_UPDATE)
            remove(KEY_WAITING_FOR_PERMISSION)
            remove(KEY_LAST_CHECK_TIME)
            apply()
        }
        
        Log.d(TAG, "🗑️ Cleared pending update state")
    }
    
    /**
     * Kiểm tra xem có đang chờ permission không
     */
    fun isWaitingForPermission(): Boolean {
        return sharedPrefs.getBoolean(KEY_WAITING_FOR_PERMISSION, false)
    }
    
    /**
     * Kiểm tra xem pending update có còn hợp lệ không (trong 10 phút)
     */
    fun isPendingUpdateValid(): Boolean {
        val lastCheckTime = sharedPrefs.getLong(KEY_LAST_CHECK_TIME, 0)
        val currentTime = System.currentTimeMillis()
        val timeDiff = currentTime - lastCheckTime
        
        // Pending update chỉ có hiệu lực trong 10 phút
        val isValid = timeDiff < 10 * 60 * 1000 // 10 minutes
        
        if (!isValid && isWaitingForPermission()) {
            Log.d(TAG, "⏰ Pending update expired, clearing...")
            clearPendingUpdate()
        }
        
        return isValid
    }
    
    /**
     * Xử lý khi user quay lại app (gọi từ onResume)
     */
    fun handleAppResume(): UpdateInfo? {
        Log.d(TAG, "🔄 Handling app resume...")
        
        // Kiểm tra xem có pending update không
        if (!isWaitingForPermission() || !isPendingUpdateValid()) {
            Log.d(TAG, "ℹ️ No valid pending update")
            return null
        }
        
        // Kiểm tra permission đã được cấp chưa
        if (!canInstallPackages()) {
            Log.d(TAG, "❌ Install permission still not granted")
            return null
        }
        
        // Permission đã được cấp, lấy pending update
        val pendingUpdate = getPendingUpdate()
        
        if (pendingUpdate != null) {
            Log.d(TAG, "✅ Permission granted! Resuming update for ${pendingUpdate.latestVersion}")
            clearPendingUpdate()
            return pendingUpdate
        }
        
        return null
    }
    
    /**
     * Log thông tin debug
     */
    fun logDebugInfo() {
        Log.d(TAG, "🔍 InstallPermissionManager Debug Info:")
        Log.d(TAG, "  - Can install packages: ${canInstallPackages()}")
        Log.d(TAG, "  - Waiting for permission: ${isWaitingForPermission()}")
        Log.d(TAG, "  - Pending update valid: ${isPendingUpdateValid()}")
        Log.d(TAG, "  - Has pending update: ${getPendingUpdate() != null}")
        
        val lastCheckTime = sharedPrefs.getLong(KEY_LAST_CHECK_TIME, 0)
        if (lastCheckTime > 0) {
            val timeSinceCheck = (System.currentTimeMillis() - lastCheckTime) / 1000
            Log.d(TAG, "  - Time since last check: ${timeSinceCheck}s")
        }
    }
}
