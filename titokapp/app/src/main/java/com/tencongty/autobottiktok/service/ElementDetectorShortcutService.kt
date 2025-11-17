package com.tencongty.autobottiktok.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.IBinder
import android.util.Log
import android.view.*
import android.widget.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.tencongty.autobottiktok.core.ElementDetectorService
import com.tencongty.autobottiktok.manager.ServiceManager
import com.tencongty.autobottiktok.ui.ElementDetectorSimple
import com.tencongty.autobottiktok.BuildConfig

/**
 * Service để hiển thị Element Detector overlay từ shortcut
 */
class ElementDetectorShortcutService : Service() {
    
    companion object {
        private const val TAG = "ElementDetectorShortcut"
        const val ACTION_SHOW_DETECTOR = "com.tencongty.autobottiktok.SHOW_ELEMENT_DETECTOR"
        const val ACTION_SHOW_CANVAS = "com.tencongty.autobottiktok.SHOW_ELEMENT_CANVAS"
        const val ACTION_SHOW_IMAGE_DIALOG = "com.tencongty.autobottiktok.SHOW_IMAGE_DIALOG"
    }
    
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var isShowing = false
    
    private val elementDetector = ElementDetectorService.getInstance()
    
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
            Log.d(TAG, "Element Detector đã bị tắt hoàn toàn (ELEMENT_DETECTOR_FORCE_DISABLED = true)")
            return false
        }
        
        // CHỈ cho phép trong debug build
        val result = BuildConfig.DEBUG
        Log.d(TAG, "isElementDetectorEnabled check: BuildConfig.DEBUG = $result")
        return result
    }
    
    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "ElementDetectorShortcutService created")
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand called with action: ${intent?.action}, flags: $flags, startId: $startId")
        
        // Kiểm tra debug mode trước khi xử lý bất kỳ action nào
        if (!isElementDetectorEnabled()) {
            Log.w(TAG, "Element Detector không được bật. Chỉ khả dụng trong debug mode.")
            try {
                android.widget.Toast.makeText(this, "Element Detector chỉ khả dụng trong debug mode", android.widget.Toast.LENGTH_LONG).show()
            } catch (_: Exception) {}
            stopSelf()
            return START_NOT_STICKY
        }
        
        // Đảm bảo windowManager được khởi tạo
        if (windowManager == null) {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            Log.d(TAG, "WindowManager initialized in onStartCommand")
        }
        
        when (intent?.action) {
            ACTION_SHOW_DETECTOR -> {
                Log.d(TAG, "ACTION_SHOW_DETECTOR - isShowing: $isShowing")
                if (isShowing) {
                    hideOverlay()
                } else {
                    showOverlay()
                }
            }
            ACTION_SHOW_CANVAS -> {
                Log.d(TAG, "ACTION_SHOW_CANVAS - isShowing: $isShowing")
                if (!isShowing) {
                    showCanvasOverlay()
                }
            }
            ACTION_SHOW_IMAGE_DIALOG -> {
                Log.d(TAG, "ACTION_SHOW_IMAGE_DIALOG")
                showImageInteractionDialog()
            }
            else -> {
                Log.w(TAG, "Unknown action: ${intent?.action}")
                // Fallback: hiển thị dialog nếu không có action cụ thể
                if (intent?.action == null) {
                    Log.d(TAG, "No action specified, showing overlay as fallback")
                    showOverlay()
                }
            }
        }
        return START_NOT_STICKY
    }
    
    /**
     * Hiển thị overlay
     */
    private fun showOverlay() {
        // CHỈ hoạt động trong debug mode
        if (!isElementDetectorEnabled()) {
            Log.w(TAG, "Element Detector không được bật - không hiển thị overlay")
            stopSelf()
            return
        }
        
        if (isShowing) {
            Log.d(TAG, "Overlay đã đang hiển thị")
            return
        }
        
        try {
            Log.d(TAG, "Bắt đầu hiển thị overlay...")
            
            // Kiểm tra quyền overlay
            if (!android.provider.Settings.canDrawOverlays(this)) {
                Log.e(TAG, "Thiếu quyền overlay - không thể hiển thị ElementDetector")
                try { 
                    android.widget.Toast.makeText(this, "Thiếu quyền overlay. Vui lòng cấp quyền trong Settings > Apps > Special access > Display over other apps", android.widget.Toast.LENGTH_LONG).show() 
                } catch (_: Exception) {}
                stopSelf()
                return
            }
            
            Log.d(TAG, "Đã có quyền overlay - hiển thị palette dialog")
            // Thay vì bật canvas ngay, hiển thị dialog palette cho người dùng chọn
            showPaletteDialog()
            
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi hiển thị overlay", e)
            try { 
                android.widget.Toast.makeText(this, "Lỗi hiển thị overlay: ${e.message}", android.widget.Toast.LENGTH_SHORT).show() 
            } catch (_: Exception) {}
        }
    }

    private fun showPaletteDialog() {
        // CHỈ hoạt động trong debug mode
        if (!isElementDetectorEnabled()) {
            Log.w(TAG, "Element Detector không được bật - không hiển thị palette dialog")
            stopSelf()
            return
        }
        
        try {
            Log.d(TAG, "Hiển thị palette dialog...")
            
            // Tạo danh sách items rõ ràng
            val items = mutableListOf<String>()
            items.add("Xác định element")
            items.add("Chọn khung chụp ảnh")  // Tùy chọn mới
            items.add("Test Workflow")
            items.add("Tương tác bằng hình ảnh")
            items.add("Đóng")
            
            Log.d(TAG, "Dialog items: ${items.joinToString(", ")}")
            Log.d(TAG, "Total items count: ${items.size}")
            
            // Tạo dialog đơn giản hơn
            val builder = android.app.AlertDialog.Builder(this)
                .setTitle("Element Detector v2")
                .setMessage("Chọn thao tác bạn muốn thực hiện:")
                .setItems(items.toTypedArray()) { dlg, which ->
                    Log.d(TAG, "User selected option: $which - ${items[which]}")
                    when (which) {
                        0 -> {
                            // Bật overlay canvas để xác định element
                            try { dlg.dismiss() } catch (_: Exception) {}
                            Log.d(TAG, "Starting canvas overlay...")
                            showCanvasOverlay()
                        }
                        1 -> {
                            // Bật chế độ chọn khung vuông
                            try { dlg.dismiss() } catch (_: Exception) {}
                            Log.d(TAG, "Starting selection overlay...")
                            showSelectionOverlay()
                        }
                        2 -> {
                            // Gửi tín hiệu Test Workflow (tuỳ hệ thống xử lý)
                            try { android.widget.Toast.makeText(this, "Đang chạy Test Workflow...", android.widget.Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                            Log.d(TAG, "Test Workflow selected")
                            // Đóng service sau khi chọn
                            stopSelf()
                        }
                        3 -> {
                            try { dlg.dismiss() } catch (_: Exception) {}
                            Log.d(TAG, "Starting image interaction dialog...")
                            showImageInteractionDialog()
                        }
                        4 -> {
                            // Đóng dialog và service
                            try { dlg.dismiss() } catch (_: Exception) {}
                            Log.d(TAG, "User cancelled, stopping service")
                            stopSelf()
                        }
                        else -> {
                            try { dlg.dismiss() } catch (_: Exception) {}
                            Log.d(TAG, "Unknown option selected: $which")
                            stopSelf()
                        }
                    }
                }
                // Nút nhanh để chọn khung chụp ảnh (fallback nếu list item không hiển thị)
                .setNeutralButton("Chọn khung chụp ảnh") { dlg, _ ->
                    try { dlg.dismiss() } catch (_: Exception) {}
                    Log.d(TAG, "NeutralButton: mở selection overlay")
                    try { android.widget.Toast.makeText(this, "Mở chế độ chọn khung chụp ảnh", android.widget.Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                    showSelectionOverlay()
                }
                .setNegativeButton("Đóng") { dlg, _ ->
                    try { dlg.dismiss() } catch (_: Exception) {}
                    stopSelf()
                }
                .setCancelable(true)
            
            val dialog = builder.create()
            
            // Set window type và flags trước khi show
            dialog.window?.let { window ->
                window.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                // Cho phép dialog nhận focus và tương tác đầy đủ
                window.clearFlags(
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                )
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                    WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                )
            }
            
            dialog.show()
            Log.d(TAG, "Palette dialog đã hiển thị thành công")
            
            // Thêm Toast để xác nhận dialog đã hiển thị
            try { 
                android.widget.Toast.makeText(this, "Dialog hiển thị với ${items.size} tùy chọn", android.widget.Toast.LENGTH_SHORT).show() 
                // Debug: hiển thị từng item
                for (i in items.indices) {
                    Log.d(TAG, "Item $i: ${items[i]}")
                }
            } catch (_: Exception) {}
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi hiển thị palette dialog", e)
            // Fallback: hiển thị canvas overlay trực tiếp
            try {
                showCanvasOverlay()
            } catch (fallbackError: Exception) {
                Log.e(TAG, "Lỗi fallback showCanvasOverlay", fallbackError)
                stopSelf()
            }
        }
    }

    /**
     * Hiển thị overlay chế độ chọn khung vuông
     */
    private fun showSelectionOverlay() {
        // CHỈ hoạt động trong debug mode
        if (!isElementDetectorEnabled()) {
            Log.w(TAG, "Element Detector không được bật - không hiển thị selection overlay")
            stopSelf()
            return
        }
        
        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

            // Log thông tin page hiện tại
            logCurrentPageInfo()

            overlayView = createSelectionView()

            val params = WindowManager.LayoutParams().apply {
                type = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY
                }
                // Cho phép overlay nhận focus để bắt touch lên nút Capture/Cancel, nhưng vẫn cho phép chạm xuyên khi cần
                flags = /*WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or*/
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                width = WindowManager.LayoutParams.MATCH_PARENT
                height = WindowManager.LayoutParams.MATCH_PARENT
                format = PixelFormat.RGBA_8888
                gravity = Gravity.TOP or Gravity.LEFT
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            windowManager?.addView(overlayView, params)
            isShowing = true
            Log.d(TAG, "📸 Selection overlay đã hiển thị")
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi hiển thị selection overlay", e)
        }
    }

    // Tách logic hiển thị canvas overlay khi người dùng chọn "Xác định element"
    private fun showCanvasOverlay() {
        // CHỈ hoạt động trong debug mode
        if (!isElementDetectorEnabled()) {
            Log.w(TAG, "Element Detector không được bật - không hiển thị canvas overlay")
            stopSelf()
            return
        }
        
        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

            // ===== CLEAR TOÀN BỘ CACHE TRƯỚC KHI HIỂN thị OVERLAY =====
            Log.d(TAG, "🧹 CLEAR TOÀN BỘ CACHE trước khi hiển thị overlay...")
            
            // 1. Clear ViewTreeCache
            try {
                com.tencongty.autobottiktok.core.ViewTreeCache.clearCache()
                Log.d(TAG, "✅ Đã clear ViewTreeCache")
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ Lỗi khi clear ViewTreeCache", e)
            }
            
            // 2. Force recycle tất cả root node cũ
            try {
                ServiceManager.getAccessibilityService()?.let { service ->
                    service.windows?.forEach { window ->
                        try {
                            window.root?.recycle()
                        } catch (_: Exception) {}
                    }
                    // Recycle rootInActiveWindow cũ
                    try {
                        service.rootInActiveWindow?.recycle()
                    } catch (_: Exception) {}
                }
                Log.d(TAG, "✅ Đã recycle tất cả root node cũ")
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ Lỗi khi recycle root nodes", e)
            }
            
            // 3. Force garbage collection
            try {
                System.gc()
                Log.d(TAG, "✅ Đã gọi System.gc()")
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ Lỗi khi gọi gc", e)
            }
            
            Log.d(TAG, "✅ ĐÃ CLEAR TOÀN BỘ CACHE, bắt đầu tạo overlay mới...")

            // Log thông tin page hiện tại
            logCurrentPageInfo()

            overlayView = createOverlayView()

            val params = WindowManager.LayoutParams().apply {
                type = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY
                }
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                width = WindowManager.LayoutParams.MATCH_PARENT
                height = WindowManager.LayoutParams.MATCH_PARENT
                format = PixelFormat.RGBA_8888  // Thay đổi từ TRANSLUCENT để tránh lỗi OpenGL
                gravity = Gravity.TOP or Gravity.LEFT
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            windowManager?.addView(overlayView, params)
            isShowing = true
            Log.d(TAG, "Element detector canvas overlay đã hiển thị")
            
            // Gọi refreshUI() sau khi view đã được attach để load elements
            (overlayView as? FrameLayout)?.let { layout ->
                for (i in 0 until layout.childCount) {
                    val child = layout.getChildAt(i)
                    if (child is ElementDetectorSimple) {
                        Log.d(TAG, "⏰ Đặt timer gọi refreshUI() sau 300ms để đảm bảo UI đã ổn định...")
                        // Tăng delay lên 300ms để đảm bảo:
                        // 1. View đã sẵn sàng
                        // 2. GC đã hoàn tất
                        // 3. AccessibilityService đã có dữ liệu mới
                        child.postDelayed({
                            Log.d(TAG, "🚀 BẮT ĐẦU gọi refreshUI() để load element MỚI NHẤT...")
                            child.refreshUI()
                        }, 300)
                        break
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi hiển thị canvas overlay", e)
        }
    }

    /**
     * Log thông tin page hiện tại đang xác định
     */
    private fun logCurrentPageInfo() {
        try {
            val service = ServiceManager.getAccessibilityService()
            if (service != null) {
                val rootNode = service.rootInActiveWindow
                if (rootNode != null) {
                    // Lấy package name
                    val packageName = service.packageName
                    val appName = getAppNameFromPackage(packageName)
                    
                    // Lấy activity name
                    val activityName = getCurrentActivityName()
                    
                    // Lấy title của page
                    val pageTitle = getPageTitle(rootNode)
                    
                    // Log thông tin page
                    Log.i(TAG, "🔍 ĐANG XÁC ĐỊNH ELEMENT TRÊN PAGE:")
                    Log.i(TAG, "📱 App: $appName ($packageName)")
                    Log.i(TAG, "🏠 Activity: $activityName")
                    Log.i(TAG, "📄 Page Title: $pageTitle")
                    Log.i(TAG, "⏰ Thời gian: ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())}")
                    
                    // Log một số element quan trọng để nhận diện page
                    logImportantElements(rootNode)
                    
                    rootNode.recycle()
                } else {
                    Log.w(TAG, "⚠️ Không thể lấy root node - không thể xác định page")
                }
            } else {
                Log.w(TAG, "⚠️ AccessibilityService không khả dụng - không thể xác định page")
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi khi log thông tin page: ${e.message}", e)
        }
    }
    
    /**
     * Lấy tên app từ package name
     */
    private fun getAppNameFromPackage(packageName: String?): String {
        if (packageName.isNullOrEmpty()) return "Unknown App"
        
        return try {
            val packageManager = packageManager
            val applicationInfo = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(applicationInfo).toString()
        } catch (e: Exception) {
            // Fallback: trả về package name nếu không lấy được app name
            packageName
        }
    }
    
    /**
     * Lấy tên activity hiện tại
     */
    private fun getCurrentActivityName(): String {
        return try {
            val service = ServiceManager.getAccessibilityService()
            service?.let { accessibilityService ->
                // Thử lấy activity name từ accessibility service
                val activityName = accessibilityService.javaClass.simpleName
                if (activityName.isNotEmpty()) {
                    activityName
                } else {
                    "Unknown Activity"
                }
            } ?: "No Accessibility Service"
        } catch (e: Exception) {
            "Error getting activity: ${e.message}"
        }
    }
    
    /**
     * Lấy title của page hiện tại
     */
    private fun getPageTitle(rootNode: android.view.accessibility.AccessibilityNodeInfo): String {
        return try {
            // Tìm title trong các node
            val allNodes = getAllNodes(rootNode)
            var title = ""
            
            // Tìm trong các node có thể là title
            for (node in allNodes) {
                val text = node.text?.toString() ?: ""
                val desc = node.contentDescription?.toString() ?: ""
                
                // Kiểm tra nếu là title (thường có class TextView và text dài)
                if (node.className?.contains("TextView") == true && 
                    (text.length > 5 || desc.length > 5)) {
                    if (text.isNotEmpty() && text.length > title.length) {
                        title = text
                    }
                    if (desc.isNotEmpty() && desc.length > title.length) {
                        title = desc
                    }
                }
            }
            
            // Cleanup nodes
            allNodes.forEach { runCatching { it.recycle() } }
            
            if (title.isNotEmpty()) {
                title.take(100) // Giới hạn độ dài
            } else {
                "No title found"
            }
        } catch (e: Exception) {
            "Error getting title: ${e.message}"
        }
    }
    
    /**
     * Log các element quan trọng để nhận diện page
     */
    private fun logImportantElements(rootNode: android.view.accessibility.AccessibilityNodeInfo) {
        try {
            val allNodes = getAllNodes(rootNode)
            val importantElements = mutableListOf<String>()
            
            // Tìm các element quan trọng
            for (node in allNodes) {
                val text = node.text?.toString() ?: ""
                val desc = node.contentDescription?.toString() ?: ""
                val className = node.className?.toString() ?: ""
                
                // Lọc các element có thể quan trọng
                if ((text.isNotEmpty() && text.length > 2 && text.length < 50) ||
                    (desc.isNotEmpty() && desc.length > 2 && desc.length < 50)) {
                    
                    val elementInfo = when {
                        text.isNotEmpty() && desc.isNotEmpty() -> "Text: '$text', Desc: '$desc'"
                        text.isNotEmpty() -> "Text: '$text'"
                        desc.isNotEmpty() -> "Desc: '$desc'"
                        else -> ""
                    }
                    
                    if (elementInfo.isNotEmpty()) {
                        importantElements.add("[$className] $elementInfo")
                    }
                }
            }
            
            // Log tối đa 10 element quan trọng nhất
            val topElements = importantElements.take(10)
            if (topElements.isNotEmpty()) {
                Log.i(TAG, "🎯 CÁC ELEMENT QUAN TRỌNG TRÊN PAGE:")
                topElements.forEachIndexed { index, element ->
                    Log.i(TAG, "   ${index + 1}. $element")
                }
            } else {
                Log.i(TAG, "ℹ️ Không tìm thấy element quan trọng nào")
            }
            
            // Cleanup
            allNodes.forEach { runCatching { it.recycle() } }
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi khi log important elements: ${e.message}", e)
        }
    }
    
    /**
     * Helper function để lấy tất cả nodes từ root
     */
    private fun getAllNodes(root: android.view.accessibility.AccessibilityNodeInfo): List<android.view.accessibility.AccessibilityNodeInfo> {
        val allNodes = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
        
        fun traverse(node: android.view.accessibility.AccessibilityNodeInfo) {
            allNodes.add(node)
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { child ->
                    traverse(child)
                }
            }
        }
        
        traverse(root)
        return allNodes
    }

    private fun showImageInteractionDialog() {
        // CHỈ hoạt động trong debug mode
        if (!isElementDetectorEnabled()) {
            Log.w(TAG, "Element Detector không được bật - không hiển thị image interaction dialog")
            stopSelf()
            return
        }
        
        try {
            val container = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(32, 24, 32, 16)
            }
            val etPath = android.widget.EditText(this).apply { hint = "/sdcard/Download/template.png" }
            val etThreshold = android.widget.EditText(this).apply {
                hint = "Ngưỡng (0.70 - 0.98). Mặc định 0.85"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText("0.85")
            }
            container.addView(android.widget.TextView(this).apply { text = "Đường dẫn ảnh template (.png):" })
            container.addView(etPath)
            container.addView(android.widget.TextView(this).apply { text = "Ngưỡng khớp:" })
            container.addView(etThreshold)

            val dialog = android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog)
                .setTitle("Tương tác bằng hình ảnh")
                .setView(container)
                .setPositiveButton("Chạy", null)
                .setNegativeButton("Đóng", null)
                .create()
            
            // Set window type và flags trước khi show
            dialog.window?.let { window ->
                window.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                window.setFlags(
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                )
            }
            dialog.setOnShowListener {
                val btn = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                btn.setOnClickListener {
                    val path = etPath.text?.toString()?.trim().orEmpty()
                    val thr = etThreshold.text?.toString()?.toDoubleOrNull() ?: 0.85
                    if (path.isBlank()) {
                        try { android.widget.Toast.makeText(this, "Nhập đường dẫn template .png", android.widget.Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                        return@setOnClickListener
                    }
                    try {
                        // Tạo một ElementDetectorSimple tạm để dùng hàm captureAndMatchTemplate
                        val helper = com.tencongty.autobottiktok.ui.ElementDetectorSimple(this)
                        helper.setPreferShellInteraction(true)
                        helper.captureAndMatchTemplate(path, thr.coerceIn(0.5, 0.99), autoTap = true)
                        dialog.dismiss()
                        // Không giữ service chạy
                        stopSelf()
                    } catch (e: Exception) {
                        try { android.widget.Toast.makeText(this, "Lỗi: ${e.message}", android.widget.Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                    }
                }
            }
            dialog.show()
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi hiển thị dialog image interaction", e)
        }
    }
    
    /**
     * Ẩn overlay
     */
    private fun hideOverlay() {
        if (!isShowing) {
            Log.d(TAG, "Overlay chưa hiển thị")
            return
        }
        
        try {
            overlayView?.let { view ->
                try {
                    windowManager?.removeViewImmediate(view)
                } catch (e: IllegalArgumentException) {
                    // Fallback nếu view không còn attach
                    try { windowManager?.removeView(view) } catch (_: Exception) {}
                }
            }
            overlayView = null
            windowManager = null
            isShowing = false
            
            Log.d(TAG, "Element detector overlay đã ẩn")
            
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi ẩn overlay", e)
        }
    }
    
    /**
     * Tạo overlay view với các ô vuông đánh dấu element
     */
    private fun createOverlayView(): View {
        val layout = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        
        // Tạo custom view đơn giản và dễ sử dụng
        val elementOverlayView = ElementDetectorSimple(this)
        // Cấu hình tap target tối thiểu và giới hạn số phần tử hiển thị
        try {
            elementOverlayView.setMinTapTarget(24, 20)
            elementOverlayView.setMaxElementsToDraw(120)
            // Tắt chẩn đoán mặc định để giảm số bị đè; có thể bật thủ công khi cần soi
            elementOverlayView.setDebugShowAll(false)
            // Tắt dialog khi chạm trực tiếp element: chỉ hiển thị dialog khi bấm vào SỐ
            elementOverlayView.setPreferDialogOnElementTap(false)
        } catch (_: Exception) { }
        
        // Set callback cho nút đóng
        elementOverlayView.setOnCloseClickListener {
            hideOverlay()
            stopSelf()
        }
        
        // Truyền top inset động từ WindowMetrics (ổn định hơn rootWindowInsets của overlay)
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val wm = getSystemService(WindowManager::class.java)
                val wi = wm?.currentWindowMetrics?.windowInsets
                if (wi != null) {
                    val top = wi.getInsets(android.view.WindowInsets.Type.statusBars()).top
                    val cut = wi.displayCutout?.safeInsetTop ?: 0
                    val inset = kotlin.math.max(top, cut)
                    if (inset > 0) {
                        elementOverlayView.setExternalTopInset(inset)
                    }
                }
            }
        } catch (_: Exception) { }

        layout.addView(elementOverlayView)
        
        // Refresh elements sau khi overlay được hiển thị để đảm bảo dữ liệu UI mới nhất
        elementOverlayView.post {
            // Gọi refreshUI để load dữ liệu UI mới nhất thay vì dùng cache cũ
            elementOverlayView.refreshUI()
            Log.d(TAG, "🔄 ElementDetectorSimple đã refresh UI mới nhất")
        }
        
        // Không tạo instruction text để không che khuất element
        
        return layout
    }
    
    /**
     * Tạo view cho chế độ chọn khung vuông
     */
    private fun createSelectionView(): View {
        val layout = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        
        // Tạo ElementDetectorSimple với chế độ chọn khung
        val elementOverlayView = ElementDetectorSimple(this)
        
        // Bật chế độ chọn khung vuông
        elementOverlayView.enableSelectionMode { filePath ->
            Log.d(TAG, "📸 Ảnh đã được chụp và lưu: $filePath")
            try { 
                android.widget.Toast.makeText(this, "Đã lưu ảnh: $filePath", android.widget.Toast.LENGTH_LONG).show() 
            } catch (_: Exception) {}
            
            // Ẩn overlay để thao tác tap qua hình ảnh có thể hoạt động
            hideOverlay()
            
            // Test ngay bằng Bitmap matching
            try {
                testImageInteraction(filePath, 0.85)
            } catch (e: Exception) {
                Log.e(TAG, "Lỗi gọi testImageInteraction", e)
                try { android.widget.Toast.makeText(this, "Không thể test ảnh: ${e.message}", android.widget.Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                stopSelf()
            }
        }
        
        // Set callback cho nút đóng
        elementOverlayView.setOnCloseClickListener {
            hideOverlay()
            stopSelf()
        }
        
        // Truyền top inset động cho selection overlay
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val wm = getSystemService(WindowManager::class.java)
                val wi = wm?.currentWindowMetrics?.windowInsets
                if (wi != null) {
                    val top = wi.getInsets(android.view.WindowInsets.Type.statusBars()).top
                    val cut = wi.displayCutout?.safeInsetTop ?: 0
                    val inset = kotlin.math.max(top, cut)
                    if (inset > 0) {
                        elementOverlayView.setExternalTopInset(inset)
                    }
                }
            }
        } catch (_: Exception) { }

        layout.addView(elementOverlayView)
        
        return layout
    }

    /**
     * Test thao tác bằng hình ảnh ngay sau khi chụp template (sử dụng Bitmap matching)
     */
    private fun testImageInteraction(templatePath: String, threshold: Double = 0.85) {
        val svc = ServiceManager.getAccessibilityService()
        if (svc == null) {
            Log.w(TAG, "AccessibilityService null - không thể test image interaction")
            try { Toast.makeText(this, "Không có Accessibility Service - không thể test ảnh", Toast.LENGTH_LONG).show() } catch (_: Exception) {}
            stopSelf()
            return
        }

        try { Toast.makeText(this, "Đang test ảnh bằng Bitmap matching...", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}

        // Sử dụng ElementDetectorSimple để match và tap
        try {
            val detector = com.tencongty.autobottiktok.ui.ElementDetectorSimple(this)
            detector.captureAndMatchTemplate(templatePath, threshold, autoTap = true)
            
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try {
                    Toast.makeText(
                        this@ElementDetectorShortcutService,
                        "Đã thử match và tap ảnh",
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (_: Exception) {}
                stopSelf()
            }, 2000)
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi test image interaction", e)
            try {
                Toast.makeText(this, "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {}
            stopSelf()
        }
    }
    
    override fun onDestroy() {
        hideOverlay()
        super.onDestroy()
    }
}
