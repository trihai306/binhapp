package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.core.BaseAppInteraction
import com.tencongty.autobottiktok.websocket.WebSocketManager
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import com.tencongty.autobottiktok.core.getContentDescString
import com.tencongty.autobottiktok.core.getTextString
import kotlinx.coroutines.delay

// Định nghĩa cấu hình đọc thông báo
data class NotificationConfig(
    val minNotificationCount: Int,
    val maxNotificationCount: Int,
    val minReadInterval: Int,
    val maxReadInterval: Int,
    val minFollowDelay: Int,
    val maxFollowDelay: Int,
    val countFollow: Boolean,
    val countSayHi: Boolean
)

class NotificationWorkflow(
    private val notificationConfig: NotificationConfig,
    private val service: AccessibilityService,
    private val videoConfig: VideoInteractionConfig
) {
    private val interaction = BaseAppInteraction(service)
    private val tikTokService = TikTokBaseService(service)
    private val context = service.applicationContext

    suspend fun run() {
        try {
            // 1. Đọc thông báo
            showWorkflowStatus("Chuẩn bị đọc thông báo...")
            tikTokService.logInfo("Bắt đầu workflow đọc thông báo", "Khởi động", "Bắt đầu")
            
            if (!tikTokService.startTikTokApp()) {
                tikTokService.logError("Không thể khởi động TikTok, dừng workflow.", null)
                return
            }
            tikTokService.logInfo("Đã khởi động TikTok", "Thành công", "Khởi động app")
            
            // 2. Tương tác video ngẫu nhiên
            showWorkflowStatus("Chuẩn bị đọc thông báo")
            tikTokService.logInfo("Bắt đầu đọc thông báo", "Đọc thông báo", "Xử lý")
            runNotificationLogic()

            tikTokService.logInfo("Hoàn thành workflow đọc thông báo", "Thành công", "Hoàn thành")
            showWorkflowStatus("Hoàn thành workflow!")
        } catch (e: Exception) {
            logError("Lỗi nghiêm trọng trong NotificationWorkflow tích hợp", e)
        } finally {
            hideWorkflowStatus()
        }
    }

    // --- Logic đọc thông báo (giữ lại từ NotificationWorkflow cũ, rút gọn) ---
    private suspend fun runNotificationLogic() {
        val clickMenuMess = tikTokService.clickMenuMess()
        if(clickMenuMess){
            tikTokService.logInfo("Thực hiện click clickMenuMess","Mở hòm thư","Thành công")
        }else{
            tikTokService.logInfo("Thực hiện click clickMenuMess","Mở hòm thư","Thất bại")
            return
        }
        delay(3000)

        val clickAct = tikTokService.clickAction()
        if(clickAct){
            tikTokService.logInfo("Thực hiện click clickAction","Mở Hoạt động","Thành công")
        }else{
            tikTokService.logInfo("Thực hiện click clickAction","Mở Hoạt động","Thất bại")
            return
        }

        delay(3000)
        val clickXemTatCaByTextOrId= tikTokService.clickXemTatCaByTextOrId(service)
        if(clickXemTatCaByTextOrId){
            tikTokService.logInfo("Thực hiện click clickAction","Xem tất cả","Thành công")
        }else{
            tikTokService.logInfo("Thực hiện click clickAction","Xem tất cả","Thất bại")
            return
        }

        delay(3000)
        val listTiktokNotificationNode = findTikTokNotificationNodes(service, logTag = "Notify")

        listTiktokNotificationNode.forEach { accessibilityNode ->
            Log.d(
                "Notify", """ 
                ======================================================
                Text: ${accessibilityNode.text} 
                Desc: ${accessibilityNode.getContentDescString()} 
                ClassName: ${accessibilityNode.className} 
                ResourceID: ${accessibilityNode.viewIdResourceName} 
                Enabled: ${accessibilityNode.isEnabled} 
                Visible: ${accessibilityNode.isVisibleToUser} 
                =======================================================
                """.trimIndent()
            )
        }

        // Click vào các thông báo
        if (listTiktokNotificationNode.isNotEmpty()) {
            tikTokService.clickNodesSequentially(
                nodes = listTiktokNotificationNode,
                minReadInterval = notificationConfig.minReadInterval.toLong(),
                maxReadInterval = notificationConfig.maxReadInterval.toLong(),
                service = service,
                minNotificationCount = notificationConfig.minNotificationCount,
                maxNotificationCount = notificationConfig.maxNotificationCount,
                stopOnFailure = false,
                recycleAfterClick = true,
            )
        }
    }

    // --- Overlay helper ---
    private fun showWorkflowStatus(status: String, details: String = "") {
        WorkflowOverlayService.updateStatus(context, status, details)
    }

    private fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }

    private fun logError(message: String, e: Exception?) {
        val errorMessage = if (e != null) "$message: ${e.message}" else message
        WebSocketManager.sendLog(errorMessage)
    }
    /**
     * Tìm các node thông báo TikTok một cách chính xác
     * Tránh click vào avatar/tên người dùng
     */
    fun findTikTokNotificationNodes(
        service: AccessibilityService,
        logTag: String = "TikTokBot",
        maxResults: Int = Int.MAX_VALUE
    ): List<AccessibilityNodeInfo> {
        val foundNodes = mutableListOf<AccessibilityNodeInfo>()

        val root = service.rootInActiveWindow
        if (root == null) {
            Log.e(logTag, "⚠️ Root node là null")
            return foundNodes
        }

        try {
            val allNodes = interaction.getAllNodes(root)

            for (node in allNodes) {
                if (foundNodes.size >= maxResults) break

                // Kiểm tra xem node có phải là item thông báo không
                // Thường các item thông báo TikTok có các đặc điểm:
                // 1. Là ViewGroup hoặc RelativeLayout/LinearLayout
                // 2. Chứa text về thời gian (phút, giờ, ngày)
                // 3. Clickable và có bounds hợp lý

                val className = node.className?.toString() ?: ""
                val text = node.getTextString()
                val desc = node.getContentDescString()

                // Kiểm tra xem có phải là container của notification item không
                val isNotificationContainer = when {
                    // Check if it's a container view
                    className.contains("ViewGroup") ||
                            className.contains("RelativeLayout") ||
                            className.contains("LinearLayout") ||
                            className.contains("FrameLayout") -> {
                        // Kiểm tra xem có chứa thông tin thời gian không
                        val hasTimeInfo = containsTimeInfo(node) ||
                                text.contains("phút", true) ||
                                text.contains("giờ", true) ||
                                text.contains("ngày", true) ||
                                desc.contains("phút", true) ||
                                desc.contains("giờ", true) ||
                                desc.contains("ngày", true)

                        // Kiểm tra bounds - item thông báo thường có width lớn
                        val bounds = Rect()
                        node.getBoundsInScreen(bounds)
                        val hasReasonableWidth = bounds.width() > 800 // Điều chỉnh theo device

                        hasTimeInfo || hasReasonableWidth
                    }
                    else -> false
                }

                // Nếu là container thông báo và clickable
                if (isNotificationContainer && node.isClickable && node.isVisibleToUser) {
                    // Kiểm tra không phải là avatar hoặc tên người dùng
                    if (!isAvatarOrUsername(node)) {
                        foundNodes.add(node)
                        Log.d(logTag, "✅ Tìm thấy notification node #${foundNodes.size}: class='$className'")

                        // Log bounds để debug
                        val bounds = Rect()
                        node.getBoundsInScreen(bounds)
                        Log.d(logTag, "   Bounds: $bounds")
                    } else {
                        node.recycle()
                    }
                } else {
                    node.recycle()
                }
            }

            // Nếu không tìm thấy theo cách trên, thử cách khác
            if (foundNodes.isEmpty()) {
                Log.d(logTag, "🔄 Thử phương pháp tìm kiếm thay thế...")
                foundNodes.addAll(findNotificationsByHierarchy(root, maxResults))
            }

        } catch (e: Exception) {
            Log.e(logTag, "❌ Lỗi khi tìm notification nodes: ${e.message}", e)
            foundNodes.forEach {
                try { it.recycle() } catch (_: Exception) {}
            }
            foundNodes.clear()
        } finally {
            try {
                root.recycle()
            } catch (e: Exception) {
                Log.e(logTag, "Lỗi khi recycle root: ${e.message}")
            }
        }

        Log.d(logTag, "📊 Tổng cộng tìm thấy ${foundNodes.size} notification node(s)")
        return foundNodes
    }

    /**
     * Tìm notification nodes bằng cách duyệt hierarchy
     */
    private fun findNotificationsByHierarchy(
        root: AccessibilityNodeInfo,
        maxResults: Int
    ): List<AccessibilityNodeInfo> {
        val notifications = mutableListOf<AccessibilityNodeInfo>()

        // Tìm RecyclerView hoặc ListView chứa notifications
        val containers = findContainerViews(root)

        for (container in containers) {
            if (notifications.size >= maxResults) break

            // Duyệt các child của container
            for (i in 0 until container.childCount) {
                if (notifications.size >= maxResults) break

                val child = container.getChild(i) ?: continue

                // Kiểm tra xem child có phải là notification item không
                if (isNotificationItem(child)) {
                    notifications.add(child)
                    Log.d("TikTokBot", "✅ Tìm thấy notification qua hierarchy #${notifications.size}")
                } else {
                    child.recycle()
                }
            }
        }

        // Recycle containers
        containers.forEach {
            try { it.recycle() } catch (_: Exception) {}
        }

        return notifications
    }

    /**
     * Tìm các container view (RecyclerView, ListView, ScrollView)
     */
    private fun findContainerViews(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val containers = mutableListOf<AccessibilityNodeInfo>()
        val queue = mutableListOf(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeAt(0)

            val className = node.className?.toString() ?: ""
            if (className.contains("RecyclerView") ||
                className.contains("ListView") ||
                className.contains("ScrollView")) {
                containers.add(node)
            } else {
                // Thêm children vào queue
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
                // Recycle node nếu không phải container
                if (!containers.contains(node)) {
                    node.recycle()
                }
            }
        }

        return containers
    }

    /**
     * Kiểm tra xem node có chứa thông tin thời gian không
     */
    private fun containsTimeInfo(node: AccessibilityNodeInfo): Boolean {
        // Duyệt qua các child để tìm text chứa thời gian
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val childText = child.getTextString()
            val childDesc = child.getContentDescString()

            val hasTime = childText.matches(Regex(".*\\d+\\s*(phút|giờ|ngày).*", RegexOption.IGNORE_CASE)) ||
                    childDesc.matches(Regex(".*\\d+\\s*(phút|giờ|ngày).*", RegexOption.IGNORE_CASE))

            child.recycle()

            if (hasTime) return true
        }
        return false
    }

    /**
     * Kiểm tra xem node có phải là avatar hoặc username không
     */
    private fun isAvatarOrUsername(node: AccessibilityNodeInfo): Boolean {
        val className = node.className?.toString() ?: ""
        val bounds = Rect()
        node.getBoundsInScreen(bounds)

        // Avatar thường là ImageView với kích thước nhỏ và vuông
        if (className.contains("ImageView")) {
            val isSquare = Math.abs(bounds.width() - bounds.height()) < 10
            val isSmall = bounds.width() < 200 // Điều chỉnh theo device
            return isSquare && isSmall
        }

        // Username thường là TextView nhỏ
        if (className.contains("TextView")) {
            return bounds.width() < 400 // Điều chỉnh theo device
        }

        return false
    }

    /**
     * Kiểm tra xem node có phải là notification item không
     */
    private fun isNotificationItem(node: AccessibilityNodeInfo): Boolean {
        if (!node.isClickable || !node.isVisibleToUser) return false

        val bounds = Rect()
        node.getBoundsInScreen(bounds)

        // Notification item thường có width lớn và height vừa phải
        val hasReasonableSize = bounds.width() > 800 &&
                bounds.height() > 100 &&
                bounds.height() < 400

        // Kiểm tra có chứa nhiều child không (notification thường có avatar, text, time...)
        val hasMultipleChildren = node.childCount >= 2

        return hasReasonableSize && hasMultipleChildren
    }
} 
