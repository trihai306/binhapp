package com.tencongty.autobottiktok.manager

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File

/**
 * APKDownloader - Quản lý việc tải và cài đặt file APK
 */
class APKDownloader(private val context: Context) {
    
    companion object {
        private const val TAG = "APKDownloader"
        private const val DOWNLOAD_DIRECTORY = "AutoBotTikTok_Updates"
    }
    
    private var downloadManager: DownloadManager? = null
    private var downloadId: Long = -1
    private var downloadReceiver: BroadcastReceiver? = null
    
    /**
     * Tải và cài đặt APK từ URL
     */
    fun downloadAndInstall(
        url: String,
        fileName: String,
        onProgress: ((Int) -> Unit)? = null,
        onSuccess: ((String) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        Log.d(TAG, "🔄 Starting APK download from: $url")
        
        try {
            // Kiểm tra permission cài đặt unknown sources
            if (!canInstallFromUnknownSources()) {
                Log.w(TAG, "⚠️ Unknown sources permission not granted, opening settings...")
                openInstallUnknownAppsSettings()
                onError?.invoke("Vui lòng bật quyền 'Cài đặt từ nguồn không xác định' trong Settings và thử lại")
                return
            }
            
            // Convert Google Drive link nếu cần
            val downloadUrl = convertGoogleDriveUrl(url)
            
            // Tạo thư mục download nếu chưa có
            val downloadDirectory = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                DOWNLOAD_DIRECTORY
            )
            if (!downloadDirectory.exists()) {
                downloadDirectory.mkdirs()
            }
            
            // Xóa file cũ nếu có
            val destinationFile = File(downloadDirectory, fileName)
            if (destinationFile.exists()) {
                destinationFile.delete()
            }
            
            // Khởi tạo DownloadManager
            downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            
            // Tạo download request
            val request = DownloadManager.Request(Uri.parse(downloadUrl)).apply {
                setTitle("Cập nhật AutoBot TikTok")
                setDescription("Đang tải phiên bản mới...")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    "$DOWNLOAD_DIRECTORY/$fileName"
                )
                setAllowedNetworkTypes(
                    DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE
                )
                setAllowedOverRoaming(false)
            }
            
            // Bắt đầu download
            downloadId = downloadManager?.enqueue(request) ?: -1
            
            if (downloadId == -1L) {
                onError?.invoke("Không thể bắt đầu tải file")
                return
            }
            
            Log.d(TAG, "📥 Download started with ID: $downloadId")
            
            // Đăng ký receiver để theo dõi tiến trình
            registerDownloadReceiver(onProgress, onSuccess, onError, destinationFile.absolutePath)
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error starting download", e)
            onError?.invoke("Lỗi khi bắt đầu tải: ${e.message}")
        }
    }
    
    /**
     * Đăng ký receiver để theo dõi tiến trình download
     */
    private fun registerDownloadReceiver(
        onProgress: ((Int) -> Unit)?,
        onSuccess: ((String) -> Unit)?,
        onError: ((String) -> Unit)?,
        filePath: String
    ) {
        downloadReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
                
                if (id == downloadId) {
                    when (intent.action) {
                        DownloadManager.ACTION_DOWNLOAD_COMPLETE -> {
                            handleDownloadComplete(onSuccess, onError, filePath)
                        }
                    }
                }
            }
        }
        
        val filter = IntentFilter().apply {
            addAction(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(downloadReceiver, filter)
        }
        
        // Bắt đầu monitor progress
        if (onProgress != null) {
            monitorDownloadProgress(onProgress)
        }
    }
    
    /**
     * Monitor tiến trình download
     */
    private fun monitorDownloadProgress(onProgress: (Int) -> Unit) {
        Thread {
            var downloading = true
            while (downloading) {
                try {
                    val query = DownloadManager.Query().setFilterById(downloadId)
                    val cursor: Cursor? = downloadManager?.query(query)
                    
                    cursor?.use {
                        if (it.moveToFirst()) {
                            val bytesDownloaded = it.getLong(
                                it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            )
                            val bytesTotal = it.getLong(
                                it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            )
                            val status = it.getInt(
                                it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                            )
                            
                            if (bytesTotal > 0) {
                                val progress = ((bytesDownloaded * 100L) / bytesTotal).toInt()
                                onProgress(progress)
                            }
                            
                            downloading = status == DownloadManager.STATUS_RUNNING
                        }
                    }
                    
                    Thread.sleep(500) // Update mỗi 500ms
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Error monitoring download progress", e)
                    downloading = false
                }
            }
        }.start()
    }
    
    /**
     * Xử lý khi download hoàn thành
     */
    private fun handleDownloadComplete(
        onSuccess: ((String) -> Unit)?,
        onError: ((String) -> Unit)?,
        filePath: String
    ) {
        try {
            val query = DownloadManager.Query().setFilterById(downloadId)
            val cursor: Cursor? = downloadManager?.query(query)
            
            cursor?.use {
                if (it.moveToFirst()) {
                    val status = it.getInt(
                        it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                    )
                    
                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            Log.d(TAG, "✅ Download completed successfully: $filePath")
                            
                            // Validate downloaded file trước khi cài đặt
                            val downloadedFile = File(filePath)
                            val validationResult = validateAPKFile(downloadedFile)
                            
                            if (validationResult.isValid) {
                                installAPK(filePath, onSuccess, onError)
                            } else {
                                Log.e(TAG, "❌ Downloaded APK validation failed: ${validationResult.error}")
                                // Xóa file lỗi và báo lỗi
                                downloadedFile.delete()
                                onError?.invoke("File APK đã tải không hợp lệ: ${validationResult.error}")
                            }
                        }
                        DownloadManager.STATUS_FAILED -> {
                            val reason = it.getInt(
                                it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
                            )
                            Log.e(TAG, "❌ Download failed with reason: $reason")
                            val friendlyError = getDownloadErrorMessage(reason)
                            onError?.invoke("Tải file thất bại: $friendlyError")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error handling download complete", e)
            onError?.invoke("Lỗi khi xử lý file đã tải: ${e.message}")
        } finally {
            cleanup()
        }
    }
    
    /**
     * Cài đặt APK file
     */
    private fun installAPK(
        filePath: String,
        onSuccess: ((String) -> Unit)?,
        onError: ((String) -> Unit)?
    ) {
        try {
            val apkFile = File(filePath)
            
            if (!apkFile.exists()) {
                onError?.invoke("File APK không tồn tại: $filePath")
                return
            }
            
            // Validate APK file before installing
            val validationResult = validateAPKFile(apkFile)
            if (!validationResult.isValid) {
                Log.e(TAG, "❌ APK validation failed: ${validationResult.error}")
                onError?.invoke("File APK không hợp lệ: ${validationResult.error}")
                return
            }
            
            Log.d(TAG, "📦 Installing APK: $filePath")
            
            val intent = Intent(Intent.ACTION_VIEW).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    // Android 7.0+ cần dùng FileProvider
                    val apkUri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        apkFile
                    )
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    setDataAndType(Uri.fromFile(apkFile), "application/vnd.android.package-archive")
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            
            context.startActivity(intent)
            onSuccess?.invoke(filePath)
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error installing APK", e)
            onError?.invoke("Lỗi khi cài đặt APK: ${e.message}")
        }
    }
    
    /**
     * Kiểm tra quyền cài đặt từ unknown sources
     */
    private fun canInstallFromUnknownSources(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            // Android < 8.0, kiểm tra setting cũ
            try {
                val result = Settings.Secure.getInt(
                    context.contentResolver,
                    Settings.Secure.INSTALL_NON_MARKET_APPS
                )
                result == 1
            } catch (e: Exception) {
                // Mặc định cho phép nếu không kiểm tra được
                true
            }
        }
    }
    
    /**
     * Data class cho kết quả validation APK
     */
    private data class ValidationResult(
        val isValid: Boolean,
        val error: String? = null
    )
    
    /**
     * Validate APK file trước khi cài đặt
     */
    private fun validateAPKFile(apkFile: File): ValidationResult {
        try {
            // 1. Kiểm tra file size
            if (apkFile.length() == 0L) {
                return ValidationResult(false, "File APK rỗng (0 bytes)")
            }
            
            if (apkFile.length() < 1024 * 100) { // < 100KB
                return ValidationResult(false, "File APK quá nhỏ (${apkFile.length()} bytes), có thể bị corrupt")
            }
            
            // 2. Kiểm tra file extension
            if (!apkFile.name.endsWith(".apk", ignoreCase = true)) {
                return ValidationResult(false, "File không phải định dạng APK")
            }
            
            // 3. Kiểm tra magic bytes (ZIP header) - APK là ZIP file
            val buffer = ByteArray(4)
            apkFile.inputStream().use { input ->
                val bytesRead = input.read(buffer, 0, 4)
                if (bytesRead < 4) {
                    return ValidationResult(false, "Không thể đọc header của file APK")
                }
            }
            
            // ZIP file magic bytes: PK (0x504B)
            if (buffer[0] != 0x50.toByte() || buffer[1] != 0x4B.toByte()) {
                return ValidationResult(false, "File APK không có ZIP header hợp lệ")
            }
            
            // 4. Kiểm tra PackageManager có thể parse không
            val packageManager = context.packageManager
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath, 
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
            
            if (packageInfo == null) {
                return ValidationResult(false, "Android không thể đọc thông tin package từ APK")
            }
            
            Log.d(TAG, "✅ APK validation passed: ${packageInfo.packageName} v${packageInfo.versionName}")
            return ValidationResult(true)
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error validating APK file", e)
            return ValidationResult(false, "Lỗi khi kiểm tra file APK: ${e.message}")
        }
    }
    
    /**
     * Convert Google Drive view link thành direct download link
     */
    private fun convertGoogleDriveUrl(url: String): String {
        return try {
            // Kiểm tra nếu là Google Drive link
            if (url.contains("drive.google.com") && url.contains("/file/d/")) {
                // Extract file ID từ URL
                val fileIdRegex = """/file/d/([a-zA-Z0-9_-]+)""".toRegex()
                val matchResult = fileIdRegex.find(url)
                
                if (matchResult != null) {
                    val fileId = matchResult.groupValues[1]
                    val directUrl = "https://drive.google.com/uc?export=download&id=$fileId"
                    Log.d(TAG, "🔄 Converted Google Drive URL: $url → $directUrl")
                    return directUrl
                }
            }
            
            // Nếu không phải Google Drive hoặc không convert được, trả về URL gốc
            Log.d(TAG, "📥 Using original URL: $url")
            url
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error converting Google Drive URL", e)
            url
        }
    }
    
    /**
     * Mở setting để user bật quyền cài đặt unknown sources
     */
    fun openInstallUnknownAppsSettings() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } else {
                val intent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error opening unknown apps settings", e)
        }
    }
    
    /**
     * Convert download error code thành message dễ hiểu
     */
    private fun getDownloadErrorMessage(errorCode: Int): String {
        return when (errorCode) {
            DownloadManager.ERROR_CANNOT_RESUME -> "Không thể tiếp tục tải file"
            DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Không tìm thấy thẻ nhớ để lưu file"
            DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "File đã tồn tại"
            DownloadManager.ERROR_FILE_ERROR -> "Lỗi file system"
            DownloadManager.ERROR_HTTP_DATA_ERROR -> "Lỗi dữ liệu HTTP - file có thể bị corrupt"
            DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Không đủ dung lượng để tải file"
            DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Quá nhiều redirect"
            DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Lỗi HTTP server"
            DownloadManager.ERROR_UNKNOWN -> "Lỗi không xác định"
            else -> "Mã lỗi: $errorCode"
        }
    }
    
    /**
     * Cleanup resources
     */
    private fun cleanup() {
        try {
            downloadReceiver?.let {
                context.unregisterReceiver(it)
            }
            downloadReceiver = null
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error during cleanup", e)
        }
    }
    
    /**
     * Cancel download hiện tại
     */
    fun cancelDownload() {
        try {
            if (downloadId != -1L) {
                downloadManager?.remove(downloadId)
                Log.d(TAG, "🚫 Download cancelled")
            }
            cleanup()
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error cancelling download", e)
        }
    }
}
