package com.tencongty.autobottiktok.service.facebook

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.core.BaseAppInteraction
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.websocket.WebSocketManager
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import kotlin.math.abs

/**
 * Lớp chuyên xử lý tìm kiếm và tương tác với các element trên Facebook
 * Cung cấp nhiều phương pháp tìm kiếm element khác nhau với performance tối ưu
 */
class FacebookElementInteraction(private val service: AccessibilityService) {
    
    private val interaction = BaseAppInteraction(service)
    private val handler = Handler(Looper.getMainLooper())
    
    // Cache để tăng performance
    private val elementCache = ConcurrentHashMap<String, CachedElement>()
    private val searchCache = ConcurrentHashMap<String, List<AccessibilityNodeInfo>>()
    
    // Timeout cho các operations
    private val defaultTimeoutMs = 5000L
    private val cacheTimeoutMs = 2000L
    
    companion object {
        private const val TAG = "FacebookElementInteraction"
        private const val MAX_CACHE_SIZE = 100
        private const val MAX_SEARCH_DEPTH = 20
    }
    
    /**
     * Data class để cache element information
     */
    private data class CachedElement(
        val node: AccessibilityNodeInfo,
        val timestamp: Long = System.currentTimeMillis()
    ) {
        fun isExpired(timeoutMs: Long): Boolean {
            return System.currentTimeMillis() - timestamp > timeoutMs
        }
    }

    // ========== CACHE MANAGEMENT ==========
    
    /**
     * Clear cache khi cần thiết
     */
    fun clearCache() {
        elementCache.clear()
        searchCache.clear()
        logInfo("Đã xóa cache")
    }
    
    /**
     * Clean expired cache entries
     */
    private fun cleanExpiredCache() {
        val currentTime = System.currentTimeMillis()
        elementCache.entries.removeIf { it.value.isExpired(cacheTimeoutMs) }
        // Đơn giản hóa: xóa search cache sau một thời gian nhất định
        if (searchCache.size > MAX_CACHE_SIZE / 2) {
            searchCache.clear()
        }
    }
    
    // ========== ENHANCED SEARCH METHODS ==========
    
    /**
     * Tìm element theo text chính xác với cache
     */
    fun findElementByExactText(text: String, useCache: Boolean = true): AccessibilityNodeInfo? {
        val cacheKey = "exact_text:$text"
        
        if (useCache) {
            elementCache[cacheKey]?.let { cached ->
                if (!cached.isExpired(cacheTimeoutMs)) {
                    logInfo("Tìm thấy element từ cache với text: '$text'")
                    return cached.node
                }
            }
        }
        
        val rootNode = service.rootInActiveWindow ?: return null
        
        val nodes = rootNode.findAccessibilityNodeInfosByText(text)
        val result = if (nodes.isNotEmpty()) {
            logInfo("Tìm thấy element với text chính xác: '$text'")
            nodes[0]
        } else {
            logInfo("Không tìm thấy element với text chính xác: '$text'")
            null
        }
        
        // Cache result nếu tìm thấy
        if (result != null && useCache) {
            if (elementCache.size >= MAX_CACHE_SIZE) {
                cleanExpiredCache()
            }
            elementCache[cacheKey] = CachedElement(result)
        }
        
        return result
    }

    /**
     * Tìm element theo text chứa chuỗi con (partial match) với timeout
     */
    fun findElementByPartialText(partialText: String, timeoutMs: Long = defaultTimeoutMs): AccessibilityNodeInfo? {
        val startTime = System.currentTimeMillis()
        
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            val rootNode = service.rootInActiveWindow ?: continue
            val result = findNodeByPartialText(rootNode, partialText, 0)
            if (result != null) return result
            
            // Wait một chút trước khi retry
            Thread.sleep(100)
        }
        
        logError("Timeout khi tìm element với partial text: '$partialText'", null)
        return null
    }
    
    /**
     * Wait cho element xuất hiện với timeout
     */
    fun waitForElement(
        text: String? = null,
        resourceId: String? = null,
        className: String? = null,
        timeoutMs: Long = defaultTimeoutMs,
        checkIntervalMs: Long = 200
    ): AccessibilityNodeInfo? {
        val startTime = System.currentTimeMillis()
        
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            val element = findElementByMultipleCriteria(text, resourceId, className)
            if (element != null) {
                logInfo("Element xuất hiện sau ${System.currentTimeMillis() - startTime}ms")
                return element
            }
            
            Thread.sleep(checkIntervalMs)
        }
        
        logError("Timeout khi chờ element xuất hiện", null)
        return null
    }
    
    /**
     * Wait cho element biến mất
     */
    fun waitForElementToDisappear(
        text: String? = null,
        resourceId: String? = null,
        timeoutMs: Long = defaultTimeoutMs
    ): Boolean {
        val startTime = System.currentTimeMillis()
        
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            val element = findElementByMultipleCriteria(text, resourceId)
            if (element == null) {
                logInfo("Element đã biến mất sau ${System.currentTimeMillis() - startTime}ms")
                return true
            }
            
            Thread.sleep(200)
        }
        
        logError("Timeout khi chờ element biến mất", null)
        return false
    }

    /**
     * Tìm element theo resource ID
     */
    fun findElementByResourceId(resourceId: String): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        
        return findNodeByResourceId(rootNode, resourceId, 0)
    }

    /**
     * Tìm element theo class name
     */
    fun findElementByClassName(className: String): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        
        return findNodeByClassName(rootNode, className, 0)
    }

    /**
     * Tìm element theo content description
     */
    fun findElementByContentDescription(description: String): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        
        return findNodeByContentDescription(rootNode, description, 0)
    }

    /**
     * Tìm element theo regex pattern
     */
    fun findElementByRegex(pattern: String): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        
        return try {
            val regex = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE)
            findNodeByRegex(rootNode, regex, 0)
        } catch (e: PatternSyntaxException) {
            logError("Regex pattern không hợp lệ: $pattern", e)
            null
        }
    }

    /**
     * Tìm element theo nhiều tiêu chí (text, resourceId, className)
     */
    fun findElementByMultipleCriteria(
        text: String? = null,
        resourceId: String? = null,
        className: String? = null,
        contentDescription: String? = null
    ): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        
        return findNodeByMultipleCriteria(rootNode, text, resourceId, className, contentDescription, 0)
    }

    /**
     * Tìm element có thể click được
     */
    fun findClickableElement(text: String? = null, resourceId: String? = null): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        
        return findClickableNode(rootNode, text, resourceId, 0)
    }

    /**
     * Tìm element có thể edit được (input field)
     */
    fun findEditableElement(hint: String? = null, resourceId: String? = null): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        
        return findEditableNode(rootNode, hint, resourceId, 0)
    }

    /**
     * Tìm tất cả elements thỏa mãn điều kiện
     */
    fun findAllElementsByText(text: String): List<AccessibilityNodeInfo> {
        val rootNode = service.rootInActiveWindow ?: return emptyList()
        
        val nodes = rootNode.findAccessibilityNodeInfosByText(text)
        logInfo("Tìm thấy ${nodes.size} elements với text: '$text'")
        return nodes
    }
    
    /**
     * Tìm tất cả elements theo nhiều tiêu chí
     */
    fun findAllElementsByMultipleCriteria(
        text: String? = null,
        resourceId: String? = null,
        className: String? = null,
        contentDescription: String? = null
    ): List<AccessibilityNodeInfo> {
        val rootNode = service.rootInActiveWindow ?: return emptyList()
        
        val results = mutableListOf<AccessibilityNodeInfo>()
        findAllNodesByMultipleCriteria(rootNode, text, resourceId, className, contentDescription, results, 0)
        
        logInfo("Tìm thấy ${results.size} elements thỏa mãn điều kiện")
        return results
    }
    
    /**
     * Tìm elements trong một vùng cụ thể
     */
    fun findElementsInArea(
        x: Int, y: Int, width: Int, height: Int,
        text: String? = null,
        resourceId: String? = null
    ): List<AccessibilityNodeInfo> {
        val rootNode = service.rootInActiveWindow ?: return emptyList()
        
        val results = mutableListOf<AccessibilityNodeInfo>()
        findNodesInArea(rootNode, x, y, width, height, text, resourceId, results, 0)
        
        logInfo("Tìm thấy ${results.size} elements trong vùng ($x, $y, $width, $height)")
        return results
    }

    /**
     * Tìm element gần nhất với tọa độ
     */
    fun findElementNearCoordinates(x: Int, y: Int, maxDistance: Int = 100): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        
        return findNodeNearCoordinates(rootNode, x, y, maxDistance, 0)
    }

    /**
     * Kiểm tra element có tồn tại không
     */
    fun isElementExists(
        text: String? = null,
        resourceId: String? = null,
        className: String? = null
    ): Boolean {
        return findElementByMultipleCriteria(text, resourceId, className) != null
    }

    // ========== BATCH OPERATIONS ==========
    
    /**
     * Click nhiều elements cùng lúc
     */
    fun clickMultipleElements(
        elements: List<AccessibilityNodeInfo>,
        delayMs: Long = 100
    ): List<Boolean> {
        val results = mutableListOf<Boolean>()
        
        elements.forEach { element ->
            val result = if (element.isClickable) {
                logInfo("Click vào element: ${element.text ?: element.viewIdResourceName}")
                interaction.clickNode(element)
            } else {
                logError("Element không thể click được", null)
                false
            }
            results.add(result)
            
            if (delayMs > 0) {
                Thread.sleep(delayMs)
            }
        }
        
        return results
    }
    
    /**
     * Tìm và click tất cả elements thỏa mãn điều kiện
     */
    fun findAndClickAllElements(
        text: String? = null,
        resourceId: String? = null,
        className: String? = null,
        delayMs: Long = 200
    ): Int {
        val elements = findAllElementsByMultipleCriteria(text, resourceId, className)
        val clickableElements = elements.filter { it.isClickable }
        
        logInfo("Tìm thấy ${clickableElements.size} elements có thể click")
        
        val results = clickMultipleElements(clickableElements, delayMs)
        val successCount = results.count { it }
        
        logInfo("Click thành công $successCount/${clickableElements.size} elements")
        return successCount
    }
    
    // ========== ENHANCED CLICK METHODS ==========
    
    /**
     * Click vào element theo text với retry
     */
    fun clickElementByText(text: String, maxRetries: Int = 3): Boolean {
        repeat(maxRetries) { attempt ->
            val element = findElementByExactText(text)
            if (element != null) {
                logInfo("Click vào element với text: '$text' (lần thử ${attempt + 1})")
                val result = interaction.clickNode(element)
                if (result) return true
            }
            
            if (attempt < maxRetries - 1) {
                Thread.sleep(500)
            }
        }
        
        logError("Không thể click element với text: '$text' sau $maxRetries lần thử", null)
        return false
    }
    
    /**
     * Click với validation
     */
    fun clickElementWithValidation(
        text: String? = null,
        resourceId: String? = null,
        validateAfterClick: (() -> Boolean)? = null
    ): Boolean {
        val element = findElementByMultipleCriteria(text, resourceId)
        if (element == null) {
            logError("Không tìm thấy element để click", null)
            return false
        }
        
        if (!element.isClickable) {
            logError("Element không thể click được", null)
            return false
        }
        
        logInfo("Click vào element: ${element.text ?: element.viewIdResourceName}")
        val clickResult = interaction.clickNode(element)
        
        if (clickResult && validateAfterClick != null) {
            Thread.sleep(500) // Wait for UI update
            val validationResult = validateAfterClick()
            logInfo("Validation sau click: $validationResult")
            return validationResult
        }
        
        return clickResult
    }

    /**
     * Click vào element theo resource ID
     */
    fun clickElementByResourceId(resourceId: String): Boolean {
        val element = findElementByResourceId(resourceId)
        return if (element != null) {
            logInfo("Click vào element với resource ID: '$resourceId'")
            interaction.clickNode(element)
        } else {
            logError("Không tìm thấy element để click với resource ID: '$resourceId'", null)
            false
        }
    }

    /**
     * Click vào element có thể click được đầu tiên
     */
    fun clickFirstClickableElement(): Boolean {
        val rootNode = service.rootInActiveWindow ?: return false
        
        val clickableNode = findFirstClickableNode(rootNode, 0)
        return if (clickableNode != null) {
            logInfo("Click vào element có thể click được đầu tiên")
            interaction.clickNode(clickableNode)
        } else {
            logError("Không tìm thấy element nào có thể click được", null)
            false
        }
    }

    /**
     * Nhập text vào element có thể edit được
     */
    fun inputTextToEditableElement(text: String, hint: String? = null): Boolean {
        val element = findEditableElement(hint)
        return if (element != null) {
            logInfo("Nhập text '$text' vào element có thể edit")
            interaction.setTextToNode(element, text)
        } else {
            logError("Không tìm thấy element có thể edit để nhập text", null)
            false
        }
    }

    /**
     * Lấy text của element
     */
    fun getElementText(element: AccessibilityNodeInfo): String? {
        return element.text?.toString()
    }

    /**
     * Lấy resource ID của element
     */
    fun getElementResourceId(element: AccessibilityNodeInfo): String? {
        return element.viewIdResourceName
    }

    /**
     * Lấy bounds của element
     */
    fun getElementBounds(element: AccessibilityNodeInfo): android.graphics.Rect? {
        val bounds = android.graphics.Rect()
        element.getBoundsInScreen(bounds)
        return bounds
    }

    /**
     * Kiểm tra element có visible không
     */
    fun isElementVisible(element: AccessibilityNodeInfo): Boolean {
        return element.isVisibleToUser
    }

    /**
     * Kiểm tra element có enabled không
     */
    fun isElementEnabled(element: AccessibilityNodeInfo): Boolean {
        return element.isEnabled
    }

    /**
     * Kiểm tra element có clickable không
     */
    fun isElementClickable(element: AccessibilityNodeInfo): Boolean {
        return element.isClickable
    }

    // ========== PRIVATE HELPER METHODS ==========

    /**
     * Lấy hint text của node một cách an toàn (tương thích với API < 26)
     */
    private fun getHintText(node: AccessibilityNodeInfo): String? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()
        } else {
            // Fallback cho API < 26: sử dụng content description hoặc text
            node.contentDescription?.toString() ?: node.text?.toString()
        }
    }

    private fun findNodeByPartialText(node: AccessibilityNodeInfo, partialText: String, depth: Int = 0): AccessibilityNodeInfo? {
        // Giới hạn độ sâu để tránh stack overflow
        if (depth > MAX_SEARCH_DEPTH) return null
        
        // Kiểm tra text của node hiện tại
        node.text?.toString()?.let { text ->
            if (text.contains(partialText, ignoreCase = true)) {
                return node
            }
        }
        
        // Kiểm tra content description
        node.contentDescription?.toString()?.let { description ->
            if (description.contains(partialText, ignoreCase = true)) {
                return node
            }
        }
        
        // Tìm kiếm trong các node con
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByPartialText(child, partialText, depth + 1)
            if (found != null) return found
        }
        
        return null
    }
    
    /**
     * Tìm tất cả nodes theo nhiều tiêu chí với depth limit
     */
    private fun findAllNodesByMultipleCriteria(
        node: AccessibilityNodeInfo,
        text: String?,
        resourceId: String?,
        className: String?,
        contentDescription: String?,
        results: MutableList<AccessibilityNodeInfo>,
        depth: Int
    ) {
        if (depth > MAX_SEARCH_DEPTH) return
        
        var matches = 0
        var totalCriteria = 0
        
        text?.let {
            totalCriteria++
            if (node.text?.toString()?.contains(it, ignoreCase = true) == true) {
                matches++
            }
        }
        
        resourceId?.let {
            totalCriteria++
            if (node.viewIdResourceName == it) {
                matches++
            }
        }
        
        className?.let {
            totalCriteria++
            if (node.className?.toString() == it) {
                matches++
            }
        }
        
        contentDescription?.let {
            totalCriteria++
            if (node.contentDescription?.toString()?.contains(it, ignoreCase = true) == true) {
                matches++
            }
        }
        
        // Thêm node nếu tất cả tiêu chí đều khớp
        if (totalCriteria > 0 && matches == totalCriteria) {
            results.add(node)
        }
        
        // Tìm kiếm trong các node con
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findAllNodesByMultipleCriteria(child, text, resourceId, className, contentDescription, results, depth + 1)
        }
    }
    
    /**
     * Tìm nodes trong một vùng cụ thể
     */
    private fun findNodesInArea(
        node: AccessibilityNodeInfo,
        x: Int, y: Int, width: Int, height: Int,
        text: String?,
        resourceId: String?,
        results: MutableList<AccessibilityNodeInfo>,
        depth: Int
    ) {
        if (depth > MAX_SEARCH_DEPTH) return
        
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        
        // Kiểm tra xem node có nằm trong vùng không
        if (bounds.intersect(x, y, x + width, y + height)) {
            var matches = true
            
            text?.let {
                matches = matches && (node.text?.toString()?.contains(it, ignoreCase = true) == true)
            }
            
            resourceId?.let {
                matches = matches && (node.viewIdResourceName == it)
            }
            
            if (matches) {
                results.add(node)
            }
        }
        
        // Tìm kiếm trong các node con
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNodesInArea(child, x, y, width, height, text, resourceId, results, depth + 1)
        }
    }

    private fun findNodeByResourceId(node: AccessibilityNodeInfo, resourceId: String, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > MAX_SEARCH_DEPTH) return null
        
        if (node.viewIdResourceName == resourceId) {
            return node
        }
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByResourceId(child, resourceId, depth + 1)
            if (found != null) return found
        }
        
        return null
    }

    private fun findNodeByClassName(node: AccessibilityNodeInfo, className: String, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > MAX_SEARCH_DEPTH) return null
        
        if (node.className?.toString() == className) {
            return node
        }
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByClassName(child, className, depth + 1)
            if (found != null) return found
        }
        
        return null
    }

    private fun findNodeByContentDescription(node: AccessibilityNodeInfo, description: String, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > MAX_SEARCH_DEPTH) return null
        
        if (node.contentDescription?.toString() == description) {
            return node
        }
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByContentDescription(child, description, depth + 1)
            if (found != null) return found
        }
        
        return null
    }

    private fun findNodeByRegex(node: AccessibilityNodeInfo, pattern: Pattern, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > MAX_SEARCH_DEPTH) return null
        
        // Kiểm tra text
        node.text?.toString()?.let { text ->
            if (pattern.matcher(text).find()) {
                return node
            }
        }
        
        // Kiểm tra content description
        node.contentDescription?.toString()?.let { description ->
            if (pattern.matcher(description).find()) {
                return node
            }
        }
        
        // Tìm kiếm trong các node con
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByRegex(child, pattern, depth + 1)
            if (found != null) return found
        }
        
        return null
    }

    private fun findNodeByMultipleCriteria(
        node: AccessibilityNodeInfo,
        text: String?,
        resourceId: String?,
        className: String?,
        contentDescription: String?,
        depth: Int = 0
    ): AccessibilityNodeInfo? {
        if (depth > MAX_SEARCH_DEPTH) return null
        
        var matches = 0
        var totalCriteria = 0
        
        text?.let {
            totalCriteria++
            if (node.text?.toString()?.contains(it, ignoreCase = true) == true) {
                matches++
            }
        }
        
        resourceId?.let {
            totalCriteria++
            if (node.viewIdResourceName == it) {
                matches++
            }
        }
        
        className?.let {
            totalCriteria++
            if (node.className?.toString() == it) {
                matches++
            }
        }
        
        contentDescription?.let {
            totalCriteria++
            if (node.contentDescription?.toString()?.contains(it, ignoreCase = true) == true) {
                matches++
            }
        }
        
        // Trả về node nếu tất cả tiêu chí đều khớp
        if (totalCriteria > 0 && matches == totalCriteria) {
            return node
        }
        
        // Tìm kiếm trong các node con
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByMultipleCriteria(child, text, resourceId, className, contentDescription, depth + 1)
            if (found != null) return found
        }
        
        return null
    }

    private fun findClickableNode(node: AccessibilityNodeInfo, text: String?, resourceId: String?, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > MAX_SEARCH_DEPTH) return null
        
        if (node.isClickable) {
            // Kiểm tra text nếu được cung cấp
            text?.let {
                if (node.text?.toString()?.contains(it, ignoreCase = true) != true) {
                    return null
                }
            }
            
            // Kiểm tra resource ID nếu được cung cấp
            resourceId?.let {
                if (node.viewIdResourceName != it) {
                    return null
                }
            }
            
            return node
        }
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findClickableNode(child, text, resourceId, depth + 1)
            if (found != null) return found
        }
        
        return null
    }

    private fun findEditableNode(node: AccessibilityNodeInfo, hint: String?, resourceId: String?, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > MAX_SEARCH_DEPTH) return null
        
        if (node.isEditable) {
            // Kiểm tra hint nếu được cung cấp
            hint?.let {
                if (getHintText(node)?.contains(it, ignoreCase = true) != true) {
                    return null
                }
            }
            
            // Kiểm tra resource ID nếu được cung cấp
            resourceId?.let {
                if (node.viewIdResourceName != it) {
                    return null
                }
            }
            
            return node
        }
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditableNode(child, hint, resourceId, depth + 1)
            if (found != null) return found
        }
        
        return null
    }

    private fun findNodeNearCoordinates(node: AccessibilityNodeInfo, x: Int, y: Int, maxDistance: Int, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > MAX_SEARCH_DEPTH) return null
        
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        
        val centerX = bounds.centerX()
        val centerY = bounds.centerY()
        val distance = kotlin.math.sqrt(((x - centerX) * (x - centerX) + (y - centerY) * (y - centerY)).toDouble()).toInt()
        
        if (distance <= maxDistance) {
            return node
        }
        
        var closestNode: AccessibilityNodeInfo? = null
        var minDistance = Int.MAX_VALUE
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeNearCoordinates(child, x, y, maxDistance, depth + 1)
            if (found != null) {
                val foundBounds = android.graphics.Rect()
                found.getBoundsInScreen(foundBounds)
                val foundCenterX = foundBounds.centerX()
                val foundCenterY = foundBounds.centerY()
                val foundDistance = kotlin.math.sqrt(((x - foundCenterX) * (x - foundCenterX) + (y - foundCenterY) * (y - foundCenterY)).toDouble()).toInt()
                
                if (foundDistance < minDistance) {
                    minDistance = foundDistance
                    closestNode = found
                }
            }
        }
        
        return closestNode
    }

    private fun findFirstClickableNode(node: AccessibilityNodeInfo, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > MAX_SEARCH_DEPTH) return null
        
        if (node.isClickable) {
            return node
        }
        
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirstClickableNode(child, depth + 1)
            if (found != null) return found
        }
        
        return null
    }

    // ========== UTILITY METHODS ==========
    
    /**
     * Cleanup resources và recycle nodes
     */
    fun cleanup() {
        elementCache.values.forEach { cached ->
            try {
                @Suppress("DEPRECATION")
                cached.node.recycle()
            } catch (e: Exception) {
                logError("Lỗi khi recycle node", e)
            }
        }
        elementCache.clear()
        searchCache.clear()
        logInfo("Đã cleanup resources")
    }
    
    /**
     * Lấy thống kê cache
     */
    fun getCacheStats(): String {
        return "Element cache: ${elementCache.size}/$MAX_CACHE_SIZE, Search cache: ${searchCache.size}"
    }
    
    /**
     * Kiểm tra element có trong viewport không
     */
    fun isElementInViewport(element: AccessibilityNodeInfo): Boolean {
        val bounds = android.graphics.Rect()
        element.getBoundsInScreen(bounds)
        
        // Lấy kích thước màn hình (giả sử)
        val screenWidth = 1080 // Có thể lấy từ DisplayMetrics
        val screenHeight = 1920
        
        return bounds.left >= 0 && bounds.top >= 0 && 
               bounds.right <= screenWidth && bounds.bottom <= screenHeight
    }
    
    /**
     * Scroll để element vào viewport
     */
    fun scrollToElement(element: AccessibilityNodeInfo): Boolean {
        if (isElementInViewport(element)) {
            logInfo("Element đã trong viewport")
            return true
        }
        
        val bounds = android.graphics.Rect()
        element.getBoundsInScreen(bounds)
        
        // Scroll action (cần implement scroll logic)
        logInfo("Cần scroll để element vào viewport: $bounds")
        return false
    }

    // ========== LOGGING METHODS ==========

    private fun logInfo(message: String) {
        Log.d(TAG, message)
        logger?.log(message)
        WebSocketManager.sendLog(message)
    }

    private fun logError(message: String, exception: Exception?) {
        val fullMessage = if (exception != null) "$message: ${exception.message}" else message
        Log.e(TAG, fullMessage, exception)
        logger?.log(fullMessage)
        WebSocketManager.sendLog(fullMessage)
    }
}
