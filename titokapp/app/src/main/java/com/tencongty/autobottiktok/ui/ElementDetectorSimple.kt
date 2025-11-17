package com.tencongty.autobottiktok.ui

import android.content.Context
import android.graphics.*
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.AccessibilityService
import android.widget.Toast
import android.app.AlertDialog
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.text.InputType
import android.provider.Settings
import android.net.Uri
import android.os.Build
import android.content.Intent
import android.os.PowerManager
import com.tencongty.autobottiktok.core.CachedNode
import com.tencongty.autobottiktok.manager.ServiceManager
import kotlin.math.min
import kotlin.math.max
import kotlin.math.abs

/**
 * Element Detector đơn giản - chỉ hiển thị số thứ tự ở giữa element
 */
class ElementDetectorSimple(context: Context) : View(context) {
    
    companion object {
        private const val TAG = "ElementDetectorSimple"
        private var MAX_ELEMENTS_TO_DRAW = 2000  // 🔥 100% MODE: TĂNG LÊN 2000 để lấy TẤT CẢ
        // Ngưỡng tap tối thiểu - GIẢM để bắt icon cực nhỏ
        private var MIN_TAP_WIDTH = 8   // GIẢM từ 12 -> 8
        private var MIN_TAP_HEIGHT = 8  // GIẢM từ 10 -> 8
        private var DEBUG_SHOW_ALL = true // BẬT DEBUG MODE - hiển thị TẤT CẢ nodes
        
        // 🎯 OPTIMIZATION: Flag để tắt log spam trong loops
        private const val DEBUG_VERBOSE_LOGS = false // TẮT logs chi tiết trong isActionableNode
    }
    
    // Debounce refresh (đã bỏ logic refresh thủ công)
    
    // Vùng hit-test cho số thứ tự (index -> rect)
    private val numberHitAreas = mutableMapOf<Int, RectF>()
    // Danh sách elements đang được vẽ (khớp với số thứ tự hiển thị)
    private var displayedElements: List<CachedNode> = emptyList()
    
    // Cache service reference để tránh log lặp
    private var cachedService: AccessibilityService? = null
    private var lastServiceCheckTime = 0L
    private val serviceCheckIntervalMs = 1000L // 1 giây

    // Nút đóng
    private var closeButtonRect = RectF()
    private var onCloseClickListener: (() -> Unit)? = null
    
    // ĐÃ BỎ: refresh UI button/state

    // Tuỳ chọn: ưu tiên tương tác bằng shell thay vì Accessibility
    private var preferShellInteraction = false
    // Tuỳ chọn: chạm vào element sẽ mở dialog thay vì tap ngay
    private var preferDialogOnElementTap = true

    // Tìm kiếm element theo text/description
    private var searchText = ""
    private var searchMode = SearchMode.TEXT // TEXT, DESCRIPTION, BOTH
    private var searchResults: List<CachedNode> = emptyList()
    private var currentSearchIndex = 0
    private var isSearchMode = false
    private var searchButtonRect = RectF()
    
    // Tính năng chọn khung vuông để chụp ảnh
    private var isSelectionMode = false
    private var selectionStartX = 0f
    private var selectionStartY = 0f
    private var selectionEndX = 0f
    private var selectionEndY = 0f
    private var isSelecting = false
    private var captureButtonRect = RectF()
    private var cancelSelectionButtonRect = RectF()
    private var onImageCaptured: ((String) -> Unit)? = null
    
    // Input tìm kiếm (đã chuyển sang dialog hệ thống)
    private var searchInputText = ""
    private var searchInputMode = SearchMode.BOTH

    enum class SearchMode {
        TEXT,           // Tìm theo text
        DESCRIPTION,    // Tìm theo contentDescription
        BOTH           // Tìm theo cả text và description
    }

    // Touch handling
    private var downX = 0f
    private var downY = 0f
    private val touchSlop = 12f

    // Debounce/dialog control for number taps
    private var pendingNumberIndex: Int = -1
    private var lastTappedIndex: Int = -1
    private var lastTapTimestamp: Long = 0L
    private var downOnNumber: Boolean = false
    private var dialogBlockUntil: Long = 0L

    // Không còn Test All & Re-run last

    // Element data
    private var interactiveElements: List<CachedNode> = emptyList()
    private var allNodes: List<CachedNode> = emptyList()
    private var selectedElementIndex = -1
    
    // Map để tra cứu node cha (để tạo XPath)
    private var parentMap: Map<CachedNode, CachedNode> = emptyMap()
    
    // Helper classes (không còn ScriptManager)
    private val elementSelector = ElementSelector(context)
    private val uiHelpers = UIHelpers(context)

    // Grid hướng dẫn tỉ lệ (rule-of-thirds/percent) và offset vẽ xuống dưới
    private var showGuideGrid: Boolean = false
    private var guideTopExtraOffsetPx: Float = 0f

    // Cached paints để giảm cấp phát trong onDraw
    private val paintHighlightStroke: Paint = Paint().apply {
        color = Color.YELLOW
        style = Paint.Style.STROKE
        strokeWidth = 6f
        isAntiAlias = true
    }
    private val paintNumberHighlight: Paint = Paint().apply {
        color = Color.RED
        textSize = 28f
        isAntiAlias = true
        style = Paint.Style.FILL
    }
    private val paintSearchButtonStroke: Paint = Paint().apply {
        color = Color.GRAY
        style = Paint.Style.STROKE
        strokeWidth = 3f
        isAntiAlias = true
    }
    private val paintSearchIcon: Paint = Paint().apply {
        color = Color.GRAY
        style = Paint.Style.STROKE
        strokeWidth = 4f
        isAntiAlias = true
    }
    private val paintFillWhite: Paint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        isAntiAlias = true
    }
    
    // Không còn các nút script controls
    
    init {
        Log.d(TAG, "🎬 ElementDetectorSimple init() được gọi")
        // Load elements trong background thread để tránh ANR
        loadInteractiveElementsAsync()
        Log.d(TAG, "✅ Init hoàn tất, đã gọi loadInteractiveElementsAsync()")
    }
    
    /**
     * Refresh dữ liệu UI mới nhất (được gọi khi overlay được hiển thị)
     */
    fun refreshUI() {
        Log.d(TAG, "🔄 refreshUI() được gọi - MỖI LẦN REFRESH ĐỀU CLEAR TOÀN BỘ CACHE CŨ...")
        
        // ===== CLEAR TOÀN BỘ CACHE CŨ TRƯỚC KHI LOAD MỚI =====
        try {
            // 1. Clear cache local
            interactiveElements = emptyList()
            allNodes = emptyList()
            parentMap = emptyMap()
            displayedElements = emptyList()
            numberHitAreas.clear()
            searchResults = emptyList()
            
            // 2. Clear ViewTreeCache toàn cục
            com.tencongty.autobottiktok.core.ViewTreeCache.clearCache()
            
            // 3. Force recycle tất cả root node cũ
            ServiceManager.getAccessibilityService()?.let { service ->
                service.windows?.forEach { window ->
                    try { window.root?.recycle() } catch (_: Exception) {}
                }
                try { service.rootInActiveWindow?.recycle() } catch (_: Exception) {}
            }
            
            // 4. Force garbage collection
            System.gc()
            
            Log.d(TAG, "✅ ĐÃ CLEAR TOÀN BỘ CACHE - bắt đầu load dữ liệu UI MỚI NHẤT...")
        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Lỗi khi clear cache trong refreshUI", e)
        }
        
        loadInteractiveElementsAsync()
        Log.d(TAG, "✅ refreshUI() đã gọi loadInteractiveElementsAsync() để load element MỚI")
    }
    
    // Không còn setup ScriptManager
    
    /**
     * Lấy service mới nhất (không cache để đảm bảo dữ liệu UI mới)
     */
    private fun getCachedService(): AccessibilityService? {
        // Luôn lấy service mới nhất để tránh cache cũ
        cachedService = ServiceManager.getAccessibilityService()
        lastServiceCheckTime = System.currentTimeMillis()
        return cachedService
    }
    
    /**
     * Set callback cho nút đóng
     */
    fun setOnCloseClickListener(listener: () -> Unit) {
        onCloseClickListener = listener
    }

    /**
     * Cho phép cấu hình số phần tử tối đa sẽ vẽ số thứ tự
     */
    fun setMaxElementsToDraw(max: Int) {
        val safe = max.coerceAtLeast(10).coerceAtMost(5000)  // 🔥 100% MODE: Cho phép lên tới 5000
        if (safe != MAX_ELEMENTS_TO_DRAW) {
            MAX_ELEMENTS_TO_DRAW = safe
            invalidate()
        }
    }

    /**
     * Cấu hình ngưỡng tap tối thiểu (px)
     */
    fun setMinTapTarget(widthPx: Int, heightPx: Int) {
        MIN_TAP_WIDTH = max(widthPx, 8)
        MIN_TAP_HEIGHT = max(heightPx, 8)
    }

    /**
     * Bật chế độ chẩn đoán: vẽ tất cả node on-screen (bỏ lọc) để soi vì sao thiếu
     */
    fun setDebugShowAll(enabled: Boolean) {
        DEBUG_SHOW_ALL = enabled
        invalidate()
    }
    
    /**
     * Debug helper: In ra thống kê chi tiết về element detection
     */
    fun printDebugStats() {
        Log.d(TAG, "========== ELEMENT DETECTION DEBUG STATS ==========")
        Log.d(TAG, "Tổng số nodes trong cây UI: ${allNodes.size}")
        Log.d(TAG, "Số element có thể tương tác: ${interactiveElements.size}")
        Log.d(TAG, "Số element đang hiển thị: ${displayedElements.size}")
        Log.d(TAG, "MAX_ELEMENTS_TO_DRAW: $MAX_ELEMENTS_TO_DRAW")
        Log.d(TAG, "MIN_TAP_WIDTH x MIN_TAP_HEIGHT: ${MIN_TAP_WIDTH}px x ${MIN_TAP_HEIGHT}px")
        Log.d(TAG, "DEBUG_SHOW_ALL: $DEBUG_SHOW_ALL")
        
        // Thống kê theo class
        val classCounts = interactiveElements.groupingBy { 
            it.className?.substringAfterLast('.') ?: "Unknown" 
        }.eachCount()
        Log.d(TAG, "Phân bố theo class:")
        classCounts.toList().sortedByDescending { it.second }.forEach { (className, count) ->
            Log.d(TAG, "  $className: $count")
        }
        
        // Thống kê theo element type
        val typeCounts = interactiveElements.map { validateElement(it).elementType }
            .groupingBy { it }.eachCount()
        Log.d(TAG, "Phân bố theo element type:")
        typeCounts.forEach { (type, count) ->
            Log.d(TAG, "  $type: $count")
        }
        
        // Thống kê theo confidence
        val confidenceRanges = interactiveElements.map { validateElement(it).confidence }
            .groupBy { confidence ->
                when {
                    confidence >= 0.8f -> "0.8-1.0 (Rất cao)"
                    confidence >= 0.6f -> "0.6-0.8 (Cao)"
                    confidence >= 0.4f -> "0.4-0.6 (Trung bình)"
                    confidence >= 0.2f -> "0.2-0.4 (Thấp)"
                    else -> "0.0-0.2 (Rất thấp)"
                }
            }.mapValues { it.value.size }
        Log.d(TAG, "Phân bố theo confidence:")
        confidenceRanges.forEach { (range, count) ->
            Log.d(TAG, "  $range: $count")
        }
        
        Log.d(TAG, "==================================================")
    }

    /**
     * Tìm kiếm element theo text hoặc description (sử dụng dữ liệu mới nhất)
     */
    fun searchElements(query: String, mode: SearchMode = SearchMode.BOTH): List<CachedNode> {
        if (query.isBlank()) {
            searchResults = emptyList()
            isSearchMode = false
            return emptyList()
        }

        // Luôn tải lại toàn bộ cây UI trước khi tìm kiếm để đảm bảo độ chính xác
        reloadAndSearch(query.trim(), mode)
        return emptyList()
    }

    /**
     * Tải lại cây UI mới nhất và thực hiện tìm kiếm trong background để tránh block UI
     */
    private fun reloadAndSearch(query: String, mode: SearchMode) {
        Thread {
            try {
                // Clear và load lại dữ liệu mới nhất
                loadInteractiveElements()

                val results = allNodes.filter { node ->
            when (mode) {
                SearchMode.TEXT -> {
                    val text = node.text?.trim() ?: ""
                    text.contains(query, ignoreCase = true)
                }
                SearchMode.DESCRIPTION -> {
                    val desc = node.contentDescription?.trim() ?: ""
                    desc.contains(query, ignoreCase = true)
                }
                SearchMode.BOTH -> {
                    val text = node.text?.trim() ?: ""
                    val desc = node.contentDescription?.trim() ?: ""
                    text.contains(query, ignoreCase = true) || desc.contains(query, ignoreCase = true)
                }
            }
        }.filter { node ->
                    // Giữ các node có thể tương tác (lá hoặc ancestor đã được promote)
                    isActionableNode(node) || node.isClickable || node.isLongClickable || node.isEditable || node.isScrollable
                }

                post {
                    searchText = query
                    searchMode = mode
                    isSearchMode = true
                    currentSearchIndex = 0
                    searchResults = results
                    Log.d(TAG, "🔍 Tìm thấy ${results.size} elements (reload) với query: '$query' (mode: $mode) từ ${allNodes.size} nodes")
        invalidate()
                }
            } catch (e: Exception) {
                Log.e(TAG, "reloadAndSearch lỗi", e)
            }
        }.start()
    }

    /**
     * Chuyển đến element tiếp theo trong kết quả tìm kiếm
     */
    // ĐÃ BỎ: nextSearchResult()

    /**
     * Chuyển đến element trước đó trong kết quả tìm kiếm
     */
    // ĐÃ BỎ: previousSearchResult()

    /**
     * Xóa tìm kiếm và quay về chế độ bình thường
     */
    fun clearSearch() {
        searchText = ""
        searchResults = emptyList()
        isSearchMode = false
        currentSearchIndex = 0
        invalidate()
    }

    /**
     * Lấy element hiện tại trong kết quả tìm kiếm
     */
    // ĐÃ BỎ: getCurrentSearchResult()

    /**
     * Lấy thông tin tìm kiếm hiện tại
     */
    // ĐÃ BỎ: getSearchInfo()

    /**
     * Bật/tắt ưu tiên tương tác bằng shell (input tap/swipe/text)
     */
    fun setPreferShellInteraction(prefer: Boolean) {
        preferShellInteraction = prefer
        Log.d(TAG, "preferShellInteraction=$preferShellInteraction")
    }
    fun setPreferDialogOnElementTap(prefer: Boolean) { preferDialogOnElementTap = prefer }
    
    /**
     * Bật chế độ chọn khung vuông để chụp ảnh
     */
    fun enableSelectionMode(callback: (String) -> Unit) {
        isSelectionMode = true
        onImageCaptured = callback
        // Mặc định chọn full màn hình để dễ dùng ngay
        post {
            selectionStartX = 0f
            selectionStartY = 0f
            selectionEndX = width.toFloat()
            selectionEndY = height.toFloat()
            invalidate()
        }
        invalidate()
        Log.d(TAG, "📸 Chế độ chọn khung vuông đã được bật")
    }
    
    /**
     * Tắt chế độ chọn khung vuông
     */
    fun disableSelectionMode() {
        isSelectionMode = false
        isSelecting = false
        onImageCaptured = null
        invalidate()
        Log.d(TAG, "📸 Chế độ chọn khung vuông đã được tắt")
    }

    /**
     * Bật/tắt vẽ khung tỉ lệ (grid) và đặt offset đẩy xuống dưới (dp)
     */
    fun setGuideGridEnabled(enabled: Boolean, topOffsetDp: Float = 0f) {
        showGuideGrid = enabled
        guideTopExtraOffsetPx = topOffsetDp * context.resources.displayMetrics.density
        invalidate()
    }
    
    /**
     * Lưu ảnh từ khung đã chọn
     */
    private fun saveSelectedRegion(): String? {
        return try {
            val left = min(selectionStartX, selectionEndX).toInt()
            val top = min(selectionStartY, selectionEndY).toInt()
            val right = max(selectionStartX, selectionEndX).toInt()
            val bottom = max(selectionStartY, selectionEndY).toInt()
            
            val width = right - left
            val height = bottom - top
            
            if (width < 10 || height < 10) {
                Log.w(TAG, "⚠️ Khung chọn quá nhỏ: ${width}x${height}")
                return null
            }
            
            // Chuyển đổi từ view coordinates sang screen coordinates
            val (screenLeft, screenTop) = toScreenPoint(left.toFloat(), top.toFloat())
            val (screenRight, screenBottom) = toScreenPoint(right.toFloat(), bottom.toFloat())
            
            // Chụp và lưu ảnh
            val filePath = captureRegionToFile(
                screenLeft.toInt(), 
                screenTop.toInt(), 
                screenRight.toInt(), 
                screenBottom.toInt()
            )
            
            if (filePath.isNotEmpty()) {
                Log.d(TAG, "✅ Đã lưu ảnh khung chọn: $filePath")
                try { 
                    android.widget.Toast.makeText(context, "Đã lưu ảnh: $filePath", android.widget.Toast.LENGTH_SHORT).show() 
                } catch (_: Exception) {}
            } else {
                Log.e(TAG, "❌ Lỗi lưu ảnh khung chọn")
            }
            
            filePath
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi saveSelectedRegion: ${e.message}", e)
            null
        }
    }
    
    // Không còn API callback cho script
    
    /**
     * Tải danh sách element có thể tương tác từ AccessibilityNodeInfo trực tiếp (async)
     */
    private fun loadInteractiveElementsAsync() {
        Log.d(TAG, "🚀 loadInteractiveElementsAsync() được gọi")
        // Chạy trong background thread để tránh ANR
        Thread {
            try {
                Log.d(TAG, "📍 Background thread started, gọi loadInteractiveElements()")
                loadInteractiveElements()
                // Cập nhật UI trên main thread
                post { 
                    Log.d(TAG, "🎨 Post invalidate() để vẽ lại UI với ${interactiveElements.size} elements")
                    invalidate() 
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Lỗi loadInteractiveElementsAsync", e)
                e.printStackTrace()
            }
        }.start()
        Log.d(TAG, "🔄 Background thread đã được start")
    }

    /**
     * Tải danh sách element có thể tương tác từ AccessibilityNodeInfo trực tiếp
     */
    private fun loadInteractiveElements() {
        try {
            // ===== CLEAR TOÀN BỘ CACHE CŨ =====
            Log.d(TAG, "🧹 BẮT ĐẦU CLEAR TOÀN BỘ CACHE CŨ...")
            
            // 1. Clear cache trong ElementDetectorSimple
            interactiveElements = emptyList()
            allNodes = emptyList()
            parentMap = emptyMap()
            displayedElements = emptyList()
            numberHitAreas.clear()
            searchResults = emptyList()
            
            // 2. Clear ViewTreeCache toàn cục
            try {
                com.tencongty.autobottiktok.core.ViewTreeCache.clearCache()
                Log.d(TAG, "✅ Đã clear ViewTreeCache")
            } catch (e: Exception) {
                Log.w(TAG, "Lỗi khi clear ViewTreeCache", e)
            }
            
            // 3. Force garbage collection để dọn dẹp bộ nhớ
            try {
                System.gc()
                Log.d(TAG, "✅ Đã gọi System.gc() để dọn dẹp bộ nhớ")
            } catch (e: Exception) {
                Log.w(TAG, "Lỗi khi gọi gc", e)
            }
            
            Log.d(TAG, "✅ ĐÃ CLEAR TOÀN BỘ CACHE, chờ 150ms để hệ thống cập nhật UI...")
            
            // 5. Sleep 150ms để đảm bảo AccessibilityService có thời gian cập nhật dữ liệu mới
            try {
                Thread.sleep(150)
                Log.d(TAG, "✅ Đã chờ 150ms, bắt đầu lấy dữ liệu UI mới...")
            } catch (e: InterruptedException) {
                Log.w(TAG, "Sleep bị interrupt", e)
            }
            
            val service = getCachedService()
            if (service == null) {
                Log.e(TAG, "❌ AccessibilityService không khả dụng")
                return
            }
            
            // 6. Force recycle tất cả root node cũ trước khi lấy mới (lần cuối)
            try {
                service.windows?.forEach { window ->
                    try {
                        window.root?.recycle()
                    } catch (_: Exception) {}
                }
                Log.d(TAG, "✅ Đã recycle tất cả root node cũ (lần cuối)")
            } catch (e: Exception) {
                Log.w(TAG, "Lỗi khi recycle root nodes", e)
            }
            
            // Lấy đúng root của ứng dụng đang hiển thị (tránh lấy nhầm overlay của chính app)
            val rootNode = getActiveAppRoot(service)
            if (rootNode == null) {
                Log.e(TAG, "❌ Không thể lấy root node MỚI sau khi clear cache")
                return
            }
            
            Log.d(TAG, "🔄 ĐÃ LẤY ĐƯỢC ROOT NODE MỚI, đang tải dữ liệu UI MỚI NHẤT...")
            
            // Lấy interactive elements trực tiếp từ root node
            interactiveElements = getInteractiveElementsFromRoot(rootNode)
            
            Log.d(TAG, "✅ Đã tải ${interactiveElements.size} element có thể tương tác mới nhất")
            
            // Log thông tin chi tiết về elements
            interactiveElements.forEachIndexed { index, element ->
                val name = XPathUtils.getElementName(element)
                val bounds = element.boundsInScreen
                val className = element.className?.substringAfterLast('.') ?: "Unknown"
                Log.d(TAG, "Element[$index]: $name ($className) at [${bounds.left},${bounds.top}][${bounds.right},${bounds.bottom}]")
            }
            
            // Xây dựng parent map để tạo XPath
            buildParentMap()

            // Thăng cấp node không-clickable lên ancestor clickable gần nhất (nếu có)
            promoteElementsToClickableAncestors()
            
            // Log thông tin element theo thứ tự
            logElementsInOrder()
            
            // Kiểm tra và lọc element có vị trí hợp lệ
            filterValidElements()
            
            // Tinh chỉnh danh sách elements với heuristic nâng cao
            refineElements()
            
            // Recycle root node
            try {
            rootNode.recycle()
            } catch (e: Exception) {
                Log.w(TAG, "Lỗi khi recycle root node", e)
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi tải interactive elements", e)
            interactiveElements = emptyList()
            allNodes = emptyList()
        }
    }

    /**
     * Chọn window ứng dụng đang hoạt động để lấy đúng cây UI mới nhất, tránh overlay của chính ứng dụng.
     */
    private fun getActiveAppRoot(service: AccessibilityService): AccessibilityNodeInfo? {
        return try {
            val selfPackage = context.packageName
            val windows = service.windows ?: emptyList()
            var chosen: AccessibilityNodeInfo? = null
            var chosenPkg: String? = null
            var chosenLayer = Int.MIN_VALUE
            
            Log.d(TAG, "🔍 Tìm root node mới nhất từ ${windows.size} windows")
            
            for (w in windows) {
                val r = w.root ?: continue
                val pkg = r.packageName?.toString() ?: ""
                val layer = try { w.layer } catch (_: Exception) { 0 }
                
                Log.d(TAG, "Window: pkg='$pkg' layer=$layer")
                
                // Bỏ qua cửa sổ thuộc app của mình và các gói SystemUI, Settings overlay
                val isSelf = pkg == selfPackage
                val isSystem = pkg.contains("systemui", true) || pkg.contains("android", true)
                
                if (!isSelf && !isSystem) {
                    if (layer >= chosenLayer) {
                        // Thu nhận cửa sổ lớp cao nhất
                        chosen?.let { try { it.recycle() } catch (_: Exception) {} }
                        chosen = AccessibilityNodeInfo.obtain(r)
                        chosenPkg = pkg
                        chosenLayer = layer
                        Log.d(TAG, "✅ Chọn window mới: pkg='$pkg' layer=$layer")
                    } else {
                        try { r.recycle() } catch (_: Exception) {}
                    }
                } else {
                    Log.d(TAG, "⏭️ Bỏ qua window: pkg='$pkg' (self=$isSelf, system=$isSystem)")
                    try { r.recycle() } catch (_: Exception) {}
                }
            }
            
            Log.d(TAG, "🎯 Kết quả chọn root: pkg='$chosenPkg' layer=$chosenLayer (self=$selfPackage)")
            
            // Fallback: nếu không có, dùng rootInActiveWindow
            val result = chosen ?: service.rootInActiveWindow
            if (result != null) {
                Log.d(TAG, "✅ Đã lấy root node mới nhất thành công")
            } else {
                Log.w(TAG, "⚠️ Không thể lấy root node")
            }
            result
        } catch (e: Exception) {
            Log.e(TAG, "❌ getActiveAppRoot lỗi: ${e.message}", e)
            service.rootInActiveWindow
        }
    }

    /**
     * ===== FIX TRIỆT ĐỂ - DIRECT COLLECTION =====
     * Lấy interactive elements TRỰC TIẾP từ allNodes, KHÔNG dùng collectActionableLeaves nữa
     */
    private fun getInteractiveElementsFromRoot(rootNode: AccessibilityNodeInfo): List<CachedNode> {
        // Xây dựng cây CachedNode với hierarchy đúng
        val rootCachedNode = buildCachedTreeWithHierarchy(rootNode)
        
        // Thu thập tất cả nodes từ cây hierarchy
        val allNodesCollected = mutableListOf<CachedNode>()
        collectAllNodesFromHierarchy(rootCachedNode, allNodesCollected)
        allNodes = allNodesCollected
        
        Log.d(TAG, "📊 Đã thu thập ${allNodes.size} nodes từ UI tree")
        
        // ===== BỎ collectActionableLeaves - LẤY TRỰC TIẾP TỪ allNodes =====
        // Filter trực tiếp từ allNodes với isActionableNode
        var baseList = allNodes.filter { node ->
            isActionableNode(node) && isActuallyVisible(node)
        }
        
        Log.d(TAG, "📊 Sau filter isActionableNode + visible: ${baseList.size} elements")

        // ===== FALLBACK 1: Bỏ qua isActionableNode, CHỈ LẤY có nội dung + visible =====
        if (baseList.isEmpty()) {
            Log.w(TAG, "⚠️ FALLBACK 1: Bỏ isActionableNode, lấy mọi node có nội dung")
            baseList = allNodes.filter { node ->
                val hasContent = !node.text.isNullOrBlank() || 
                               !node.contentDescription.isNullOrBlank() || 
                               !node.viewIdResourceName.isNullOrBlank()
                val sizeOk = node.boundsInScreen.width() >= 12 && node.boundsInScreen.height() >= 12
                val classSimple = node.className?.substringAfterLast('.') ?: ""
                val classOk = isInteractiveClass(classSimple)
                val hasFlag = node.isClickable || node.isLongClickable || node.isCheckable || node.isEditable
                
                (hasContent || classOk || hasFlag) && sizeOk && isActuallyVisible(node)
            }
            Log.d(TAG, "📊 FALLBACK 1: Tìm được ${baseList.size} elements")
        }
        
        // ===== FALLBACK 2: Bỏ isActuallyVisible, CHỈ CHECK isVisibleToUser =====
        if (baseList.isEmpty()) {
            Log.w(TAG, "⚠️⚠️ FALLBACK 2: Bỏ isActuallyVisible, chỉ check isVisibleToUser")
            baseList = allNodes.filter { node ->
                val hasFlag = node.isClickable || node.isLongClickable || node.isCheckable || 
                            node.isEditable || node.isFocusable
                val hasContent = !node.text.isNullOrBlank() || 
                               !node.contentDescription.isNullOrBlank()
                val sizeOk = node.boundsInScreen.width() >= 12 && node.boundsInScreen.height() >= 12
                
                (hasFlag || hasContent) && sizeOk && node.isVisibleToUser
            }
            Log.d(TAG, "📊 FALLBACK 2: Tìm được ${baseList.size} elements")
        }
        
        // ===== FALLBACK 3: NUCLEAR - LẤY MỌI NODE >= 12px =====
        if (baseList.isEmpty()) {
            Log.w(TAG, "⚠️⚠️⚠️ FALLBACK 3 (NUCLEAR): Lấy MỌI node >= 12px")
            baseList = allNodes.filter { node ->
                val hasSize = node.boundsInScreen.width() >= 12 && node.boundsInScreen.height() >= 12
                hasSize && node.isVisibleToUser
            }
            Log.d(TAG, "📊 FALLBACK 3 (NUCLEAR): Tìm được ${baseList.size} elements")
        }
        
        Log.d(TAG, "📊 Base list CUỐI CÙNG: ${baseList.size} elements")

        // Bubble up nếu tap target quá nhỏ
        val normalized = baseList.map { bubbleUpToMinTapTarget(it) }

        // Sắp xếp theo toạ độ
        val sorted = normalized.sortedWith(
            compareBy<CachedNode> { it.boundsInScreen.top }
                .thenBy { it.boundsInScreen.left }
        )
        
        Log.d(TAG, "📊 Trả về ${sorted.size} elements cuối cùng")
        
        return sorted
    }

    /**
     * ===== FIX TRIỆT ĐỂ - CHECK BOUNDS ĐỘNG =====
     * Android không tự động set isVisibleToUser cho custom view
     * => Check bounds có hợp lệ thay vì flag
     */
    /**
     * 🔥 100% MODE: CHẤP NHẬN TẤT CẢ - chỉ check cơ bản
     */
    private fun isActuallyVisible(node: CachedNode): Boolean {
        val bounds = node.boundsInScreen
        
        // CHỈ loại bỏ nodes 0x0
        if (bounds.width() <= 0 || bounds.height() <= 0) return false
        
        // CHỈ loại bỏ system bars
        val id = node.viewIdResourceName ?: ""
        if (id == "android:id/navigationBarBackground") return false
        if (id == "android:id/statusBarBackground") return false
        
        // CHẤP NHẬN TẤT CẢ còn lại - không check màn hình, không check position
        return true
    }

    // Nếu node quá nhỏ, trả về ancestor gần nhất có tap target >= ngưỡng
    private fun bubbleUpToMinTapTarget(node: CachedNode): CachedNode {
        val b = node.boundsInScreen
        if (b.width() >= MIN_TAP_WIDTH && b.height() >= MIN_TAP_HEIGHT) return node
        var cur: CachedNode? = parentMap[node]
        var best: CachedNode = node
        var hops = 0
        while (cur != null && hops < 6) {
            val bb = cur.boundsInScreen
            if (bb.width() >= MIN_TAP_WIDTH && bb.height() >= MIN_TAP_HEIGHT) {
                best = cur
                break
            }
            cur = parentMap[cur]
            hops++
        }
        return best
    }

    /**
     * 🔥 ABSOLUTE 100% MODE - LẤY TẤT CẢ ELEMENTS TỪ ACCESSIBILITY
     * CHỈ loại bỏ: system bars và nodes vô hình (0x0)
     * MỤC TIÊU: Không giới hạn, lấy 100% rồi mới xác định
     */
    private fun isActionableNode(node: CachedNode): Boolean {
        val bounds = node.boundsInScreen
        val classSimple = node.className?.substringAfterLast('.') ?: ""
        val id = node.viewIdResourceName ?: ""
        
        // ===== CHỈ LOẠI BỎ: System bars =====
        if (id == "android:id/navigationBarBackground" || 
            id == "android:id/statusBarBackground") {
            return false
        }
        
        // ===== CHỈ LOẠI BỎ: Nodes vô hình hoàn toàn (0x0) =====
        if (bounds.width() <= 0 || bounds.height() <= 0) {
            return false
        }
        
        // ===== CHẤP NHẬN: TẤT CẢ CÒN LẠI - 100% =====
        return true
    }

    // ===== ĐÃ XÓA: collectActionableLeaves() - Không dùng nữa =====
    // Giờ filter trực tiếp từ allNodes trong getInteractiveElementsFromRoot()
    
    /**
     * Xây dựng cây CachedNode với hierarchy đúng (giống ViewTreeCache.kt) - tối ưu để tránh ANR
     */
    private fun buildCachedTreeWithHierarchy(node: AccessibilityNodeInfo): CachedNode {
        val cachedNode = CachedNode(
            className = node.className?.toString(),
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            viewIdResourceName = node.viewIdResourceName,
            boundsInScreen = Rect().apply { node.getBoundsInScreen(this) },
            isClickable = node.isClickable,
            isEnabled = node.isEnabled,
            isFocusable = node.isFocusable,
            isScrollable = node.isScrollable,
            isCheckable = node.isCheckable,
            isChecked = node.isChecked,
            isEditable = node.isEditable,
            isLongClickable = node.isLongClickable,
            isVisibleToUser = node.isVisibleToUser
        )
        
        // TĂNG giới hạn để KHÔNG BỎ SÓT element quan trọng
        // TikTok có cây UI rất phức tạp, cần traverse toàn bộ
        val maxChildren = 200 // Tăng từ 50 -> 200
        val childCount = minOf(node.childCount, maxChildren)
        
        for (i in 0 until childCount) {
            val child = node.getChild(i)
            if (child != null) {
                cachedNode.children.add(buildCachedTreeWithHierarchy(child))
                child.recycle()
            }
        }
        
        return cachedNode
    }
    
    /**
     * Thu thập tất cả nodes từ cây hierarchy - KHÔNG giới hạn để lấy HẾT
     */
    private fun collectAllNodesFromHierarchy(node: CachedNode, list: MutableList<CachedNode>) {
        // TĂNG giới hạn lên rất cao để KHÔNG BỎ SÓT
        // Modern phones có thể xử lý 5000+ nodes không vấn đề
        if (list.size >= 5000) {
            Log.w(TAG, "⚠️ Đã đạt giới hạn 5000 nodes, có thể bỏ sót element")
            return
        }
        
        list.add(node)
        node.children.forEach { child ->
            collectAllNodesFromHierarchy(child, list)
        }
    }
    
    /**
     * Kiểm tra node có thể tương tác không - ưu tiên element con có nội dung phong phú hơn node cha
     */
    private fun isInteractiveNode(node: CachedNode): Boolean {
        val hasInteractionFlags = node.isClickable || 
                                 node.isLongClickable || 
                                 node.isScrollable || 
                                 node.isEditable || 
                                 node.isFocusable ||
                                 node.isCheckable
        
        val hasReasonableSize = node.boundsInScreen.width() > 20 && node.boundsInScreen.height() > 15
        
        val className = node.className?.substringAfterLast('.') ?: ""
        
        val interactiveClasses = listOf(
            "Button", "ImageButton", "CheckBox", "RadioButton", "Switch", "ToggleButton",
            "EditText", "AutoCompleteTextView", "MultiAutoCompleteTextView",
            "ListView", "RecyclerView", "ScrollView", "NestedScrollView", "ViewPager",
            "SeekBar", "ProgressBar", "RatingBar", "Spinner", "DatePicker", "TimePicker",
            "WebView", "VideoView", "SurfaceView", "TextureView",
            "CardView", "MaterialButton", "FloatingActionButton", "Chip", "ChipGroup",
            "TabLayout", "BottomNavigationView", "NavigationView", "DrawerLayout",
            "CoordinatorLayout", "AppBarLayout", "CollapsingToolbarLayout",
            "CompoundButton", "AppCompatCheckBox", "AppCompatRadioButton", "MaterialCheckBox", "MaterialRadioButton"
        )
        
        val hasInteractiveClass = interactiveClasses.any { className.contains(it) }
        
        // Đặc biệt xử lý CheckBox và RadioButton - luôn coi là interactive
        val isCheckboxOrRadio = className.contains("CheckBox") || className.contains("RadioButton") || 
                               className.contains("CompoundButton") || node.isCheckable
        
        // Logic TextView - ưu tiên có nội dung nhưng vẫn chấp nhận element có thể tương tác
        val isClickableTextView = className.contains("TextView") && 
                                 ((node.isClickable || node.isLongClickable) || 
                                  (!node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()))
        
        val hasContent = !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()
        
        // Logic container - chấp nhận container nếu có con hoặc có thể tương tác
        val isNotEmptyContainer = !(className.contains("LinearLayout") || 
                                   className.contains("RelativeLayout") || 
                                   className.contains("FrameLayout")) ||
                                 node.children.isNotEmpty() ||
                                 hasInteractionFlags
        
        // Kiểm tra nếu có node con có nội dung phong phú hơn
        val hasBetterChild = hasBetterChildWithContent(node)
        
        // Ưu tiên element có đầy đủ thông tin
        val hasRichContent = !node.text.isNullOrBlank() && !node.contentDescription.isNullOrBlank()
        val hasResourceId = !node.viewIdResourceName.isNullOrBlank()
        
        val isInteractive = hasInteractionFlags || hasInteractiveClass || isClickableTextView || isCheckboxOrRadio
        val isValidSize = hasReasonableSize
        
        // Đặc biệt cho CheckBox/RadioButton: chấp nhận ngay cả khi không có nội dung
        val hasValidContent = hasContent || isInteractive || hasInteractiveClass || isCheckboxOrRadio
        val isValidContainer = isNotEmptyContainer
        
        // Nếu node cha có thể click nhưng có con tốt hơn, ưu tiên con (trừ CheckBox/RadioButton)
        val shouldPreferChild = hasBetterChild && isInteractive && !isCheckboxOrRadio
        
        val result = isInteractive && isValidSize && hasValidContent && isValidContainer && !shouldPreferChild
        
        if (result) {
            val infoLevel = when {
                hasRichContent && hasResourceId -> "RICH"
                hasRichContent || hasResourceId -> "GOOD" 
                hasContent -> "BASIC"
                else -> "MINIMAL"
            }
            val childNote = if (hasBetterChild) " (có con tốt hơn)" else ""
            val checkboxNote = if (isCheckboxOrRadio) " [CHECKBOX/RADIO]" else ""
            Log.d(TAG, "Interactive element found: ${className} - Clickable:${node.isClickable} Checkable:${node.isCheckable} Size:${node.boundsInScreen.width()}x${node.boundsInScreen.height()} Text:'${node.text}' InfoLevel:$infoLevel$childNote$checkboxNote")
        }
        
        return result
    }
    
    /**
     * Kiểm tra xem node có con nào có nội dung phong phú hơn không
     */
    private fun hasBetterChildWithContent(node: CachedNode): Boolean {
        if (node.children.isEmpty()) return false
        
        val nodeContentScore = getContentScore(node)
        
        return node.children.any { child ->
            val childContentScore = getContentScore(child)
            val childIsClickable = child.isClickable || child.isLongClickable
            val childHasReasonableSize = child.boundsInScreen.width() > 20 && child.boundsInScreen.height() > 15
            val childHasInteractiveClass = isInteractiveClass(child.className?.substringAfterLast('.') ?: "")
            
            // Con tốt hơn nếu: có điểm nội dung cao hơn VÀ (có thể click HOẶC có kích thước hợp lý HOẶC có class tương tác)
            childContentScore > nodeContentScore && (childIsClickable || childHasReasonableSize || childHasInteractiveClass)
        }
    }
    
    /**
     * Kiểm tra class có phải interactive class không - MỞ RỘNG TOÀN DIỆN
     * Bao gồm tất cả các loại button, navigation, và custom views
     */
    private fun isInteractiveClass(className: String): Boolean {
        val interactiveClasses = listOf(
            // === BUTTONS - Tất cả loại button ===
            "Button", "ImageButton", "FloatingActionButton", "MaterialButton", 
            "AppCompatButton", "AppCompatImageButton",
            "CheckBox", "RadioButton", "Switch", "ToggleButton",
            "CompoundButton", "AppCompatCheckBox", "AppCompatRadioButton",
            "MaterialCheckBox", "MaterialRadioButton",
            
            // === INPUT FIELDS ===
            "EditText", "AutoCompleteTextView", "MultiAutoCompleteTextView",
            "TextInputLayout", "TextInputEditText", "AppCompatEditText",
            
            // === NAVIGATION & TABS - QUAN TRỌNG cho Home/Profile/Search ===
            "TabLayout", "TabItem", "TabView",
            "BottomNavigationView", "BottomNavigationItemView", "BottomNavigationMenuView",
            "NavigationView", "NavigationMenuView", "NavigationMenuItemView",
            "NavigationBarItemView", "NavigationBarMenuView",
            "ActionMenuView", "ActionMenuItemView",
            "Toolbar", "ActionBar", "AppBarLayout",
            "NavigationRailView", "NavigationRail",
            
            // === ICONS & IMAGES - Navigation buttons thường dùng ImageView ===
            "ImageView", "AppCompatImageView", "ImageButton", "AppCompatImageButton",
            "IconView", "IconButton",
            
            // === LISTS & SCROLLERS ===
            "ListView", "RecyclerView", "GridView",
            "ScrollView", "NestedScrollView", "HorizontalScrollView",
            "ViewPager", "ViewPager2",
            
            // === PROGRESS & SEEKERS ===
            "SeekBar", "ProgressBar", "RatingBar", "Spinner", 
            "DatePicker", "TimePicker", "NumberPicker",
            
            // === WEB & MEDIA ===
            "WebView", "VideoView", "SurfaceView", "TextureView",
            
            // === MATERIAL COMPONENTS ===
            "CardView", "MaterialCardView",
            "Chip", "ChipGroup",
            "CollapsingToolbarLayout", "CoordinatorLayout",
            "BottomSheet", "BottomSheetBehavior",
            "FloatingActionButton", "ExtendedFloatingActionButton",
            
            // === DRAWERS ===
            "DrawerLayout", "NavigationDrawer",
            
            // === TEXT VIEWS - Nhiều app dùng TextView làm button custom ===
            "TextView", "AppCompatTextView",
            
            // === CUSTOM VIEWS - Pattern matching cho custom widgets ===
            "ItemView", "CellView", "TileView",
            "MenuItemView", "OptionView"
        )
        
        // Kiểm tra exact match hoặc contains
        return interactiveClasses.any { className.contains(it, ignoreCase = false) }
    }
    
    /**
     * Tính điểm nội dung của node (text + description + resource ID)
     */
    private fun getContentScore(node: CachedNode): Int {
        var score = 0
        if (!node.text.isNullOrBlank()) score += 2
        if (!node.contentDescription.isNullOrBlank()) score += 2
        if (!node.viewIdResourceName.isNullOrBlank()) score += 1
        return score
    }
    
    /**
     * Xây dựng parent map để tra cứu node cha (sử dụng logic giống ViewTreeCache.kt)
     */
    private fun buildParentMap() {
        // Sử dụng cây hierarchy từ root để xây dựng parent map chính xác
        parentMap = buildParentMapFromHierarchy()
    }
    
    /**
     * Xây dựng parent map từ cây hierarchy (giống ViewTreeCache.kt)
     */
    private fun buildParentMapFromHierarchy(): Map<CachedNode, CachedNode> {
        val parentMap = mutableMapOf<CachedNode, CachedNode>()
        
        // Tìm root node (node không có parent trong allNodes)
        val rootNodes = allNodes.filter { node ->
            !allNodes.any { other -> 
                other.children.contains(node)
            }
        }
        
        // Xây dựng parent map từ root nodes
        rootNodes.forEach { root ->
            buildParentMapRecursive(root, parentMap)
        }
        
        Log.d(TAG, "Đã xây dựng parent map với ${parentMap.size} mối quan hệ parent-child")
        
        return parentMap
    }
    
    /**
     * Xây dựng parent map một cách đệ quy (giống ViewTreeCache.kt)
     */
    private fun buildParentMapRecursive(node: CachedNode, map: MutableMap<CachedNode, CachedNode>) {
        node.children.forEach { child ->
            map[child] = node
            buildParentMapRecursive(child, map)
        }
    }

    /**
     * Thăng cấp các phần tử - CẢI TIẾN: CHỈ thăng cấp khi THỰC SỰ cần thiết
     * Nguyên tắc: KHÔNG thăng cấp nếu element đã có đủ thông tin để tương tác
     */
    private fun promoteElementsToClickableAncestors() {
        if (interactiveElements.isEmpty() || parentMap.isEmpty()) return

        fun hasInteractionFlagsOrClass(node: CachedNode): Boolean {
            val hasFlags = node.isClickable || node.isLongClickable || node.isEditable || 
                          node.isScrollable || node.isCheckable || node.isFocusable
            if (hasFlags) return true
            val classSimple = node.className?.substringAfterLast('.') ?: ""
            return isInteractiveClass(classSimple)
        }
        
        fun shouldPromote(node: CachedNode): Boolean {
            val className = node.className?.substringAfterLast('.') ?: ""
            
            // 1. CÁC ELEMENT TUYỆT ĐỐI KHÔNG THĂNG CẤP
            val neverPromoteClasses = listOf(
                "Button", "ImageButton", "EditText", "CheckBox", "RadioButton", "Switch",
                "ImageView", "AppCompatImageView", "AppCompatImageButton",
                "TextView" // TextView có contentDescription/resourceId thường là button
            )
            
            if (neverPromoteClasses.any { className.contains(it) }) {
                // Nếu có nội dung hoặc cờ tương tác => KHÔNG thăng cấp
                val hasContent = !node.text.isNullOrBlank() || 
                               !node.contentDescription.isNullOrBlank() ||
                               !node.viewIdResourceName.isNullOrBlank()
                val hasFlag = node.isClickable || node.isEditable || node.isCheckable
                
                if (hasContent || hasFlag) {
                    Log.d(TAG, "🚫 KHÔNG thăng cấp: ${className} (class quan trọng + có nội dung/cờ)")
                    return false
                }
            }
            
            // 2. Element có CỜ tương tác thực sự => KHÔNG thăng cấp
            if (node.isEditable || node.isClickable || node.isCheckable) {
                Log.d(TAG, "🚫 KHÔNG thăng cấp: ${className} (có cờ tương tác thực)")
                return false
            }
            
            // 3. Element có ĐẦY ĐỦ thông tin => KHÔNG thăng cấp
            val hasRichContent = !node.text.isNullOrBlank() && 
                               !node.contentDescription.isNullOrBlank() &&
                               !node.viewIdResourceName.isNullOrBlank()
            if (hasRichContent) {
                Log.d(TAG, "🚫 KHÔNG thăng cấp: ${className} (có đầy đủ thông tin)")
                return false
            }
            
            // 4. Element là container đơn thuần KHÔNG có nội dung => CÓ THỂ thăng cấp
            val isContainer = className.contains("Layout") || 
                            className.contains("Group") ||
                            className.contains("Container")
            val hasNoContent = node.text.isNullOrBlank() && 
                             node.contentDescription.isNullOrBlank() &&
                             node.viewIdResourceName.isNullOrBlank()
            
            if (isContainer && hasNoContent) {
                Log.d(TAG, "✅ CÓ THỂ thăng cấp: ${className} (container trống)")
                return true
            }
            
            // 5. Mặc định: KHÔNG thăng cấp nếu không rõ ràng
            return false
        }

        val promoted = mutableListOf<CachedNode>()
        for (node in interactiveElements) {
            if (!shouldPromote(node)) {
                // Giữ nguyên
                promoted.add(node)
                continue
            }
            
            // Thăng cấp: tìm ancestor clickable GẦN NHẤT
            var current: CachedNode? = parentMap[node]
            var best: CachedNode = node
            var steps = 0
            
            while (current != null && steps < 2) { // CHỈ 2 tầng để tránh thăng quá xa
                if (hasInteractionFlagsOrClass(current)) {
                    best = current
                    Log.d(TAG, "📈 Tìm thấy ancestor: ${current.className?.substringAfterLast('.')}")
                    break // Dừng ngay tại ancestor GẦN NHẤT
                }
                current = parentMap[current]
                steps++
            }
            
            promoted.add(best)
            if (best != node) {
                val className = node.className?.substringAfterLast('.') ?: ""
                Log.d(TAG, "📈 Đã thăng cấp: ${className} -> ${best.className?.substringAfterLast('.')}")
            }
        }

        // Loại trùng theo bounds
        val before = interactiveElements.size
        interactiveElements = promoted.distinctBy { it.boundsInScreen.toShortString() }
        
        Log.d(TAG, "📊 Promote summary: trước=$before, sau=${interactiveElements.size}, giảm ${before - interactiveElements.size}")
    }
    
    /**
     * Log elements theo thứ tự
     */
    private fun logElementsInOrder() {
        Log.d(TAG, "======== DANH SÁCH ELEMENTS THEO THỨ TỰ ========")
        interactiveElements.forEachIndexed { index, element ->
            val name = XPathUtils.getElementName(element)
            val bounds = element.boundsInScreen
            val className = element.className?.substringAfterLast('.') ?: "Unknown"
            Log.d(TAG, "Element[${index + 1}]: $name ($className) at [${bounds.left},${bounds.top}][${bounds.right},${bounds.bottom}]")
        }
        Log.d(TAG, "================================================")
    }
    
    /**
     * Lọc element có vị trí hợp lệ
     */
    private fun filterValidElements() {
        val validElements = interactiveElements.filter { element ->
            val bounds = element.boundsInScreen
            val isValid = bounds.width() > 0 && bounds.height() > 0 && 
                         bounds.left >= 0 && bounds.top >= 0 &&
                         bounds.right > bounds.left && bounds.bottom > bounds.top
            
            if (!isValid) {
                Log.w(TAG, "Element bị loại bỏ do bounds không hợp lệ: ${element.boundsInScreen}")
            }
            
            isValid
        }
        
            interactiveElements = validElements
        Log.d(TAG, "Đã lọc từ ${interactiveElements.size} xuống ${validElements.size} elements hợp lệ")
    }

    /**
     * Refine elements - CẢI TIẾN: Lọc cẩn thận hơn, sắp xếp thông minh hơn
     */
    /**
     * ✨ SMART MODE: Prune duplicates, filter overlaps, keep best elements
     */
    private fun refineElements() {
        if (interactiveElements.isEmpty()) return
        
        Log.d(TAG, "📊 ✨ SMART MODE: Bắt đầu với ${interactiveElements.size} elements - SẼ PRUNE OVERLAPS")
        
        // ===== PHASE 1: PRUNE PARENT-CHILD VÀ NEAR DUPLICATES =====
        val beforePrune = interactiveElements.size
        interactiveElements = pruneParentsAndNearDuplicates(interactiveElements)
        Log.d(TAG, "📊 Sau prune parent-child: ${beforePrune} -> ${interactiveElements.size} (loại ${beforePrune - interactiveElements.size})")
        
        // ===== PHASE 2: PRUNE SIBLINGS OVERLAP =====
        val beforeSiblings = interactiveElements.size
        interactiveElements = pruneSiblingsOverlap(interactiveElements)
        Log.d(TAG, "📊 Sau prune siblings: ${beforeSiblings} -> ${interactiveElements.size} (loại ${beforeSiblings - interactiveElements.size})")
        
        // ===== PHASE 3: SCORING VÀ SORTING =====
        
        // Tính điểm với trọng số ưu tiên navigation/button
        val scored = interactiveElements.map { element ->
            val validation = validateElement(element)
            val baseScore = computeInteractionScore(element)
            val typeBonus = getElementTypeBonus(validation.elementType)
            val confidenceMultiplier = validation.confidence.coerceAtLeast(0.5f)
            
            // BONUS đặc biệt cho navigation elements
            val className = element.className?.substringAfterLast('.') ?: ""
            val isNavigationElement = className.contains("ImageView") && 
                                     (!element.viewIdResourceName.isNullOrBlank() || 
                                      !element.contentDescription.isNullOrBlank())
            val navigationBonus = if (isNavigationElement) 2.0f else 0f
            
            val finalScore = (baseScore + typeBonus + navigationBonus) * confidenceMultiplier
            element to finalScore
        }
        
        Log.d(TAG, "📊 Sau scoring: ${scored.size} elements")

        // Sắp xếp THÔNG MINH: Navigation trước, sau đó button, input...
        val sorted = scored.sortedWith(
            compareBy<Pair<CachedNode, Float>> { 
                // Ưu tiên 1: Element type priority (số càng nhỏ càng ưu tiên)
                getElementTypePriority(validateElement(it.first).elementType)
            }
            .thenByDescending { 
                // Ưu tiên 2: Score cao hơn
                it.second 
            }
            .thenBy { 
                // Ưu tiên 3: Vị trí từ trên xuống dưới
                it.first.boundsInScreen.top 
            }
            .thenBy { 
                // Ưu tiên 4: Vị trí từ trái sang phải
                it.first.boundsInScreen.left 
            }
        )

        val before = beforePrune
        interactiveElements = sorted.map { it.first }
        
        Log.d(TAG, "📊 Refine summary: trước=$before, sau=${interactiveElements.size}, loại=${before - interactiveElements.size}")
        logElementTypes()
    }
    
    /**
     * Lấy bonus điểm cho element type
     */
    private fun getElementTypeBonus(elementType: ElementType): Float {
        return when (elementType) {
            ElementType.BUTTON -> 0.3f
            ElementType.INPUT_FIELD -> 0.4f
            ElementType.CHECKBOX -> 0.35f
            ElementType.RADIO_BUTTON -> 0.35f
            ElementType.SWITCH -> 0.3f
            ElementType.TEXT_VIEW -> 0.1f
            ElementType.IMAGE_VIEW -> 0.2f
            ElementType.CONTAINER -> 0.05f
            ElementType.LIST_ITEM -> 0.25f
            ElementType.NAVIGATION -> 0.2f
            ElementType.UNKNOWN -> 0.0f
        }
    }
    
    /**
     * Lấy priority cho element type - CẢI TIẾN: NAVIGATION ưu tiên cao nhất
     * Số càng nhỏ = ưu tiên càng cao
     */
    private fun getElementTypePriority(elementType: ElementType): Int {
        return when (elementType) {
            ElementType.NAVIGATION -> 1        // Home/Profile/Search buttons - ƯU TIÊN CAO NHẤT
            ElementType.BUTTON -> 2            // Button thông thường
            ElementType.INPUT_FIELD -> 3       // Input field
            ElementType.CHECKBOX -> 4          // Checkbox
            ElementType.RADIO_BUTTON -> 4      // Radio button
            ElementType.SWITCH -> 5            // Switch
            ElementType.IMAGE_VIEW -> 6        // ImageView (có thể là icon button)
            ElementType.TEXT_VIEW -> 7         // TextView
            ElementType.LIST_ITEM -> 8         // List item
            ElementType.CONTAINER -> 9         // Container
            ElementType.UNKNOWN -> 10          // Unknown - ưu tiên thấp nhất
        }
    }
    
    /**
     * Smart deduplication với element type awareness - GIẢM độ aggressive
     */
    /**
     * ===== MINIMAL DEDUPLICATION - CHỈ loại HOÀN TOÀN trùng =====
     */
    private fun smartDedupeOverlapping(scored: List<Pair<CachedNode, Float>>): List<Pair<CachedNode, Float>> {
        if (scored.isEmpty()) return scored
        val kept = mutableListOf<Pair<CachedNode, Float>>()
        val thresholdIou = 0.99f // TĂNG từ 0.95f -> 0.99f - CHỈ loại những element HOÀN TOÀN trùng (99%)

        fun iou(a: Rect, b: Rect): Float {
        val left = max(a.left, b.left)
        val top = max(a.top, b.top)
        val right = min(a.right, b.right)
        val bottom = min(a.bottom, b.bottom)
            val interW = (right - left).coerceAtLeast(0)
            val interH = (bottom - top).coerceAtLeast(0)
            val inter = interW * interH
            if (inter == 0) return 0f
            val union = a.width() * a.height() + b.width() * b.height() - inter
            return inter.toFloat() / union.toFloat()
        }

        fun smartPriority(pair: Pair<CachedNode, Float>): List<Comparable<*>> {
            val n = pair.first
            val validation = validateElement(n)
            val rect = n.boundsInScreen
            val area = rect.width() * rect.height()
            val infoCount = listOf(!n.text.isNullOrBlank(), !n.contentDescription.isNullOrBlank(), !n.viewIdResourceName.isNullOrBlank()).count { it }
            
            return listOf(
                // 1) Element type priority (số nhỏ hơn = ưu tiên cao hơn)
                getElementTypePriority(validation.elementType),
                // 2) Confidence score (số nhỏ hơn = ưu tiên cao hơn)
                -validation.confidence,
                // 3) Interaction score (số nhỏ hơn = ưu tiên cao hơn)
                -pair.second,
                // 4) Clickable/checkable trước
                !(n.isClickable || n.isCheckable),
                // 5) Diện tích nhỏ hơn trước
                area,
                // 6) Thông tin phong phú hơn
                -infoCount
            )
        }

        fun better(a: Pair<CachedNode, Float>, b: Pair<CachedNode, Float>): Boolean {
            val pa = smartPriority(a)
            val pb = smartPriority(b)
            val n = kotlin.math.min(pa.size, pb.size)
            for (i in 0 until n) {
                val va = pa[i]
                val vb = pb[i]
                @Suppress("UNCHECKED_CAST")
                val cmp = (va as Comparable<Any?>).compareTo(vb)
                if (cmp != 0) return cmp < 0
            }
            return pa.size < pb.size
        }

        for (candidate in scored) {
            var suppressed = false
            val toReplace = mutableListOf<Int>()
            kept.forEachIndexed { index, existing ->
                val r1 = candidate.first.boundsInScreen
                val r2 = existing.first.boundsInScreen
                val overlap = iou(r1, r2) >= thresholdIou
                if (overlap) {
                    if (better(candidate, existing)) {
                        toReplace.add(index)
                    } else {
                        suppressed = true
                    }
                }
            }
            if (!suppressed) {
                if (toReplace.isNotEmpty()) {
                    toReplace.sortedDescending().forEach { kept.removeAt(it) }
                }
                kept.add(candidate)
            }
        }

        return kept
    }
    
    /**
     * Smart enrichment với element type awareness
     */
    private fun smartEnrichElements(): List<CachedNode> {
        val enriched = mutableListOf<CachedNode>()
        
        // Tìm elements có nội dung quan trọng và type hữu ích
        for (node in allNodes) {
            val validation = validateElement(node)
            val hasImportantContent = !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()
            val hasReasonableSize = node.boundsInScreen.width() > 20 && node.boundsInScreen.height() > 15
            val isImportantType = validation.elementType in listOf(
                ElementType.BUTTON, ElementType.INPUT_FIELD, ElementType.CHECKBOX,
                ElementType.RADIO_BUTTON, ElementType.SWITCH, ElementType.LIST_ITEM
            )
            
            if (hasImportantContent && hasReasonableSize && isImportantType) {
                var cur: CachedNode? = node
                var best: CachedNode? = null
                var hop = 0
                while (cur != null && hop < 4) { // Giảm hop để tránh quá xa
                    val curValidation = validateElement(cur)
                    if (cur.isClickable || cur.isCheckable || cur.isScrollable || 
                        curValidation.elementType != ElementType.UNKNOWN) {
                        best = cur
                        break
                    }
                    cur = parentMap[cur]
                    hop++
                }
                if (best != null) enriched.add(best)
            }
        }
        
        return enriched.distinctBy { it.boundsInScreen.toShortString() }
    }
    
    /**
     * Log element types để debug
     */
    private fun logElementTypes() {
        val typeCounts = interactiveElements.map { validateElement(it).elementType }
            .groupingBy { it }.eachCount()
        
        Log.d(TAG, "📊 Element types distribution:")
        typeCounts.forEach { (type, count) ->
            Log.d(TAG, "  $type: $count")
        }
    }


    /**
     * Tính điểm tương tác cho một element theo nhiều tín hiệu - ưu tiên element con có nội dung phong phú
     */
    private fun computeInteractionScore(node: CachedNode): Float {
        var score = 0.0f

        // Khả năng tương tác trực tiếp
        if (node.isClickable) score += 2.0f
        if (node.isLongClickable) score += 0.6f
        if (node.isEditable) score += 1.2f
        if (node.isCheckable) score += 1.5f  // Tăng điểm cho checkable
        if (node.isFocusable) score += 0.5f
        if (node.isScrollable) score += 0.4f

        // Lớp UI thường tương tác được
        val className = node.className?.substringAfterLast('.') ?: ""
        val interactiveClassBoost = when {
            className.contains("CheckBox") || className.contains("RadioButton") -> 2.0f  // Ưu tiên cao nhất
            className.contains("CompoundButton") -> 1.8f
            className.contains("AppCompatCheckBox") || className.contains("AppCompatRadioButton") -> 1.9f
            className.contains("MaterialCheckBox") || className.contains("MaterialRadioButton") -> 1.9f
            className.contains("Button") -> 1.6f
            className.contains("ImageButton") -> 1.2f
            className.contains("EditText") -> 1.4f
            className.contains("TextView") -> if (node.isClickable) 0.7f else 0.2f
            className.contains("RecyclerView") || className.contains("ListView") -> 0.5f
            className.contains("WebView") -> 0.6f
            else -> 0.0f
        }
        score += interactiveClassBoost

        // Nội dung hiển thị - ưu tiên element có đầy đủ thông tin
        val hasText = !node.text.isNullOrBlank()
        val hasDesc = !node.contentDescription.isNullOrBlank()
        val hasId = !node.viewIdResourceName.isNullOrBlank()
        
        if (hasText) score += 0.8f  // Tăng điểm cho text
        if (hasDesc) score += 0.7f  // Tăng điểm cho description
        if (hasId) score += 0.4f    // Tăng điểm cho ID
        
        // Bonus cho element có nhiều thông tin
        val infoCount = listOf(hasText, hasDesc, hasId).count { it }
        when (infoCount) {
            3 -> score += 1.5f  // Có cả text, desc, và id - tăng bonus
            2 -> score += 0.8f  // Có 2 trong 3 - tăng bonus
            1 -> score += 0.2f  // Chỉ có 1
        }
        
        // Bonus đặc biệt cho element có text và desc (thông tin phong phú)
        if (hasText && hasDesc) score += 1.0f
        
        // Bonus cho element có nội dung quan trọng (text dài, có ý nghĩa)
        if (hasText) {
            val textLength = node.text?.length ?: 0
            if (textLength > 10) score += 0.5f  // Text dài có ý nghĩa
            if (textLength > 20) score += 0.3f  // Text rất dài
        }

        // Đặc biệt cho CheckBox/RadioButton: không penalty nếu có con tốt hơn
        val isCheckboxOrRadio = className.contains("CheckBox") || className.contains("RadioButton") || 
                               className.contains("CompoundButton") || node.isCheckable
        
        // Penalty nếu có con tốt hơn (ưu tiên con thay vì cha) - trừ CheckBox/RadioButton
        val hasBetterChild = hasBetterChildWithContent(node)
        if (hasBetterChild && !isCheckboxOrRadio) {
            score -= 2.0f  // Giảm mạnh hơn để ưu tiên lá
        }

        // Diện tích hợp lý (quá lớn/nhỏ giảm điểm nhẹ)
        val area = node.boundsInScreen.width() * node.boundsInScreen.height()
        when {
            area in 2000..120000 -> score += 0.5f
            area < 2000 -> score -= 0.4f
            area > 200000 -> score -= 0.3f
        }

        // Bonus đặc biệt cho CheckBox/RadioButton có kích thước hợp lý
        if (isCheckboxOrRadio && area in 1000..50000) {
            score += 1.0f
        }

        return score
    }

    /**
     * Loại bỏ phần tử trùng/chồng lắp mạnh. Giữ lại phần tử có score cao hơn;
     * nếu hoà, ưu tiên clickable; nếu vẫn hoà, ưu tiên diện tích nhỏ hơn.
     */
    private fun dedupeOverlapping(scored: List<Pair<CachedNode, Float>>): List<Pair<CachedNode, Float>> {
        if (scored.isEmpty()) return scored
        val kept = mutableListOf<Pair<CachedNode, Float>>()
        val thresholdIou = 0.9f

        fun iou(a: Rect, b: Rect): Float {
        val left = max(a.left, b.left)
        val top = max(a.top, b.top)
        val right = min(a.right, b.right)
        val bottom = min(a.bottom, b.bottom)
            val interW = (right - left).coerceAtLeast(0)
            val interH = (bottom - top).coerceAtLeast(0)
            val inter = interW * interH
            if (inter == 0) return 0f
            val union = a.width() * a.height() + b.width() * b.height() - inter
            return inter.toFloat() / union.toFloat()
        }

        fun isLeaf(node: CachedNode): Boolean = !hasBetterChildWithContent(node)

        fun tapPriority(pair: Pair<CachedNode, Float>): List<Comparable<*>> {
            val n = pair.first
            val rect = n.boundsInScreen
            val area = rect.width() * rect.height()
            val infoCount = listOf(!n.text.isNullOrBlank(), !n.contentDescription.isNullOrBlank(), !n.viewIdResourceName.isNullOrBlank()).count { it }
            return listOf(
                // 1) clickable/checkable trước
                !(n.isClickable || n.isCheckable),
                // 2) lá trước
                !isLeaf(n),
                // 3) diện tích nhỏ hơn trước
                area,
                // 4) score cao hơn sau (đảo dấu bằng cách dùng negative)
                -pair.second,
                // 5) thông tin phong phú hơn
                -infoCount
            )
        }

        fun better(a: Pair<CachedNode, Float>, b: Pair<CachedNode, Float>): Boolean {
            val pa = tapPriority(a)
            val pb = tapPriority(b)
            val n = kotlin.math.min(pa.size, pb.size)
            for (i in 0 until n) {
                val va = pa[i]
                val vb = pb[i]
                @Suppress("UNCHECKED_CAST")
                val cmp = (va as Comparable<Any?>).compareTo(vb)
                if (cmp != 0) return cmp < 0
            }
            return pa.size < pb.size
        }

        for (candidate in scored) {
            var suppressed = false
            val toReplace = mutableListOf<Int>()
            kept.forEachIndexed { index, existing ->
                val r1 = candidate.first.boundsInScreen
                val r2 = existing.first.boundsInScreen
                val contains = r1.contains(r2) || r2.contains(r1)
                val overlap = iou(r1, r2) >= thresholdIou
                if (contains || overlap) {
                    if (better(candidate, existing)) {
                        toReplace.add(index)
                    } else {
                        suppressed = true
                    }
                }
            }
            if (!suppressed) {
                // Thay thế các phần tử yếu hơn trùng vùng
                if (toReplace.isNotEmpty()) {
                    toReplace.sortedDescending().forEach { kept.removeAt(it) }
                }
                kept.add(candidate)
            }
        }

        return kept
    }

    /**
     * Loại node cha/trùng lặp - CẢI TIẾN: CHỈ loại khi CHẮC CHẮN là duplicate
     */
    private fun pruneParentsAndNearDuplicates(elements: List<CachedNode>): List<CachedNode> {
        if (elements.isEmpty()) return elements

        val list = elements.toMutableList()
        
        // ===== PHASE 1: AGGRESSIVE PARENT-CHILD PRUNING =====
        // Loại bỏ parent khi child overlap >85% VÀ child có nội dung
        val toRemove = mutableSetOf<Int>()
        
        for (i in 0 until list.size) {
            val parentNode = list[i]
            val parentBounds = parentNode.boundsInScreen
            val parentClass = parentNode.className?.substringAfterLast('.') ?: ""
            val parentArea = area(parentBounds)
            
            // Tìm children overlap cao
            for (j in 0 until list.size) {
                if (i == j || toRemove.contains(i)) continue
                
                val childNode = list[j]
                val childBounds = childNode.boundsInScreen
                val childArea = area(childBounds)
                
                // Tính overlap ratio
                val intersectArea = if (Rect.intersects(parentBounds, childBounds)) {
                    val left = max(parentBounds.left, childBounds.left)
                    val top = max(parentBounds.top, childBounds.top)
                    val right = min(parentBounds.right, childBounds.right)
                    val bottom = min(parentBounds.bottom, childBounds.bottom)
                    max(0, right - left) * max(0, bottom - top)
                } else {
                    0
                }
                
                val overlapRatio = if (childArea > 0) intersectArea.toFloat() / childArea.toFloat() else 0f
                
                // Nếu overlap >90%, xem xét loại bỏ parent (ĐIỀU CHỈNH: 90% để cân bằng)
                if (overlapRatio >= 0.90f) {
                    val childClass = childNode.className?.substringAfterLast('.') ?: ""
                    
                    val childHasContent = !childNode.text.isNullOrBlank() || 
                                        !childNode.contentDescription.isNullOrBlank() ||
                                        !childNode.viewIdResourceName.isNullOrBlank()
                    
                    val parentHasContent = !parentNode.text.isNullOrBlank() || 
                                          !parentNode.contentDescription.isNullOrBlank() ||
                                          !parentNode.viewIdResourceName.isNullOrBlank()
                    
                    // Loại parent nếu:
                    // 1. Child có nội dung MÀ parent KHÔNG có nội dung
                    // 2. HOẶC: Child là interactive class (Button/TextView) MÀ parent chỉ là container
                    val childIsInteractive = childClass.contains("TextView") || childClass.contains("Button") || 
                                            childClass.contains("ImageView") || childClass.contains("EditText")
                    val parentIsContainer = parentClass.contains("Layout") || parentClass.contains("View") ||
                                           parentClass.contains("Group") || parentClass.contains("Container")
                    
                    val shouldRemoveParent = (childHasContent && !parentHasContent) ||
                                            (childIsInteractive && parentIsContainer) ||
                                            (childHasContent && parentIsContainer)
                    
                    if (shouldRemoveParent) {
                        toRemove.add(i)
                        Log.d(TAG, "🗑️ Loại parent $parentClass (overlap ${(overlapRatio*100).toInt()}% với child $childClass)")
                        break
                    }
                }
            }
        }
        
        val kept = list.filterIndexed { idx, _ -> !toRemove.contains(idx) }.toMutableList()

        // 2) Khử element có tâm HOÀN TOÀN trùng (< 3px) - CHỈ loại những thực sự duplicate
        val result = mutableListOf<CachedNode>()
        val centerThresholdPx = 3  // CHỈ 3px - gần như phải trùng hoàn toàn
        
        outer@ for (node in kept) {
            val c1x = node.boundsInScreen.centerX()
            val c1y = node.boundsInScreen.centerY()
            val nodeClass = node.className?.substringAfterLast('.') ?: ""
            val nodeHasContent = !node.text.isNullOrBlank() || 
                                !node.contentDescription.isNullOrBlank() ||
                                !node.viewIdResourceName.isNullOrBlank()
            
            for (exist in result) {
                val c2x = exist.boundsInScreen.centerX()
                val c2y = exist.boundsInScreen.centerY()
                
                if (abs(c1x - c2x) <= centerThresholdPx && abs(c1y - c2y) <= centerThresholdPx) {
                    // Tâm gần như trùng - chọn element TỐT HƠN
                    val existClass = exist.className?.substringAfterLast('.') ?: ""
                    val existHasContent = !exist.text.isNullOrBlank() || 
                                        !exist.contentDescription.isNullOrBlank() ||
                                        !exist.viewIdResourceName.isNullOrBlank()
                    
                    // Ưu tiên: content > class quan trọng > diện tích nhỏ
                    val nodeBetter = when {
                        nodeHasContent && !existHasContent -> true
                        !nodeHasContent && existHasContent -> false
                        isInteractiveClass(nodeClass) && !isInteractiveClass(existClass) -> true
                        !isInteractiveClass(nodeClass) && isInteractiveClass(existClass) -> false
                        else -> area(node.boundsInScreen) < area(exist.boundsInScreen)
                    }
                    
                    if (nodeBetter) {
                        result.remove(exist)
                        result.add(node)
                        Log.d(TAG, "🔄 Thay thế duplicate: ${existClass} -> ${nodeClass}")
                    }
                    
                    continue@outer
                }
            }
            result.add(node)
        }

        Log.d(TAG, "📊 Prune: ${elements.size} -> ${result.size} (loại ${elements.size - result.size})")
        return result
    }

    private fun area(r: Rect): Int = r.width() * r.height()
    
    /**
     * Lọc siblings (các node con cùng cha) có bounds overlap cao
     * Giữ node tốt nhất khi có conflict
     */
    private fun pruneSiblingsOverlap(elements: List<CachedNode>): List<CachedNode> {
        if (elements.isEmpty()) return elements
        
        // Nhóm elements theo parent (sử dụng parentMap)
        val elementsByParent = mutableMapOf<String, MutableList<CachedNode>>()
        
        for (element in elements) {
            // Tìm parent trong parentMap (parentMap: Map<CachedNode, CachedNode> - child -> parent)
            val parent = parentMap[element]
            val parentKey = if (parent != null) {
                // Sử dụng bounds + className làm key unique cho parent
                "${parent.boundsInScreen}_${parent.className}"
            } else {
                // Nếu không có parent, mỗi element là một nhóm riêng
                "no_parent_${element.boundsInScreen}"
            }
            
            elementsByParent.getOrPut(parentKey) { mutableListOf() }.add(element)
        }
        
        Log.d(TAG, "📊 Siblings analysis: ${elementsByParent.size} parent groups, elements: ${elements.size}")
        
        val toRemove = mutableSetOf<CachedNode>()
        var siblingConflicts = 0
        
        // Xử lý từng nhóm siblings
        for ((parentKey, siblings) in elementsByParent) {
            if (siblings.size <= 1) continue // Không cần xử lý nếu chỉ có 1 child
            
            // So sánh từng cặp siblings
            for (i in 0 until siblings.size) {
                if (toRemove.contains(siblings[i])) continue
                
                for (j in i + 1 until siblings.size) {
                    if (toRemove.contains(siblings[j])) continue
                    
                    val node1 = siblings[i]
                    val node2 = siblings[j]
                    val bounds1 = node1.boundsInScreen
                    val bounds2 = node2.boundsInScreen
                    
                    // Tính overlap ratio
                    val intersectArea = if (Rect.intersects(bounds1, bounds2)) {
                        val left = max(bounds1.left, bounds2.left)
                        val top = max(bounds1.top, bounds2.top)
                        val right = min(bounds1.right, bounds2.right)
                        val bottom = min(bounds1.bottom, bounds2.bottom)
                        max(0, right - left) * max(0, bottom - top)
                    } else {
                        0
                    }
                    
                    val area1 = area(bounds1)
                    val area2 = area(bounds2)
                    val minArea = min(area1, area2)
                    
                    val overlapRatio = if (minArea > 0) intersectArea.toFloat() / minArea.toFloat() else 0f
                    
                    // Threshold động dựa trên kích thước - elements nhỏ cần threshold cao hơn
                    val minDimension = min(min(bounds1.width(), bounds1.height()), 
                                          min(bounds2.width(), bounds2.height()))
                    val threshold = when {
                        minDimension < 50 -> 0.85f  // Elements rất nhỏ - strict hơn để tránh xóa nhầm
                        minDimension < 100 -> 0.75f // Elements nhỏ
                        else -> 0.70f               // Elements lớn
                    }
                    
                    // Nếu overlap > threshold, chọn node tốt hơn và loại bỏ node còn lại
                    if (overlapRatio >= threshold) {
                        val class1 = node1.className?.substringAfterLast('.') ?: ""
                        val class2 = node2.className?.substringAfterLast('.') ?: ""
                        
                        val hasContent1 = !node1.text.isNullOrBlank() || 
                                         !node1.contentDescription.isNullOrBlank() ||
                                         !node1.viewIdResourceName.isNullOrBlank()
                        val hasContent2 = !node2.text.isNullOrBlank() || 
                                         !node2.contentDescription.isNullOrBlank() ||
                                         !node2.viewIdResourceName.isNullOrBlank()
                        
                        val isInteractive1 = isInteractiveClass(class1)
                        val isInteractive2 = isInteractiveClass(class2)
                        
                        // Quyết định node nào tốt hơn
                        val keep1 = when {
                            // Ưu tiên 1: Node có nội dung
                            hasContent1 && !hasContent2 -> true
                            !hasContent1 && hasContent2 -> false
                            // Ưu tiên 2: Node có class interactive
                            isInteractive1 && !isInteractive2 -> true
                            !isInteractive1 && isInteractive2 -> false
                            // Ưu tiên 3: Node có nhiều interaction flags hơn
                            countInteractionFlags(node1) > countInteractionFlags(node2) -> true
                            countInteractionFlags(node1) < countInteractionFlags(node2) -> false
                            // Ưu tiên 4: Node có diện tích nhỏ hơn (cụ thể hơn)
                            area1 < area2 -> true
                            area1 > area2 -> false
                            // Default: giữ node đầu tiên
                            else -> true
                        }
                        
                        val nodeToRemove = if (keep1) node2 else node1
                        val nodeToKeep = if (keep1) node1 else node2
                        
                        toRemove.add(nodeToRemove)
                        siblingConflicts++
                        
                        Log.d(TAG, "🔄 Siblings overlap ${(overlapRatio*100).toInt()}%: Giữ ${nodeToKeep.className?.substringAfterLast('.')} (content=$hasContent1/$hasContent2, interactive=$isInteractive1/$isInteractive2)")
                    }
                }
            }
        }
        
        val result = elements.filter { !toRemove.contains(it) }
        Log.d(TAG, "📊 Siblings prune: ${elements.size} -> ${result.size} (${siblingConflicts} conflicts resolved)")
        return result
    }
    
    /**
     * Đếm số lượng interaction flags của node
     */
    private fun countInteractionFlags(node: CachedNode): Int {
        var count = 0
        if (node.isClickable) count++
        if (node.isLongClickable) count++
        if (node.isScrollable) count++
        if (node.isEditable) count++
        if (node.isFocusable) count++
        if (node.isCheckable) count++
        return count
    }
    
    // ĐÃ BỎ: refreshUI() không còn được dùng
    
    
    // Không còn script controls

    /**
     * Kiểm tra điểm (x,y) có nằm trong bất kỳ control nào không
     */
    private fun isPointInAnyControl(x: Float, y: Float): Boolean {
        // Nút đóng (mở rộng hit-box để dễ bấm)
        run {
            val r = android.graphics.RectF(closeButtonRect)
            val pad = context.resources.displayMetrics.density * 12f
            r.inset(-pad, -pad)
            if (r.contains(x, y)) return true
        }
        
        // Nút tìm kiếm
        if (searchButtonRect.contains(x, y)) return true
        
        
        return false
    }
    
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.x.toInt()
                val y = event.y.toInt()
                downX = event.x
                downY = event.y
                
                // Xử lý chế độ chọn khung vuông
                if (isSelectionMode) {
                    // Kiểm tra click vào nút capture
                    if (captureButtonRect.contains(x.toFloat(), y.toFloat())) {
                        Log.d(TAG, "Nút capture được click")
                        val filePath = saveSelectedRegion()
                        if (filePath != null) {
                            onImageCaptured?.invoke(filePath)
                            disableSelectionMode()
                        }
                        return true
                    }
                    
                    // Kiểm tra click vào nút cancel
                    if (cancelSelectionButtonRect.contains(x.toFloat(), y.toFloat())) {
                        Log.d(TAG, "Nút cancel selection được click")
                        disableSelectionMode()
                        return true
                    }
                    
                    // Bắt đầu chọn khung
                    isSelecting = true
                    selectionStartX = event.x
                    selectionStartY = event.y
                    selectionEndX = event.x
                    selectionEndY = event.y
                    Log.d(TAG, "📸 Bắt đầu chọn khung tại (${selectionStartX}, ${selectionStartY})")
                    return true
                }
                
                // Kiểm tra click vào nút đóng
                if (closeButtonRect.contains(x.toFloat(), y.toFloat())) {
                    Log.d(TAG, "Nút đóng được click")
                    onCloseClickListener?.invoke()
                    return true
                }
                
                // Kiểm tra click vào nút tìm kiếm
                if (searchButtonRect.contains(x.toFloat(), y.toFloat())) {
                    Log.d(TAG, "Nút tìm kiếm được click")
                    showSystemSearchDialog()
                    return true
                }
                
                // Đã bỏ các handler cho ô input/nav/clear vẽ bằng Canvas
                // Chưa xử lý click controls tại ACTION_DOWN; để dành cho ACTION_UP

                // Ưu tiên: kiểm tra click vào số (để ACTION_UP xử lý)
                val numberIndex = uiHelpers.findNumberHitIndex(numberHitAreas, x.toFloat(), y.toFloat())
                if (numberIndex >= 0) {
                    pendingNumberIndex = numberIndex
                    downOnNumber = true
                    return true
                }
                // Đánh dấu không bắt đầu trên số để tránh mở dialog nhầm ở ACTION_UP
                downOnNumber = false
                
                // Tìm element được chạm
                val touchedElementIndex = findElementAtPosition(x, y)
                if (touchedElementIndex >= 0) {
                    selectedElementIndex = touchedElementIndex
                    val element = displayedElements.getOrNull(touchedElementIndex)
                        ?: interactiveElements.getOrNull(touchedElementIndex)
                    
                    // Log thông tin element được chọn để debug
                    element?.let { selectedElement ->
                        val className = selectedElement.className?.substringAfterLast('.') ?: "Unknown"
                        val bounds = selectedElement.boundsInScreen
                        Log.d(TAG, "🎯 Element được chọn: $className (Editable:${selectedElement.isEditable}, Clickable:${selectedElement.isClickable}) tại [${bounds.left},${bounds.top}][${bounds.right},${bounds.bottom}]")
                    }
                    
                    if (element == null) return true
                    Log.d(TAG, "Element được chọn: [${touchedElementIndex + 1}] ${XPathUtils.getElementName(element)}")
                    if (preferDialogOnElementTap) {
                        // Mở dialog giống như khi bấm vào số
                        try {
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                try {
                                    uiHelpers.showElementActionDialog(
                                        element,
                                        touchedElementIndex,
                                        parentMap,
                                        onTestXPath = { testXPathForElement(element) },
                                        onTestAutoFallback = {
                                            try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                            val fx = element.boundsInScreen.centerX().toFloat()
                                            val fy = element.boundsInScreen.centerY().toFloat()
                                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                if (preferShellInteraction) {
                                                    performShellTapAsync(fx, fy) { ok -> if (!ok) elementSelector.performTap(fx, fy) }
                                                } else {
                                                    elementSelector.performTap(fx, fy)
                                                }
                                            }, 80)
                                            true
                                        },
                                        onRequestCloseOverlay = { try { onCloseClickListener?.invoke() } catch (_: Exception) {} },
                                        onShellTapAt = { x, y ->
                                            try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                if (preferShellInteraction) {
                                                    performShellTapAsync(x, y) { ok -> if (!ok) elementSelector.performTap(x, y) }
                                                } else {
                                                    elementSelector.performTap(x, y)
                                                }
                                            }, 80)
                                            true
                                        },
                                        onShellSwipe = { sx, sy, ex, ey, dur ->
                                            try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                performShellSwipeAsync(sx, sy, ex, ey, dur, null)
                                            }, 80)
                                        },
                                        onShellLongPress = { x, y, dur ->
                                            try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                performShellSwipeAsync(x, y, x + 1f, y + 1f, dur, null)
                                            }, 80)
                                        },
                                        onShellDoubleTap = { x, y ->
                                            try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ performShellDoubleTap(x, y) }, 80)
                                            true
                                        }
                                    )
                                } catch (_: Exception) {}
                            }
                            dialogBlockUntil = System.currentTimeMillis() + 300L
                        } catch (_: Exception) { }
                        invalidate()
                        return true
                    } else {
                    // Passthrough chạm thật xuống app
                        val cx = element.boundsInScreen.centerX().toFloat()
                        val cy = element.boundsInScreen.centerY().toFloat()
                    try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        if (preferShellInteraction) {
                                performShellTapAsync(cx, cy) { ok: Boolean -> if (!ok) elementSelector.performTap(cx, cy) }
                        } else {
                            elementSelector.performTap(cx, cy)
                        }
                    }, 80)
                    invalidate()
                    return true
                    }
                }
                
                // Tap vào vùng trống → CHỈ tap xuống app, KHÔNG đóng overlay
                // Điều này cho phép người dùng xem element detector trong khi thao tác
                if (!isPointInAnyControl(event.x, event.y)) {
                    Log.d(TAG, "Tap vào vùng trống - chỉ passthrough, KHÔNG đóng overlay")
                    // KHÔNG gọi onCloseClickListener ở đây nữa
                    // Chỉ đóng khi người dùng bấm nút đóng hoặc chọn Test trong dialog
                    return true // Return true để consume event, không lan truyền xuống
                }
            }
            MotionEvent.ACTION_MOVE -> {
                // Xử lý chế độ chọn khung vuông
                if (isSelectionMode && isSelecting) {
                    selectionEndX = event.x
                    selectionEndY = event.y
                    invalidate() // Vẽ lại khung chọn
                    return true
                }
                
            }
            MotionEvent.ACTION_UP -> {
                // Xử lý chế độ chọn khung vuông
                if (isSelectionMode && isSelecting) {
                    isSelecting = false
                    selectionEndX = event.x
                    selectionEndY = event.y
                    
                    val width = kotlin.math.abs(selectionEndX - selectionStartX)
                    val height = kotlin.math.abs(selectionEndY - selectionStartY)
                    
                    if (width > 10 && height > 10) {
                        Log.d(TAG, "📸 Hoàn thành chọn khung: ${width.toInt()}x${height.toInt()}")
                        invalidate()
                    } else {
                        Log.d(TAG, "📸 Khung chọn quá nhỏ, bỏ qua")
                    }
                    return true
                }
                
        val now = System.currentTimeMillis()
                if (now < dialogBlockUntil) return true

                // Xử lý số đã chạm (debounce + xác nhận lại vị trí)
                if (pendingNumberIndex >= 0 && downOnNumber) {
                    val upIndex = uiHelpers.findNumberHitIndex(numberHitAreas, event.x, event.y)
                    val idx = if (upIndex >= 0) upIndex else pendingNumberIndex
                    pendingNumberIndex = -1

                    if (!(idx == lastTappedIndex && (now - lastTapTimestamp) < 400L)) {
                        lastTappedIndex = idx
                        lastTapTimestamp = now
                        val element = displayedElements.getOrNull(idx) ?: interactiveElements.getOrNull(idx)
                        if (element != null) {
                            selectedElementIndex = idx
                            // Chỉ hiện dialog, không tự click để tránh click nhầm node cha
                            // Không lưu index
                            // Hiện dialog nâng cao sau một tick để tránh xung đột cửa sổ
                            try {
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    try {
                                        uiHelpers.showElementActionDialog(
                                            element,
                                            idx,
                                            parentMap,
                                            onTestXPath = { testXPathForElement(element) },
                                            onTestAutoFallback = {
                                                // Đóng overlay trước, thao tác sau 80ms
                                                try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                                val fx = element.boundsInScreen.centerX().toFloat()
                                                val fy = element.boundsInScreen.centerY().toFloat()
                                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                    if (preferShellInteraction) {
                                                        performShellTapAsync(fx, fy) { ok: Boolean ->
                                                            if (!ok) elementSelector.performTap(fx, fy)
                                                        }
                                                    } else {
                                                        elementSelector.performTap(fx, fy)
                                                    }
                                                }, 80)
                                                true
                                            },
                                            onRequestCloseOverlay = {
                                                try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                            },
                                            onShellTapAt = { x, y ->
                                                // Đóng overlay trước, thao tác sau 80ms
                                                try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                    if (preferShellInteraction) {
                                                        performShellTapAsync(x, y) { ok: Boolean ->
                                                            if (!ok) elementSelector.performTap(x, y)
                                                        }
                                                    } else {
                                                        elementSelector.performTap(x, y)
                                                    }
                                                }, 80)
                                                true
                                            },
                                            onShellSwipe = { sx, sy, ex, ey, dur ->
                                                // Đóng overlay trước, thao tác sau 80ms
                                                try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                    performShellSwipeAsync(sx, sy, ex, ey, dur, null)
                                                }, 80)
                                            },
                                            onShellLongPress = { x, y, dur ->
                                                // Đóng overlay trước, thao tác sau 80ms
                                                try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                    performShellSwipeAsync(x, y, x + 1f, y + 1f, dur, null)
                                                }, 80)
                                            },
                                            onShellDoubleTap = { x, y ->
                                                try { onCloseClickListener?.invoke() } catch (_: Exception) {}
                                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ performShellDoubleTap(x, y) }, 80)
                                                true
                                            }
                                        )
                                    } catch (_: Exception) {}
                                }
                                dialogBlockUntil = System.currentTimeMillis() + 300L
                            } catch (_: Exception) { }
                        }
                        return true
                    } else {
                        return true
                    }
                }

                return true
            }
        }
        return super.onTouchEvent(event)
    }
    
    /**
     * Tìm element tại vị trí được chạm (sử dụng dữ liệu mới nhất)
     */
    private fun findElementAtPosition(x: Int, y: Int): Int {
        // Đảm bảo sử dụng dữ liệu mới nhất
        if (interactiveElements.isEmpty()) {
            Log.d(TAG, "⚠️ interactiveElements trống, refresh UI trước khi tìm element")
            refreshUI()
            return -1
        }
        
        val candidates = interactiveElements.withIndex().filter { (_, element) ->
            val b = toViewRect(element.boundsInScreen)
            x >= b.left && x <= b.right && y >= b.top && y <= b.bottom
        }
        if (candidates.isEmpty()) return -1
        
        // Ưu tiên element có khả năng tương tác thực sự thay vì chỉ chọn nhỏ nhất
        val bestElement = candidates.maxByOrNull { (_, element) ->
            calculateInteractionPriority(element)
        }
        
        Log.d(TAG, "🎯 Tìm thấy ${candidates.size} element tại vị trí ($x, $y), chọn element có priority cao nhất: ${bestElement?.value?.className}")
        
        return bestElement?.index ?: -1
    }
    
    /**
     * Tính điểm ưu tiên cho element dựa trên khả năng tương tác thực tế
     * Điểm cao hơn = ưu tiên hơn
     */
    private fun calculateInteractionPriority(element: CachedNode): Int {
        var priority = 0
        
        // Ưu tiên cao nhất cho EditText và các input field
        val className = element.className?.substringAfterLast('.') ?: ""
        when {
            className.contains("EditText") -> priority += 1000
            className.contains("AutoCompleteTextView") -> priority += 900
            className.contains("MultiAutoCompleteTextView") -> priority += 900
            className.contains("Button") -> priority += 800
            className.contains("ImageButton") -> priority += 800
            className.contains("CheckBox") -> priority += 700
            className.contains("RadioButton") -> priority += 700
            className.contains("Switch") -> priority += 700
            className.contains("ToggleButton") -> priority += 700
            className.contains("TextView") && element.isClickable -> priority += 600
            className.contains("ImageView") && element.isClickable -> priority += 500
            else -> priority += 100
        }
        
        // Ưu tiên element có cờ tương tác thực sự
        if (element.isEditable) priority += 500
        if (element.isClickable) priority += 200
        if (element.isLongClickable) priority += 150
        if (element.isCheckable) priority += 150
        if (element.isScrollable) priority += 100
        if (element.isFocusable) priority += 50
        
        // Bonus đặc biệt cho element có khả năng tương tác thực sự
        val hasRealInteraction = element.isEditable || 
                               element.isClickable || 
                               element.isCheckable || 
                               className.contains("EditText") ||
                               className.contains("Button") ||
                               className.contains("CheckBox") ||
                               className.contains("RadioButton") ||
                               className.contains("Switch")
        
        if (hasRealInteraction) {
            priority += 300  // Bonus lớn cho element có khả năng tương tác thực sự
        }
        
        // Ưu tiên element có nội dung
        if (!element.text.isNullOrBlank()) priority += 100
        if (!element.contentDescription.isNullOrBlank()) priority += 50
        if (!element.viewIdResourceName.isNullOrBlank()) priority += 30
        
        // Ưu tiên element nhỏ hơn (có thể là element con thực sự)
        val area = element.boundsInScreen.width() * element.boundsInScreen.height()
        when {
            area < 1000 -> priority += 300  // Rất nhỏ - có thể là element con thực sự
            area < 5000 -> priority += 200  // Nhỏ
            area < 20000 -> priority += 100  // Trung bình
            area < 50000 -> priority += 50   // Lớn vừa
            else -> priority -= 100          // Rất lớn (có thể là container cha)
        }
        
        // Đặc biệt ưu tiên EditText và input field nhỏ
        if (className.contains("EditText") && area < 20000) {
            priority += 500  // Bonus cho EditText nhỏ
        }
        
        // Ưu tiên element có kích thước hợp lý (không quá nhỏ)
        if (element.boundsInScreen.width() >= 20 && element.boundsInScreen.height() >= 15) {
            priority += 50
        } else {
            priority -= 100  // Quá nhỏ, có thể không phải target thực sự
        }
        
        Log.d(TAG, "📊 Element ${className} priority: $priority (Editable:${element.isEditable}, Clickable:${element.isClickable}, Size:${element.boundsInScreen.width()}x${element.boundsInScreen.height()})")
        
        return priority
    }

    /**
     * Chuyển đổi bounds từ screen sang view coordinates - tính đúng tai thỏ và safe area
     */
    private fun toViewRect(screenBounds: Rect): Rect {
        val offsetX = viewOffsetXOnScreen
        val offsetY = viewOffsetYOnScreen
        
        return Rect(
            screenBounds.left - offsetX,
            screenBounds.top - offsetY,
            screenBounds.right - offsetX,
            screenBounds.bottom - offsetY
        )
    }
    
    /**
     * Chuyển đổi view coordinates sang screen coordinates - tính đúng tai thỏ và safe area
     */
    private fun toScreenPoint(viewX: Float, viewY: Float): Pair<Float, Float> {
        val offsetX = viewOffsetXOnScreen.toFloat()
        val offsetY = viewOffsetYOnScreen.toFloat()
        val topSafeInset = getTopSafeInset().toFloat()
        return Pair(viewX + offsetX, viewY + offsetY + topSafeInset)
    }
    
    /**
     * Xác thực element với phân tích nâng cao
     */
    private fun validateElement(element: CachedNode): ElementValidation {
        val bounds = element.boundsInScreen
        val isValid = bounds.width() > 0 && bounds.height() > 0 && 
                     bounds.left >= 0 && bounds.top >= 0 &&
                     bounds.right > bounds.left && bounds.bottom > bounds.top
        
        if (!isValid) {
            return ElementValidation(false, 0.0f)
        }
        
        // Phân tích chi tiết element
        val analysis = analyzeElement(element)
        val confidence = calculateAdvancedConfidence(element, analysis)
        val elementType = classifyElementType(element, analysis)
        val capabilities = analyzeInteractionCapabilities(element)
        
        return ElementValidation(
            isValid = isValid,
            confidence = confidence,
            confidenceFactors = analysis,
            elementType = elementType,
            interactionCapabilities = capabilities
        )
    }
    
    /**
     * Phân tích chi tiết element
     */
    private fun analyzeElement(element: CachedNode): ConfidenceFactors {
        val className = element.className?.substringAfterLast('.') ?: ""
        val hasText = !element.text.isNullOrBlank()
        val hasDescription = !element.contentDescription.isNullOrBlank()
        val hasResourceId = !element.viewIdResourceName.isNullOrBlank()
        val hasContent = hasText || hasDescription || hasResourceId
        
        val bounds = element.boundsInScreen
        val hasReasonableSize = bounds.width() >= 12 && bounds.height() >= 12 // Giảm từ 20x15 -> 12x12 để bắt icon nhỏ
        val isVisible = element.isVisibleToUser
        val isLeafNode = element.children.isEmpty() || !hasBetterChildWithContent(element)
        
        val hasInteractiveClass = isInteractiveClass(className)
        val hasUniqueIdentifier = hasResourceId || (hasText && element.text!!.length > 3)
        
        return ConfidenceFactors(
            hasText = hasText,
            hasDescription = hasDescription,
            hasResourceId = hasResourceId,
            isClickable = element.isClickable,
            isEditable = element.isEditable,
            isCheckable = element.isCheckable,
            isScrollable = element.isScrollable,
            isFocusable = element.isFocusable,
            hasInteractiveClass = hasInteractiveClass,
            hasReasonableSize = hasReasonableSize,
            isVisible = isVisible,
            hasContent = hasContent,
            isLeafNode = isLeafNode,
            hasUniqueIdentifier = hasUniqueIdentifier
        )
    }
    
    /**
     * Tính confidence score nâng cao - CẢI THIỆN để KHÔNG BỎ SÓT
     * Scoring LENIENT hơn, chấp nhận nhiều element hơn
     */
    private fun calculateAdvancedConfidence(element: CachedNode, factors: ConfidenceFactors): Float {
        var score = 0.0f
        
        // Base score cho element hợp lệ - TĂNG từ 0.3 -> 0.4
        if (factors.isVisible && factors.hasReasonableSize) {
            score += 0.4f
        } else if (factors.isVisible) {
            // Vẫn cho điểm base nếu visible (dù size nhỏ)
            score += 0.25f
        }
        
        // Interactive capabilities (trọng số cao) - TĂNG TẤT CẢ
        if (factors.isClickable) score += 0.3f      // Tăng từ 0.25 -> 0.3
        if (factors.isEditable) score += 0.25f      // Tăng từ 0.2 -> 0.25
        if (factors.isCheckable) score += 0.25f     // Tăng từ 0.2 -> 0.25
        if (factors.isScrollable) score += 0.2f     // Tăng từ 0.15 -> 0.2
        if (factors.isFocusable) score += 0.15f     // Tăng từ 0.1 -> 0.15
        
        // Content richness (trọng số trung bình) - TĂNG
        if (factors.hasText) score += 0.2f          // Tăng từ 0.15 -> 0.2
        if (factors.hasDescription) score += 0.15f  // Tăng từ 0.1 -> 0.15
        if (factors.hasResourceId) score += 0.15f   // Tăng từ 0.1 -> 0.15
        
        // Interactive class bonus - TĂNG
        if (factors.hasInteractiveClass) score += 0.25f // Tăng từ 0.2 -> 0.25
        
        // Uniqueness bonus - TĂNG
        if (factors.hasUniqueIdentifier) score += 0.15f // Tăng từ 0.1 -> 0.15
        
        // Leaf node bonus (ưu tiên element con thực sự) - TĂNG
        if (factors.isLeafNode) score += 0.15f          // Tăng từ 0.1 -> 0.15
        
        // Size penalty/bonus - GIẢM penalty, TĂNG bonus cho icon nhỏ
        val area = element.boundsInScreen.width() * element.boundsInScreen.height()
        when {
            area < 500 -> score += 0.15f   // Icon rất nhỏ (navigation buttons) - TĂNG bonus
            area < 2000 -> score += 0.1f   // Icon nhỏ - TĂNG bonus
            area < 10000 -> score += 0.05f // Element trung bình
            area > 100000 -> score -= 0.05f // Quá lớn - GIẢM penalty từ -0.1 -> -0.05
        }
        
        // Special cases
        val className = element.className?.substringAfterLast('.') ?: ""
        when {
            className.contains("CheckBox") || className.contains("RadioButton") -> score += 0.2f
            className.contains("Button") -> score += 0.15f
            className.contains("EditText") -> score += 0.15f
            className.contains("Switch") -> score += 0.15f
        }
        
        return score.coerceIn(0.0f, 1.0f)
    }
    
    /**
     * Phân loại loại element - CẢI TIẾN: Nhận diện NAVIGATION tốt hơn
     */
    /**
     * Classification cải thiện - AGGRESSIVE nhận diện Navigation elements
     */
    private fun classifyElementType(element: CachedNode, factors: ConfidenceFactors): ElementType {
        val className = element.className?.substringAfterLast('.') ?: ""
        val bounds = element.boundsInScreen
        val resourceId = element.viewIdResourceName?.lowercase() ?: ""
        val contentDesc = element.contentDescription?.lowercase() ?: ""
        
        // === TIER 1: NAVIGATION CLASS - Explicit navigation components ===
        val hasNavigationClass = className.contains("NavigationView") ||
                                 className.contains("NavigationBar") ||
                                 className.contains("NavigationMenu") ||
                                 className.contains("BottomNavigation") ||
                                 className.contains("TabLayout") ||
                                 className.contains("TabItem") ||
                                 className.contains("TabView") ||
                                 className.contains("ActionMenu")
        
        if (hasNavigationClass) {
            return ElementType.NAVIGATION
        }
        
        // === TIER 2: NAVIGATION by RESOURCE ID PATTERN ===
        // Các pattern resourceId thông dụng cho navigation
        val navIdPatterns = listOf(
            "home", "inbox", "profile", "search", "discover", "explore",
            "notification", "message", "settings", "menu", "tab", "nav",
            "bottom", "action", "icon"
        )
        val hasNavIdPattern = navIdPatterns.any { resourceId.contains(it) }
        
        // === TIER 3: NAVIGATION by CONTENT DESC PATTERN ===
        val navDescPatterns = listOf(
            "home", "inbox", "profile", "search", "discover", "explore",
            "notification", "message", "settings", "menu", "tab", "navigate"
        )
        val hasNavDescPattern = navDescPatterns.any { contentDesc.contains(it) }
        
        // === TIER 4: ImageView/ImageButton với identifier + icon size ===
        val isImageClass = className.contains("ImageView") || className.contains("ImageButton")
        val hasIdentifier = !element.viewIdResourceName.isNullOrBlank() || 
                           !element.contentDescription.isNullOrBlank()
        val isIconSize = bounds.width() in 20..300 && bounds.height() in 20..300 // Giảm từ 30 -> 20
        val isSquareish = kotlin.math.abs(bounds.width() - bounds.height()) < 120
        
        // Kết hợp: ImageView + identifier + icon size + (pattern hoặc squareish) => NAVIGATION
        if (isImageClass && hasIdentifier && isIconSize) {
            if (hasNavIdPattern || hasNavDescPattern || isSquareish) {
                return ElementType.NAVIGATION
            }
        }
        
        // === TIER 5: CÁC ELEMENT KHÁC ===
        return when {
            className.contains("CheckBox") || (className.contains("CompoundButton") && element.isCheckable) -> ElementType.CHECKBOX
            className.contains("RadioButton") -> ElementType.RADIO_BUTTON
            className.contains("Switch") -> ElementType.SWITCH
            className.contains("EditText") || element.isEditable -> ElementType.INPUT_FIELD
            className.contains("Button") -> ElementType.BUTTON
            className.contains("TextView") && element.isClickable -> ElementType.BUTTON
            className.contains("ImageView") -> ElementType.IMAGE_VIEW  // ImageView thông thường
            className.contains("TextView") -> ElementType.TEXT_VIEW
            className.contains("RecyclerView") || className.contains("ListView") -> ElementType.LIST_ITEM
            className.contains("Layout") -> ElementType.CONTAINER
            else -> ElementType.UNKNOWN
        }
    }
    
    /**
     * Phân tích khả năng tương tác
     */
    private fun analyzeInteractionCapabilities(element: CachedNode): InteractionCapabilities {
        return InteractionCapabilities(
            canClick = element.isClickable,
            canLongClick = element.isLongClickable,
            canEdit = element.isEditable,
            canCheck = element.isCheckable,
            canScroll = element.isScrollable,
            canFocus = element.isFocusable,
            canSwipe = element.isScrollable || element.isLongClickable,
            canDoubleTap = element.isClickable && !element.isEditable
        )
    }
    
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        
        Log.d(TAG, "🎨 onDraw() được gọi - interactiveElements.size = ${interactiveElements.size}, allNodes.size = ${allNodes.size}")
        
        // Nếu đang ở chế độ chọn khung ảnh, chỉ vẽ UI chọn khung để tránh nhầm với canvas element
        if (isSelectionMode) {
            drawSelectionMode(canvas)
            // Vẽ nút đóng để thoát nhanh
            uiHelpers.drawCloseButton(canvas, closeButtonRect)
            return
        }

        // Reset vùng hit-test số trước khi vẽ lại
        numberHitAreas.clear()
        
        // Vẽ grid tỉ lệ nếu bật
        if (showGuideGrid) {
            drawGuideGrid(canvas)
        }

        // Nếu bật chẩn đoán: vẽ mọi node on-screen (bỏ lọc)
        val elementsToDraw = if (DEBUG_SHOW_ALL && allNodes.isNotEmpty()) {
            val dm = context.resources.displayMetrics
            val screenRect = Rect(0, 0, dm.widthPixels, dm.heightPixels)
            allNodes.filter { Rect.intersects(it.boundsInScreen, screenRect) }
                .take(MAX_ELEMENTS_TO_DRAW)
        } else {
        // Giới hạn số lượng elements để vẽ để tránh ANR
            interactiveElements.take(MAX_ELEMENTS_TO_DRAW)
        }

        // Lưu lại danh sách hiển thị để xử lý click số chính xác
        displayedElements = elementsToDraw
        
        // Refresh top safe inset cache để đảm bảo tính toán chính xác
        // Chỉ refresh nếu chưa có cache hoặc cache = 0 (có thể không chính xác)
        if (topSafeInsetCached <= 0) {
            refreshTopSafeInset()
        }
        
        // Force update view offset để đảm bảo tọa độ chính xác
        updateViewOriginFromLocation()
        
        // Debug log: tọa độ + thông tin đầy đủ element đầu tiên (để mở canvas có dữ liệu giàu hơn)
        if (elementsToDraw.isNotEmpty()) {
            val first = elementsToDraw.first()
            val originalBoundsScreen = first.boundsInScreen
            val bounds = toViewRect(originalBoundsScreen)
            val centerX = originalBoundsScreen.exactCenterX()
            val centerY = originalBoundsScreen.exactCenterY()
            Log.d(TAG, "🔍 Tọa độ element đầu tiên:")
            Log.d(TAG, "  - Original screen bounds: $originalBoundsScreen")
            Log.d(TAG, "  - Final view bounds: $bounds")
            Log.d(TAG, "  - Center: ($centerX, $centerY)")
            Log.d(TAG, "  - TopSafeInset: $topSafeInsetCached")
            Log.d(TAG, "  - ViewOffset: ($viewOffsetXOnScreen, $viewOffsetYOnScreen)")
            Log.d(TAG, "  - Element text: ${first.text}")
            Log.d(TAG, "  - Element desc: ${first.contentDescription}")
            Log.d(TAG, "  - Element id: ${first.viewIdResourceName}")
            Log.d(TAG, "  - Element className: ${first.className}")
            Log.d(TAG, "  - State: clickable=${first.isClickable}, editable=${first.isEditable}, enabled=${first.isEnabled}, focusable=${first.isFocusable}, scrollable=${first.isScrollable}")

            // Nếu có parentMap, log thêm XPath nhanh
            try {
                if (parentMap.isNotEmpty()) {
                    val basicXp = com.tencongty.autobottiktok.ui.XPathUtils.getNodeXPath(first, parentMap)
                    val fullXp = com.tencongty.autobottiktok.ui.XPathUtils.getFullXPath(first, parentMap)
                    Log.d(TAG, "  - Basic XPath: $basicXp")
                    Log.d(TAG, "  - Full XPath: $fullXp")
                }
            } catch (_: Exception) {}
        }
        
        // Vẽ số thứ tự ở giữa mỗi element với xác thực chi tiết
        elementsToDraw.forEachIndexed { index, element ->
            // Xác thực element một cách chi tiết
            val validation = validateElement(element)
            
            // ===== TẠM TẮT validation để hiển thị TỐI ĐA element =====
            // KHÔNG check confidence nữa
            // if (!validation.isValid || validation.confidence < 0.02f) {
            //     return@forEachIndexed
            // }
            
            // Điều chỉnh bounds để khớp chính xác với element thực tế và hệ tọa độ của View
            val originalBoundsScreen = element.boundsInScreen
            val bounds = toViewRect(originalBoundsScreen)
            
            // Tính toán vị trí chính xác
            val centerX = bounds.centerX().toFloat()
            val centerY = bounds.centerY().toFloat()
            
            // Kiểm tra nếu element này là kết quả tìm kiếm hiện tại
            val isCurrentSearchResult = isSearchMode && 
                searchResults.isNotEmpty() && 
                currentSearchIndex < searchResults.size &&
                element == searchResults[currentSearchIndex]
            
            // Vẽ số thứ tự với màu khác nếu là kết quả tìm kiếm
            if (isCurrentSearchResult) {
                // Vẽ highlight cho element được tìm thấy
                canvas.drawRoundRect(
                    bounds.left - 5f, bounds.top - 5f,
                    bounds.right + 5f, bounds.bottom + 5f,
                    10f, 10f, paintHighlightStroke
                )

                // Vẽ số với màu đỏ (paintNumberHighlight)
                val numberText = "★${index + 1}"
                val textBounds = Rect()
                paintNumberHighlight.getTextBounds(numberText, 0, numberText.length, textBounds)
                canvas.drawText(numberText, centerX - textBounds.width()/2f, centerY + textBounds.height()/2f, paintNumberHighlight)
            } else {
                // Vẽ số thứ tự bình thường
                uiHelpers.drawElementNumber(canvas, element, index, bounds, validation)
            }
            
            // Lưu bounds click cho số để bật dialog thông tin
            val numberText = (index + 1).toString()
            uiHelpers.storeNumberHitArea(numberHitAreas, index, centerX, centerY, numberText)
        }
        
        // Vẽ nút đóng ở góc trên trái
        uiHelpers.drawCloseButton(canvas, closeButtonRect)

        // Vẽ nút tìm kiếm (giữ lại để mở dialog hệ thống)
        drawSearchButton(canvas)

        // Vẽ chế độ chọn khung vuông
        if (isSelectionMode) {
            drawSelectionMode(canvas)
        }

        // Đã bỏ nút Test All & Re-run Last
        
        // ===== BỎ TEXT LOG SUMMARY - Không hiện chữ trên overlay nữa =====
        // val elementTypes = interactiveElements.map { validateElement(it).elementType }
        //     .groupingBy { it }.eachCount()
        // uiHelpers.drawSummaryInfo(canvas, interactiveElements.size, elementTypes)
    }

    /**
     * Vẽ khung tỉ lệ (rule-of-thirds + lưới 10%) bắt đầu từ vùng an toàn + offset yêu cầu
     */
    private fun drawGuideGrid(canvas: Canvas) {
        val paintLine = Paint().apply {
            color = Color.parseColor("#66FFFFFF")
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            isAntiAlias = true
        }
        val paintBold = Paint(paintLine).apply { strokeWidth = 2.5f; color = Color.parseColor("#99FFFFFF") }
        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = 12f * context.resources.displayMetrics.scaledDensity
            isAntiAlias = true
        }

        val left = 0f
        val top = getTopSafeInset().toFloat() + guideTopExtraOffsetPx
        val right = width.toFloat()
        val bottom = height.toFloat()

        // Bao ngoài
        canvas.drawRect(left, top, right, bottom, paintBold)

        val w = right - left
        val h = bottom - top

        // Rule of thirds (2 đường dọc, 2 đường ngang)
        val x1 = left + w / 3f
        val x2 = left + 2f * w / 3f
        val y1 = top + h / 3f
        val y2 = top + 2f * h / 3f
        canvas.drawLine(x1, top, x1, bottom, paintBold)
        canvas.drawLine(x2, top, x2, bottom, paintBold)
        canvas.drawLine(left, y1, right, y1, paintBold)
        canvas.drawLine(left, y2, right, y2, paintBold)

        // Lưới 10%
        for (i in 1..9) {
            val gx = left + i * w / 10f
            val gy = top + i * h / 10f
            canvas.drawLine(gx, top, gx, bottom, paintLine)
            canvas.drawLine(left, gy, right, gy, paintLine)
        }

        // Nhãn % theo trục Y ở lề trái
        for (i in 0..10) {
            val gy = top + i * h / 10f
            val label = "${i*10}%"
            canvas.drawText(label, 6f, gy - 4f, textPaint)
        }
    }

    /**
     * Vẽ nút tìm kiếm
     */
    private fun drawSearchButton(canvas: Canvas) {
        
        val buttonSize = 60f
        val margin = 20f
        val x = width - buttonSize - margin
        val y = margin
        
        searchButtonRect.set(x, y, x + buttonSize, y + buttonSize)
        
        // Vẽ nền nút
        canvas.drawRoundRect(searchButtonRect, 10f, 10f, paintFillWhite)
        paintSearchButtonStroke.color = if (isSearchMode) Color.BLUE else Color.GRAY
        canvas.drawRoundRect(searchButtonRect, 10f, 10f, paintSearchButtonStroke)
        
        // Vẽ icon tìm kiếm
        paintSearchIcon.color = if (isSearchMode) Color.BLUE else Color.GRAY
        
        val centerX = searchButtonRect.centerX()
        val centerY = searchButtonRect.centerY()
        val radius = 15f
        
        // Vẽ vòng tròn
        canvas.drawCircle(centerX - 5f, centerY - 5f, radius, paintSearchIcon)
        
        // Vẽ tay cầm
        val handleStartX = centerX + 8f
        val handleStartY = centerY + 8f
        val handleEndX = centerX + 20f
        val handleEndY = centerY + 20f
        canvas.drawLine(handleStartX, handleStartY, handleEndX, handleEndY, paintSearchIcon)
    }

    /**
     * Vẽ chế độ chọn khung vuông
     */
    private fun drawSelectionMode(canvas: Canvas) {
        // Vẽ overlay mờ
        val overlayPaint = Paint().apply {
            color = Color.parseColor("#80000000")
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), overlayPaint)
        
        // Vẽ khung chọn nếu đang chọn
        if (isSelecting || (selectionStartX != selectionEndX && selectionStartY != selectionEndY)) {
        val left = min(selectionStartX, selectionEndX)
        val top = min(selectionStartY, selectionEndY)
        val right = max(selectionStartX, selectionEndX)
        val bottom = max(selectionStartY, selectionEndY)
            
            // Vẽ khung chọn
            val selectionPaint = Paint().apply {
                color = Color.RED
                style = Paint.Style.STROKE
                strokeWidth = 4f
                isAntiAlias = true
            }
            canvas.drawRect(left, top, right, bottom, selectionPaint)
            
            // Vẽ góc vuông
            val cornerSize = 20f
            val cornerPaint = Paint().apply {
                color = Color.RED
                style = Paint.Style.FILL
            }
            
            // Góc trên trái
            canvas.drawRect(left, top, left + cornerSize, top + 4f, cornerPaint)
            canvas.drawRect(left, top, left + 4f, top + cornerSize, cornerPaint)
            
            // Góc trên phải
            canvas.drawRect(right - cornerSize, top, right, top + 4f, cornerPaint)
            canvas.drawRect(right - 4f, top, right, top + cornerSize, cornerPaint)
            
            // Góc dưới trái
            canvas.drawRect(left, bottom - 4f, left + cornerSize, bottom, cornerPaint)
            canvas.drawRect(left, bottom - cornerSize, left + 4f, bottom, cornerPaint)
            
            // Góc dưới phải
            canvas.drawRect(right - cornerSize, bottom - 4f, right, bottom, cornerPaint)
            canvas.drawRect(right - 4f, bottom - cornerSize, right, bottom, cornerPaint)
            
            // Vẽ thông tin kích thước
            val width = right - left
            val height = bottom - top
            val sizeText = "${width.toInt()}x${height.toInt()}"
            
            val textPaint = Paint().apply {
                color = Color.WHITE
                textSize = 24f
                isAntiAlias = true
                style = Paint.Style.FILL
            }
            
            val textBounds = Rect()
            textPaint.getTextBounds(sizeText, 0, sizeText.length, textBounds)
            
            // Vẽ nền cho text
            val textBgPaint = Paint().apply {
                color = Color.parseColor("#CC000000")
                style = Paint.Style.FILL
            }
            val textPadding = 8f
            canvas.drawRect(
                left + 10f - textPadding,
                top - textBounds.height() - 10f - textPadding,
                left + 10f + textBounds.width() + textPadding,
                top - 10f + textPadding,
                textBgPaint
            )
            
            canvas.drawText(sizeText, left + 10f, top - 10f, textPaint)
        }
        
        // Vẽ các nút điều khiển
        drawSelectionControls(canvas)
    }
    
    /**
     * Vẽ các nút điều khiển chế độ chọn
     */
    private fun drawSelectionControls(canvas: Canvas) {
        // Tăng kích thước nút để dễ bấm, đặt ở phía trên (tránh tai thỏ/status bar)
        val buttonHeight = 72f
        val buttonWidth = 160f
        val margin = 20f
        val safeTop = (getTopSafeInset() + 20).toFloat()
        
        // Nút Capture (màu xanh) ở góc trên trái
        val captureY = safeTop
        captureButtonRect.set(margin, captureY, margin + buttonWidth, captureY + buttonHeight)
        
        val capturePaint = Paint().apply {
            color = Color.GREEN
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(captureButtonRect, 10f, 10f, capturePaint)
        
        val captureTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 18f
            isAntiAlias = true
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("📸 Capture", captureButtonRect.centerX(), captureButtonRect.centerY() + 8f, captureTextPaint)
        
        // Nút Cancel (màu đỏ)
        val cancelX = width - buttonWidth - margin
        val cancelY = safeTop
        cancelSelectionButtonRect.set(cancelX, cancelY, cancelX + buttonWidth, cancelY + buttonHeight)
        
        val cancelPaint = Paint().apply {
            color = Color.RED
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(cancelSelectionButtonRect, 10f, 10f, cancelPaint)
        
        val cancelTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 18f
            isAntiAlias = true
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("✖ Cancel", cancelSelectionButtonRect.centerX(), cancelSelectionButtonRect.centerY() + 8f, cancelTextPaint)
        
        // Vẽ hướng dẫn
        val instructionPaint = Paint().apply {
            color = Color.WHITE
            textSize = 20f
            isAntiAlias = true
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Kéo để chọn khung vuông", width / 2f, 100f, instructionPaint)
    }

    /**
     * Hiện dialog tìm kiếm hệ thống (AlertDialog + EditText) để dùng IME gốc của máy
     */
    private fun showSystemSearchDialog() {
        // Nếu đang chạy trong AccessibilityService, ưu tiên dùng TYPE_ACCESSIBILITY_OVERLAY
        ServiceManager.getAccessibilityService()?.let { svc ->
            try {
                val themedCtx = android.view.ContextThemeWrapper(svc, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                val container = LinearLayout(themedCtx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(32, 24, 32, 16)
                }
                val label = TextView(themedCtx).apply { text = "Nhập từ khoá tìm kiếm:" }
                container.addView(label)
                val et = EditText(themedCtx).apply {
                    hint = "Ví dụ: Login, Submit, ..."
                    inputType = InputType.TYPE_CLASS_TEXT
                    setText( if (searchInputText.isNotEmpty()) searchInputText else "" )
                    setSelection(text?.length ?: 0)
                }
                container.addView(et)
                val modeLabel = TextView(themedCtx).apply { text = "Chế độ tìm kiếm:" }
                container.addView(modeLabel)
                val group = RadioGroup(themedCtx).apply { orientation = LinearLayout.VERTICAL }
                val rbBoth = RadioButton(themedCtx).apply { text = "Cả Text + Description" }
                val rbText = RadioButton(themedCtx).apply { text = "Chỉ Text" }
                val rbDesc = RadioButton(themedCtx).apply { text = "Chỉ Description" }
                group.addView(rbBoth); group.addView(rbText); group.addView(rbDesc)
                when (searchInputMode) {
                    SearchMode.BOTH -> rbBoth.isChecked = true
                    SearchMode.TEXT -> rbText.isChecked = true
                    SearchMode.DESCRIPTION -> rbDesc.isChecked = true
                }
                container.addView(group)
                var chosenMode = searchInputMode
                group.setOnCheckedChangeListener { _, checkedId ->
                    chosenMode = when (checkedId) {
                        rbText.id -> SearchMode.TEXT
                        rbDesc.id -> SearchMode.DESCRIPTION
                        else -> SearchMode.BOTH
                    }
                }

                val dialog = AlertDialog.Builder(themedCtx)
                    .setTitle("Tìm kiếm element")
                    .setView(container)
                    .setPositiveButton("Tìm") { dlg, _ ->
                        val q = et.text?.toString()?.trim().orEmpty()
                        if (q.isNotEmpty()) {
                            reloadAndSearch(q, chosenMode)
                            searchInputText = q
                            searchInputMode = chosenMode
                        }
                        dlg.dismiss()
                    }
                    .setNeutralButton("Xoá") { dlg, _ ->
                        clearSearch(); dlg.dismiss()
                    }
                    .setNegativeButton("Hủy", null)
                    .create()

                try { dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) } catch (_: Exception) {}

                dialog.setOnShowListener {
                    try {
                        et.requestFocus()
                        val imm = themedCtx.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                        imm?.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                    } catch (_: Exception) { }
                }

                dialog.show()
                return
            } catch (_: Exception) {
                // Nếu cách này thất bại, fallback xuống nhánh overlay thường ở dưới
            }
        }

        // Không có AccessibilityService, dùng overlay chuẩn với quyền
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val canDraw = try { Settings.canDrawOverlays(context) } catch (_: Exception) { true }
            if (!canDraw) {
                try { Toast.makeText(context, "Cần cấp quyền: Overlay/Accessibility/Thông báo/Pin", Toast.LENGTH_LONG).show() } catch (_: Exception) {}
                openOverlayPermissionSettings()
                openAccessibilitySettings()
                openNotificationSettings()
                requestIgnoreBatteryOptimizations()
                return
            }
        }
        try {
            val container = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(32, 24, 32, 16)
            }

            val label = TextView(context).apply { text = "Nhập từ khoá tìm kiếm:" }
            container.addView(label)

            val et = EditText(context).apply {
                hint = "Ví dụ: Login, Submit, ..."
                inputType = InputType.TYPE_CLASS_TEXT
                setText( if (searchInputText.isNotEmpty()) searchInputText else "" )
                setSelection(text?.length ?: 0)
            }
            container.addView(et)

            val modeLabel = TextView(context).apply { text = "Chế độ tìm kiếm:" }
            container.addView(modeLabel)

            val group = RadioGroup(context).apply { orientation = LinearLayout.VERTICAL }
            val rbBoth = RadioButton(context).apply { text = "Cả Text + Description" }
            val rbText = RadioButton(context).apply { text = "Chỉ Text" }
            val rbDesc = RadioButton(context).apply { text = "Chỉ Description" }
            group.addView(rbBoth); group.addView(rbText); group.addView(rbDesc)
            when (searchInputMode) {
                SearchMode.BOTH -> rbBoth.isChecked = true
                SearchMode.TEXT -> rbText.isChecked = true
                SearchMode.DESCRIPTION -> rbDesc.isChecked = true
            }
            container.addView(group)

            var chosenMode = searchInputMode
            group.setOnCheckedChangeListener { _, checkedId ->
                chosenMode = when (checkedId) {
                    rbText.id -> SearchMode.TEXT
                    rbDesc.id -> SearchMode.DESCRIPTION
                    else -> SearchMode.BOTH
                }
            }

            val dialog = AlertDialog.Builder(context)
                .setTitle("Tìm kiếm element")
                .setView(container)
                .setPositiveButton("Tìm") { dlg, _ ->
                    val q = et.text?.toString()?.trim().orEmpty()
                    if (q.isNotEmpty()) {
                        reloadAndSearch(q, chosenMode)
                        // Lưu lại để lần sau fill sẵn
                        searchInputText = q
                        searchInputMode = chosenMode
                    }
                    dlg.dismiss()
                }
                .setNeutralButton("Xoá") { dlg, _ ->
                    clearSearch(); dlg.dismiss()
                }
                .setNegativeButton("Hủy", null)
                .create()

            // Chọn window type: ở nhánh này chỉ dùng overlay chuẩn vì không có service
            try {
                val canDraw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    try { Settings.canDrawOverlays(context) } catch (_: Exception) { false }
                } else true

                if (canDraw) {
                    dialog.window?.setType(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        else
                            WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
                    )
                }
            } catch (_: Exception) {}

            dialog.setOnShowListener {
                try {
                    et.requestFocus()
                    val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                    imm?.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                } catch (_: Exception) { }
            }

            dialog.show()
        } catch (_: Exception) {
            // Nếu dialog vẫn lỗi, thông báo quyền và mở settings
            try { Toast.makeText(context, "Không thể mở Quick Dialog. Hãy bật quyền Hiển thị trên ứng dụng khác.", Toast.LENGTH_LONG).show() } catch (_: Exception) {}
            openOverlayPermissionSettings()
            openAccessibilitySettings()
            openNotificationSettings()
            requestIgnoreBatteryOptimizations()
        }
    }

    // ===== Permission helpers =====
    fun openPermissionsWizard() {
        try { Toast.makeText(context, "Mở cài đặt cấp đầy đủ quyền (Overlay, Accessibility, Thông báo, Pin)", Toast.LENGTH_LONG).show() } catch (_: Exception) {}
        openOverlayPermissionSettings()
        openAccessibilitySettings()
        openNotificationSettings()
        requestIgnoreBatteryOptimizations()
    }

    private fun openOverlayPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } catch (_: Exception) {}
        }
    }

    private fun openAccessibilitySettings() {
        try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    private fun openNotificationSettings() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            } else {
                Intent("android.settings.APP_NOTIFICATION_SETTINGS").apply {
                    putExtra("app_package", context.packageName)
                    putExtra("app_uid", context.applicationInfo.uid)
                }
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    private fun requestIgnoreBatteryOptimizations() {
        try {
            val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as? PowerManager
            val pkg = context.packageName
            val ignoring = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) pm?.isIgnoringBatteryOptimizations(pkg) == true else true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !ignoring) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$pkg")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        } catch (_: Exception) {}
    }

    /**
     * Vẽ ô input tìm kiếm
     */
    // Đã bỏ vẽ ô input tìm kiếm (chuyển sang dialog hệ thống)

    /**
     * Vẽ nút điều hướng tìm kiếm
     */
    // Đã bỏ vẽ nút điều hướng tìm kiếm (Next/Prev/Clear)

    /**
     * Vẽ thông tin tìm kiếm
     */
    // Đã bỏ vẽ ô thông tin tìm kiếm (info bar)


    // Đã bỏ vẽ các nút phụ

    // Đã bỏ Test All & Re-run

    // Đã bỏ lưu/reload cấu hình Re-run

    // Đã bỏ load cấu hình từ SharedPreferences cho 2 tính năng này
    
    /**
     * Điều chỉnh bounds để chính xác hơn - tính đúng tai thỏ và safe area
     */
    private fun adjustBoundsForAccuracy(bounds: Rect): Rect {
        // Lấy top safe inset (bao gồm cả tai thỏ và status bar)
        val topSafeInset = getTopSafeInset()
        
        val adjustedRect = Rect(
            bounds.left,
            (bounds.top - topSafeInset).toInt(),
            bounds.right,
            (bounds.bottom - topSafeInset).toInt()
        )
        
        // Debug log để theo dõi việc điều chỉnh tọa độ
        Log.d(TAG, "🔧 adjustBoundsForAccuracy:")
        Log.d(TAG, "  - Original: $bounds")
        Log.d(TAG, "  - TopSafeInset: $topSafeInset")
        Log.d(TAG, "  - Adjusted: $adjustedRect")
        
        return adjustedRect
    }
    
    /**
     * Lấy chiều cao status bar chính xác
     */
    private fun getStatusBarHeight(): Int {
        var result = 0
        val resourceId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        if (resourceId > 0) {
            result = context.resources.getDimensionPixelSize(resourceId)
        }
        // Fallback nếu không lấy được
        if (result == 0) {
            result = 60 // Ước tính
        }
        return result
    }

    // Cache inset động, cập nhật qua WindowInsets listener và khi attach vào window
    private var topSafeInsetCached: Int = -1
    
    /**
     * Force refresh top safe inset cache
     */
    private fun refreshTopSafeInset() {
        topSafeInsetCached = -1
        val newValue = getTopSafeInset()
        Log.d(TAG, "Refreshed topSafeInset: $newValue")
    }
    private var viewOffsetXOnScreen: Int = 0
    private var viewOffsetYOnScreen: Int = 0

    /**
     * Cho phép service/overlay truyền vào inset đã tính sẵn (ví dụ từ WindowManager.currentWindowMetrics)
     */
    fun setExternalTopInset(inset: Int) {
        if (inset > 0) {
            Log.d(TAG, "🔧 setExternalTopInset: $inset")
            topSafeInsetCached = inset
            try { requestLayout() } catch (_: Exception) {}
            try { invalidate() } catch (_: Exception) {}
        } else {
            Log.d(TAG, "🔧 setExternalTopInset: invalid inset $inset, ignoring")
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Cập nhật gốc toạ độ thực tế của View trên màn hình
        updateViewOriginFromLocation()
        try {
            // Lắng nghe insets để cập nhật động khi xoay màn hình/thanh trạng thái thay đổi
            setOnApplyWindowInsetsListener { _, insets ->
                try {
                    val top = if (android.os.Build.VERSION.SDK_INT >= 30) {
                        insets.getInsets(android.view.WindowInsets.Type.statusBars()).top
                    } else {
                        @Suppress("DEPRECATION")
                        insets.systemWindowInsetTop
                    }
                    val cutoutTop = if (android.os.Build.VERSION.SDK_INT >= 28) insets.displayCutout?.safeInsetTop ?: 0 else 0
                    val value = max(top, cutoutTop)
                    if (value > 0) topSafeInsetCached = value
                } catch (_: Exception) { }
                insets
            }
            requestApplyInsets()
        } catch (_: Exception) { }

        // Nếu chưa có insets, lấy từ WindowMetrics (API 30+)
        if (topSafeInsetCached <= 0 && android.os.Build.VERSION.SDK_INT >= 30) {
            try {
                val wm = context.getSystemService(android.view.WindowManager::class.java)
                val wi = wm?.currentWindowMetrics?.windowInsets
                if (wi != null) {
                    val top = wi.getInsets(android.view.WindowInsets.Type.statusBars()).top
                    val cutoutTop = wi.displayCutout?.safeInsetTop ?: 0
                    topSafeInsetCached = kotlin.math.max(top, cutoutTop)
                }
            } catch (_: Exception) { }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateViewOriginFromLocation()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) updateViewOriginFromLocation()
    }

    private fun updateViewOriginFromLocation() {
        try {
            val loc = IntArray(2)
            getLocationOnScreen(loc)
            val x = loc[0]
            val y = loc[1]
            var changed = false
            if (x >= 0 && abs(viewOffsetXOnScreen - x) > 1) { viewOffsetXOnScreen = x; changed = true }
            if (y >= 0 && abs(viewOffsetYOnScreen - y) > 1) { viewOffsetYOnScreen = y; changed = true }
            
            // Debug log để theo dõi view offset
            Log.d(TAG, "🔧 updateViewOriginFromLocation: x=$x, y=$y, viewOffset=($viewOffsetXOnScreen, $viewOffsetYOnScreen)")
            
            if (changed) { 
                Log.d(TAG, "🔧 View offset changed, invalidating")
                try { invalidate() } catch (_: Exception) {} 
            }
        } catch (e: Exception) { 
            Log.e(TAG, "🔧 Error updating view origin: ${e.message}")
        }
    }

    /**
     * Lấy top inset an toàn có tính đến tai thỏ (display cutout) và status bar.
     * Ưu tiên giá trị cache từ WindowInsets; nếu chưa có, thử đọc trực tiếp; cuối cùng fallback status bar height.
     */
    private fun getTopSafeInset(): Int {
        if (topSafeInsetCached >= 0) {
            Log.d(TAG, "Using cached topSafeInset: $topSafeInsetCached")
            return topSafeInsetCached
        }
        
        try {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                val insets = this.rootWindowInsets
                val cutoutTop = insets?.displayCutout?.safeInsetTop ?: 0
                val sbTop = if (android.os.Build.VERSION.SDK_INT >= 30) {
                    insets?.getInsets(android.view.WindowInsets.Type.statusBars())?.top ?: 0
                } else {
                    @Suppress("DEPRECATION")
                    insets?.systemWindowInsetTop ?: 0
                }
                val value = kotlin.math.max(cutoutTop, sbTop)
                Log.d(TAG, "Calculated topSafeInset - cutoutTop: $cutoutTop, sbTop: $sbTop, final: $value")
                if (value > 0) {
                    topSafeInsetCached = value
                    return value
                }
            } else {
                val insets = this.rootWindowInsets
                if (insets != null) {
                    @Suppress("DEPRECATION")
                    val value = insets.systemWindowInsetTop
                    Log.d(TAG, "Legacy topSafeInset: $value")
                    if (value > 0) {
                        topSafeInsetCached = value
                        return value
                    }
                }
            }
        } catch (_: Exception) { }

        if (android.os.Build.VERSION.SDK_INT >= 30) {
            try {
                val wm = context.getSystemService(android.view.WindowManager::class.java)
                val wi = wm?.currentWindowMetrics?.windowInsets
                if (wi != null) {
                    val top = wi.getInsets(android.view.WindowInsets.Type.statusBars()).top
                    val cutoutTop = wi.displayCutout?.safeInsetTop ?: 0
                    val value = max(top, cutoutTop)
                    if (value > 0) {
                        topSafeInsetCached = value
                        return value
                    }
                }
            } catch (_: Exception) { }
        }

        // Fallback cuối cùng
        val fallback = getStatusBarHeight()
        topSafeInsetCached = fallback
        return fallback
    }

    /**
     * Xây XPath đầy đủ sử dụng logic giống ViewTreeCache.kt để đảm bảo tính nhất quán
     */
    private fun buildFullXPath(node: CachedNode): String {
        return try {
            // Sử dụng XPathUtils.getAccurateXPath để đảm bảo logic giống ViewTreeCache.kt
            XPathUtils.getAccurateXPath(node, parentMap)
        } catch (e: Exception) {
            Log.w(TAG, "Lỗi buildFullXPath: ${e.message}")
            // Fallback sang XPath đơn giản
            try { XPathUtils.getSimpleFullXPath(node, parentMap) } catch (_: Exception) { "" }
        }
    }
    
    /**
     * Tìm node bằng XPath từ root
     */
    private fun findNodeByXPath(root: AccessibilityNodeInfo, xpath: String): AccessibilityNodeInfo? {
        return try {
            val segments = xpath.split('/')
                .filter { it.isNotBlank() }
                .map {
                    val name = it.substringBefore('[')
                    val idx = it.substringAfter('[', missingDelimiterValue = "0").substringBefore(']').toIntOrNull() ?: 0
                    name to idx
                }
            
            var current: AccessibilityNodeInfo? = root
            var isRoot = true
            
            for ((classSimple, index) in segments) {
                if (current == null) return null
                
                val matches = mutableListOf<AccessibilityNodeInfo>()
                for (i in 0 until current.childCount) {
                    val child = current.getChild(i)
                    if (child != null) {
                        val simple = (child.className?.toString() ?: "").substringAfterLast('.')
                        if (simple == classSimple) {
                            matches.add(child)
                        } else {
                            child.recycle()
                        }
                    }
                }
                
                if (!isRoot) current?.recycle()
                
                if (index < 0 || index >= matches.size) {
                    matches.forEach { it.recycle() }
                    return null
                }
                
                current = matches[index]
                for (i in matches.indices) {
                    if (i != index) matches[i].recycle()
                }
                isRoot = false
            }
            
            current
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi findNodeByXPath: ${e.message}")
            null
        }
    }
    
    /**
     * Thực hiện click node
     */
    private fun performNodeClick(node: AccessibilityNodeInfo): Boolean {
        return try {
            // Thử click trực tiếp
            if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                Log.d(TAG, "Node click thành công")
                return true
            }
            
            // Thử click parent nếu node không clickable
            val parent = node.parent
            if (parent != null && parent.isClickable) {
                val success = parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                parent.recycle()
                if (success) {
                    Log.d(TAG, "Parent click thành công")
                    return true
                }
            }
            
            // Fallback: click bằng tọa độ
            val bounds = android.graphics.Rect()
            node.getBoundsInScreen(bounds)
            val centerX = bounds.centerX().toFloat()
            val centerY = bounds.centerY().toFloat()
            
            if (preferShellInteraction) {
                performShellTapAsync(centerX, centerY, null)
                Log.d(TAG, "Shell tap fallback async")
                return true
            }

            elementSelector.performTap(centerX, centerY)
            Log.d(TAG, "Accessibility tap fallback đã thực hiện")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi performNodeClick", e)
            false
        }
    }
    
    /**
     * Thực hiện shell double tap (async để tránh ANR)
     */
    private fun performShellDoubleTap(x: Float, y: Float): Boolean {
        // Chạy double tap trong background thread để tránh ANR
        Thread {
            try {
                val ok1 = performShellTap(x, y)
                if (!ok1) return@Thread
                
                // Sử dụng Handler thay vì Thread.sleep để tránh block
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    performShellTap(x, y)
                }, 120)
            } catch (e: Exception) {
                Log.e(TAG, "Lỗi performShellDoubleTap", e)
            }
        }.start()
        
        return true // Trả về true ngay để không block UI
    }

    /**
     * Test XPath cho element - được gọi từ dialog
     */
    private fun testXPathForElement(element: CachedNode): Boolean {
        return try {
            val service = getCachedService()
            if (service == null) {
                Log.w(TAG, "Service không khả dụng cho XPath test")
                return false
            }
            
            val root = service.rootInActiveWindow
            if (root == null) {
                Log.w(TAG, "Root node không khả dụng cho XPath test")
                return false
            }
            
            // Thử Full XPath trước
            val fullXPath = buildFullXPath(element)
            Log.d(TAG, "Testing Full XPath: $fullXPath")
            
            var foundNode = findNodeByXPath(root, fullXPath)
            if (foundNode != null) {
                val success = performNodeClick(foundNode)
                foundNode.recycle()
                if (success) {
                    Log.d(TAG, "Full XPath click thành công")
                    return true
                }
            }
            
            // Thử Basic XPath nếu Full XPath thất bại
            val basicXPath = XPathUtils.getNodeXPath(element, parentMap)
            Log.d(TAG, "Testing Basic XPath: $basicXPath")
            
            foundNode = findNodeByXPath(root, basicXPath)
            if (foundNode != null) {
                val success = performNodeClick(foundNode)
                foundNode.recycle()
                if (success) {
                    Log.d(TAG, "Basic XPath click thành công")
                    return true
                }
            }
            
            // Thử XPath gần đúng (fuzzy matching)
            val fuzzyXPath = findFuzzyXPath(root, element)
            if (fuzzyXPath != null) {
                Log.d(TAG, "Testing Fuzzy XPath: $fuzzyXPath")
                foundNode = findNodeByXPath(root, fuzzyXPath)
                if (foundNode != null) {
                    val success = performNodeClick(foundNode)
                    foundNode.recycle()
                    if (success) {
                        Log.d(TAG, "Fuzzy XPath click thành công")
                        return true
                    }
                }
            }
            
            // Fallback: thử click bằng tọa độ
            val bounds = element.boundsInScreen
            val centerX = bounds.centerX().toFloat()
            val centerY = bounds.centerY().toFloat()
            
            if (preferShellInteraction) {
                performShellTapAsync(centerX, centerY, null)
                Log.d(TAG, "XPath fallback shell tap async")
                return true
            }
            
            elementSelector.performTap(centerX, centerY)
            Log.d(TAG, "XPath fallback accessibility tap đã thực hiện")
            true
            
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi XPath test", e)
            false
        }
    }

    /**
     * Tìm XPath gần đúng bằng cách so sánh với element hiện tại
     */
    private fun findFuzzyXPath(root: AccessibilityNodeInfo, targetElement: CachedNode): String? {
        return try {
        val targetBounds = targetElement.boundsInScreen
        val targetClass = targetElement.className?.substringAfterLast('.') ?: ""
            
            // Tìm tất cả nodes có class giống và vị trí gần
            val candidates = mutableListOf<Pair<AccessibilityNodeInfo, String>>()
            collectFuzzyCandidates(root, targetClass, targetBounds, candidates, "")
            
            // Sắp xếp theo độ tương đồng
            val scored = candidates.map { (node, xpath) ->
                val score = calculateSimilarityScore(node, targetElement)
                Triple(node, xpath, score)
            }.sortedByDescending { it.third }
            
            // Lấy XPath có điểm cao nhất
            val best = scored.firstOrNull()
            if (best != null && best.third > 0.7f) {
                best.first.recycle()
                best.second
            } else {
                scored.forEach { it.first.recycle() }
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi findFuzzyXPath", e)
            null
        }
    }
    
    /**
     * Thu thập các node ứng viên cho fuzzy matching
     */
    private fun collectFuzzyCandidates(
        node: AccessibilityNodeInfo, 
        targetClass: String, 
        targetBounds: android.graphics.Rect,
        candidates: MutableList<Pair<AccessibilityNodeInfo, String>>,
        currentPath: String
    ) {
        try {
            val nodeClass = (node.className?.toString() ?: "").substringAfterLast('.')
            val nodeBounds = android.graphics.Rect()
            node.getBoundsInScreen(nodeBounds)
            
            // Kiểm tra nếu class giống và vị trí gần
            if (nodeClass == targetClass && isNearby(nodeBounds, targetBounds)) {
                val newPath = if (currentPath.isEmpty()) nodeClass else "$currentPath/$nodeClass"
                candidates.add(Pair(AccessibilityNodeInfo.obtain(node), newPath))
            }
            
            // Duyệt con
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    val childPath = if (currentPath.isEmpty()) nodeClass else "$currentPath/$nodeClass"
                    collectFuzzyCandidates(child, targetClass, targetBounds, candidates, childPath)
                    child.recycle()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Lỗi collectFuzzyCandidates", e)
        }
    }
    
    /**
     * Kiểm tra 2 bounds có gần nhau không
     */
    private fun isNearby(bounds1: android.graphics.Rect, bounds2: android.graphics.Rect): Boolean {
        val threshold = 50 // 50px
        return abs(bounds1.centerX() - bounds2.centerX()) < threshold &&
               abs(bounds1.centerY() - bounds2.centerY()) < threshold
    }
    
    /**
     * Tính điểm tương đồng giữa node và target element
     */
    private fun calculateSimilarityScore(node: AccessibilityNodeInfo, target: CachedNode): Float {
        var score = 0.0f
        
        // So sánh class
        val nodeClass = (node.className?.toString() ?: "").substringAfterLast('.')
        val targetClass = target.className?.substringAfterLast('.') ?: ""
        if (nodeClass == targetClass) score += 0.3f
        
        // So sánh text
        val nodeText = node.text?.toString() ?: ""
        val targetText = target.text ?: ""
        if (nodeText == targetText && nodeText.isNotEmpty()) score += 0.4f
        
        // So sánh description
        val nodeDesc = node.contentDescription?.toString() ?: ""
        val targetDesc = target.contentDescription ?: ""
        if (nodeDesc == targetDesc && nodeDesc.isNotEmpty()) score += 0.3f
        
        return score
    }

    /**
     * Tương tác qua shell cmd (yêu cầu quyền execute shell): input tap x y
     */
    private fun performShellTap(x: Float, y: Float): Boolean {
        return try {
            val cmd = "input tap ${x.toInt()} ${y.toInt()}"
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
            val exitCode = proc.waitFor()
            val ok = exitCode == 0
            if (!ok) Log.w(TAG, "Shell tap thất bại, exit=$exitCode")
            ok
        } catch (e: Exception) {
            Log.w(TAG, "Không thể thực thi shell tap: ${e.message}")
            false
        }
    }

    // Chạy tap shell ở background, post kết quả về UI thread
    private fun performShellTapAsync(x: Float, y: Float, onComplete: ((Boolean) -> Unit)? = null): Boolean {
        Thread {
            val ok = performShellTap(x, y)
            try {
                post { onComplete?.invoke(ok) }
            } catch (_: Exception) { }
        }.start()
        return true
    }

    // ĐÃ BỎ: performShellInputText() không còn dùng (đã có trong BaseAppInteraction)

    /**
     * Vuốt qua shell: input swipe x1 y1 x2 y2 durationMs
     */
    private fun performShellSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 200L): Boolean {
        return try {
            val cmd = "input swipe ${x1.toInt()} ${y1.toInt()} ${x2.toInt()} ${y2.toInt()} ${durationMs}"
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
            val exitCode = proc.waitFor()
            val ok = exitCode == 0
            if (!ok) Log.w(TAG, "Shell swipe thất bại, exit=$exitCode")
            ok
        } catch (e: Exception) {
            Log.w(TAG, "Không thể thực thi swipe: ${e.message}")
            false
        }
    }

    // Chạy swipe shell ở background, post kết quả về UI thread
    private fun performShellSwipeAsync(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 200L, onComplete: ((Boolean) -> Unit)? = null): Boolean {
        Thread {
            val ok = performShellSwipe(x1, y1, x2, y2, durationMs)
            try {
                post { onComplete?.invoke(ok) }
            } catch (_: Exception) { }
        }.start()
        return true
    }

    // ĐÃ BỎ: performShellKeyEvent() không còn dùng (đã có trong BaseAppInteraction)

    /**
     * Chụp ảnh màn hình qua shell và lưu file PNG. Trả về đường dẫn file hoặc rỗng nếu lỗi
     */
    private fun performShellScreencap(outputPath: String): String {
        return try {
            val cmd = "screencap -p $outputPath"
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
            val exitCode = proc.waitFor()
            if (exitCode == 0) outputPath else ""
        } catch (e: Exception) {
            Log.w(TAG, "Không thể screencap: ${e.message}")
            ""
        }
    }

    /**
     * Chụp và lưu ảnh toàn màn hình vào thư mục screens
     */
    fun captureFullScreenPng(): String {
        val dir = context.getExternalFilesDir("screens")
        if (dir == null) {
            Log.w(TAG, "externalFilesDir null")
            return ""
        }
        if (!dir.exists()) dir.mkdirs()
        val filePath = java.io.File(dir, "screen_${System.currentTimeMillis()}.png").absolutePath
        val path = performShellScreencap(filePath)
        if (path.isNotEmpty()) {
            Log.d(TAG, "Đã lưu screencap: $path")
            try { Toast.makeText(context, "Đã lưu screencap: $path", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
        }
        return path
    }

    /**
     * Chụp, cắt vùng theo toạ độ view (sẽ chuyển sang screen) và lưu file
     */
    fun captureRegionToFile(viewLeft: Int, viewTop: Int, viewRight: Int, viewBottom: Int): String {
        val full = captureFullScreenPng()
        if (full.isEmpty()) return ""
        return try {
            val bmp = android.graphics.BitmapFactory.decodeFile(full) ?: return ""
            val (sx, sy) = toScreenPoint(viewLeft.toFloat(), viewTop.toFloat())
            val (ex, ey) = toScreenPoint(viewRight.toFloat(), viewBottom.toFloat())
            val left = sx.toInt().coerceAtLeast(0)
            val top = sy.toInt().coerceAtLeast(0)
            val width = (ex - sx).toInt().coerceAtLeast(1)
            val height = (ey - sy).toInt().coerceAtLeast(1)
            val cropped = android.graphics.Bitmap.createBitmap(bmp, left.coerceAtMost(bmp.width - 1), top.coerceAtMost(bmp.height - 1), width.coerceAtMost(bmp.width - left), height.coerceAtMost(bmp.height - top))
            val dir = context.getExternalFilesDir("screens")
            if (dir == null) return ""
            if (!dir.exists()) dir.mkdirs()
            val outFile = java.io.File(dir, "region_${System.currentTimeMillis()}.png")
            java.io.FileOutputStream(outFile).use { fos ->
                cropped.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos)
            }
            Log.d(TAG, "Đã lưu region: ${outFile.absolutePath}")
            try { Toast.makeText(context, "Đã lưu region: ${outFile.absolutePath}", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
            outFile.absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "captureRegionToFile lỗi: ${e.message}")
            ""
        }
    }

    /**
     * Chụp theo element (bounds màn hình), cắt và lưu file
     */
    fun captureElementToFile(element: CachedNode): String {
        val b = element.boundsInScreen
        val statusBar = getTopSafeInset()
        val left = b.left
        val top = b.top - statusBar
        val right = b.right
        val bottom = b.bottom - statusBar
        return captureRegionToFile(left, top, right, bottom)
    }

    // Kết quả match template
    private data class TemplateMatchResult(
        val found: Boolean,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val score: Double,
        val debugImagePath: String?
    )

    /**
     * Chụp full màn hình rồi match template bằng Bitmap matching. Nếu match và autoTap=true thì tự tap trung tâm.
     */
    fun captureAndMatchTemplate(templatePngPath: String, threshold: Double = 0.85, autoTap: Boolean = true): Boolean {
        // Chạy template matching trong background thread để tránh ANR
        Thread {
            try {
                val screenPath = captureFullScreenPng()
                if (screenPath.isEmpty()) return@Thread
                
                val result = tryMatchTemplate(screenPath, templatePngPath, threshold)
                if (result?.found == true) {
                    Log.d(TAG, "Match thành công tại (${result.x},${result.y}) size ${result.width}x${result.height} score=${"%.3f".format(result.score)}")
                    
                    // Cập nhật UI trên main thread
                    post {
                        try { Toast.makeText(context, "Match OK: ${result.score}", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                        
                        if (autoTap) {
                            val cx = (result.x + result.width / 2f)
                            val cy = (result.y + result.height / 2f)
                            if (preferShellInteraction) {
                                performShellTapAsync(cx, cy) { ok ->
                                    if (!ok) elementSelector.performTap(cx, cy)
                                }
                            } else {
                                elementSelector.performTap(cx, cy)
                            }
                        }
                    }
                } else {
                    Log.d(TAG, "Không match template (threshold=$threshold)")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Lỗi captureAndMatchTemplate", e)
            }
        }.start()
        
        return true // Trả về true ngay để không block UI
    }

    /**
     * Match template bằng Bitmap matching
     */
    private fun tryMatchTemplate(screenPath: String, templatePath: String, threshold: Double): TemplateMatchResult? {
        return tryMatchTemplateBitmap(screenPath, templatePath, threshold)
    }

    /**
     * Fallback: so khớp ảnh thuần Bitmap (đơn giản, chậm hơn). Trả về vị trí tốt nhất theo SSIM gần đúng.
     */
    private fun tryMatchTemplateBitmap(screenPath: String, templatePath: String, threshold: Double): TemplateMatchResult? {
        val screen = android.graphics.BitmapFactory.decodeFile(screenPath) ?: return null
        val templ = android.graphics.BitmapFactory.decodeFile(templatePath) ?: return null
        if (templ.width > screen.width || templ.height > screen.height) return null
        // Downscale để tăng tốc nếu ảnh lớn
        val maxDim = 800
        val scaleS = max(1.0, max(screen.width, screen.height) / maxDim.toDouble())
        val scaleT = max(1.0, max(templ.width, templ.height) / maxDim.toDouble())
        val scale = max(scaleS, scaleT)
        val sBmp = if (scale > 1.0) android.graphics.Bitmap.createScaledBitmap(screen, (screen.width/scale).toInt(), (screen.height/scale).toInt(), true) else screen
        val tBmp = if (scale > 1.0) android.graphics.Bitmap.createScaledBitmap(templ, (templ.width/scale).toInt(), (templ.height/scale).toInt(), true) else templ
        val sW = sBmp.width; val sH = sBmp.height
        val tW = tBmp.width; val tH = tBmp.height
        val sPixels = IntArray(sW * sH)
        val tPixels = IntArray(tW * tH)
        sBmp.getPixels(sPixels, 0, sW, 0, 0, sW, sH)
        tBmp.getPixels(tPixels, 0, tW, 0, 0, tW, tH)
        fun lum(c: Int): Int {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            return (0.299*r + 0.587*g + 0.114*b).toInt()
        }
        val tMean = tPixels.asSequence().map { lum(it) }.average()
        var bestScore = -1.0
        var bestX = 0
        var bestY = 0
        // Normalized cross-correlation với OPTIMIZATION
        val tNorm = kotlin.math.sqrt(tPixels.asSequence().map { val d = lum(it) - tMean; (d*d).toDouble() }.sum().coerceAtLeast(1e-6))
        
        // OPTIMIZATION 1: Stride sampling để giảm số vị trí cần check (tăng tốc 4x)
        val stride = if (tW * tH > 10000) 2 else 1 // Template lớn -> stride 2
        
        for (y in 0..(sH - tH) step stride) {
            // OPTIMIZATION 2: Early termination nếu đã tìm thấy match tốt
            if (bestScore > 0.95) break
            
            for (x in 0..(sW - tW) step stride) {
                var sMean = 0.0
                var count = 0
                // Tính mean của patch S
                var idxS = y*sW + x
                for (j in 0 until tH) {
                    var idxRow = idxS
                    for (i in 0 until tW) {
                        sMean += lum(sPixels[idxRow])
                        idxRow++
                        count++
                    }
                    idxS += sW
                }
                sMean /= count
                // NCC
                var numerator = 0.0
                var denomPart = 0.0
                idxS = y*sW + x
                var idxT = 0
                for (j in 0 until tH) {
                    var rowS = idxS
                    for (i in 0 until tW) {
                        val sv = lum(sPixels[rowS]) - sMean
                        val tv = lum(tPixels[idxT]) - tMean
                        numerator += sv * tv
                        denomPart += sv * sv
                        rowS++; idxT++
                    }
                    idxS += sW
                }
                val denom = kotlin.math.sqrt(denomPart.coerceAtLeast(1e-6)) * tNorm
                val score = if (denom == 0.0) -1.0 else numerator / denom
                if (score > bestScore) {
                    bestScore = score; bestX = x; bestY = y
                }
            }
        }
        val found = bestScore >= threshold
        // Chuyển toạ độ về kích thước gốc nếu có scale
        val scaleF = scale.toFloat()
        val x0 = (bestX * scaleF).toInt()
        val y0 = (bestY * scaleF).toInt()
        val w0 = (tW * scaleF).toInt()
        val h0 = (tH * scaleF).toInt()
        val debugPath = if (found) drawDebugRectOnBitmap(screen, x0, y0, w0, h0) else null
        return TemplateMatchResult(found, x0, y0, w0, h0, bestScore, debugPath)
    }

    private fun drawDebugRectOnBitmap(screenBmp: android.graphics.Bitmap, x: Int, y: Int, w: Int, h: Int): String? {
        return try {
            val dbg = screenBmp.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
            val c = android.graphics.Canvas(dbg)
            val p = android.graphics.Paint().apply {
                color = android.graphics.Color.RED
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 4f
            }
            c.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), p)
            val dir = context.getExternalFilesDir("screens") ?: return null
            if (!dir.exists()) dir.mkdirs()
            val outFile = java.io.File(dir, "match_${System.currentTimeMillis()}.png")
            java.io.FileOutputStream(outFile).use { fos ->
                dbg.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos)
            }
            Log.d(TAG, "Đã lưu debug match: ${outFile.absolutePath}")
            outFile.absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "drawDebugRectOnBitmap lỗi: ${e.message}")
            null
        }
    }
}
