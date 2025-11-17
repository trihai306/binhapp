package com.tencongty.autobottiktok.automation

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.websocket.WebSocketManager
import kotlinx.coroutines.delay

/**
 * NetworkToggleAutomation - Tự động hóa việc bật/tắt Mobile Data thông qua UI
 * Sử dụng Accessibility Service để giả lập người dùng thao tác
 */
class NetworkToggleAutomation(private val accessibilityService: AccessibilityService) {
    
    companion object {
        private const val TAG = "NetworkToggleAutomation"
        
        // Timing constants
        private const val WAIT_FOR_UI_MS = 2000L
        private const val WAIT_FOR_TOGGLE_MS = 1000L
        private const val WAIT_FOR_SETTINGS_MS = 3000L
        
        // Text patterns to search for (multiple languages)
        private val MOBILE_DATA_TEXTS = listOf(
            "Mobile data", "mobile data", "MOBILE DATA",
            "Dữ liệu di động", "dữ liệu di động", "DỮ LIỆU DI ĐỘNG",
            "Data", "DATA", "data",
            "Cellular", "cellular", "CELLULAR",
            "4G", "5G", "LTE"
        )
        
        private val SETTINGS_TEXTS = listOf(
            "Settings", "SETTINGS", "settings",
            "Cài đặt", "CÀI ĐẶT", "cài đặt"
        )
        
        private val NETWORK_TEXTS = listOf(
            "Network", "NETWORK", "network",
            "Mạng", "MẠNG", "mạng",
            "Connections", "CONNECTIONS", "connections",
            "Kết nối", "KẾT NỐI", "kết nối"
        )
    }
    
    /**
     * Phương pháp 1: Sử dụng Quick Settings Panel (kéo thanh notification xuống)
     */
    suspend fun toggleMobileDataViaQuickSettings(): Boolean {
        return try {
            Log.d(TAG, "🔽 Bắt đầu toggle Mobile Data qua Quick Settings")
            WebSocketManager.sendLog("🔽 Bắt đầu toggle Mobile Data qua Quick Settings")
            
            // 1. Kéo xuống notification panel
            if (!pullDownNotificationPanel()) {
                Log.e(TAG, "❌ Không thể kéo xuống notification panel")
                return false
            }
            
            delay(WAIT_FOR_UI_MS)
            
            // 2. Kéo xuống lần nữa để hiện Quick Settings
            if (!pullDownQuickSettings()) {
                Log.e(TAG, "❌ Không thể mở Quick Settings")
                return false
            }
            
            delay(WAIT_FOR_UI_MS)
            
            // 3. Tìm và click Mobile Data toggle
            if (!findAndClickMobileDataToggle()) {
                Log.e(TAG, "❌ Không tìm thấy Mobile Data toggle")
                return false
            }
            
            delay(WAIT_FOR_TOGGLE_MS)
            
            // 4. Đóng notification panel
            collapseNotificationPanel()
            
            Log.d(TAG, "✅ Toggle Mobile Data qua Quick Settings thành công")
            WebSocketManager.sendLog("✅ Toggle Mobile Data qua Quick Settings thành công")
            return true
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi khi toggle qua Quick Settings: ${e.message}")
            WebSocketManager.sendLog("❌ Lỗi khi toggle qua Quick Settings: ${e.message}")
            false
        }
    }
    
    /**
     * Phương pháp 2: Mở Settings và điều hướng đến Mobile Data
     */
    suspend fun toggleMobileDataViaSettings(): Boolean {
        return try {
            Log.d(TAG, "⚙️ Bắt đầu toggle Mobile Data qua Settings")
            WebSocketManager.sendLog("⚙️ Bắt đầu toggle Mobile Data qua Settings")
            
            // 1. Mở Settings app
            if (!openSettings()) {
                Log.e(TAG, "❌ Không thể mở Settings")
                return false
            }
            
            delay(WAIT_FOR_SETTINGS_MS)
            
            // 2. Tìm và click "Network" hoặc "Connections"
            if (!navigateToNetworkSettings()) {
                Log.e(TAG, "❌ Không thể điều hướng đến Network settings")
                return false
            }
            
            delay(WAIT_FOR_UI_MS)
            
            // 3. Tìm và click Mobile Data
            if (!findAndClickMobileDataInSettings()) {
                Log.e(TAG, "❌ Không tìm thấy Mobile Data trong Settings")
                return false
            }
            
            delay(WAIT_FOR_TOGGLE_MS)
            
            // 4. Quay lại home
            returnToHome()
            
            Log.d(TAG, "✅ Toggle Mobile Data qua Settings thành công")
            WebSocketManager.sendLog("✅ Toggle Mobile Data qua Settings thành công")
            return true
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi khi toggle qua Settings: ${e.message}")
            WebSocketManager.sendLog("❌ Lỗi khi toggle qua Settings: ${e.message}")
            false
        }
    }
    
    /**
     * Kéo xuống notification panel
     */
    private fun pullDownNotificationPanel(): Boolean {
        return try {
            val success = accessibilityService.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            Log.d(TAG, "Pull down notification panel: $success")
            success
        } catch (e: Exception) {
            Log.e(TAG, "Error pulling down notification panel: ${e.message}")
            false
        }
    }
    
    /**
     * Kéo xuống Quick Settings (thường cần kéo 2 lần)
     */
    private fun pullDownQuickSettings(): Boolean {
        return try {
            val success = accessibilityService.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            Log.d(TAG, "Pull down quick settings: $success")
            success
        } catch (e: Exception) {
            Log.e(TAG, "Error pulling down quick settings: ${e.message}")
            // Fallback: kéo notification panel lần nữa
            pullDownNotificationPanel()
        }
    }
    
    /**
     * Đóng notification panel
     */
    private fun collapseNotificationPanel(): Boolean {
        return try {
            // Thường chỉ cần nhấn back hoặc click outside
            val success = accessibilityService.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            Log.d(TAG, "Collapse notification panel: $success")
            success
        } catch (e: Exception) {
            Log.e(TAG, "Error collapsing notification panel: ${e.message}")
            false
        }
    }
    
    /**
     * Tìm và click Mobile Data toggle trong Quick Settings
     */
    private fun findAndClickMobileDataToggle(): Boolean {
        val rootNode = accessibilityService.rootInActiveWindow ?: return false
        
        return try {
            // Tìm node có text liên quan đến Mobile Data
            val mobileDataNode = findNodeByTexts(rootNode, MOBILE_DATA_TEXTS)
            
            if (mobileDataNode != null) {
                Log.d(TAG, "🎯 Tìm thấy Mobile Data toggle: ${mobileDataNode.text}")
                val clicked = mobileDataNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                mobileDataNode.recycle()
                clicked
            } else {
                Log.w(TAG, "⚠️ Không tìm thấy Mobile Data toggle trong Quick Settings")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error finding mobile data toggle: ${e.message}")
            false
        } finally {
            rootNode.recycle()
        }
    }
    
    /**
     * Mở Settings app
     */
    private fun openSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            accessibilityService.startActivity(intent)
            Log.d(TAG, "⚙️ Đã mở Settings app")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error opening Settings: ${e.message}")
            false
        }
    }
    
    /**
     * Điều hướng đến Network settings
     */
    private fun navigateToNetworkSettings(): Boolean {
        val rootNode = accessibilityService.rootInActiveWindow ?: return false
        
        return try {
            // Tìm "Network" hoặc "Connections"
            val networkNode = findNodeByTexts(rootNode, NETWORK_TEXTS)
            
            if (networkNode != null) {
                Log.d(TAG, "🌐 Tìm thấy Network settings: ${networkNode.text}")
                val clicked = networkNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                networkNode.recycle()
                clicked
            } else {
                Log.w(TAG, "⚠️ Không tìm thấy Network settings")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error navigating to network settings: ${e.message}")
            false
        } finally {
            rootNode.recycle()
        }
    }
    
    /**
     * Tìm và click Mobile Data trong Settings
     */
    private fun findAndClickMobileDataInSettings(): Boolean {
        val rootNode = accessibilityService.rootInActiveWindow ?: return false
        
        return try {
            // Tìm Mobile Data setting
            val mobileDataNode = findNodeByTexts(rootNode, MOBILE_DATA_TEXTS)
            
            if (mobileDataNode != null) {
                Log.d(TAG, "📱 Tìm thấy Mobile Data setting: ${mobileDataNode.text}")
                
                // Có thể là switch hoặc clickable item
                val clicked = if (mobileDataNode.isCheckable) {
                    // Nếu là switch, toggle nó
                    mobileDataNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } else {
                    // Nếu là menu item, click để vào
                    mobileDataNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                
                mobileDataNode.recycle()
                clicked
            } else {
                Log.w(TAG, "⚠️ Không tìm thấy Mobile Data trong Settings")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error finding mobile data in settings: ${e.message}")
            false
        } finally {
            rootNode.recycle()
        }
    }
    
    /**
     * Quay về home screen
     */
    private fun returnToHome(): Boolean {
        return try {
            val success = accessibilityService.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            Log.d(TAG, "🏠 Quay về home: $success")
            success
        } catch (e: Exception) {
            Log.e(TAG, "Error returning to home: ${e.message}")
            false
        }
    }
    
    /**
     * Tìm node theo danh sách text patterns
     */
    private fun findNodeByTexts(rootNode: AccessibilityNodeInfo, textPatterns: List<String>): AccessibilityNodeInfo? {
        // Tìm theo text
        for (pattern in textPatterns) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(pattern)
            if (nodes.isNotEmpty()) {
                val foundNode = nodes.firstOrNull { it.isClickable || it.isCheckable }
                // Recycle unused nodes
                nodes.filter { it != foundNode }.forEach { it.recycle() }
                if (foundNode != null) {
                    Log.d(TAG, "✅ Tìm thấy node với text: '$pattern' -> '${foundNode.text}'")
                    return foundNode
                }
            }
        }
        
        // Tìm theo content description
        for (pattern in textPatterns) {
            val allNodes = getAllNodes(rootNode)
            val foundNode = allNodes.firstOrNull { node ->
                val contentDesc = node.contentDescription?.toString()
                contentDesc != null && textPatterns.any { 
                    contentDesc.contains(it, ignoreCase = true) 
                } && (node.isClickable || node.isCheckable)
            }
            
            // Recycle unused nodes
            allNodes.filter { it != foundNode }.forEach { it.recycle() }
            
            if (foundNode != null) {
                Log.d(TAG, "✅ Tìm thấy node với content description: '${foundNode.contentDescription}'")
                return foundNode
            }
        }
        
        Log.w(TAG, "⚠️ Không tìm thấy node với các text patterns: ${textPatterns.joinToString(", ")}")
        return null
    }
    
    /**
     * Lấy tất cả nodes từ root một cách đệ quy
     */
    private fun getAllNodes(rootNode: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        
        fun traverseNode(node: AccessibilityNodeInfo) {
            nodes.add(node)
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { child ->
                    traverseNode(child)
                }
            }
        }
        
        traverseNode(rootNode)
        return nodes
    }
    
    /**
     * Log thông tin về tất cả clickable nodes (để debug)
     */
    fun logClickableNodes() {
        val rootNode = accessibilityService.rootInActiveWindow ?: return
        
        try {
            val allNodes = getAllNodes(rootNode)
            val clickableNodes = allNodes.filter { it.isClickable || it.isCheckable }
            
            Log.d(TAG, "📋 Found ${clickableNodes.size} clickable/checkable nodes:")
            WebSocketManager.sendLog("📋 Found ${clickableNodes.size} clickable/checkable nodes:")
            
            clickableNodes.forEachIndexed { index, node ->
                val text = node.text?.toString() ?: "N/A"
                val contentDesc = node.contentDescription?.toString() ?: "N/A"
                val className = node.className?.toString() ?: "N/A"
                val resourceId = node.viewIdResourceName ?: "N/A"
                
                val info = "$index: '$text' | '$contentDesc' | $className | $resourceId"
                Log.d(TAG, info)
                WebSocketManager.sendLog(info)
            }
            
            // Recycle all nodes
            allNodes.forEach { it.recycle() }
            
        } catch (e: Exception) {
            Log.e(TAG, "Error logging clickable nodes: ${e.message}")
        } finally {
            rootNode.recycle()
        }
    }
}
