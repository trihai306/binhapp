package com.tencongty.autobottiktok.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.accessibilityservice.AccessibilityButtonController
import android.annotation.SuppressLint
import android.os.Build
import android.os.Build.VERSION_CODES
import android.os.Parcel
import android.os.Parcelable
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.graphics.Rect
import android.view.WindowManager
import android.widget.Toast
import android.widget.Button
import android.widget.LinearLayout
import android.graphics.Color
import android.graphics.PixelFormat
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.view.Gravity
import android.view.View
// import com.tencongty.autobottiktok.core.ViewTreeCache // DISABLED
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.manager.ServiceManager
import com.tencongty.autobottiktok.websocket.WebSocketManager
import com.tencongty.autobottiktok.service.ElementDetectorShortcutService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import com.tencongty.autobottiktok.automation.NetworkToggleAutomation
import com.tencongty.autobottiktok.manager.WiFiProxyManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.tencongty.autobottiktok.core.BaseShellInteraction
import com.tencongty.autobottiktok.BuildConfig

@SuppressLint("AccessibilityPolicy")
class TikTokAccessibilityService : AccessibilityService() {
    
    private var elementButtonOverlay: View? = null
    private var windowManager: WindowManager? = null
    private lateinit var networkToggleAutomation: NetworkToggleAutomation
    private lateinit var wifiProxyManager: WiFiProxyManager
    private var accessibilityButtonCallback: AccessibilityButtonController.AccessibilityButtonCallback? = null

    data class Command(
        val action: String,
        val cloneId: String,
        val payload: Map<String, String>
    ) : Parcelable {
        constructor(parcel: Parcel) : this(
            parcel.readString() ?: "",
            parcel.readString() ?: "",
            HashMap<String, String>().apply {
                val size = parcel.readInt()
                repeat(size) {
                    val key = parcel.readString() ?: ""
                    val value = parcel.readString() ?: ""
                    put(key, value)
                }
            }
        )

        override fun writeToParcel(parcel: Parcel, flags: Int) {
            parcel.writeString(action)
            parcel.writeString(cloneId)
            parcel.writeInt(payload.size)
            payload.forEach { (key, value) ->
                parcel.writeString(key)
                parcel.writeString(value)
            }
        }

        override fun describeContents(): Int {
            return 0
        }

        companion object CREATOR : Parcelable.Creator<Command> {
            override fun createFromParcel(parcel: Parcel): Command {
                return Command(parcel)
            }

            override fun newArray(size: Int): Array<Command?> {
                return arrayOfNulls(size)
            }
        }
    }

    companion object {
        var currentCommand: Command? = null
        private const val ENABLE_VERBOSE_TREE_LOG = false
        private const val PREFS_NAME = "ElementDetectorPrefs"
        private const val KEY_DEBUG_MODE_ENABLED = "debug_mode_enabled"
        // ĐÃ BỎ: ảnh/shell
    }
    
    /**
     * Kiểm tra xem Element Detector có được bật không
     * CHỈ hoạt động khi BuildConfig.DEBUG = true (debug build)
     * 
     * ĐỂ TẮT HOÀN TOÀN: Đặt ELEMENT_DETECTOR_FORCE_DISABLED = true
     */
    private fun isElementDetectorEnabled(): Boolean {
        // Flag để tắt hoàn toàn tính năng này
        val ELEMENT_DETECTOR_FORCE_DISABLED = true
        
        if (ELEMENT_DETECTOR_FORCE_DISABLED) {
            return false
        }
        
        // CHỈ cho phép trong debug build
        val result = BuildConfig.DEBUG
        logger?.log("isElementDetectorEnabled check: BuildConfig.DEBUG = $result")
        WebSocketManager.sendLog("isElementDetectorEnabled check: BuildConfig.DEBUG = $result")
        return result
    }

    override fun onCreate() {
        super.onCreate()
        logger?.log("TikTokAccessibilityService: onCreate CALLED - PID: ${android.os.Process.myPid()}")
        WebSocketManager.sendLog("TikTokAccessibilityService: onCreate CALLED - PID: ${android.os.Process.myPid()}")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val eventType = event.eventType
        
        // Chỉ xử lý các event quan trọng
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            logger?.log("Window state changed")
        } else if (eventType == AccessibilityEvent.TYPE_VIEW_CLICKED || 
                   eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) {
            // Log click events để debug
            val sourceNode = event.source
            if (sourceNode != null) {
                val text = sourceNode.text?.toString() ?: "N/A"
                val className = sourceNode.className?.toString() ?: "N/A"
                val viewId = sourceNode.viewIdResourceName ?: "N/A"
                
                logger?.log("🖱️ Click: $text ($className) ID: $viewId")
                sourceNode.recycle()
            }
        }
    }

    /**
     * Thu thập tất cả các node con một cách đệ quy vào một danh sách.
     */
    private fun collectAllNodes(node: AccessibilityNodeInfo?, list: MutableList<AccessibilityNodeInfo>) {
        node ?: return
        list.add(AccessibilityNodeInfo.obtain(node)) // Thêm bản sao để tránh recycle sớm
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            collectAllNodes(child, list)
            // không recycle child ở đây vì chúng ta cần nó trong danh sách
        }
    }

    /**
     * Recursively logs the child node tree for detailed debugging.
     */
    private fun logChildTree(node: AccessibilityNodeInfo?, builder: StringBuilder, depth: Int) {
        node ?: return
        val indent = "  ".repeat(depth)
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        builder.appendLine(
            "$indent- Class: ${node.className}, " +
                    "ID: ${node.viewIdResourceName ?: "N/A"}, " +
                    "Text: \"${node.text ?: "N/A"}\", " +
                    "Content: \"${node.contentDescription ?: "N/A"}\", " +
                    "Clickable: ${node.isClickable}"
        )
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            logChildTree(child, builder, depth + 1)
            child?.recycle()
        }
    }

    override fun onInterrupt() {
        logger?.log("TikTokAccessibilityService: onInterrupt CALLED")
        WebSocketManager.sendLog("TikTokAccessibilityService: onInterrupt CALLED")
        // Consider clearing the service reference here if it makes sense for your app's logic
        // ServiceManager.clearAccessibilityService() // Let's not add this by default yet, onUnbind should handle it.
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        logger?.log("TikTokAccessibilityService: onServiceConnected CALLED - PID: ${android.os.Process.myPid()}")
        WebSocketManager.sendLog("TikTokAccessibilityService: onServiceConnected CALLED - PID: ${android.os.Process.myPid()}")

        // The service should be configured by the system via accessibility_service_config.xml
        // Log the current configuration to verify
        val currentInfo = serviceInfo
        if (currentInfo == null) {
            logger?.log("WARNING: serviceInfo is null in onServiceConnected. This is unexpected if XML configuration is present.")
            WebSocketManager.sendLog("ERROR: serviceInfo is null in onServiceConnected. This is a critical issue!")
            // If it's null, the service might malfunction anyway because essential info like description is missing.
        } else {
            logger?.log("ServiceInfo loaded successfully:")
            logger?.log("- packageNames=${currentInfo.packageNames?.joinToString() ?: "ALL APPS"}")
            logger?.log("- eventTypes=${describeEventTypes(currentInfo.eventTypes)}")
            logger?.log("- flags=${describeFlags(currentInfo.flags)}")
            logger?.log("- feedbackType=${currentInfo.feedbackType}")
            logger?.log("- description=${currentInfo.loadDescription(packageManager)}")
            logger?.log("- canRetrieveWindowContent=${currentInfo.canRetrieveWindowContent}")
            
            // Kiểm tra cấu hình screenshot capability
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                logger?.log("✅ API 30+ detected, screenshot capability should be available")
                WebSocketManager.sendLog("✅ API 30+ detected, screenshot capability should be available")
            } else {
                logger?.log("⚠️ Screenshot requires API 30+, current: ${Build.VERSION.SDK_INT}")
                WebSocketManager.sendLog("⚠️ Screenshot requires API 30+, current: ${Build.VERSION.SDK_INT}")
            }
            
            WebSocketManager.sendLog("ServiceInfo loaded successfully with config from XML")
        }

        try {
            ServiceManager.setAccessibilityService(this)
            // BỎ đăng ký receiver ảnh
            logger?.log("Service instance registered with ServiceManager successfully")
            WebSocketManager.sendLog("Service instance registered with ServiceManager successfully")
            
            // Khởi tạo NetworkToggleAutomation
            networkToggleAutomation = NetworkToggleAutomation(this)
            logger?.log("NetworkToggleAutomation initialized")
            WebSocketManager.sendLog("NetworkToggleAutomation initialized")
            
            // Khởi tạo WiFiProxyManager
            wifiProxyManager = WiFiProxyManager(this)
            logger?.log("WiFiProxyManager initialized")
            WebSocketManager.sendLog("WiFiProxyManager initialized")
            
            // Hiển thị Toast để user biết service đã sẵn sàng (chỉ trong debug mode)
            if (isElementDetectorEnabled()) {
                Toast.makeText(this, "Accessibility Service đã sẵn sàng! Nhấn Volume Up để mở Element Detector", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "Accessibility Service đã sẵn sàng!", Toast.LENGTH_SHORT).show()
            }
            
            // Đăng ký Accessibility Button Callback (Android 8.0+) - chỉ trong debug mode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isElementDetectorEnabled()) {
                try {
                    val controller = accessibilityButtonController
                    accessibilityButtonCallback = object : AccessibilityButtonController.AccessibilityButtonCallback() {
                        override fun onClicked(controller: AccessibilityButtonController) {
                            logger?.log("Accessibility Button clicked - show quick menu")
                            WebSocketManager.sendLog("Accessibility Button clicked - show quick menu")
                            showQuickActionMenu()
                        }

                        override fun onAvailabilityChanged(controller: AccessibilityButtonController, available: Boolean) {
                            logger?.log("Accessibility Button availability: $available")
                            WebSocketManager.sendLog("Accessibility Button availability: $available")
                        }
                    }
                    controller.registerAccessibilityButtonCallback(accessibilityButtonCallback!!)
                    logger?.log("Accessibility Button callback registered")
                    WebSocketManager.sendLog("Accessibility Button callback registered")
                } catch (e: Exception) {
                    logger?.log("Failed to register Accessibility Button callback: ${e.message}")
                    WebSocketManager.sendLog("Failed to register Accessibility Button callback: ${e.message}")
                }
            }

        } catch (e: Exception) {
            logger?.log("ERROR registering service with ServiceManager: ${e.message}")
            WebSocketManager.sendLog("ERROR registering service with ServiceManager: ${e.message}")
        }
        
        logger?.log("TikTokAccessibilityService: ServiceManager.setAccessibilityService(this) called. Current LiveData state: ${ServiceManager.isServiceConnectedLiveData.value}")
        WebSocketManager.sendLog("TikTokAccessibilityService: ServiceManager.setAccessibilityService(this) called. Current LiveData state: ${ServiceManager.isServiceConnectedLiveData.value}")
        ServiceManager.logServiceStatus() // Log chi tiết trạng thái service

        // Xin đủ quyền ngay khi người dùng bật Accessibility (chỉ những quyền còn thiếu)
        try {
            requestMissingRuntimePermissions()
        } catch (e: Exception) {
            logger?.log("Request permissions error: ${e.message}")
        }
    }

    private fun requestMissingRuntimePermissions() {
        var hasRequestedAny = false
        
        // 1) Overlay - chỉ xin nếu chưa có
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M &&
            !android.provider.Settings.canDrawOverlays(this)) {
            try {
                val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:$packageName")).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                WebSocketManager.sendLog("🔐 Yêu cầu quyền Overlay (SYSTEM_ALERT_WINDOW)")
                hasRequestedAny = true
            } catch (_: Exception) {}
        } else {
            logger?.log("✅ Overlay permission already granted")
        }

        // 2) Notifications (Android 13+) - chỉ xin nếu chưa có
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val nm = androidx.core.app.NotificationManagerCompat.from(this)
            if (!nm.areNotificationsEnabled()) {
                try {
                    val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                    WebSocketManager.sendLog("🔐 Yêu cầu quyền Notifications")
                    hasRequestedAny = true
                } catch (_: Exception) {}
            } else {
                logger?.log("✅ Notification permission already granted")
            }
        }

        // 3) All files access - chỉ xin nếu chưa có
        if (android.os.Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) {
            try {
                val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:$packageName")).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                WebSocketManager.sendLog("🔐 Yêu cầu quyền Manage All Files Access")
                hasRequestedAny = true
            } catch (_: Exception) {}
        } else {
            logger?.log("✅ All Files Access permission already granted")
        }

        
        if (!hasRequestedAny) {
            logger?.log("✅ All permissions already granted, no need to request")
            WebSocketManager.sendLog("✅ All permissions already granted, no need to request")
        }
    }

    private fun requestAllRuntimePermissions() {
        // 1) Overlay
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M &&
            !android.provider.Settings.canDrawOverlays(this)) {
            try {
                val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:$packageName")).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                WebSocketManager.sendLog("🔐 Yêu cầu quyền Overlay (SYSTEM_ALERT_WINDOW)")
            } catch (_: Exception) {}
        }

        // 2) Notifications (Android 13+)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val nm = androidx.core.app.NotificationManagerCompat.from(this)
            if (!nm.areNotificationsEnabled()) {
                try {
                    val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                    WebSocketManager.sendLog("🔐 Yêu cầu quyền Notifications")
                } catch (_: Exception) {}
            }
        }

        // 3) All files access (nếu bạn muốn dùng ngoài app-scoped)
        if (android.os.Build.VERSION.SDK_INT >= 30 && !android.os.Environment.isExternalStorageManager()) {
            try {
                val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:$packageName")).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                WebSocketManager.sendLog("🔐 Yêu cầu quyền Manage All Files Access")
            } catch (_: Exception) {}
        }

    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        logger?.log("onStartCommand called")

        // Kiểm tra xem intent và command có tồn tại không
        intent?.getParcelableExtra<Command>("command")?.let { command ->
            logger?.log("Received command: ${command.action} for ${command.cloneId}")
            executeCommand(command)
        } ?: logger?.log("No command in intent")

        return START_STICKY
    }

    override fun onUnbind(intent: Intent?): Boolean {
        logger?.log("TikTokAccessibilityService: onUnbind CALLED")
        WebSocketManager.sendLog("TikTokAccessibilityService: onUnbind CALLED")
        ServiceManager.clearAccessibilityService()
        logger?.log("TikTokAccessibilityService: ServiceManager.clearAccessibilityService() called. Current LiveData state: ${ServiceManager.isServiceConnectedLiveData.value}")
        WebSocketManager.sendLog("TikTokAccessibilityService: ServiceManager.clearAccessibilityService() called. Current LiveData state: ${ServiceManager.isServiceConnectedLiveData.value}")
        return super.onUnbind(intent)
    }

    // ĐÃ BỎ: imageSavedReceiver / ảnh

    // ĐÃ BỎ: dialog ảnh

    // ĐÃ BỎ: testImageInteraction / shell OpenCV

    private fun executeCommand(command: Command) {
        currentCommand = command
        logger?.log("Executing command: ${command.action}")

        try {
            when (command.action) {
                "login" -> performLogin(command.cloneId, command.payload)
                "like_video" -> performLike(command.cloneId)
                "follow_user" -> performFollow(command.cloneId, command.payload["userId"])
                "comment_video" -> performComment(command.cloneId, command.payload["comment"])
                "log_current_tree" -> {
                    logger?.log("📋 UI tree logging is disabled")
                    WebSocketManager.sendLog("📋 UI tree logging is disabled")
                }
                "log_clickable_elements" -> {
                    logger?.log("🖱️ Clickable elements logging is disabled")
                    WebSocketManager.sendLog("🖱️ Clickable elements logging is disabled")
                }
                "clear_cache" -> {
                    logger?.log("🗑️ No UI cache to clear")
                    WebSocketManager.sendLog("🗑️ No UI cache to clear")
                }
                "toggle_mobile_data_quick" -> {
                    logger?.log("📱 Bắt đầu toggle Mobile Data qua Quick Settings")
                    WebSocketManager.sendLog("📱 Bắt đầu toggle Mobile Data qua Quick Settings")
                    performMobileDataToggleQuick()
                }
                "toggle_mobile_data_settings" -> {
                    logger?.log("⚙️ Bắt đầu toggle Mobile Data qua Settings")
                    WebSocketManager.sendLog("⚙️ Bắt đầu toggle Mobile Data qua Settings")
                    performMobileDataToggleSettings()
                }
                "log_current_ui" -> {
                    logger?.log("📋 Logging current UI elements")
                    WebSocketManager.sendLog("📋 Logging current UI elements")
                    networkToggleAutomation.logClickableNodes()
                }
                "set_wifi_proxy" -> {
                    logger?.log("🔧 Bắt đầu cấu hình proxy WiFi")
                    WebSocketManager.sendLog("🔧 Bắt đầu cấu hình proxy WiFi")
                    performWiFiProxySetup(command.payload)
                }
                "disable_wifi_proxy" -> {
                    logger?.log("🔧 Bắt đầu tắt proxy WiFi")
                    WebSocketManager.sendLog("🔧 Bắt đầu tắt proxy WiFi")
                    performWiFiProxyDisable()
                }
                "get_wifi_proxy_status" -> {
                    logger?.log("🔍 Kiểm tra trạng thái proxy WiFi")
                    WebSocketManager.sendLog("🔍 Kiểm tra trạng thái proxy WiFi")
                    performWiFiProxyStatusCheck()
                }
                else -> {
                    logger?.log("Unknown action: ${command.action}")
                    WebSocketManager.sendLog("Unknown action: ${command.action}")
                }
            }
        } catch (e: Exception) {
            logger?.log("Command execution error: ${e.message}")
            WebSocketManager.sendLog("Command execution error: ${e.message}")
        }
    }

    // Các phương thức thực thi lệnh
    private fun performLogin(cloneId: String, payload: Map<String, String>) {
        logger?.log("Attempting login for $cloneId")
        WebSocketManager.sendLog("Attempting login for $cloneId")
        // Implement login logic
    }

    private fun performLike(cloneId: String) {
        logger?.log("Attempting like for $cloneId")
        WebSocketManager.sendLog("Attempting like for $cloneId")
        // Implement like logic
    }

    private fun performFollow(cloneId: String, userId: String?) {
        logger?.log("Attempting follow for $cloneId")
        WebSocketManager.sendLog("Attempting follow for $cloneId")
        // Implement follow logic
    }

    private fun performComment(cloneId: String, comment: String?) {
        logger?.log("Attempting comment for $cloneId")
        WebSocketManager.sendLog("Attempting comment for $cloneId")
        // Implement comment logic
    }

    // Hàm trợ giúp mô tả các loại sự kiện
    private fun describeEventTypes(eventTypes: Int): String {
        val eventDescriptions = mutableListOf<String>()
        if (eventTypes and AccessibilityEvent.TYPE_VIEW_CLICKED != 0) eventDescriptions.add("TYPE_VIEW_CLICKED")
        if (eventTypes and AccessibilityEvent.TYPE_VIEW_LONG_CLICKED != 0) eventDescriptions.add("TYPE_VIEW_LONG_CLICKED")
        if (eventTypes and AccessibilityEvent.TYPE_VIEW_SCROLLED != 0) eventDescriptions.add("TYPE_VIEW_SCROLLED")
        if (eventTypes and AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED != 0) eventDescriptions.add("TYPE_WINDOW_STATE_CHANGED")
        if (eventTypes and AccessibilityEvent.TYPE_WINDOWS_CHANGED != 0) eventDescriptions.add("TYPE_WINDOWS_CHANGED")
        return if (eventTypes == AccessibilityEvent.TYPES_ALL_MASK) "ALL_EVENTS" else eventDescriptions.joinToString()
    }
    
    // Hàm trợ giúp mô tả các cờ
    private fun describeFlags(flags: Int): String {
        val flagDescriptions = mutableListOf<String>()
        if (flags and AccessibilityServiceInfo.DEFAULT != 0) flagDescriptions.add("DEFAULT")
        if (flags and AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS != 0) flagDescriptions.add("INCLUDE_NOT_IMPORTANT_VIEWS")
        if (flags and AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE != 0) flagDescriptions.add("REQUEST_TOUCH_EXPLORATION_MODE")
        if (flags and AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS != 0) flagDescriptions.add("REPORT_VIEW_IDS")
        if (flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS != 0) flagDescriptions.add("RETRIEVE_INTERACTIVE_WINDOWS")
        return flagDescriptions.joinToString()
    }
    
    // Callback sẽ xử lý nút trợ năng (đăng ký trong onServiceConnected)

    private fun showQuickActionMenu() {
        // Chỉ hoạt động khi debug mode được bật
        if (!isElementDetectorEnabled()) {
            logger?.log("Element Detector không được bật. Vui lòng bật debug mode trong settings.")
            WebSocketManager.sendLog("Element Detector không được bật. Vui lòng bật debug mode trong settings.")
            Toast.makeText(this, "Element Detector không được bật", Toast.LENGTH_SHORT).show()
            return
        }
        // Hiển thị nhanh overlay 2 nút khi người dùng bấm nút trợ năng
        showElementDetectorMenu()
    }
    
    /**
     * Hiển thị menu với option "Lấy danh sách element"
     */
    private fun showElementDetectorMenu() {
        // Chỉ hoạt động khi debug mode được bật
        if (!isElementDetectorEnabled()) {
            logger?.log("Element Detector không được bật. Vui lòng bật debug mode trong settings.")
            WebSocketManager.sendLog("Element Detector không được bật. Vui lòng bật debug mode trong settings.")
            return
        }
        try {
            logger?.log("Hiển thị Quick Dialog thay vì overlay buttons")
            WebSocketManager.sendLog("Hiển thị Quick Dialog thay vì overlay buttons")
            showQuickActionDialog()
        } catch (e: Exception) {
            logger?.log("Lỗi khi hiển thị Quick Dialog: ${e.message}")
            WebSocketManager.sendLog("Lỗi khi hiển thị Quick Dialog: ${e.message}")
        }
    }

    private fun showQuickActionDialog() {
        // Kiểm tra debug mode trước khi hiển thị dialog
        val isDebugEnabled = isElementDetectorEnabled()
        logger?.log("showQuickActionDialog called - BuildConfig.DEBUG: ${BuildConfig.DEBUG}, isElementDetectorEnabled: $isDebugEnabled")
        WebSocketManager.sendLog("showQuickActionDialog called - BuildConfig.DEBUG: ${BuildConfig.DEBUG}, isElementDetectorEnabled: $isDebugEnabled")
        
        if (!isDebugEnabled) {
            logger?.log("Element Detector không được bật - không hiển thị dialog")
            WebSocketManager.sendLog("Element Detector không được bật - không hiển thị dialog")
            Toast.makeText(this, "Element Detector chỉ khả dụng trong debug build", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val builder = android.app.AlertDialog.Builder(this)
                .setTitle("Element Detector")
                .setItems(arrayOf("🎯 Xác định element", "✕ Đóng")) { dlg, which ->
                    when (which) {
                        0 -> {
                            try { dlg.dismiss() } catch (_: Exception) {}
                            // Mở thẳng canvas overlay
                            try {
                                val intent = android.content.Intent(this@TikTokAccessibilityService, com.tencongty.autobottiktok.service.ElementDetectorShortcutService::class.java).apply {
                                    action = com.tencongty.autobottiktok.service.ElementDetectorShortcutService.ACTION_SHOW_CANVAS
                                }
                                startService(intent)
                            } catch (_: Exception) { openElementDetector() }
                        }
                        else -> try { dlg.dismiss() } catch (_: Exception) {}
                    }
                }
                .setCancelable(true)
            val dialog = builder.create()
            try { dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) } catch (_: Exception) {}
            dialog.show()
        } catch (e: Exception) {
            logger?.log("Lỗi tạo Quick Dialog: ${e.message}")
            WebSocketManager.sendLog("Lỗi tạo Quick Dialog: ${e.message}")
        }
    }
    
    /**
     * Test method để kiểm tra accessibility button
     */
    fun testAccessibilityButton() {
        // Chỉ hoạt động khi debug mode được bật
        if (!isElementDetectorEnabled()) {
            logger?.log("Test Accessibility Button không được bật. Vui lòng bật debug mode trong settings.")
            WebSocketManager.sendLog("Test Accessibility Button không được bật. Vui lòng bật debug mode trong settings.")
            return
        }
        logger?.log("Test Accessibility Button - Manual trigger")
        WebSocketManager.sendLog("Test Accessibility Button - Manual trigger")
        showElementDetectorMenu()
    }
    
    /**
     * Tạo overlay với nút "Xác định element"
     */
    private fun createElementButtonOverlay() {
        try {
            logger?.log("Bắt đầu tạo Element Button Overlay")
            WebSocketManager.sendLog("Bắt đầu tạo Element Button Overlay")
            
            // Xóa overlay cũ nếu có
            removeElementButtonOverlay()
            
            // Kiểm tra quyền overlay
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                if (!android.provider.Settings.canDrawOverlays(this)) {
                    logger?.log("Không có quyền overlay - cần cấp quyền")
                    WebSocketManager.sendLog("Không có quyền overlay - cần cấp quyền")
                    Toast.makeText(this, "Cần cấp quyền overlay để hiển thị nút", Toast.LENGTH_LONG).show()
                    return
                }
            }
            
            // Khởi tạo WindowManager
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            logger?.log("WindowManager đã được khởi tạo")
            WebSocketManager.sendLog("WindowManager đã được khởi tạo")
            
            // Tạo LinearLayout chứa nút
            val layout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#80000000")) // Nền trong suốt
                setPadding(20, 20, 20, 20)
            }
            
            // Tạo nút "Xác định element"
            val button = Button(this).apply {
                text = "🎯 Xác định element"
                textSize = 16f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#FF9800"))
                setPadding(30, 20, 30, 20)
                setOnClickListener {
                    logger?.log("Nút xác định element được nhấn")
                    WebSocketManager.sendLog("Nút xác định element được nhấn")
                    openElementDetector()
                    removeElementButtonOverlay()
                }
            }
            
            // Tạo nút "Đóng"
            val closeButton = Button(this).apply {
                text = "✕ Đóng"
                textSize = 14f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#F44336"))
                setPadding(20, 15, 20, 15)
                setOnClickListener {
                    logger?.log("Nút đóng được nhấn")
                    WebSocketManager.sendLog("Nút đóng được nhấn")
                    removeElementButtonOverlay()
                }
            }
            
            // Thêm nút vào layout
            layout.addView(button)
            layout.addView(closeButton)
            
            // Cấu hình WindowManager.LayoutParams
            val params = WindowManager.LayoutParams().apply {
                type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY
                }
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                width = WindowManager.LayoutParams.WRAP_CONTENT
                height = WindowManager.LayoutParams.WRAP_CONTENT
                format = PixelFormat.TRANSLUCENT
                gravity = Gravity.CENTER
            }
            
            // Thêm overlay vào window
            windowManager?.addView(layout, params)
            elementButtonOverlay = layout
            
            logger?.log("Element Button Overlay đã được tạo và hiển thị")
            WebSocketManager.sendLog("Element Button Overlay đã được tạo và hiển thị")
            
            // Hiển thị Toast để xác nhận
            Toast.makeText(this, "Nút xác định element đã hiển thị", Toast.LENGTH_SHORT).show()
            
        } catch (e: Exception) {
            logger?.log("Lỗi khi tạo Element Button Overlay: ${e.message}")
            WebSocketManager.sendLog("Lỗi khi tạo Element Button Overlay: ${e.message}")
        }
    }
    
    /**
     * Xóa overlay nút element
     */
    private fun removeElementButtonOverlay() {
        try {
            elementButtonOverlay?.let { overlay ->
                windowManager?.removeView(overlay)
                elementButtonOverlay = null
                logger?.log("Element Button Overlay đã được xóa")
                WebSocketManager.sendLog("Element Button Overlay đã được xóa")
            }
        } catch (e: Exception) {
            logger?.log("Lỗi khi xóa Element Button Overlay: ${e.message}")
            WebSocketManager.sendLog("Lỗi khi xóa Element Button Overlay: ${e.message}")
        }
    }
    
    /**
     * Xử lý gesture để kích hoạt Element Detector
     * Có thể được gọi từ accessibility shortcut
     */
    override fun onGesture(gestureId: Int): Boolean {
        // Gesture ID 1 có thể được dùng để kích hoạt Element Detector - chỉ khi debug mode được bật
        if (gestureId == 1 && isElementDetectorEnabled()) {
            logger?.log("Gesture detected - Opening Element Detector")
            WebSocketManager.sendLog("Gesture detected - Opening Element Detector")
            openElementDetector()
            return true
        }
        return super.onGesture(gestureId)
    }
    
    /**
     * Xử lý key event để kích hoạt Element Detector
     * Có thể được gọi từ accessibility shortcut
     */
    override fun onKeyEvent(event: android.view.KeyEvent): Boolean {
        // Chỉ xử lý Volume Up/Down khi debug mode được bật
        if (!isElementDetectorEnabled()) {
            return super.onKeyEvent(event)
        }
        
        // Log tất cả key events để debug
        logger?.log("Key Event: action=${event.action}, keyCode=${event.keyCode}, keyName=${event.keyCode}")
        WebSocketManager.sendLog("Key Event: action=${event.action}, keyCode=${event.keyCode}")
        
        // Nhấn phím Volume Up để kích hoạt Element Detector
        if (event.action == android.view.KeyEvent.ACTION_DOWN && 
            event.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP) {
            logger?.log("Volume Up key detected - Opening Element Detector")
            WebSocketManager.sendLog("Volume Up key detected - Opening Element Detector")
            
            // Hiển thị Toast để user biết
            Toast.makeText(this, "Volume Up detected - Opening Element Detector", Toast.LENGTH_SHORT).show()
            
            openElementDetector()
            return true
        }
        
        // Nhấn phím Volume Down để test
        if (event.action == android.view.KeyEvent.ACTION_DOWN && 
            event.keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) {
            logger?.log("Volume Down key detected - Test")
            WebSocketManager.sendLog("Volume Down detected - Test")
            Toast.makeText(this, "Volume Down detected - Test", Toast.LENGTH_SHORT).show()
            return true
        }
        
        return super.onKeyEvent(event)
    }
    
    /**
     * Mở Element Detector overlay
     */
    /**
     * Toggle Mobile Data qua Quick Settings (kéo thanh notification)
     */
    private fun performMobileDataToggleQuick() {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val success = networkToggleAutomation.toggleMobileDataViaQuickSettings()
                if (success) {
                    logger?.log("✅ Toggle Mobile Data qua Quick Settings thành công")
                    WebSocketManager.sendLog("✅ Toggle Mobile Data qua Quick Settings thành công")
                    Toast.makeText(this@TikTokAccessibilityService, "✅ Đã toggle Mobile Data!", Toast.LENGTH_SHORT).show()
                } else {
                    logger?.log("❌ Toggle Mobile Data qua Quick Settings thất bại")
                    WebSocketManager.sendLog("❌ Toggle Mobile Data qua Quick Settings thất bại")
                    Toast.makeText(this@TikTokAccessibilityService, "❌ Không thể toggle Mobile Data", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                logger?.log("❌ Lỗi khi toggle Mobile Data: ${e.message}")
                WebSocketManager.sendLog("❌ Lỗi khi toggle Mobile Data: ${e.message}")
                Toast.makeText(this@TikTokAccessibilityService, "❌ Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
    
    /**
     * Toggle Mobile Data qua Settings app
     */
    private fun performMobileDataToggleSettings() {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val success = networkToggleAutomation.toggleMobileDataViaSettings()
                if (success) {
                    logger?.log("✅ Toggle Mobile Data qua Settings thành công")
                    WebSocketManager.sendLog("✅ Toggle Mobile Data qua Settings thành công")
                    Toast.makeText(this@TikTokAccessibilityService, "✅ Đã toggle Mobile Data!", Toast.LENGTH_SHORT).show()
                } else {
                    logger?.log("❌ Toggle Mobile Data qua Settings thất bại")
                    WebSocketManager.sendLog("❌ Toggle Mobile Data qua Settings thất bại")
                    Toast.makeText(this@TikTokAccessibilityService, "❌ Không thể toggle Mobile Data", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                logger?.log("❌ Lỗi khi toggle Mobile Data: ${e.message}")
                WebSocketManager.sendLog("❌ Lỗi khi toggle Mobile Data: ${e.message}")
                Toast.makeText(this@TikTokAccessibilityService, "❌ Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
    
    private fun openElementDetector() {
        // Chỉ hoạt động khi debug mode được bật
        if (!isElementDetectorEnabled()) {
            logger?.log("Element Detector không được bật. Vui lòng bật debug mode trong settings.")
            WebSocketManager.sendLog("Element Detector không được bật. Vui lòng bật debug mode trong settings.")
            Toast.makeText(this, "Element Detector không được bật", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val intent = Intent(this, ElementDetectorShortcutService::class.java).apply {
                action = ElementDetectorShortcutService.ACTION_SHOW_DETECTOR
            }
            startService(intent)
            
            logger?.log("Element Detector overlay đã được mở từ Accessibility Shortcut")
            WebSocketManager.sendLog("Element Detector overlay đã được mở từ Accessibility Shortcut")
            
        } catch (e: Exception) {
            logger?.log("Lỗi khi mở Element Detector: ${e.message}")
            WebSocketManager.sendLog("Lỗi khi mở Element Detector: ${e.message}")
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        
        // Log service destroy để debug
        logger?.log("TikTokAccessibilityService destroyed - PID: ${android.os.Process.myPid()}")
        WebSocketManager.sendLog("TikTokAccessibilityService destroyed - PID: ${android.os.Process.myPid()}")
        
        // Xóa overlay nếu có
        removeElementButtonOverlay()

        // Hủy đăng ký callback của Accessibility Button
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val controller = accessibilityButtonController
                if (controller != null && accessibilityButtonCallback != null) {
                    controller.unregisterAccessibilityButtonCallback(accessibilityButtonCallback!!)
                }
            } catch (_: Exception) { }
        }
        
        // Unregister receiver
        // BỎ unregister receiver ảnh
    }

    /**
     * Cấu hình proxy WiFi
     */
    private fun performWiFiProxySetup(payload: Map<String, String>) {
        try {
            val proxyHost = payload["proxy_host"] ?: ""
            val proxyPort = payload["proxy_port"]?.toIntOrNull() ?: 8080
            val bypassList = payload["bypass_list"] ?: ""
            
            if (proxyHost.isEmpty()) {
                logger?.log("❌ Proxy host không được để trống")
                WebSocketManager.sendLog("❌ Proxy host không được để trống")
                return
            }
            
            logger?.log("🔧 Cấu hình proxy WiFi: $proxyHost:$proxyPort")
            WebSocketManager.sendLog("🔧 Cấu hình proxy WiFi: $proxyHost:$proxyPort")
            
            wifiProxyManager.setWiFiProxy(proxyHost, proxyPort, bypassList)
            
            // Kiểm tra kết quả
            val currentProxy = wifiProxyManager.getCurrentProxy()
            if (currentProxy != null && currentProxy.isNotEmpty()) {
                logger?.log("✅ Proxy WiFi đã được cấu hình thành công: $currentProxy")
                WebSocketManager.sendLog("✅ Proxy WiFi đã được cấu hình thành công: $currentProxy")
            } else {
                logger?.log("❌ Không thể cấu hình proxy WiFi")
                WebSocketManager.sendLog("❌ Không thể cấu hình proxy WiFi")
            }
            
        } catch (e: Exception) {
            val errorMsg = "❌ Lỗi cấu hình proxy WiFi: ${e.message}"
            logger?.log(errorMsg)
            WebSocketManager.sendLog(errorMsg)
        }
    }
    
    /**
     * Tắt proxy WiFi
     */
    private fun performWiFiProxyDisable() {
        try {
            logger?.log("🔧 Tắt proxy WiFi...")
            WebSocketManager.sendLog("🔧 Tắt proxy WiFi...")
            
            wifiProxyManager.disableWiFiProxy()
            
            // Kiểm tra kết quả
            val currentProxy = wifiProxyManager.getCurrentProxy()
            if (currentProxy.isNullOrEmpty()) {
                logger?.log("✅ Proxy WiFi đã được tắt thành công")
                WebSocketManager.sendLog("✅ Proxy WiFi đã được tắt thành công")
            } else {
                logger?.log("⚠️ Proxy WiFi vẫn còn: $currentProxy")
                WebSocketManager.sendLog("⚠️ Proxy WiFi vẫn còn: $currentProxy")
            }
            
        } catch (e: Exception) {
            val errorMsg = "❌ Lỗi tắt proxy WiFi: ${e.message}"
            logger?.log(errorMsg)
            WebSocketManager.sendLog(errorMsg)
        }
    }
    
    /**
     * Kiểm tra trạng thái proxy WiFi
     */
    private fun performWiFiProxyStatusCheck() {
        try {
            val currentProxy = wifiProxyManager.getCurrentProxy()
            val isEnabled = wifiProxyManager.isProxyEnabled()
            val proxyInfo = wifiProxyManager.getProxyInfo()
            
            val statusMsg = if (isEnabled) {
                "✅ Proxy WiFi đang bật: $currentProxy"
            } else {
                "❌ Proxy WiFi đang tắt"
            }
            
            logger?.log(statusMsg)
            WebSocketManager.sendLog(statusMsg)
            
            if (proxyInfo != null) {
                val infoMsg = "📊 Thông tin proxy: Host=${proxyInfo.host}, Port=${proxyInfo.port}"
                logger?.log(infoMsg)
                WebSocketManager.sendLog(infoMsg)
            }
            
        } catch (e: Exception) {
            val errorMsg = "❌ Lỗi kiểm tra trạng thái proxy: ${e.message}"
            logger?.log(errorMsg)
            WebSocketManager.sendLog(errorMsg)
        }
    }
}