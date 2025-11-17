package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Data class cấu hình theo dõi lại
 */
data class FollowBackConfig(
    // Cấu hình chung
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Theo dõi lại",

    // Số lượng user
    val soLuongUser: Int = 1,

    // Giãn cách (giây)
    val gianCach: IntRange = IntRange(3, 5)
)

/**
 * Manager để xử lý workflow theo dõi lại những người đang follow mình
 */
class FollowBackManager(
    private val service: AccessibilityService,
    private val config: FollowBackConfig
) {
    companion object {
        private const val TAG = "FollowBackWorkflow"
    }

    private val tikTokService = TikTokBaseService(service)
    private val context = service.applicationContext
    private var isRunning = false
    private var successCount = 0
    private var failCount = 0
    private var alreadyFollowingCount = 0

    /**
     * Chạy workflow
     */
    suspend fun run() {
        try {
            // Hiển thị overlay
            showWorkflowStatus(context.getString(R.string.preparing))
            tikTokService.logInfo("Bắt đầu workflow follow back", "Khởi động", "Bắt đầu")

            if (!config.isEnabled) {
                tikTokService.logInfo("Workflow bị tắt", "Follow back workflow đã bị disable", "Dừng")
                return
            }

            // Khởi động TikTok
            tikTokService.logInfo("Đang chuyển về trang Home...", "Về Home", "Tìm tab")
            val result = tikTokService.goHomePage()
            if(result){
                tikTokService.logInfo("Đã ở trang Home", "Thành công", "Về Home")
                
                // Điều hướng đến danh sách followers
                tikTokService.logInfo("Đang mở danh sách followers...", "Mở followers", "Navigation")
                if (navigateToFollowersList()) {
                    delay(3000) // Đợi danh sách load
                    tikTokService.logInfo("Đã mở danh sách followers", "Thành công", "Mở followers")

                    // Bắt đầu follow back
                    startFollowBack()
                } else {
                    tikTokService.logError("Không thể mở danh sách followers", null)
                }
            }else{
                tikTokService.logError("Không thể chuyển về trang Home", null)
                return
            }
        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong FollowBackWorkflow", e)
        } finally {
            tikTokService.logInfo(
                "Kết thúc workflow",
                "Follow back: $successCount, Đã follow: $alreadyFollowingCount, Thất bại: $failCount",
                "Hoàn tất"
            )
            hideWorkflowStatus()
        }
    }

    /**
     * Điều hướng đến danh sách followers
     */
    private suspend fun navigateToFollowersList(): Boolean {
        try {
            Log.d(TAG, "📱 Điều hướng đến danh sách followers")

            // Bước 1: Về trang Profile
            tikTokService.logInfo("Đang mở trang Profile...", "Mở Profile", "Click Profile")
            var profileClicked = tikTokService.clickMenuProfile()

            if (profileClicked) {
                delay(3000)
                tikTokService.logInfo("Đang tìm nút Followers...", "Tìm Followers", "Tìm nút")
                var followersClicked = tikTokService.clickNodeByTextOrId(
                    service,
                    textSearch = "Follower",
                    resourceId = "com.ss.android.ugc.trill:id/nku",
                    className = "android.widget.TextView",
                    logTag = TAG
                )

                if (!followersClicked) {
                    Log.e(TAG, "❌ Không thể mở danh sách Followers")
                    return false
                }

            }else{
                Log.e(TAG, "❌ Không thể vào trang Profile")
                return false
            }

            Log.d(TAG, "✅ Đã mở danh sách Followers")
            return true

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi điều hướng: ${e.message}")
            return false
        }
    }

    /**
     * Click vào phần Followers trong profile
     */
    private fun clickFollowersSection(): Boolean {
        val root = service.rootInActiveWindow ?: return false
        val queue = mutableListOf(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeAt(0)

            // Tìm TextView hoặc Button chứa "Followers" hoặc "Người theo dõi"
            val text = node.text?.toString() ?: ""
            val desc = node.contentDescription?.toString() ?: ""

            if ((text.contains("Follower", true) ||
                        text.contains("Người theo dõi", true) ||
                        desc.contains("Follower", true)) &&
                node.isClickable) {

                val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    root.recycle()
                    return true
                }
            }

            // Tìm trong các node con
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        root.recycle()
        return false
    }

    /**
     * Bắt đầu quá trình follow back
     */
    private suspend fun startFollowBack() {
        isRunning = true
        successCount = 0
        failCount = 0
        alreadyFollowingCount = 0

        val targetCount = config.soLuongUser

        Log.d(TAG, "🎯 Mục tiêu follow back: $targetCount người")
        tikTokService.logInfo(
            "Bắt đầu follow back",
            "Mục tiêu: $targetCount người",
            "Đang xử lý"
        )

        var processedCount = 0
        var noMoreUsersToFollow = false

        while (isRunning && processedCount < targetCount && !noMoreUsersToFollow) {
            tikTokService.logInfo("Đang tìm user để follow back...", "Tìm user", "Search")
            val nodeToFollow = tikTokService.findNodeByTextOrId(
                service,
                textSearch = "Follow lại",
                searchMatchText = true,
                logTag = TAG
            )

            if (nodeToFollow == null) {
                Log.d(TAG, "📜 Không tìm thấy user để follow back, thử scroll")
                tikTokService.logInfo("Không tìm thấy user, đang scroll...", "Scroll", "Tìm thêm")
                if (!scrollForMoreUsers()) {
                    Log.d(TAG, "❌ Không thể scroll thêm, kết thúc workflow.")
                    tikTokService.logInfo("Không thể scroll thêm, kết thúc workflow", "Kết thúc", "Scroll lỗi")
                    noMoreUsersToFollow = true
                }
                delay(2000)
                continue
            }

            val boundsBeforeClick = Rect()
            nodeToFollow.getBoundsInScreen(boundsBeforeClick)

            tikTokService.logInfo("Đang click Follow lại...", "Click Follow", "Thực hiện")
            val clicked = nodeToFollow.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            nodeToFollow.recycle()

            if (!clicked) {
                Log.w(TAG, "⚠️ Click vào nút 'Follow lại' thất bại. Thử scroll.")
                tikTokService.logInfo("Click Follow thất bại, đang scroll...", "Lỗi click", "Thử lại")
                scrollForMoreUsers()
                delay(2000)
                continue
            }

            delay(2500) // Đợi UI cập nhật

            val nodeAfterClick = tikTokService.findNodeByTextOrId(
                service,
                textSearch = "Follow lại",
                searchMatchText = true,
                logTag = TAG
            )

            var followFailed = false
            if (nodeAfterClick != null) {
                val boundsAfterClick = Rect()
                nodeAfterClick.getBoundsInScreen(boundsAfterClick)
                if (boundsAfterClick == boundsBeforeClick) {
                    followFailed = true
                    Log.w(TAG, "🤔 Theo dõi không thành công (nút không đổi). Bỏ qua và scroll.")
                    tikTokService.logInfo("Follow không thành công, đang scroll...", "Lỗi follow", "Thử lại")
                    scrollForMoreUsers()
                    delay(2000)
                }
                nodeAfterClick.recycle()
            }

            if (followFailed) {
                failCount++
            } else {
                successCount++
                processedCount++
                tikTokService.logInfo(
                    "Xử lý user $processedCount/$targetCount",
                    "Đã follow back thành công",
                    "Follow thành công $processedCount/$targetCount"
                )
            }

            if (processedCount < targetCount) {
                val delayTime = Random.nextInt(
                    config.gianCach.first * 1000,
                    config.gianCach.last * 1000 + 1
                )
                tikTokService.logInfo(
                    "Đợi giãn cách",
                    "Đợi ${delayTime / 1000}s",
                    "Đang đợi"
                )
                delay(delayTime.toLong())
            }

            // Kiểm tra xem còn user nào trên màn hình không trước khi scroll
            val hasMoreOnScreen = tikTokService.findNodeByTextOrId(
                service, textSearch = "Follow lại", searchMatchText = true, logTag = TAG
            )
            if (hasMoreOnScreen == null && processedCount < targetCount) {
                if (!scrollForMoreUsers()) {
                    Log.d(TAG, "❌ Không thể scroll thêm nữa.")
                    noMoreUsersToFollow = true
                }
                delay(2000)
            }
            hasMoreOnScreen?.recycle()
        }

        Log.d(TAG, "✅ Hoàn thành follow back: $processedCount người")
        tikTokService.logInfo("Hoàn thành follow back", "Thành công: $processedCount/$targetCount", "Hoàn thành")
    }

    /**
     * Tìm các user có thể follow back (chưa follow)
     */
    private fun findFollowBackUsers(): List<AccessibilityNodeInfo> {
        val users = mutableListOf<AccessibilityNodeInfo>()
        val root = service.rootInActiveWindow ?: return users

        try {
            val queue = mutableListOf(root)

            while (queue.isNotEmpty()) {
                val node = queue.removeAt(0)

                // Tìm container của user item
                if (isUserItem(node)) {
                    // Kiểm tra có nút Follow không (chưa follow)
                    if (hasFollowButton(node)) {
                        users.add(node)
                        continue // Không duyệt con
                    } else if (hasFollowingButton(node)) {
                        alreadyFollowingCount++
                    }
                }

                // Thêm các node con
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            }

        } catch (e: Exception) {
            Log.e(TAG, "Lỗi tìm users: ${e.message}")
        }

        return users
    }

    /**
     * Kiểm tra xem node có phải là user item không
     */
    private fun isUserItem(node: AccessibilityNodeInfo): Boolean {
        // Kiểm tra theo resource id hoặc structure
        val resourceId = node.viewIdResourceName
        if (resourceId != null && (
                    resourceId.contains("user_item") ||
                            resourceId.contains("follower_item") ||
                            resourceId == "com.ss.android.ugc.trill:id/item_container"
                    )) {
            return true
        }

        // Kiểm tra có chứa avatar và username không
        var hasAvatar = false
        var hasUsername = false

        val queue = mutableListOf(node)
        while (queue.isNotEmpty()) {
            val current = queue.removeAt(0)

            if (current.viewIdResourceName?.contains("avatar") == true) {
                hasAvatar = true
            }

            if (current.className == "android.widget.TextView" &&
                current.text?.toString()?.isNotEmpty() == true) {
                hasUsername = true
            }

            if (hasAvatar && hasUsername) return true

            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }

        return false
    }

    /**
     * Kiểm tra có nút Follow không (chưa follow)
     */
    private fun hasFollowButton(node: AccessibilityNodeInfo): Boolean {
        val queue = mutableListOf(node)

        while (queue.isNotEmpty()) {
            val current = queue.removeAt(0)

            val text = current.text?.toString() ?: ""
            val desc = current.contentDescription?.toString() ?: ""

            // Tìm nút "Follow" hoặc "Theo dõi" (không phải "Following")
            if ((text == "Follow lại" || text == "Theo dõi" ||
                        desc == "Follow" || desc == "Theo dõi") &&
                !text.contains("Following", true) &&
                !text.contains("Đang theo dõi", true)) {
                return true
            }

            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }

        return false
    }

    /**
     * Kiểm tra có nút Following không (đã follow)
     */
    private fun hasFollowingButton(node: AccessibilityNodeInfo): Boolean {
        val queue = mutableListOf(node)

        while (queue.isNotEmpty()) {
            val current = queue.removeAt(0)

            val text = current.text?.toString() ?: ""
            val desc = current.contentDescription?.toString() ?: ""

            if (text.contains("Following", true) ||
                text.contains("Đang theo dõi", true) ||
                desc.contains("Following", true)) {
                return true
            }

            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }

        return false
    }

    /**
     * Trích xuất username
     */
    private fun extractUsername(node: AccessibilityNodeInfo): String? {
        val queue = mutableListOf(node)

        while (queue.isNotEmpty()) {
            val current = queue.removeAt(0)

            // Username thường là TextView
            if (current.className == "android.widget.TextView") {
                val text = current.text?.toString() ?: ""

                // Username có thể bắt đầu bằng @ hoặc không
                if (text.isNotEmpty() &&
                    !text.contains("Follow", true) &&
                    !text.contains("Theo dõi", true)) {
                    return text.removePrefix("@")
                }
            }

            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }

        return null
    }

    /**
     * Click nút Follow
     */
    private suspend fun clickFollowButton(userNode: AccessibilityNodeInfo, username: String): Boolean {
        try {
            val queue = mutableListOf(userNode)

            while (queue.isNotEmpty()) {
                val current = queue.removeAt(0)

                val text = current.text?.toString() ?: ""
                val desc = current.contentDescription?.toString() ?: ""

                // Tìm nút Follow
                if ((text == "Follow lại" || text == "Theo dõi" ||
                            desc == "Follow lại" || desc == "Theo dõi") &&
                    current.isClickable) {

                    val clicked = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (clicked) {
                        Log.d(TAG, "✅ Đã click Follow cho @$username")
                        delay(1500) // Đợi xử lý
                        return true
                    }
                }

                for (i in 0 until current.childCount) {
                    current.getChild(i)?.let { queue.add(it) }
                }
            }

            return false

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi click follow: ${e.message}")
            return false
        }
    }

    /**
     * Scroll để load thêm users
     */
    private fun scrollForMoreUsers(): Boolean {
        Log.d(TAG, "📜 Scroll để load thêm followers")
        tikTokService.logInfo("Đang scroll để tìm thêm users...", "Scroll", "Tìm thêm")

        try {
            val root = service.rootInActiveWindow ?: return false

            // Tìm RecyclerView hoặc ScrollView
            val scrollableNode = findScrollableNode(root)

            if (scrollableNode != null) {
                val scrolled = scrollableNode.performAction(
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                )
                scrollableNode.recycle()
                root.recycle()
                if (scrolled) {
                    tikTokService.logInfo("Scroll thành công", "Thành công", "Scroll")
                } else {
                    tikTokService.logInfo("Scroll thất bại", "Thất bại", "Scroll")
                }
                return scrolled
            }

            // Fallback: scroll bằng gesture
            root.recycle()
            val fallbackResult = tikTokService.scrollDown()
            if (fallbackResult) {
                tikTokService.logInfo("Scroll bằng gesture thành công", "Thành công", "Gesture scroll")
            } else {
                tikTokService.logInfo("Scroll bằng gesture thất bại", "Thất bại", "Gesture scroll")
            }
            return fallbackResult

        } catch (e: Exception) {
            Log.e(TAG, "Lỗi scroll: ${e.message}")
            tikTokService.logError("Lỗi khi scroll", e)
            return false
        }
    }

    /**
     * Tìm node có thể scroll
     */
    private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node == null) return null

        if (node.className == "androidx.recyclerview.widget.RecyclerView" && node.isScrollable) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = findScrollableNode(node.getChild(i))
            if (child != null) return child
        }

        return null
    }

    /**
     * Hiển thị overlay status
     */
    private fun showWorkflowStatus(status: String, details: String = "") {
        WorkflowOverlayService.updateStatus(context, status, details)
    }

    /**
     * Ẩn overlay
     */
    private fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }

    /**
     * Dừng workflow
     */
    fun stop() {
        isRunning = false
        Log.d(TAG, "🛑 Dừng follow back workflow")
    }
}
