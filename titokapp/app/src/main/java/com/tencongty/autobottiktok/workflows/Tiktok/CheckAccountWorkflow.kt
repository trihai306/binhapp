package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay

/**
 * Data class chứa thông tin tài khoản TikTok
 */
data class TikTokAccountInfo(
    val username: String,
    val status: String = "Not checked",
    val errorMessage: String? = null
)

/**
 * Workflow để kiểm tra thông tin và trạng thái tài khoản TikTok
 * TODO: Implement logic kiểm tra tài khoản
 */
class CheckAccountWorkflow(
    private val service: AccessibilityService,
    private val username: String
) {
    companion object {
        private const val TAG = "CheckAccountWorkflow"
    }
    
    private val tikTokService = TikTokBaseService(service)
    private val context = service.applicationContext
    private val interaction = tikTokService.interaction
    
    /**
     * Chạy workflow kiểm tra tài khoản
     * TODO: Implement logic kiểm tra tài khoản
     * @return TikTokAccountInfo chứa thông tin tài khoản
     */
    suspend fun run(): TikTokAccountInfo {
        try {
            // Hiển thị overlay
            showWorkflowStatus("Đang kiểm tra tài khoản: $username")
            tikTokService.logInfo("🔍 Bắt đầu workflow kiểm tra tài khoản: $username", "Khởi động", "Start check")
            
            // Bước 1: Click vào tab Profile
            tikTokService.logInfo("👤 Click vào tab Profile...", "Navigate to Profile")
            val profileClicked = clickProfileTab()
            
            if (!profileClicked) {
                tikTokService.logError("❌ Không thể click vào tab Profile", null)
                hideWorkflowStatus()
                return TikTokAccountInfo(
                    username = username,
                    status = "Failed to navigate to Profile",
                    errorMessage = "Không thể mở tab Profile"
                )
            }
            
            tikTokService.logInfo("✅ Đã click vào tab Profile", "Profile opened")
            
            // 🧹 CLEAR TOÀN BỘ CACHE sau khi click Profile
            tikTokService.logInfo("🧹 Clear toàn bộ cache sau khi click Profile", 
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()
            
            delay(2000L) // Đợi Profile load
            
            // Bước 2: Click vào Button "Profile menu"
            tikTokService.logInfo("🔘 Click vào Button 'Profile menu'...", "Click Button")
            val buttonClicked = clickButtonInProfile()
            
            if (!buttonClicked) {
                tikTokService.logError("❌ Không thể click vào Button 'Profile menu'", null)
                hideWorkflowStatus()
                return TikTokAccountInfo(
                    username = username,
                    status = "Failed to click Profile menu button",
                    errorMessage = "Không thể click vào Button 'Profile menu'"
                )
            }
            
            tikTokService.logInfo("✅ Đã click vào Button 'Profile menu' thành công", "Button clicked")
            
            // 🧹 CLEAR TOÀN BỘ CACHE sau khi click Button
            tikTokService.logInfo("🧹 Clear toàn bộ cache sau khi click Button", 
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()
            
            delay(1500L) // Đợi sau khi click Button
            
            // Bước 3: Click vào "Settings and privacy"
            tikTokService.logInfo("⚙️ Click vào 'Settings and privacy'...", "Click Settings")
            val settingsClicked = clickSettingsAndPrivacyButton()
            
            if (!settingsClicked) {
                tikTokService.logError("❌ Không thể click vào 'Settings and privacy'", null)
                hideWorkflowStatus()
                return TikTokAccountInfo(
                    username = username,
                    status = "Failed to click Settings and privacy",
                    errorMessage = "Không thể click vào 'Settings and privacy'"
                )
            }
            
            tikTokService.logInfo("✅ Đã click vào 'Settings and privacy' thành công", "Settings clicked")
            
            // 🧹 CLEAR TOÀN BỘ CACHE sau khi click Settings
            tikTokService.logInfo("🧹 Clear toàn bộ cache sau khi click Settings", 
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()
            
            delay(2000L) // Đợi UI load sau khi click Settings
            
            // Bước 4: Scroll xuống 6 lần
            tikTokService.logInfo("📜 Scroll xuống 6 lần...", "Scroll down")
            val scrollSuccess = scrollDown6Times()
            
            if (!scrollSuccess) {
                tikTokService.logError("❌ Không thể scroll xuống", null)
                hideWorkflowStatus()
                return TikTokAccountInfo(
                    username = username,
                    status = "Failed to scroll",
                    errorMessage = "Không thể scroll xuống"
                )
            }
            
            tikTokService.logInfo("✅ Đã scroll xuống 6 lần thành công", "Scroll completed")
            
            // 🧹 CLEAR TOÀN BỘ CACHE sau khi scroll
            tikTokService.logInfo("🧹 Clear toàn bộ cache sau khi scroll", 
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()
            
            delay(1500L) // Đợi sau khi scroll
            
            // Bước 5: Tìm và click "Switch account"
            tikTokService.logInfo("🔍 Tìm TextView 'Switch account'...", "Find Switch account")
            val switchAccountClicked = clickSwitchAccountByCoordinates()
            
            if (!switchAccountClicked) {
                tikTokService.logError("❌ Không thể click vào 'Switch account'", null)
                hideWorkflowStatus()
                return TikTokAccountInfo(
                    username = username,
                    status = "Failed to click Switch account",
                    errorMessage = "Không thể click vào 'Switch account'"
                )
            }
            
            tikTokService.logInfo("✅ Đã click vào 'Switch account' thành công", "Switch account clicked")
            
            // 🧹 CLEAR TOÀN BỘ CACHE sau khi click Switch account
            tikTokService.logInfo("🧹 Clear toàn bộ cache sau khi click Switch account", 
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()
            
            delay(2000L) // Đợi UI load danh sách accounts
            
            // Bước 6: Click vào Button có name = username
            tikTokService.logInfo("👤 Click vào Button có name = $username...", "Click username Button")
            val usernameButtonClicked = clickUsernameButton()
            
            if (!usernameButtonClicked) {
                tikTokService.logError("❌ Không thể click vào Button username", null)
                hideWorkflowStatus()
                return TikTokAccountInfo(
                    username = username,
                    status = "Failed to click username button",
                    errorMessage = "Không thể click vào Button có name = $username"
                )
            }
            
            tikTokService.logInfo("✅ Đã click vào Button username thành công", "Username button clicked")
            
            // 🧹 CLEAR TOÀN BỘ CACHE sau khi click username button
            tikTokService.logInfo("🧹 Clear toàn bộ cache sau khi click username button", 
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()
            
            delay(2000L) // Đợi sau khi click username button
            
            // TODO: Implement logic kiểm tra tài khoản ở đây (ví dụ: lấy thông tin từ UI)
            
            tikTokService.logInfo("✅ Hoàn thành kiểm tra tài khoản: $username", "Check completed")
            
            hideWorkflowStatus()
            return TikTokAccountInfo(
                username = username,
                status = "Checked successfully (TODO: implement logic)"
            )
            
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi kiểm tra tài khoản: ${e.message}", e)
            hideWorkflowStatus()
            return TikTokAccountInfo(
                username = username,
                status = "Error",
                errorMessage = "Lỗi: ${e.message}"
            )
        }
    }
    
    /**
     * Click vào node theo tọa độ (gesture) - Phương pháp chống lỗi
     */
    private suspend fun clickNodeByCoordinates(node: android.view.accessibility.AccessibilityNodeInfo): Boolean {
        return try {
            // Lấy tọa độ của node
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val centerX = bounds.centerX().toFloat()
            val centerY = bounds.centerY().toFloat()
            
            tikTokService.logInfo("📍 Tọa độ node: x=$centerX, y=$centerY", "Node coordinates")
            
            // Click vào tọa độ bằng gesture
            val path = Path()
            path.moveTo(centerX, centerY)
            
            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 100)) // Click nhanh 100ms
            
            val result = service.dispatchGesture(gestureBuilder.build(), null, null)
            
            if (result) {
                tikTokService.logInfo("✅ Click gesture dispatched thành công", "Click success")
            } else {
                tikTokService.logInfo("❌ Click gesture dispatch thất bại", "Click failed")
            }
            
            delay(300L) // Đợi UI phản hồi
            return result
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi click theo tọa độ: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Scroll xuống 6 lần (giống logic trong RandomVideoInteractionWorkflow)
     */
    private suspend fun scrollDown6Times(): Boolean {
        try {
            tikTokService.logInfo("📜 Bắt đầu scroll xuống 6 lần...", "Start scroll")
            
            for (i in 1..6) {
                tikTokService.logInfo("📜 Scroll lần $i/6...", "Scroll $i")
                
                val scrollSuccess = performOptimizedScroll()
                if (!scrollSuccess) {
                    tikTokService.logError("❌ Scroll lần $i thất bại", null)
                    return false
                }
                
                tikTokService.logInfo("✅ Scroll lần $i thành công", "Scroll $i OK")
                delay(800L) // Đợi giữa các lần scroll
            }
            
            tikTokService.logInfo("✅ Đã scroll xuống 6 lần thành công", "All scrolls completed")
            return true
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi scroll: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Scroll tối ưu (giống RandomVideoInteractionWorkflow)
     */
    private fun performOptimizedScroll(): Boolean {
        return try {
            val displayMetrics = context.resources.displayMetrics
            val screenHeight = displayMetrics.heightPixels.toFloat()
            val screenWidth = displayMetrics.widthPixels.toFloat()

            // Tọa độ tối ưu cho scroll
            val startX = screenWidth * 0.5f
            val startY = screenHeight * 0.9f  // Bắt đầu từ 90% màn hình (rất gần bottom)
            val endX = screenWidth * 0.5f
            val endY = screenHeight * 0.1f    // Kết thúc ở 10% màn hình (rất gần top)

            tikTokService.logInfo("📍 Scroll: ($startX,$startY) → ($endX,$endY)", "Scroll coordinates")

            val path = Path()
            path.moveTo(startX, startY)
            path.lineTo(endX, endY)

            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 1000)) // Duration 1 giây

            val result = service.dispatchGesture(gestureBuilder.build(), null, null)
            
            if (result) {
                tikTokService.logInfo("✅ Scroll gesture dispatched thành công", "Scroll dispatched")
            } else {
                tikTokService.logInfo("❌ Scroll gesture dispatch thất bại", "Scroll failed")
            }
            
            result
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi thực hiện scroll: ${e.message}", e)
            false
        }
    }
    
    /**
     * Tìm TextView text="Switch account" và click theo tọa độ
     */
    private suspend fun clickSwitchAccountByCoordinates(): Boolean {
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = tikTokService.interaction.getAllVisibleNodes(root)
            
            // Tìm TextView có text = "Switch account"
            var switchAccountTextView: android.view.accessibility.AccessibilityNodeInfo? = null
            for (node in allNodes) {
                val className = node.className?.toString() ?: ""
                val text = node.text?.toString() ?: ""
                
                if (className == "android.widget.TextView" && 
                    text.equals("Switch account", ignoreCase = true)) {
                    switchAccountTextView = node
                    tikTokService.logInfo("✅ Tìm thấy TextView: text='$text'", "Found Switch account")
                    break
                }
            }
            
            if (switchAccountTextView == null) {
                tikTokService.logError("❌ Không tìm thấy TextView có text='Switch account'", null)
                return false
            }
            
            // Lấy tọa độ của TextView
            val bounds = Rect()
            switchAccountTextView.getBoundsInScreen(bounds)
            val centerX = bounds.centerX().toFloat()
            val centerY = bounds.centerY().toFloat()
            
            tikTokService.logInfo("📍 Tọa độ TextView 'Switch account': x=$centerX, y=$centerY", 
                "Switch account coordinates")
            
            // Click vào tọa độ bằng gesture
            tikTokService.logInfo("👆 Click vào tọa độ TextView 'Switch account'...", "Click by coordinates")
            
            val path = Path()
            path.moveTo(centerX, centerY)
            
            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 100)) // Click nhanh 100ms
            
            val result = service.dispatchGesture(gestureBuilder.build(), null, null)
            
            if (result) {
                tikTokService.logInfo("✅ Click thành công vào 'Switch account'", "Success")
            } else {
                tikTokService.logError("❌ Click thất bại", null)
            }
            
            return result
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi click Switch account: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Click vào Button có name (contentDescription hoặc text) = username
     */
    private suspend fun clickUsernameButton(): Boolean {
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = tikTokService.interaction.getAllVisibleNodes(root)
            
            // Tìm Button có contentDescription hoặc text = username
            var usernameButton: android.view.accessibility.AccessibilityNodeInfo? = null
            for (node in allNodes) {
                val className = node.className?.toString() ?: ""
                val text = node.text?.toString() ?: ""
                val desc = node.contentDescription?.toString() ?: ""
                
                if (className == "android.widget.Button" && 
                    (text.equals(username, ignoreCase = true) || 
                     desc.equals(username, ignoreCase = true) ||
                     desc.contains(username, ignoreCase = true))) {
                    usernameButton = node
                    tikTokService.logInfo("✅ Tìm thấy Button: text='$text', desc='$desc'", "Found username Button")
                    break
                }
            }
            
            if (usernameButton == null) {
                tikTokService.logError("❌ Không tìm thấy Button có name='$username'", null)
                return false
            }
            
            // Click vào Button theo tọa độ
            tikTokService.logInfo("👆 Click vào Button username theo tọa độ...", "Click username Button")
            val clicked = clickNodeByCoordinates(usernameButton)
            
            if (clicked) {
                tikTokService.logInfo("✅ Click thành công vào Button username", "Success")
            } else {
                tikTokService.logError("❌ Click thất bại", null)
            }
            
            return clicked
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi click Button username: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Click vào Button "Settings and privacy" theo contentDescription
     */
    private suspend fun clickSettingsAndPrivacyButton(): Boolean {
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = tikTokService.interaction.getAllVisibleNodes(root)
            
            // Tìm Button có contentDescription = "Settings and privacy"
            var settingsButton: android.view.accessibility.AccessibilityNodeInfo? = null
            for (node in allNodes) {
                val className = node.className?.toString() ?: ""
                val desc = node.contentDescription?.toString() ?: ""
                
                if (className == "android.widget.Button" && 
                    desc.equals("Settings and privacy", ignoreCase = true)) {
                    settingsButton = node
                    tikTokService.logInfo("✅ Tìm thấy Button: desc='$desc'", "Found Settings Button")
                    break
                }
            }
            
            if (settingsButton == null) {
                tikTokService.logError("❌ Không tìm thấy Button có desc='Settings and privacy'", null)
                return false
            }
            
            // Click vào Button theo tọa độ
            tikTokService.logInfo("👆 Click vào Button 'Settings and privacy' theo tọa độ...", "Click Settings Button")
            val clicked = clickNodeByCoordinates(settingsButton)
            
            if (clicked) {
                tikTokService.logInfo("✅ Click thành công vào Button 'Settings and privacy'", "Success")
            } else {
                tikTokService.logError("❌ Click thất bại", null)
            }
            
            return clicked
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi click Button Settings: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Click vào Button "Profile menu" theo contentDescription
     */
    private suspend fun clickButtonInProfile(): Boolean {
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = tikTokService.interaction.getAllVisibleNodes(root)
            
            // Tìm Button có contentDescription = "Profile menu"
            var profileMenuButton: android.view.accessibility.AccessibilityNodeInfo? = null
            for (node in allNodes) {
                val className = node.className?.toString() ?: ""
                val desc = node.contentDescription?.toString() ?: ""
                
                if (className == "android.widget.Button" && 
                    desc.equals("Profile menu", ignoreCase = true)) {
                    profileMenuButton = node
                    tikTokService.logInfo("✅ Tìm thấy Button: desc='$desc'", "Found Profile menu Button")
                    break
                }
            }
            
            if (profileMenuButton == null) {
                tikTokService.logError("❌ Không tìm thấy Button có desc='Profile menu'", null)
                return false
            }
            
            // Click vào Button theo tọa độ
            tikTokService.logInfo("👆 Click vào Button 'Profile menu' theo tọa độ...", "Click Profile menu Button")
            val clicked = clickNodeByCoordinates(profileMenuButton)
            
            if (clicked) {
                tikTokService.logInfo("✅ Click thành công vào Button 'Profile menu'", "Success")
            } else {
                tikTokService.logError("❌ Click thất bại", null)
            }
            
            return clicked
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi click Button: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Click vào tab Profile (English only)
     */
    private suspend fun clickProfileTab(): Boolean {
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = tikTokService.interaction.getAllVisibleNodes(root)
            
            // Tìm TextView có text="Profile"
            var profileTextView: android.view.accessibility.AccessibilityNodeInfo? = null
            for (node in allNodes) {
                val className = node.className?.toString() ?: ""
                val text = node.text?.toString() ?: ""
                
                if (className == "android.widget.TextView" && 
                    text.equals("Profile", ignoreCase = true)) {
                    profileTextView = node
                    tikTokService.logInfo("✅ Tìm thấy TextView: text='$text'", "Found Profile TextView")
                    break
                }
            }
            
            if (profileTextView == null) {
                tikTokService.logError("❌ Không tìm thấy TextView có text='Profile'", null)
                return false
            }
            
            // Lấy parent clickable (FrameLayout)
            var clickableParent: android.view.accessibility.AccessibilityNodeInfo? = null
            var currentNode = profileTextView.parent
            
            while (currentNode != null) {
                if (currentNode.isClickable) {
                    clickableParent = currentNode
                    tikTokService.logInfo("✅ Tìm thấy parent clickable: class=${currentNode.className}", "Found clickable parent")
                    break
                }
                currentNode = currentNode.parent
            }
            
                if (clickableParent == null) {
                    tikTokService.logError("❌ Không tìm thấy parent clickable", null)
                    return false
                }
                
                // Click vào parent theo tọa độ
                tikTokService.logInfo("👆 Click vào parent của TextView theo tọa độ...", "Click Profile tab")
                val clicked = clickNodeByCoordinates(clickableParent)
                
                if (clicked) {
                    tikTokService.logInfo("✅ Click thành công vào tab Profile", "Success")
                } else {
                    tikTokService.logError("❌ Click thất bại", null)
                }
                
                return clicked
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi click vào Profile: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Clear cache TOÀN DIỆN - ĐÃ XOÁ ViewTreeCache.clearCache() vì gây vấn đề
     * Chỉ clear tracked nodes và recycle root nodes, đợi UI ổn định
     */
    private suspend fun clearAccessibilityCache() {
        try {
            tikTokService.logInfo("🧹 Clear cache (đã bỏ ViewTreeCache.clearCache())", 
                context.getString(R.string.preparing), "Clear cache")
            
            // 1. Clear tracked nodes trong BaseAppInteraction
            interaction.recycleAllTrackedNodes()
            
            // 2. ✅ ĐÃ XOÁ ViewTreeCache.clearCache() - gây vấn đề load cache màn cũ
            
            // 3. Force recycle tất cả root nodes cũ từ service.windows
            try {
                service.windows?.forEach { window ->
                    try {
                        window.root?.recycle()
                    } catch (_: Exception) {}
                }
                service.rootInActiveWindow?.recycle()
            } catch (e: Exception) {
                tikTokService.logError("⚠️ Lỗi khi recycle root nodes: ${e.message}", e)
            }
            
            // 4. Đợi 800ms để AccessibilityService cập nhật dữ liệu mới (tăng từ 150ms)
            delay(800)
            tikTokService.logInfo("✅ Đã clear cache và đợi UI ổn định", 
                context.getString(R.string.preparing), "Ready")
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi clear accessibility cache: ${e.message}", e)
        }
    }
    
    private fun showWorkflowStatus(status: String, details: String = "") {
        WorkflowOverlayService.updateStatus(context, status, details)
    }
    
    private fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }
}
