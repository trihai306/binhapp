package com.tencongty.autobottiktok.manager

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.tencongty.autobottiktok.BuildConfig
import com.tencongty.autobottiktok.utils.VersionUtils

/**
 * UpdateManager - Quản lý việc kiểm tra và cập nhật phiên bản app
 * 
 * Workflow:
 * 1. Kiểm tra phiên bản hiện tại vs phiên bản mới nhất từ Firebase Remote Config
 * 2. Hiển thị popup thông báo nếu có bản cập nhật
 * 3. Tải và cài đặt APK mới
 */
class UpdateManager(private val context: Context) {
    
    companion object {
        private const val TAG = "UpdateManager"
        
        // Firebase Remote Config keys
        private const val KEY_LATEST_VERSION = "latest_version"
        private const val KEY_LATEST_VERSION_CODE = "latest_version_code"
        private const val KEY_UPDATE_URL = "update_url"
        private const val KEY_UPDATE_MESSAGE = "update_message"
        private const val KEY_FORCE_UPDATE = "force_update"
        private const val KEY_UPDATE_AVAILABLE = "update_available"
        
        // Default values
        private const val DEFAULT_UPDATE_MESSAGE = "Có phiên bản mới available! Bấm để cập nhật."
    }
    
    private val remoteConfig = FirebaseRemoteConfig.getInstance()
    private var updateDialogManager: UpdateDialogManager? = null
    private val installPermissionManager = InstallPermissionManager(context)
    
    /**
     * Kiểm tra có phiên bản mới hay không
     */
    fun checkForUpdate(callback: (hasUpdate: Boolean, updateInfo: UpdateInfo?) -> Unit) {
        Log.d(TAG, "🔍 Checking for app updates...")

        // Cho phép auto-update trong môi trường dev/debug để test
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "⚙️ DEBUG build: Auto-update is ENABLED for testing")
        }
        
        remoteConfig.fetchAndActivate().addOnCompleteListener { task ->
            if (task.isSuccessful) {
                try {
                    val updateAvailable = remoteConfig.getBoolean(KEY_UPDATE_AVAILABLE)
                    
                    if (!updateAvailable) {
                        Log.d(TAG, "✅ Update checking disabled in Remote Config")
                        callback(false, null)
                        return@addOnCompleteListener
                    }
                    
                    val latestVersion = remoteConfig.getString(KEY_LATEST_VERSION)
                    val latestVersionCode = remoteConfig.getLong(KEY_LATEST_VERSION_CODE).toInt()
                    val updateUrl = remoteConfig.getString(KEY_UPDATE_URL)
                    val updateMessage = remoteConfig.getString(KEY_UPDATE_MESSAGE).takeIf { it.isNotBlank() } 
                        ?: DEFAULT_UPDATE_MESSAGE
                    val forceUpdate = remoteConfig.getBoolean(KEY_FORCE_UPDATE)
                    
                    val currentVersionCode = BuildConfig.VERSION_CODE
                    val currentVersionName = BuildConfig.VERSION_NAME
                    
                    Log.d(TAG, "📱 Current version: $currentVersionName ($currentVersionCode)")
                    Log.d(TAG, "🆕 Latest version: $latestVersion ($latestVersionCode)")
                    Log.d(TAG, "🔗 Update URL: $updateUrl")
                    Log.d(TAG, "🔄 Update Available Flag: $updateAvailable")
                    Log.d(TAG, "⚡ Force Update: $forceUpdate")
                    
                    // So sánh version code
                    val hasUpdate = latestVersionCode > currentVersionCode && updateUrl.isNotBlank()
                    Log.d(TAG, "🔍 Version comparison: $latestVersionCode > $currentVersionCode = ${latestVersionCode > currentVersionCode}")
                    Log.d(TAG, "🔗 Update URL not blank: ${updateUrl.isNotBlank()}")
                    Log.d(TAG, "✅ Has Update Final: $hasUpdate")
                    
                    if (hasUpdate) {
                        val updateInfo = UpdateInfo(
                            latestVersion = latestVersion,
                            latestVersionCode = latestVersionCode,
                            currentVersion = currentVersionName,
                            currentVersionCode = currentVersionCode,
                            updateUrl = updateUrl,
                            updateMessage = updateMessage,
                            forceUpdate = forceUpdate
                        )
                        
                        Log.d(TAG, "🚀 Update available! $updateInfo")
                        callback(true, updateInfo)
                    } else {
                        Log.d(TAG, "✅ App is up to date")
                        callback(false, null)
                    }
                    
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Error checking for updates", e)
                    callback(false, null)
                }
            } else {
                Log.e(TAG, "❌ Failed to fetch Remote Config for updates")
                callback(false, null)
            }
        }
    }
    
    /**
     * Hiển thị dialog thông báo cập nhật
     */
    fun showUpdateDialog(updateInfo: UpdateInfo, onUserAction: (UpdateAction) -> Unit) {
        if (updateDialogManager == null) {
            updateDialogManager = UpdateDialogManager(context)
        }
        
        updateDialogManager?.showUpdateDialog(updateInfo) { action ->
            Log.d(TAG, "User selected update action: $action")
            onUserAction(action)
        }
    }
    
    /**
     * Bắt đầu quá trình tải và cài đặt APK
     */
    fun startDownloadAndInstall(updateInfo: UpdateInfo) {
        Log.d(TAG, "🔄 Starting download and install process...")
        
        val apkDownloader = APKDownloader(context)
        
        // Hiển thị progress dialog
        updateDialogManager?.showDownloadProgressDialog()
        
        apkDownloader.downloadAndInstall(
            url = updateInfo.updateUrl,
            fileName = "app_update_${updateInfo.latestVersionCode}.apk",
            onProgress = { progress ->
                Log.d(TAG, "📥 Download progress: $progress%")
                updateDialogManager?.updateProgressMessage("Đang tải... $progress%")
            },
            onSuccess = { filePath ->
                Log.d(TAG, "✅ Download completed: $filePath")
                updateDialogManager?.dismissCurrentDialog()
                // APK sẽ tự động được cài đặt bởi APKDownloader
            },
            onError = { error ->
                Log.e(TAG, "❌ Download failed: $error")
                updateDialogManager?.dismissCurrentDialog()
                
                // Kiểm tra nếu lỗi do permission
                if (error.contains("Cài đặt từ nguồn không xác định")) {
                    handlePermissionError(updateInfo, apkDownloader)
                } else {
                    // Cải thiện error message và retry logic
                    val isRetryable = isRetryableError(error)
                    updateDialogManager?.showErrorDialog(
                        title = "Lỗi tải file",
                        message = buildErrorMessage(error, isRetryable),
                        onRetry = if (isRetryable) {
                            { startDownloadAndInstall(updateInfo) }
                        } else null
                    )
                }
            }
        )
    }
    
    /**
     * Xử lý lỗi permission
     */
    private fun handlePermissionError(updateInfo: UpdateInfo, apkDownloader: APKDownloader) {
        // Lưu trạng thái pending update
        installPermissionManager.savePendingUpdate(updateInfo)
        
        updateDialogManager?.showPermissionRequiredDialog(
            onOpenSettings = {
                Log.d(TAG, "🔓 Opening install permission settings...")
                installPermissionManager.openInstallUnknownAppsSettings()
            },
            onCancel = {
                Log.d(TAG, "👤 User cancelled permission request")
                installPermissionManager.clearPendingUpdate()
            }
        )
    }
    
    /**
     * Kiểm tra xem lỗi có thể retry được không
     */
    private fun isRetryableError(error: String): Boolean {
        val retryableErrors = listOf(
            "Lỗi dữ liệu HTTP",
            "Lỗi không xác định",
            "Quá nhiều redirect",
            "Lỗi HTTP server",
            "Không thể tiếp tục tải file"
        )
        
        return retryableErrors.any { error.contains(it, ignoreCase = true) }
    }
    
    /**
     * Tạo error message với hướng dẫn cho user
     */
    private fun buildErrorMessage(error: String, isRetryable: Boolean): String {
        val baseMessage = error
        
        return if (isRetryable) {
            "$baseMessage\n\n💡 Có thể do mạng không ổn định. Bấm 'Thử lại' để tải lại."
        } else {
            when {
                error.contains("không hợp lệ") -> {
                    "$baseMessage\n\n💡 Hãy thử:\n• Kiểm tra link download\n• Tải file APK khác\n• Liên hệ nhà phát triển"
                }
                error.contains("Không đủ dung lượng") -> {
                    "$baseMessage\n\n💡 Hãy:\n• Xóa file không cần thiết\n• Dọn cache ứng dụng\n• Chuyển file sang thẻ SD"
                }
                error.contains("Không tìm thấy thẻ nhớ") -> {
                    "$baseMessage\n\n💡 Hãy:\n• Kiểm tra thẻ SD\n• Khởi động lại thiết bị"
                }
                else -> baseMessage
            }
        }
    }
    
    /**
     * Xử lý khi app resume - kiểm tra pending update
     */
    fun handleAppResume(): Boolean {
        Log.d(TAG, "🔄 Handling app resume for update manager...")
        
        installPermissionManager.logDebugInfo()
        
        val pendingUpdate = installPermissionManager.handleAppResume()
        
        if (pendingUpdate != null) {
            Log.d(TAG, "🚀 Resuming pending update: ${pendingUpdate.latestVersion} (force_update: ${pendingUpdate.forceUpdate})")
            
            // Hiển thị dialog theo force_update behavior
            handleResumeUpdateDialog(pendingUpdate)
            
            return true
        }
        
        return false
    }
    
    /**
     * Xử lý dialog resume update với force_update logic
     */
    private fun handleResumeUpdateDialog(updateInfo: UpdateInfo) {
        updateDialogManager?.showResumeUpdateDialog(updateInfo) { action ->
            handleResumeAction(updateInfo, action)
        }
    }
    
    /**
     * Xử lý action từ resume dialog
     */
    private fun handleResumeAction(updateInfo: UpdateInfo, action: UpdateAction) {
        when (action) {
            UpdateAction.UPDATE_NOW -> {
                Log.d(TAG, "👤 User chose to resume update")
                startDownloadAndInstall(updateInfo)
            }
            UpdateAction.REMIND_LATER -> {
                if (updateInfo.forceUpdate) {
                    Log.d(TAG, "⚠️ Force update cannot be delayed - must update now")
                    // Force update không thể hoãn, tự động bắt đầu download
                    startDownloadAndInstall(updateInfo)
                } else {
                    Log.d(TAG, "👤 User chose to remind later")
                    // Lưu lại để nhắc sau
                    installPermissionManager.savePendingUpdate(updateInfo)
                }
            }
            UpdateAction.SKIP_VERSION -> {
                if (updateInfo.forceUpdate) {
                    Log.d(TAG, "⚠️ Force update cannot be skipped - must update now")
                    // Force update không thể skip, tự động bắt đầu download
                    startDownloadAndInstall(updateInfo)
                } else {
                    Log.d(TAG, "👤 User chose to skip this version")
                    // Không làm gì, đã clear rồi
                }
            }
        }
    }
    
    /**
     * Clear tất cả pending updates
     */
    fun clearPendingUpdates() {
        installPermissionManager.clearPendingUpdate()
        Log.d(TAG, "🗑️ Cleared all pending updates")
    }
    
    /**
     * Cleanup resources
     */
    fun cleanup() {
        updateDialogManager?.cleanup()
        updateDialogManager = null
    }
}

/**
 * Data class chứa thông tin về bản cập nhật
 */
data class UpdateInfo(
    val latestVersion: String,
    val latestVersionCode: Int,
    val currentVersion: String,
    val currentVersionCode: Int,
    val updateUrl: String,
    val updateMessage: String,
    val forceUpdate: Boolean
)

/**
 * Enum cho các hành động của user khi có thông báo cập nhật
 */
enum class UpdateAction {
    UPDATE_NOW,      // Cập nhật ngay
    REMIND_LATER,    // Nhắc lại sau
    SKIP_VERSION     // Bỏ qua phiên bản này (chỉ khi không force update)
}
