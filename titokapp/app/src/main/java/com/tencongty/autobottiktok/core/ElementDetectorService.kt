package com.tencongty.autobottiktok.core

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.manager.ServiceManager

/**
 * Service để detect và phân tích element
 */
class ElementDetectorService {
    
    companion object {
        private const val TAG = "ElementDetectorService"
        
        @Volatile
        private var INSTANCE: ElementDetectorService? = null
        
        fun getInstance(): ElementDetectorService {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ElementDetectorService().also { INSTANCE = it }
            }
        }
    }
    
    /**
     * Lấy root node hiện tại
     */
    fun getCurrentRootNode(): AccessibilityNodeInfo? {
        val service = ServiceManager.getAccessibilityService()
        return service?.rootInActiveWindow
    }
    
    /**
     * Tìm element tại vị trí x, y - ViewTreeCache đã bị tắt
     */
    fun findElementAtPosition(x: Int, y: Int): List<CachedNode>? {
        Log.d(TAG, "ViewTreeCache đã bị tắt - không thể tìm element tại vị trí ($x, $y)")
        return null
    }
    
    /**
     * Lấy tên element
     */
    private fun getElementName(element: CachedNode): String {
        return when {
            !element.text.isNullOrBlank() -> element.text!!
            !element.contentDescription.isNullOrBlank() -> element.contentDescription!!
            !element.viewIdResourceName.isNullOrBlank() -> element.viewIdResourceName!!.substringAfterLast('/')
            else -> "Unnamed"
        }
    }
    
    /**
     * Tìm tất cả elements có thể tương tác trong màn hình hiện tại - ViewTreeCache đã bị tắt
     */
    fun getAllInteractiveElements(): List<CachedNode>? {
        Log.d(TAG, "ViewTreeCache đã bị tắt - không thể lấy interactive elements")
        return null
    }
    
    /**
     * Tìm element theo text - ViewTreeCache đã bị tắt
     */
    fun findElementByText(text: String): List<CachedNode>? {
        Log.d(TAG, "ViewTreeCache đã bị tắt - không thể tìm element theo text '$text'")
        return null
    }
    
    /**
     * Tìm element theo resource ID - ViewTreeCache đã bị tắt
     */
    fun findElementByResourceId(resourceId: String): List<CachedNode>? {
        Log.d(TAG, "ViewTreeCache đã bị tắt - không thể tìm element theo resource ID '$resourceId'")
        return null
    }
    
    /**
     * Click vào element tại vị trí x, y
     */
    fun clickElementAtPosition(x: Int, y: Int): Boolean {
        val elements = findElementAtPosition(x, y)
        if (elements.isNullOrEmpty()) {
            Log.w(TAG, "Không tìm thấy element nào tại vị trí ($x, $y)")
            return false
        }
        
        // Click vào element đầu tiên tìm thấy
        return try {
            val service = ServiceManager.getAccessibilityService()
            if (service != null) {
                val action = 1 // GLOBAL_ACTION_CLICK
                service.performGlobalAction(action)
                Log.d(TAG, "Đã click vào element tại vị trí ($x, $y)")
                true
            } else {
                Log.e(TAG, "Accessibility service không khả dụng")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi click element", e)
            false
        }
    }
    
    /**
     * Scroll đến element
     */
    fun scrollToElement(element: CachedNode): Boolean {
        return try {
            val service = ServiceManager.getAccessibilityService()
            if (service != null) {
                val action = 2 // GLOBAL_ACTION_SCROLL_FORWARD
                service.performGlobalAction(action)
                Log.d(TAG, "Đã scroll đến element")
                true
            } else {
                Log.e(TAG, "Accessibility service không khả dụng")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi scroll đến element", e)
            false
        }
    }
    
    /**
     * Lấy thông tin về màn hình hiện tại
     */
    fun getCurrentScreenInfo(): String? {
        val rootNode = getCurrentRootNode()
        if (rootNode == null) {
            Log.e(TAG, "Không thể lấy root node")
            return null
        }
        
        return try {
            val packageName = rootNode.packageName?.toString() ?: "Unknown"
            val className = rootNode.className?.toString() ?: "Unknown"
            val childCount = rootNode.childCount
            
            "Package: $packageName\nClass: $className\nChild Count: $childCount"
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi lấy thông tin màn hình", e)
            null
        }
    }
}