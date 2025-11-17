package com.tencongty.autobottiktok

import android.app.Application
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import com.tencongty.autobottiktok.logger.Logger
import com.tencongty.autobottiktok.manager.ProxyManager
import com.tencongty.autobottiktok.websocket.WebSocketManager
import java.io.PrintWriter
import java.io.StringWriter

class AutoBotTikTokApp : Application() {
    companion object {
        private const val TAG = "AutoBotTikTokApp"
        var logger: Logger? = null
    }

    @RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    override fun onCreate() {
        super.onCreate()
        
        // Thiết lập global exception handler TRƯỚC khi khởi tạo các thành phần khác
        setupGlobalExceptionHandler()
        
        logger = Logger(applicationContext)
        // Khởi tạo proxy listener
        ProxyManager.initNetworkListener(this)
        // Kết nối websocket nếu cần
        // WebSocketManager.connect("ws://your-backend:3000/device", "your-token")

        val configSettings = FirebaseRemoteConfigSettings.Builder()
            .setMinimumFetchIntervalInSeconds(3600) // cache 1 giờ
            .build()

        val remoteConfig = FirebaseRemoteConfig.getInstance()
        remoteConfig.setConfigSettingsAsync(configSettings)
        remoteConfig.setDefaultsAsync(
            mapOf(
                "block_version" to false,
                "block_message" to "Ứng dụng đã bị tạm khóa. Vui lòng cập nhật.",
                // Update system defaults
                "update_available" to true,
                "latest_version" to "1.0",
                "latest_version_code" to 1,
                "update_url" to "",
                "update_message" to "Có phiên bản mới available! Bấm để cập nhật.",
                "force_update" to false
            )
        )
    }

    /**
     * Thiết lập global exception handler để bắt tất cả các exception không được xử lý
     * Điều này giúp tránh crash và log lỗi đúng cách
     */
    private fun setupGlobalExceptionHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        
        Thread.setDefaultUncaughtExceptionHandler { thread, exception ->
            try {
                // Log chi tiết lỗi
                val errorMessage = getStackTrace(exception)
                Log.e(TAG, "💥 Uncaught Exception in thread: ${thread.name}", exception)
                Log.e(TAG, "📄 Stack trace: $errorMessage")
                
                // Log vào logger nếu đã khởi tạo
                try {
                    logger?.log("💥 Uncaught Exception: ${exception.message}\n$errorMessage")
                } catch (e: Exception) {
                    Log.e(TAG, "Không thể log vào logger", e)
                }
                
                // Gửi log qua WebSocket nếu có thể
                try {
                    WebSocketManager.sendLog("💥 CRASH: ${exception.javaClass.simpleName}: ${exception.message}")
                } catch (e: Exception) {
                    Log.e(TAG, "Không thể gửi log qua WebSocket", e)
                }
                
                // Gọi default handler để Android xử lý crash report
                defaultHandler?.uncaughtException(thread, exception)
                
            } catch (e: Exception) {
                // Nếu exception handler cũng crash, chỉ log và gọi default handler
                Log.e(TAG, "Exception handler cũng bị lỗi", e)
                defaultHandler?.uncaughtException(thread, exception)
            }
        }
        
        Log.d(TAG, "✅ Global exception handler đã được thiết lập")
    }
    
    /**
     * Lấy stack trace dạng string
     */
    private fun getStackTrace(exception: Throwable): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        exception.printStackTrace(pw)
        return sw.toString()
    }

    @RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    override fun onTerminate() {
        super.onTerminate()
        // Giải phóng listener
        ProxyManager.releaseNetworkListener()
    }
    
    override fun onLowMemory() {
        super.onLowMemory()
        Log.w(TAG, "⚠️ System is running low on memory")
        try {
            logger?.log("⚠️ System is running low on memory")
        } catch (e: Exception) {
            Log.e(TAG, "Không thể log low memory warning", e)
        }
    }
    
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        Log.w(TAG, "⚠️ System is trimming memory, level: $level")
        try {
            logger?.log("⚠️ System is trimming memory, level: $level")
        } catch (e: Exception) {
            Log.e(TAG, "Không thể log trim memory warning", e)
        }
    }
}