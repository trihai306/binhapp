package com.tencongty.autobottiktok.manager

import android.accessibilityservice.AccessibilityService
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.websocket.WebSocketManager
import java.util.concurrent.atomic.AtomicReference

object ServiceManager {
    // Sử dụng AtomicReference để đảm bảo an toàn đa luồng
    val accessibilityServiceRef = AtomicReference<AccessibilityService?>(null)

    // LiveData để theo dõi trạng thái kết nối của service
    private val _isServiceConnectedLiveData = MutableLiveData<Boolean>(false)
    val isServiceConnectedLiveData: LiveData<Boolean> = _isServiceConnectedLiveData

    // Thời gian cập nhật cuối cùng để phát hiện service lỗi thời
    private var lastUpdateTimestamp = 0L

    // Lấy service hiện tại với kiểm tra hợp lệ
    fun getAccessibilityService(): AccessibilityService? {
        val service = accessibilityServiceRef.get()
        logger?.log("Getting Accessibility Service: ${service != null}")
        
        if (service != null) {
            // Kiểm tra xem service có còn hợp lệ không
            try {
                val packageName = service.packageName
                logger?.log("Service validation check: can access packageName=$packageName")
                
                // Nếu service có thể truy cập packageName, nó vẫn hoạt động
                lastUpdateTimestamp = System.currentTimeMillis()
                return service
            } catch (e: Exception) {
                // Nếu có lỗi, service có thể đã bị hủy
                logger?.log("SERVICE ERROR: Service reference is invalid: ${e.message}")
                WebSocketManager.sendLog("SERVICE ERROR: Service reference is invalid: ${e.message}")
                
                // Cập nhật trạng thái
                clearAccessibilityService()
                return null
            }
        }
        return null
    }

    // Đặt service mới
    fun setAccessibilityService(service: AccessibilityService) {
        // Cập nhật service và cập nhật LiveData
        accessibilityServiceRef.set(service)
        lastUpdateTimestamp = System.currentTimeMillis()
        _isServiceConnectedLiveData.postValue(true)
        logger?.log("AccessibilityService set and connected.")
        WebSocketManager.sendLog("AccessibilityService set and connected.")
    }

    // Xóa service hiện tại
    fun clearAccessibilityService() {
        accessibilityServiceRef.set(null)
        _isServiceConnectedLiveData.postValue(false)
        logger?.log("AccessibilityService cleared. Connection status: false")
        WebSocketManager.sendLog("AccessibilityService cleared.")
    }

    // Thực hiện một hành động với service nếu có
    inline fun <R> withService(action: (AccessibilityService) -> R): R? {
        val service = getAccessibilityService() // Sử dụng phương thức được cải thiện
        return service?.let { action(it) }
    }

    // Phương thức để debug thông tin
    fun logServiceStatus() {
        val service = accessibilityServiceRef.get()
        val isServiceValid = try {
            if (service != null) {
                service.packageName
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
        
        logger?.log("Service status - Instance: ${service != null}, Valid: $isServiceValid, Connected: ${_isServiceConnectedLiveData.value}, LastUpdate: $lastUpdateTimestamp")
        WebSocketManager.sendLog("Service status - Valid: $isServiceValid, Connected: ${_isServiceConnectedLiveData.value}")
        
        // Tự động cập nhật trạng thái nếu phát hiện service không hợp lệ
        if (service != null && !isServiceValid) {
            logger?.log("SERVICE WARNING: Service reference exists but appears invalid. Clearing reference.")
            WebSocketManager.sendLog("SERVICE WARNING: Service reference exists but appears invalid. Clearing reference.")
            clearAccessibilityService()
        }
    }
}