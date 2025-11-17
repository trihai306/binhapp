package com.tencongty.autobottiktok.ui

import android.content.Context
import android.graphics.*
import android.util.Log
import android.widget.Toast
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.ClipData
import android.view.WindowManager
import com.tencongty.autobottiktok.core.CachedNode
import com.tencongty.autobottiktok.manager.ServiceManager
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.core.BaseAppInteraction
import kotlin.math.min
import kotlin.math.max
// Đã bỏ ScriptManager

/**
 * Tiện ích vẽ UI và controls
 */
class UIHelpers(private val context: Context) {
    
    companion object {
        private const val TAG = "UIHelpers"
    }
    
    // Paint cho số thứ tự - cải thiện
    val numberPaint = Paint().apply {
        isAntiAlias = true
        color = Color.WHITE
        textSize = 36f
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
        setShadowLayer(4f, 2f, 2f, Color.BLACK)
        isFakeBoldText = true
    }
    
    // Paint cho nút đóng
    val closeButtonPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
        color = Color.parseColor("#FF4444")
    }
    
    // Paint cho viền nút đóng
    val closeButtonBorderPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.WHITE
    }
    
    // Paint cho viền ngoài nút đóng
    val outerBorderPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.parseColor("#80FFFFFF")
    }
    
    /**
     * Vẽ số thứ tự ở giữa element với visual indicators nâng cao
     */
    fun drawElementNumber(canvas: Canvas, element: CachedNode, index: Int, bounds: Rect, validation: ElementValidation) {
        // Tính toán vị trí chính xác
        val centerX = bounds.centerX().toFloat()
        val centerY = bounds.centerY().toFloat()
        
        // Kích thước nền số dựa trên kích thước element và độ tin cậy
        val elementSize = min(bounds.width(), bounds.height())
        val baseRadius = when {
            elementSize < 50 -> 16f
            elementSize < 100 -> 20f
            elementSize < 200 -> 24f
            else -> 28f
        }
        
        // Điều chỉnh kích thước số dựa trên confidence score
        val numberRadius = (baseRadius * validation.confidence).toFloat()
        
        // Vẽ số thứ tự với vị trí text chính xác
        val numberText = (index + 1).toString()
        
        // Tính toán vị trí text chính xác - căn giữa hoàn hảo
        val textBounds = Rect()
        numberPaint.getTextBounds(numberText, 0, numberText.length, textBounds)
        
        // Sử dụng FontMetrics để căn giữa chính xác hơn
        val fontMetrics = numberPaint.fontMetrics
        val textY = centerY - (fontMetrics.ascent + fontMetrics.descent) / 2f
        
        // Chọn màu background dựa trên element type và confidence
        val backgroundColor = getElementTypeColor(validation.elementType, validation.confidence)
        val circleRadius = 25f + (validation.confidence * 10f) // Kích thước dựa trên confidence
        
        val backgroundPaint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.FILL
            color = backgroundColor
        }
        
        // Vẽ background với hiệu ứng gradient nếu confidence cao
        if (validation.confidence > 0.8f) {
            drawGradientBackground(canvas, centerX, centerY, circleRadius, backgroundColor)
        } else {
            canvas.drawCircle(centerX, centerY, circleRadius, backgroundPaint)
        }
        
        // Vẽ border dựa trên element type
        drawElementTypeBorder(canvas, centerX, centerY, circleRadius, validation.elementType)
        
        // Vẽ icon element type nếu có
        drawElementTypeIcon(canvas, centerX, centerY, validation.elementType)

        // Vẽ text chính với màu tương ứng
        val textColor = getTextColorForElementType(validation.elementType)
        val textPaint = Paint(numberPaint).apply { color = textColor }
        canvas.drawText(numberText, centerX, textY, textPaint)
        
        // Vẽ confidence indicator (chấm nhỏ)
        if (validation.confidence > 0.7f) {
            drawConfidenceIndicator(canvas, centerX, centerY, circleRadius, validation.confidence)
        }
        
        // Log thông tin chi tiết element
        Log.d(TAG, "Drawn element ${index + 1} at center($centerX, $centerY) textY=$textY")
        Log.d(TAG, "  FontMetrics: ascent=${fontMetrics.ascent}, descent=${fontMetrics.descent}")
        Log.d(TAG, "  TextBounds: ${textBounds.toShortString()}")
        Log.d(TAG, "  Confidence: ${validation.confidence}")
        
        // Log thông tin đầy đủ của element
        Log.d(TAG, "📋 Element ${index + 1} Details:")
        Log.d(TAG, "  - Class: ${element.className}")
        Log.d(TAG, "  - Text: '${element.text}'")
        Log.d(TAG, "  - Content Description: '${element.contentDescription}'")
        Log.d(TAG, "  - Resource ID: '${element.viewIdResourceName}'")
        Log.d(TAG, "  - Bounds: [${bounds.left},${bounds.top}][${bounds.right},${bounds.bottom}]")
        Log.d(TAG, "  - Center: ($centerX, $centerY)")
        Log.d(TAG, "  - Clickable: ${element.isClickable}")
        Log.d(TAG, "  - Editable: ${element.isEditable}")
        Log.d(TAG, "  - Enabled: ${element.isEnabled}")
        Log.d(TAG, "  - Focusable: ${element.isFocusable}")
        Log.d(TAG, "  - Visible: ${element.isVisibleToUser}")
        Log.d(TAG, "  - Scrollable: ${element.isScrollable}")
        Log.d(TAG, "  - Checked: ${element.isChecked}")
        Log.d(TAG, "  - Child Count: ${element.children.size}")
        
        // Tạo XPath đơn giản cho element - chỉ index và class
        val xpath = generateElementXPath(element)
        val detailedXpath = generateDetailedXPath(element)
        
        Log.d(TAG, "  - XPath (Simple): $xpath")
        Log.d(TAG, "  - XPath (Detailed): $detailedXpath")
        
        // Log XPath đầy đủ từ root đến element (không cắt khoảng)
        Log.d(TAG, "🎯 FULL XPATH FOR ELEMENT ${index + 1}:")
        Log.d(TAG, "   Complete Path: $xpath")
        Log.d(TAG, "   Detailed Path: $detailedXpath")
        Log.d(TAG, "   Target Class: ${element.className}")
        Log.d(TAG, "   Target Resource ID: ${element.viewIdResourceName ?: "None"}")
    }

    /**
     * Tạo XPath đầy đủ cho CachedNode - từ root xuống element với tất cả node cha
     * Sử dụng logic tương tự như ViewTreeCache.getNodeXPath
     */
    private fun generateElementXPath(element: CachedNode): String {
        return try {
            // Lấy root node từ ViewTreeCache
            val rootNode = com.tencongty.autobottiktok.core.ViewTreeCache.getLatestCachedTree()
            if (rootNode == null) {
                Log.d(TAG, "❌ Root node is null")
                val className = element.className?.substringAfterLast('.') ?: "Unknown"
                return "/$className[1]"
            }
            
            Log.d(TAG, "🔍 Root node found: ${rootNode.className}")
            Log.d(TAG, "🎯 Target element: ${element.className}, bounds: ${element.boundsInScreen}")
            
            // Tạo parent map để tra cứu node cha (sử dụng boundsInScreen làm key)
            val parentMap = mutableMapOf<String, CachedNode>()
            buildParentMapWithBounds(rootNode, parentMap)
            
            Log.d(TAG, "📊 Parent map size: ${parentMap.size}")
            
            // Tạo XPath từ element lên root
            val pathSegments = mutableListOf<String>()
            var currentNode: CachedNode? = element
            var depth = 0

            while (currentNode != null && depth < 20) { // Prevent infinite loop
                Log.d(TAG, "🔍 Depth $depth: Processing ${currentNode.className}")
                val currentBounds = currentNode.boundsInScreen.toString()
                val parent = parentMap[currentBounds]
                
                Log.d(TAG, "   Parent found: ${parent != null}")
                if (parent != null) {
                    Log.d(TAG, "   Parent class: ${parent.className}")
                }
                
                val segment = if (parent != null) {
                    val type = currentNode.className?.substringAfterLast('.') ?: "Unknown"

                    // Lọc các node con của cha để chỉ lấy những node có cùng class
                    val siblingsWithSameType = parent.children.filter {
                        (it.className?.substringAfterLast('.') ?: "Unknown") == type
                    }
                    // Tìm index của node hiện tại trong danh sách đã lọc đó
                    val index = siblingsWithSameType.indexOfFirst { 
                        it.boundsInScreen == currentNode.boundsInScreen 
                    }

                    Log.d(TAG, "   Siblings of same type: ${siblingsWithSameType.size}, index: $index")
                    "$type[${index + 1}]" // +1 để bắt đầu từ 1 thay vì 0
                } else {
                    // Đây là node gốc
                    Log.d(TAG, "   This is root node")
                    currentNode.className?.substringAfterLast('.') ?: "Unknown"
                }
                
                Log.d(TAG, "   Generated segment: $segment")
                pathSegments.add(0, segment) // Thêm vào đầu danh sách
                currentNode = parent
                depth++
            }

            val result = "/" + pathSegments.joinToString("/")
            Log.d(TAG, "✅ Generated XPath: $result")
            result
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error generating XPath", e)
            "Error generating XPath: ${e.message}"
        }
    }
    
    /**
     * Xây dựng một map để tra cứu node cha của mỗi node (sử dụng boundsInScreen làm key)
     */
    private fun buildParentMapWithBounds(node: CachedNode?, map: MutableMap<String, CachedNode>) {
        if (node == null) return
        Log.d(TAG, "🔧 Building parent map for: ${node.className}, children: ${node.children.size}")
        node.children.forEach { child ->
            val childBounds = child.boundsInScreen.toString()
            map[childBounds] = node
            Log.d(TAG, "   Added parent mapping: ${child.className} ($childBounds) -> ${node.className}")
            buildParentMapWithBounds(child, map)
        }
    }
    
    /**
     * Tìm đường dẫn từ root node đến target element
     */
    private fun findPathToElement(root: CachedNode, target: CachedNode): List<CachedNode> {
        return try {
            val path = mutableListOf<CachedNode>()
            findPathRecursive(root, target, path)
            path
        } catch (e: Exception) {
            emptyList()
        }
    }
    
    /**
     * Tìm đường dẫn đệ quy từ node hiện tại đến target
     */
    private fun findPathRecursive(current: CachedNode, target: CachedNode, path: MutableList<CachedNode>): Boolean {
        // Thêm node hiện tại vào path
        path.add(current)
        
        // Kiểm tra xem có phải target không
        if (isSameNode(current, target)) {
            return true
        }
        
        // Tìm kiếm trong children
        for (child in current.children) {
            if (findPathRecursive(child, target, path)) {
                return true
            }
        }
        
        // Nếu không tìm thấy trong children, remove node hiện tại khỏi path
        path.removeAt(path.size - 1)
        return false
    }
    
    /**
     * Kiểm tra xem hai node có giống nhau không
     */
    private fun isSameNode(node1: CachedNode, node2: CachedNode): Boolean {
        return node1.className == node2.className &&
               node1.text == node2.text &&
               node1.contentDescription == node2.contentDescription &&
               node1.viewIdResourceName == node2.viewIdResourceName &&
               node1.boundsInScreen == node2.boundsInScreen
    }
    
    /**
     * Tạo XPath chi tiết với thông tin từng node (bao gồm resource-id)
     * Sử dụng logic tương tự như ViewTreeCache.getNodeXPath
     */
    private fun generateDetailedXPath(element: CachedNode): String {
        return try {
            // Lấy root node từ ViewTreeCache
            val rootNode = com.tencongty.autobottiktok.core.ViewTreeCache.getLatestCachedTree()
            if (rootNode == null) {
                val className = element.className?.substringAfterLast('.') ?: "Unknown"
                val segment = buildString {
                    append(className)
                    append("[1]")
                    element.viewIdResourceName?.let { 
                        append("[@resource-id='$it']") 
                    }
                }
                return "/$segment"
            }
            
            // Tạo parent map để tra cứu node cha (sử dụng boundsInScreen làm key)
            val parentMap = mutableMapOf<String, CachedNode>()
            buildParentMapWithBounds(rootNode, parentMap)
            
            // Tạo XPath từ element lên root
            val pathSegments = mutableListOf<String>()
            var currentNode: CachedNode? = element
            var depth = 0

            while (currentNode != null && depth < 20) { // Prevent infinite loop
                val currentBounds = currentNode.boundsInScreen.toString()
                val parent = parentMap[currentBounds]
                
                val segment = if (parent != null) {
                    val type = currentNode.className?.substringAfterLast('.') ?: "Unknown"

                    // Lọc các node con của cha để chỉ lấy những node có cùng class
                    val siblingsWithSameType = parent.children.filter {
                        (it.className?.substringAfterLast('.') ?: "Unknown") == type
                    }
                    // Tìm index của node hiện tại trong danh sách đã lọc đó
                    val index = siblingsWithSameType.indexOfFirst { 
                        it.boundsInScreen == currentNode.boundsInScreen 
                    }

                    buildString {
                        append(type)
                        append("[${index + 1}]") // +1 để bắt đầu từ 1 thay vì 0
                        currentNode.viewIdResourceName?.let { 
                            append("[@resource-id='$it']") 
                        }
                    }
                } else {
                    // Đây là node gốc
                    buildString {
                        append(currentNode.className?.substringAfterLast('.') ?: "Unknown")
                        currentNode.viewIdResourceName?.let { 
                            append("[@resource-id='$it']") 
                        }
                    }
                }
                pathSegments.add(0, segment) // Thêm vào đầu danh sách
                currentNode = parent
                depth++
            }

            "/" + pathSegments.joinToString("/")
        } catch (e: Exception) {
            "Error generating detailed XPath: ${e.message}"
        }
    }
    
    /**
     * Vẽ nút đóng với styling đẹp hơn
     */
    fun drawCloseButton(canvas: Canvas, closeButtonRect: RectF) {
        val buttonSize = 60f
        val margin = 20f
        val statusBarHeight = 60f // Ước tính chiều cao status bar
        
        closeButtonRect.set(
            margin,
            statusBarHeight + margin,
            margin + buttonSize,
            statusBarHeight + margin + buttonSize
        )
        
        // Vẽ nền chính
        canvas.drawCircle(
            closeButtonRect.centerX(),
            closeButtonRect.centerY(),
            buttonSize / 2,
            closeButtonPaint
        )
        
        // Vẽ viền ngoài
        canvas.drawCircle(
            closeButtonRect.centerX(),
            closeButtonRect.centerY(),
            buttonSize / 2 + 2f,
            outerBorderPaint
        )
        
        // Vẽ viền trong
        canvas.drawCircle(
            closeButtonRect.centerX(),
            closeButtonRect.centerY(),
            buttonSize / 2 + 2f,
            closeButtonBorderPaint
        )
        
        // Vẽ text "X" với shadow
        val textPaint = Paint().apply {
            isAntiAlias = true
            color = Color.WHITE
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            setShadowLayer(2f, 1f, 1f, Color.BLACK)
        }
        
        val textY = closeButtonRect.centerY() + (textPaint.textSize / 3)
        canvas.drawText("✕", closeButtonRect.centerX(), textY, textPaint)
    }
    
    // ĐÃ XOÁ: Không còn vẽ script controls và script button
    
    /**
     * Vẽ thông tin tổng quan với element type breakdown
     */
    fun drawSummaryInfo(canvas: Canvas, elementCount: Int, elementTypes: Map<ElementType, Int> = emptyMap()) {
        val summaryText = "📊 Tìm thấy $elementCount elements có thể tương tác"
        val summaryPaint = Paint().apply {
            isAntiAlias = true
            color = Color.WHITE
            textSize = 18f // Lớn hơn để dễ đọc
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
            setShadowLayer(4f, 3f, 3f, Color.BLACK) // Shadow đậm hơn
        }
        
        val summaryX = 20f
        val summaryY = canvas.height - 50f
        
        // Vẽ nền cho text
        val textBounds = Rect()
        summaryPaint.getTextBounds(summaryText, 0, summaryText.length, textBounds)
        val backgroundRect = RectF(
            summaryX - 10f,
            summaryY - textBounds.height() - 10f,
            summaryX + textBounds.width() + 10f,
            summaryY + 10f
        )
        
        val backgroundPaint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.FILL
            color = Color.argb(200, 0, 0, 0) // Đậm hơn để dễ đọc
        }
        canvas.drawRoundRect(backgroundRect, 8f, 8f, backgroundPaint)
        
        // Vẽ text chính
        canvas.drawText(summaryText, summaryX, summaryY, summaryPaint)
        
        // Vẽ element type breakdown nếu có
        if (elementTypes.isNotEmpty()) {
            drawElementTypeBreakdown(canvas, elementTypes, summaryX, summaryY - 30f)
        }
    }
    
    /**
     * Vẽ breakdown của element types
     */
    private fun drawElementTypeBreakdown(canvas: Canvas, elementTypes: Map<ElementType, Int>, startX: Float, startY: Float) {
        val breakdownPaint = Paint().apply {
            isAntiAlias = true
            color = Color.WHITE
            textSize = 14f // Lớn hơn để dễ đọc
            typeface = Typeface.DEFAULT_BOLD // Đậm hơn
            textAlign = Paint.Align.LEFT
            setShadowLayer(3f, 2f, 2f, Color.BLACK) // Shadow đậm hơn
        }
        
        var currentY = startY
        val lineHeight = 18f
        val maxWidth = canvas.width - startX - 20f
        
        // Sắp xếp theo số lượng giảm dần
        val sortedTypes = elementTypes.toList().sortedByDescending { it.second }
        
        sortedTypes.take(5).forEach { (type, count) ->
            val typeIcon = getElementTypeIcon(type)
            val typeName = getElementTypeDisplayName(type)
            val breakdownText = "$typeIcon $typeName: $count"
            
            // Kiểm tra nếu text vượt quá chiều rộng màn hình
            val textBounds = Rect()
            breakdownPaint.getTextBounds(breakdownText, 0, breakdownText.length, textBounds)
            
            if (startX + textBounds.width() <= maxWidth) {
                canvas.drawText(breakdownText, startX, currentY, breakdownPaint)
                currentY -= lineHeight
            }
        }
    }
    
    /**
     * Lấy icon cho element type
     */
    private fun getElementTypeIcon(elementType: ElementType): String {
        return when (elementType) {
            ElementType.BUTTON -> "🔘"
            ElementType.INPUT_FIELD -> "✏️"
            ElementType.CHECKBOX -> "☑️"
            ElementType.RADIO_BUTTON -> "🔘"
            ElementType.SWITCH -> "🔄"
            ElementType.TEXT_VIEW -> "📝"
            ElementType.IMAGE_VIEW -> "🖼️"
            ElementType.CONTAINER -> "📦"
            ElementType.LIST_ITEM -> "📋"
            ElementType.NAVIGATION -> "🧭"
            ElementType.UNKNOWN -> "❓"
        }
    }
    
    /**
     * Lấy tên hiển thị cho element type
     */
    private fun getElementTypeDisplayName(elementType: ElementType): String {
        return when (elementType) {
            ElementType.BUTTON -> "Button"
            ElementType.INPUT_FIELD -> "Input"
            ElementType.CHECKBOX -> "Checkbox"
            ElementType.RADIO_BUTTON -> "Radio"
            ElementType.SWITCH -> "Switch"
            ElementType.TEXT_VIEW -> "Text"
            ElementType.IMAGE_VIEW -> "Image"
            ElementType.CONTAINER -> "Container"
            ElementType.LIST_ITEM -> "List"
            ElementType.NAVIGATION -> "Nav"
            ElementType.UNKNOWN -> "Other"
        }
    }
    
    /**
     * Hiển thị dialog thông tin element
     */
    fun showElementInfoDialog(element: CachedNode, index: Int, parentMap: Map<CachedNode, CachedNode>) {
        if (index < 0) return
        try {
            if (!android.provider.Settings.canDrawOverlays(context)) {
                Toast.makeText(context, "Không có quyền overlay để hiển thị dialog", Toast.LENGTH_SHORT).show()
                return
            }
        } catch (_: Exception) { }

        val info = XPathUtils.getElementInfoForDialog(element, index, parentMap)
        val builder = AlertDialog.Builder(context)
            .setTitle("Element #${index + 1}")
            .setMessage(info)
            .setPositiveButton("Copy") { _, _ ->
                try {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("element-info", info))
                    Toast.makeText(context, "Đã copy thông tin", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) { }
            }
            .setNegativeButton("Đóng", null)
        val dialog = builder.create()
        try {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        } catch (_: Exception) { }
        try {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                try { dialog.show() } catch (e: Exception) {
                    Log.e(TAG, "Không thể hiển thị dialog overlay", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi post hiển thị dialog", e)
        }
    }

    /**
     * Dialog nâng cao: hiển thị thông tin + các nút "Test" selector (ID/Text/Desc/XPath/Auto)
     * - Dùng BaseAppInteraction cho ID/Text/Desc
     * - XPath/Auto có thể uỷ quyền ra ngoài qua callback
     */
    fun showElementActionDialog(
        element: CachedNode,
        index: Int,
        parentMap: Map<CachedNode, CachedNode>,
        onTestXPath: (() -> Boolean)? = null,
        onTestAutoFallback: (() -> Boolean)? = null,
        onRequestCloseOverlay: (() -> Unit)? = null,
        onShellTapAt: ((Float, Float) -> Boolean)? = null,
        onShellSwipe: ((Float, Float, Float, Float, Long) -> Boolean)? = null,
        onShellLongPress: ((Float, Float, Long) -> Boolean)? = null,
        onShellDoubleTap: ((Float, Float) -> Boolean)? = null
    ) {
        // Bước 1: hỏi người dùng chọn Engine (Accessibility hay Shell) bằng dialog riêng
        try {
            val chooser = android.app.AlertDialog.Builder(context)
                .setTitle("Chọn cách thực thi")
                .setItems(arrayOf("Accessibility (mặc định)", "Shell (tap trực tiếp)")) { dlg, which ->
                    try { dlg.dismiss() } catch (_: Exception) {}
                    val useShell = (which == 1)
                    showElementActionDialogWithEngine(
                        element,
                        index,
                        parentMap,
                        useShell,
                        onTestXPath,
                        onTestAutoFallback,
                        onRequestCloseOverlay,
                        onShellTapAt,
                        onShellSwipe,
                        onShellLongPress,
                        onShellDoubleTap
                    )
                }
                .setCancelable(true)
                .create()
            try { chooser.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) } catch (_: Exception) {}
            chooser.show()
        } catch (e: Exception) {
            // Nếu ROM không cho overlay dialog đầu tiên, fallback về Accessibility
            showElementActionDialogWithEngine(
                element, index, parentMap, false,
                onTestXPath, onTestAutoFallback, onRequestCloseOverlay,
                onShellTapAt, onShellSwipe, onShellLongPress, onShellDoubleTap
            )
        }
    }

    private fun showElementActionDialogWithEngine(
        element: CachedNode,
        index: Int,
        parentMap: Map<CachedNode, CachedNode>,
        useShellEngine: Boolean,
        onTestXPath: (() -> Boolean)? = null,
        onTestAutoFallback: (() -> Boolean)? = null,
        onRequestCloseOverlay: (() -> Unit)? = null,
        onShellTapAt: ((Float, Float) -> Boolean)? = null,
        onShellSwipe: ((Float, Float, Float, Float, Long) -> Boolean)? = null,
        onShellLongPress: ((Float, Float, Long) -> Boolean)? = null,
        onShellDoubleTap: ((Float, Float) -> Boolean)? = null
    ) {
        val isInputDefault = (element.isEditable || (element.className?.contains("EditText") == true))
        val info = XPathUtils.getElementInfoForDialog(element, index, parentMap)

        val service: AccessibilityService? = ServiceManager.getAccessibilityService()
        val base = service?.let { BaseAppInteraction(it) }

        val container = android.widget.ScrollView(context)
        val root = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        container.addView(root)

        val tvInfo = android.widget.TextView(context).apply {
            text = info
        }
        root.addView(tvInfo)

        val selectorLabel = android.widget.TextView(context).apply { text = "Chọn selector để Test:" }
        root.addView(selectorLabel)

        val selectorGroup = android.widget.RadioGroup(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val rbAuto = android.widget.RadioButton(context).apply { text = "Auto" }
        val rbId = android.widget.RadioButton(context).apply { text = "ID"; isEnabled = !element.viewIdResourceName.isNullOrBlank() }
        val rbText = android.widget.RadioButton(context).apply { text = "Text"; isEnabled = !element.text.isNullOrBlank() }
        val rbDesc = android.widget.RadioButton(context).apply { text = "Desc"; isEnabled = !element.contentDescription.isNullOrBlank() }
        val rbXPath = android.widget.RadioButton(context).apply { text = "XPath" }
        listOf(rbAuto, rbId, rbText, rbDesc, rbXPath).forEach { selectorGroup.addView(it) }
        root.addView(selectorGroup)
        // Chọn mặc định theo dữ liệu có sẵn, tránh luôn mặc định Auto
        val defaultCheckedId = when {
            !element.viewIdResourceName.isNullOrBlank() -> rbId.id
            !element.text.isNullOrBlank() -> rbText.id
            !element.contentDescription.isNullOrBlank() -> rbDesc.id
            else -> rbXPath.id
        }
        try { selectorGroup.check(defaultCheckedId) } catch (_: Exception) { }

        // Hàng hiển thị số match theo selector
        val matchesRow = android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
        val tvIdCnt = android.widget.TextView(context)
        val tvTxtCnt = android.widget.TextView(context)
        val tvDescCnt = android.widget.TextView(context)
        val tvXpCnt = android.widget.TextView(context)
        fun refreshCounts() {
            try {
                val sel = ElementSelector(context)
                val cnt = sel.countSelectorMatches(element) { XPathUtils.getAccurateXPath(it, parentMap) }
                tvIdCnt.text = "ID:${cnt.id}  "
                tvTxtCnt.text = "Text:${cnt.text}  "
                tvDescCnt.text = "Desc:${cnt.desc}  "
                tvXpCnt.text = "XPath:${cnt.xpath}"
            } catch (_: Exception) {}
        }
        matchesRow.addView(tvIdCnt); matchesRow.addView(tvTxtCnt); matchesRow.addView(tvDescCnt); matchesRow.addView(tvXpCnt)
        root.addView(matchesRow)
        refreshCounts()

        val actionLabel = android.widget.TextView(context).apply { text = "Chọn hành động:" }
        root.addView(actionLabel)
        val actionGroup = android.widget.RadioGroup(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val rbClick = android.widget.RadioButton(context).apply { text = "Click"; isChecked = !isInputDefault }
        val rbLong = android.widget.RadioButton(context).apply { text = "Long press" }
        val rbDouble = android.widget.RadioButton(context).apply { text = "Double tap" }
        val rbFocus = android.widget.RadioButton(context).apply { text = "Focus" }
        val rbClear = android.widget.RadioButton(context).apply { text = "Clear text" }
        val rbSwipeUp = android.widget.RadioButton(context).apply { text = "Swipe Up" }
        val rbSwipeDown = android.widget.RadioButton(context).apply { text = "Swipe Down" }
        val rbSwipeLeft = android.widget.RadioButton(context).apply { text = "Swipe Left" }
        val rbSwipeRight = android.widget.RadioButton(context).apply { text = "Swipe Right" }
        val rbInput = android.widget.RadioButton(context).apply { text = "Input"; isChecked = isInputDefault }
        listOf(rbClick, rbLong, rbDouble, rbFocus, rbClear, rbSwipeUp, rbSwipeDown, rbSwipeLeft, rbSwipeRight, rbInput).forEach { actionGroup.addView(it) }
        root.addView(actionGroup)

        val etInput = android.widget.EditText(context).apply {
            hint = "Giá trị nhập (mặc định: test_123)"
            setText("test_123")
        }
        root.addView(etInput)

        // Chỉ cho phép nhập khi chọn hành động Input
        fun updateInputVisibility() {
            val visible = rbInput.isChecked
            etInput.isEnabled = visible
            etInput.visibility = if (visible) android.view.View.VISIBLE else android.view.View.GONE
        }
        actionGroup.setOnCheckedChangeListener { _, _ -> updateInputVisibility() }
        updateInputVisibility()

        // Hiển thị nhãn engine đã chọn
        val engineChosen = android.widget.TextView(context).apply {
            text = if (useShellEngine) "Engine: Shell (tap trực tiếp)" else "Engine: Accessibility"
            setTextColor(android.graphics.Color.parseColor("#888888"))
        }
        root.addView(engineChosen)

        // ĐÃ BỎ: Khu vực OpenCV trong dialog element (đã tách sang shortcut riêng)

        val paramsLabel = android.widget.TextView(context).apply { text = "Tham số hành động:" }
        root.addView(paramsLabel)
        val durationRow = android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
        val tvDur = android.widget.TextView(context).apply { text = "Duration(ms): " }
        val sbDur = android.widget.SeekBar(context).apply { max = 1200; progress = 300 }
        val tvDurVal = android.widget.TextView(context).apply { text = "300" }
        sbDur.setOnSeekBarChangeListener(object: android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) { tvDurVal.text = progress.toString() }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
        })
        durationRow.addView(tvDur)
        durationRow.addView(sbDur, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        durationRow.addView(tvDurVal)
        root.addView(durationRow)

        val distanceRow = android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
        val tvDist = android.widget.TextView(context).apply { text = "Distance(px): " }
        val sbDist = android.widget.SeekBar(context).apply { max = 800; progress = 300 }
        val tvDistVal = android.widget.TextView(context).apply { text = "300" }
        sbDist.setOnSeekBarChangeListener(object: android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) { tvDistVal.text = progress.toString() }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
        })
        distanceRow.addView(tvDist)
        distanceRow.addView(sbDist, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        distanceRow.addView(tvDistVal)
        root.addView(distanceRow)

        val clickOrInput: (AccessibilityNodeInfo?) -> Boolean = { node ->
            if (node == null) false else try {
                val doInput = rbInput.isChecked
                val value = etInput.text?.toString() ?: "test_123"
                if (doInput) {
                    base?.setTextToNode(node, value) ?: false
                } else {
                    if (useShellEngine) {
                        val b = android.graphics.Rect(); node.getBoundsInScreen(b)
                        val cx = b.exactCenterX(); val cy = b.exactCenterY()
                        onShellTapAt?.invoke(cx, cy) ?: false
                    } else {
                        base?.clickNode(node) ?: false
                    }
                }
            } catch (_: Exception) { false }
        }

        val builder = AlertDialog.Builder(context)
            .setTitle("Element #${index + 1}")
            .setView(container)
            .setPositiveButton("Test", null)
            .setNeutralButton("Preview XPath") { _, _ ->
                try {
                    val service: AccessibilityService? = ServiceManager.getAccessibilityService()
                    val root: AccessibilityNodeInfo? = service?.rootInActiveWindow
                    if (root == null) {
                        Toast.makeText(context, "Thiếu root để preview", Toast.LENGTH_SHORT).show(); return@setNeutralButton
                    }
                    val xpath = XPathUtils.getAccurateXPath(element, parentMap)
                    val result = previewXPathFromRoot(root, xpath)
                    val msg = if (result != null) {
                        val (count, firstClass, firstText) = result
                        "XPath match: $count, first: $firstClass | ${firstText ?: ""}"
                    } else "XPath: 0 match"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(context, "Preview lỗi", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Đóng", null)
        builder.setNeutralButton("Dry-run", null)
        val dialog = builder.create()

        try { dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) } catch (_: Exception) {}
        dialog.setOnShowListener {
            val btn = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
            val dry = dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)
            btn.setOnClickListener {
                // đóng overlay trước khi chạy
                try { onRequestCloseOverlay?.invoke() } catch (_: Exception) {}
                dialog.dismiss()
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    try { Toast.makeText(context, "Đang chạy Test...", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                    val service: AccessibilityService? = ServiceManager.getAccessibilityService()
                    val base = service?.let { BaseAppInteraction(it) }
                    var result = false
                    var method = ""
                    fun clickOrInputLocal(node: AccessibilityNodeInfo?): Boolean {
                        return if (node == null) false else try {
                            val doInput = rbInput.isChecked
                            val value = etInput.text?.toString() ?: "test_123"
                            if (doInput) base?.setTextToNode(node, value) ?: false else base?.clickNode(node) ?: false
                        } catch (_: Exception) { false }
                    }
                    when {
                        rbXPath.isChecked -> {
                            val ok = onTestXPath?.invoke() == true
                            result = ok; method = "XPath"
                        }
                        rbAuto.isChecked -> {
                            if (useShellEngine) {
                                val b = element.boundsInScreen
                                val okTap = onShellTapAt?.invoke(b.exactCenterX(), b.exactCenterY()) ?: false
                                result = okTap; method = "ShellTap"
                            } else {
                                val id = element.viewIdResourceName
                                if (!result && !id.isNullOrBlank() && service != null) { result = clickOrInputLocal(base?.findNodeById(service.rootInActiveWindow, id)); if (result) method = "ID" }
                                if (!result && !element.contentDescription.isNullOrBlank() && service != null) { result = clickOrInputLocal(base?.findNodeByPartialDesc(service.rootInActiveWindow, element.contentDescription!!)); if (result) method = "Desc" }
                                if (!result && !element.text.isNullOrBlank() && service != null) { result = clickOrInputLocal(base?.findNodeByText(service.rootInActiveWindow, element.text!!)); if (result) method = "Text" }
                                if (!result) { val ok = onTestXPath?.invoke() == true; if (ok) { result = true; method = "XPath" } }
                                if (!result) {
                                    try {
                                        val sel = ElementSelector(context)
                                        val ok2 = sel.tryClickBySelectors(element) { XPathUtils.getAccurateXPath(it, parentMap) }
                                        if (ok2) { result = true; method = "AutoSelector" }
                                    } catch (_: Exception) {}
                                }
                            }
                        }
                        rbId.isChecked -> {
                            if (useShellEngine) {
                                val b = element.boundsInScreen
                                val okTap = onShellTapAt?.invoke(b.exactCenterX(), b.exactCenterY()) ?: false
                                result = okTap; method = "ShellTap"
                            } else {
                                val id = element.viewIdResourceName
                                result = if (!id.isNullOrBlank() && service != null) clickOrInputLocal(base?.findNodeById(service.rootInActiveWindow, id)) else false
                                method = "ID"
                            }
                        }
                        rbText.isChecked -> {
                            if (useShellEngine) {
                                val b = element.boundsInScreen
                                val okTap = onShellTapAt?.invoke(b.exactCenterX(), b.exactCenterY()) ?: false
                                result = okTap; method = "ShellTap"
                            } else {
                                val txt = element.text
                                result = if (!txt.isNullOrBlank() && service != null) clickOrInputLocal(base?.findNodeByText(service.rootInActiveWindow, txt)) else false
                                method = "Text"
                            }
                        }
                        rbDesc.isChecked -> {
                            if (useShellEngine) {
                                val b = element.boundsInScreen
                                val okTap = onShellTapAt?.invoke(b.exactCenterX(), b.exactCenterY()) ?: false
                                result = okTap; method = "ShellTap"
                            } else {
                                val desc = element.contentDescription
                                result = if (!desc.isNullOrBlank() && service != null) clickOrInputLocal(base?.findNodeByPartialDesc(service.rootInActiveWindow, desc)) else false
                                method = "Desc"
                            }
                        }
                        rbLong.isChecked -> {
                            val dur = sbDur.progress.toLong().coerceAtLeast(100L)
                            if (useShellEngine) {
                                val b = element.boundsInScreen
                                val ok = onShellLongPress?.invoke(b.exactCenterX(), b.exactCenterY(), dur) ?: false
                                result = ok; method = "ShellLong"
                            } else if (service != null) {
                                val node = resolveNodeForCurrentSelector(service, base, element, rbAuto, rbId, rbText, rbDesc, rbXPath)
                                if (node != null) {
                                    val b = android.graphics.Rect(); node.getBoundsInScreen(b)
                                    base?.clickAtPositionNonBlocking(b.exactCenterX(), b.exactCenterY(), dur)
                                    result = true; method = "LongPress"
                                }
                            }
                        }
                        rbDouble.isChecked -> {
                            if (useShellEngine) {
                                val b = element.boundsInScreen
                                val ok = onShellDoubleTap?.invoke(b.exactCenterX(), b.exactCenterY()) ?: false
                                result = ok; method = "ShellDouble"
                            } else if (service != null) {
                                val node = resolveNodeForCurrentSelector(service, base, element, rbAuto, rbId, rbText, rbDesc, rbXPath)
                                if (node != null) {
                                    val b = android.graphics.Rect(); node.getBoundsInScreen(b)
                                    val cx = b.exactCenterX(); val cy = b.exactCenterY()
                                    base?.clickAtPositionNonBlocking(cx, cy, 60L)
                                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ base?.clickAtPositionNonBlocking(cx, cy, 60L) }, 120)
                                    result = true; method = "DoubleTap"
                                }
                            }
                        }
                        rbFocus.isChecked -> {
                            if (service != null) {
                                val node = resolveNodeForCurrentSelector(service, base, element, rbAuto, rbId, rbText, rbDesc, rbXPath)
                                result = node?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS) == true
                                method = "Focus"
                            }
                        }
                        rbClear.isChecked -> {
                            if (service != null) {
                                val node = resolveNodeForCurrentSelector(service, base, element, rbAuto, rbId, rbText, rbDesc, rbXPath)
                                result = if (node != null) base?.setTextToNode(node, "") == true else false
                                method = "Clear"
                            }
                        }
                        rbSwipeUp.isChecked || rbSwipeDown.isChecked || rbSwipeLeft.isChecked || rbSwipeRight.isChecked -> {
                            val dist = sbDist.progress.toFloat().coerceAtLeast(50f)
                            val cx = element.boundsInScreen.exactCenterX(); val cy = element.boundsInScreen.exactCenterY()
                            val (sx, sy, ex, ey) = when {
                                rbSwipeUp.isChecked -> floatArrayOf(cx, cy + dist, cx, cy - dist)
                                rbSwipeDown.isChecked -> floatArrayOf(cx, cy - dist, cx, cy + dist)
                                rbSwipeLeft.isChecked -> floatArrayOf(cx + dist, cy, cx - dist, cy)
                                else -> floatArrayOf(cx - dist, cy, cx + dist, cy)
                            }
                            val dur = sbDur.progress.toLong().coerceAtLeast(200L)
                            if (useShellEngine) {
                                val ok = onShellSwipe?.invoke(sx, sy, ex, ey, dur) ?: false
                                result = ok; method = "ShellSwipe"
                            } else if (service != null) {
                                val node = resolveNodeForCurrentSelector(service, base, element, rbAuto, rbId, rbText, rbDesc, rbXPath)
                                if (node != null) {
                                    dispatchSwipeNonBlocking(service, sx, sy, ex, ey, dur)
                                    result = true; method = "Swipe"
                                }
                            }
                        }
                        // rbXPath đã xử lý trước
                    }
                    try {
                        if (result) {
                            Toast.makeText(context, "Thao tác thành công ($method)", Toast.LENGTH_SHORT).show()
                            showSelectorSuccessDialog(element, parentMap, method)
                        } else {
                            Toast.makeText(context, "Thao tác thất bại", Toast.LENGTH_SHORT).show()
                            // Mở lại dialog để người dùng thao tác tiếp
                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                try {
                                    showElementActionDialog(
                                        element,
                                        index,
                                        parentMap,
                                        onTestXPath,
                                        onTestAutoFallback,
                                        onRequestCloseOverlay
                                    )
                                } catch (_: Exception) {}
                            }, 250)
                        }
                    } catch (_: Exception) {}
                }, 250)
            }
            dry.setOnClickListener {
                refreshCounts()
                Toast.makeText(context, "Dry-run: đã cập nhật số match theo selector", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun showSelectorSuccessDialog(element: CachedNode, parentMap: Map<CachedNode, CachedNode>, method: String) {
        val id = element.viewIdResourceName ?: ""
        val txt = element.text ?: ""
        val desc = element.contentDescription ?: ""
        val xpath = XPathUtils.getAccurateXPath(element, parentMap)
        val primary = when (method) {
            "ID" -> if (id.isNotBlank()) "id=$id" else ""
            "Text" -> if (txt.isNotBlank()) "text=\"$txt\"" else ""
            "Desc" -> if (desc.isNotBlank()) "desc=\"$desc\"" else ""
            "XPath" -> "xpath=$xpath"
            else -> when {
                id.isNotBlank() -> "id=$id"
                desc.isNotBlank() -> "desc=\"$desc\""
                txt.isNotBlank() -> "text=\"$txt\""
                else -> "xpath=$xpath"
            }
        }
        val all = buildString {
            appendLine("Phương thức: $method")
            if (id.isNotBlank()) appendLine("ID: $id")
            if (txt.isNotBlank()) appendLine("Text: \"$txt\"")
            if (desc.isNotBlank()) appendLine("Desc: \"$desc\"")
            appendLine("XPath: $xpath")
        }

        // Log một dòng gọn khi thao tác thành công để dễ copy từ Logcat
        try {
            val oneLine = "[TEST_OK] method=$method | ${if (id.isNotBlank()) "id=$id | " else ""}${if (txt.isNotBlank()) "text=\"$txt\" | " else ""}${if (desc.isNotBlank()) "desc=\"$desc\" | " else ""}xpath=$xpath"
            Log.d("ElementTest", oneLine)
        } catch (_: Exception) { }

        // Log đầy đủ thông tin element theo JSON một dòng (dễ parse/lưu log)
        try {
            val infoJson = org.json.JSONObject(XPathUtils.createElementInfoJson(element, parentMap))
            // Bổ sung phương thức và toạ độ trung tâm
            val center = android.graphics.Rect().apply { element.boundsInScreen.let { set(it.left, it.top, it.right, it.bottom) } }
            val cx = center.centerX()
            val cy = center.centerY()
            infoJson.put("method", method)
            infoJson.put("centerX", cx)
            infoJson.put("centerY", cy)
            Log.d("ElementTestFull", infoJson.toString())
        } catch (_: Exception) { }
        val builder = android.app.AlertDialog.Builder(context)
            .setTitle("Đã thao tác thành công")
            .setMessage(all)
            .setPositiveButton("Copy selector chính") { _, _ ->
                try {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("selector", primary))
                    Toast.makeText(context, "Đã copy: $primary", Toast.LENGTH_SHORT).show()
                    try {
                        Log.d("ElementTest", "[COPIED_PRIMARY] $primary")
                    } catch (_: Exception) {}
                } catch (_: Exception) {}
            }
            .setNegativeButton("Đóng", null)
            .setNeutralButton("Copy tất cả") { _, _ ->
                try {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("selector-all", all))
                    Toast.makeText(context, "Đã copy tất cả selector", Toast.LENGTH_SHORT).show()
                    try {
                        // Log thêm để bạn copy từ Logcat nếu muốn
                        Log.d("ElementTest", "[COPIED_ALL] method=$method | primary=$primary")
                        val infoJson = org.json.JSONObject(XPathUtils.createElementInfoJson(element, parentMap))
                        infoJson.put("method", method)
                        Log.d("ElementTestFull", infoJson.toString())
                    } catch (_: Exception) {}
                } catch (_: Exception) {}
            }
        val dialog = builder.create()
        try { dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) } catch (_: Exception) {}
        try { dialog.show() } catch (_: Exception) {}
    }

    // Preview XPath: đếm match và trả về class/text đầu nếu có
    private fun previewXPathFromRoot(root: AccessibilityNodeInfo, xpath: String): Triple<Int, String, String?>? {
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
                        if (simple == classSimple) matches.add(child) else child.recycle()
                    }
                }
                if (!isRoot) current?.recycle()
                if (index < 0 || index >= matches.size) {
                    matches.forEach { it.recycle() }
                    return null
                }
                current = matches[index]
                for (i in matches.indices) if (i != index) matches[i].recycle()
                isRoot = false
            }
            if (current == null) return null
            val b = android.graphics.Rect(); current!!.getBoundsInScreen(b)
            val firstClass = (current!!.className?.toString() ?: "").substringAfterLast('.')
            val firstText = current!!.text?.toString()
            // Với Accurate XPath, count thường là 1
            val count = 1
            try { current!!.recycle() } catch (_: Exception) {}
            Triple(count, firstClass, firstText)
        } catch (e: Exception) {
            Log.e(TAG, "Preview XPath lỗi", e)
            null
        }
    }

    private fun resolveNodeForCurrentSelector(
        service: AccessibilityService,
        base: BaseAppInteraction?,
        element: CachedNode,
        rbAuto: android.widget.RadioButton,
        rbId: android.widget.RadioButton,
        rbText: android.widget.RadioButton,
        rbDesc: android.widget.RadioButton,
        rbXPath: android.widget.RadioButton
    ): AccessibilityNodeInfo? {
        return when {
            rbId.isChecked -> element.viewIdResourceName?.let { base?.findNodeById(service.rootInActiveWindow, it) }
            rbText.isChecked -> element.text?.let { base?.findNodeByText(service.rootInActiveWindow, it) }
            rbDesc.isChecked -> element.contentDescription?.let { base?.findNodeByPartialDesc(service.rootInActiveWindow, it) }
            rbXPath.isChecked -> null // XPath thực thi qua callback riêng
            rbAuto.isChecked -> {
                val id = element.viewIdResourceName
                if (!id.isNullOrBlank()) base?.findNodeById(service.rootInActiveWindow, id)
                else if (!element.contentDescription.isNullOrBlank()) base?.findNodeByPartialDesc(service.rootInActiveWindow, element.contentDescription!!)
                else if (!element.text.isNullOrBlank()) base?.findNodeByText(service.rootInActiveWindow, element.text!!)
                else null
            }
            else -> null
        }
    }

    private fun dispatchSwipeNonBlocking(
        service: AccessibilityService,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long
    ) {
        try {
            val path = android.graphics.Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }
            val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, durationMs)
            val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
            service.dispatchGesture(gesture, null, null)
        } catch (_: Exception) { }
    }
    
    /**
     * Lưu vùng hit-test cho số thứ tự
     */
    fun storeNumberHitArea(numberHitAreas: MutableMap<Int, RectF>, index: Int, centerX: Float, textY: Float, text: String) {
        val textBounds = Rect()
        numberPaint.getTextBounds(text, 0, text.length, textBounds)
        val fontMetrics = numberPaint.fontMetrics
        val padding = 16f
        
        // Tính toán chính xác hit area dựa trên textY và FontMetrics
        val rect = RectF(
            centerX - textBounds.width() / 2f - padding,
            textY + fontMetrics.ascent - padding,  // textY + fontMetrics.ascent (ascent là âm)
            centerX + textBounds.width() / 2f + padding,
            textY + fontMetrics.descent + padding  // textY + fontMetrics.descent (descent là dương)
        )
        numberHitAreas[index] = rect
    }
    
    /**
     * Tìm index của số được click
     */
    fun findNumberHitIndex(numberHitAreas: Map<Int, RectF>, x: Float, y: Float): Int {
        numberHitAreas.forEach { (idx, rect) ->
            if (rect.contains(x, y)) return idx
        }
        return -1
    }
    
    /**
     * Lấy màu sắc dựa trên element type và confidence
     */
    private fun getElementTypeColor(elementType: ElementType, confidence: Float): Int {
        // Alpha cao hơn để dễ nhìn
        val alpha = (220 + (confidence * 35)).toInt().coerceIn(220, 255)
        
        return when (elementType) {
            ElementType.BUTTON -> Color.argb(alpha, 46, 125, 50)       // Xanh lá đậm
            ElementType.INPUT_FIELD -> Color.argb(alpha, 21, 101, 192)  // Xanh dương đậm
            ElementType.CHECKBOX -> Color.argb(alpha, 230, 81, 0)       // Cam đậm
            ElementType.RADIO_BUTTON -> Color.argb(alpha, 106, 27, 154) // Tím đậm
            ElementType.SWITCH -> Color.argb(alpha, 0, 105, 92)        // Cyan đậm
            ElementType.TEXT_VIEW -> Color.argb(alpha, 55, 71, 79)     // Xám đậm
            ElementType.IMAGE_VIEW -> Color.argb(alpha, 93, 64, 55)     // Nâu đậm
            ElementType.CONTAINER -> Color.argb(alpha, 66, 66, 66)      // Xám đậm
            ElementType.LIST_ITEM -> Color.argb(alpha, 40, 53, 147)     // Indigo đậm
            ElementType.NAVIGATION -> Color.argb(alpha, 173, 20, 87)    // Hồng đậm
            ElementType.UNKNOWN -> Color.argb(alpha, 216, 67, 21)      // Đỏ cam đậm
        }
    }
    
    /**
     * Lấy màu text dựa trên element type
     */
    private fun getTextColorForElementType(elementType: ElementType): Int {
        return when (elementType) {
            ElementType.BUTTON, ElementType.INPUT_FIELD, ElementType.CHECKBOX, 
            ElementType.RADIO_BUTTON, ElementType.SWITCH, ElementType.LIST_ITEM,
            ElementType.NAVIGATION, ElementType.UNKNOWN -> Color.WHITE
            else -> Color.WHITE // Tất cả đều dùng màu trắng để dễ đọc
        }
    }
    
    /**
     * Vẽ gradient background cho element có confidence cao
     */
    private fun drawGradientBackground(canvas: Canvas, centerX: Float, centerY: Float, radius: Float, baseColor: Int) {
        val gradientPaint = Paint().apply {
            isAntiAlias = true
            shader = RadialGradient(
                centerX, centerY, radius,
                Color.argb(255, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)),
                Color.argb(150, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(centerX, centerY, radius, gradientPaint)
    }
    
    /**
     * Vẽ border dựa trên element type
     */
    private fun drawElementTypeBorder(canvas: Canvas, centerX: Float, centerY: Float, radius: Float, elementType: ElementType) {
        val borderPaint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeWidth = when (elementType) {
                ElementType.BUTTON, ElementType.INPUT_FIELD -> 3f
                ElementType.CHECKBOX, ElementType.RADIO_BUTTON, ElementType.SWITCH -> 2f
                else -> 1f
            }
            color = when (elementType) {
                ElementType.BUTTON -> Color.WHITE
                ElementType.INPUT_FIELD -> Color.parseColor("#4CAF50")
                ElementType.CHECKBOX -> Color.parseColor("#FF9800")
                ElementType.RADIO_BUTTON -> Color.parseColor("#9C27B0")
                ElementType.SWITCH -> Color.parseColor("#FFC107")
                else -> Color.parseColor("#80FFFFFF")
            }
        }
        canvas.drawCircle(centerX, centerY, radius + 2f, borderPaint)
    }
    
    /**
     * Vẽ icon element type
     */
    private fun drawElementTypeIcon(canvas: Canvas, centerX: Float, centerY: Float, elementType: ElementType) {
        val iconPaint = Paint().apply {
            isAntiAlias = true
            color = Color.WHITE
            textSize = 12f
            textAlign = Paint.Align.CENTER
        }
        
        val icon = when (elementType) {
            ElementType.BUTTON -> "🔘"
            ElementType.INPUT_FIELD -> "✏️"
            ElementType.CHECKBOX -> "☑️"
            ElementType.RADIO_BUTTON -> "🔘"
            ElementType.SWITCH -> "🔄"
            ElementType.TEXT_VIEW -> "📝"
            ElementType.IMAGE_VIEW -> "🖼️"
            ElementType.CONTAINER -> "📦"
            ElementType.LIST_ITEM -> "📋"
            ElementType.NAVIGATION -> "🧭"
            ElementType.UNKNOWN -> "❓"
        }
        
        canvas.drawText(icon, centerX, centerY - 15f, iconPaint)
    }
    
    /**
     * Vẽ confidence indicator
     */
    private fun drawConfidenceIndicator(canvas: Canvas, centerX: Float, centerY: Float, radius: Float, confidence: Float) {
        val indicatorPaint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.FILL
            color = when {
                confidence > 0.9f -> Color.parseColor("#4CAF50") // Xanh lá đậm
                confidence > 0.7f -> Color.parseColor("#FF9800") // Cam đậm
                else -> Color.parseColor("#F44336") // Đỏ đậm
            }
        }
        
        val indicatorRadius = 5f // Lớn hơn để dễ nhìn
        val indicatorX = centerX + radius - 10f
        val indicatorY = centerY - radius + 10f
        
        // Vẽ viền trắng để nổi bật
        val borderPaint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeWidth = 2f
        }
        
        canvas.drawCircle(indicatorX, indicatorY, indicatorRadius, indicatorPaint)
        canvas.drawCircle(indicatorX, indicatorY, indicatorRadius, borderPaint)
    }
}

/**
 * Data class cho validation element với thông tin chi tiết
 */
data class ElementValidation(
    val isValid: Boolean,
    val confidence: Float,
    val confidenceFactors: ConfidenceFactors = ConfidenceFactors(),
    val elementType: ElementType = ElementType.UNKNOWN,
    val interactionCapabilities: InteractionCapabilities = InteractionCapabilities()
)

/**
 * Chi tiết các yếu tố ảnh hưởng đến confidence score
 */
data class ConfidenceFactors(
    val hasText: Boolean = false,
    val hasDescription: Boolean = false,
    val hasResourceId: Boolean = false,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isCheckable: Boolean = false,
    val isScrollable: Boolean = false,
    val isFocusable: Boolean = false,
    val hasInteractiveClass: Boolean = false,
    val hasReasonableSize: Boolean = false,
    val isVisible: Boolean = false,
    val hasContent: Boolean = false,
    val isLeafNode: Boolean = false,
    val hasUniqueIdentifier: Boolean = false
)

/**
 * Loại element được phân loại
 */
enum class ElementType {
    BUTTON, INPUT_FIELD, CHECKBOX, RADIO_BUTTON, SWITCH, 
    TEXT_VIEW, IMAGE_VIEW, CONTAINER, LIST_ITEM, 
    NAVIGATION, UNKNOWN
}

/**
 * Khả năng tương tác của element
 */
data class InteractionCapabilities(
    val canClick: Boolean = false,
    val canLongClick: Boolean = false,
    val canEdit: Boolean = false,
    val canCheck: Boolean = false,
    val canScroll: Boolean = false,
    val canFocus: Boolean = false,
    val canSwipe: Boolean = false,
    val canDoubleTap: Boolean = false
)
