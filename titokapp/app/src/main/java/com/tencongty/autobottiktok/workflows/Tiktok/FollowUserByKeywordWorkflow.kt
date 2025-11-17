package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import kotlin.random.Random
import android.graphics.Rect
import java.util.ArrayDeque

/**
 * Data class cấu hình theo dõi người dùng theo từ khóa
 */
data class FollowUserByKeywordConfig(
    // Cấu hình chung
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Theo dõi User theo từ khóa",

    // Danh sách từ khóa
    val danhSachTuKhoa: List<String> = listOf(),

    // Số lượng user mỗi từ khóa
    val soLuongUser: IntRange = IntRange(1,2),

    // Giãn cách (giây)
    val gianCach: IntRange = IntRange(3, 5)
)

/**
 * Manager để xử lý workflow theo dõi người dùng theo từ khóa
 */
class FollowUserByKeywordManager(
    private val service: AccessibilityService,
    private val config: FollowUserByKeywordConfig
) {
    companion object {
        private const val TAG = "FollowUserByKeyword"
    }

    private val tikTokService = TikTokBaseService(service)
    private val context = service.applicationContext
    private var isRunning = false
    private var totalFollowed = 0
    private var totalFailed = 0
    private val followedUsers = mutableSetOf<String>() // Tránh follow trùng

    /**
     * Chạy workflow
     */
    suspend fun run() {
        try {
            // Hiển thị overlay
            showWorkflowStatus(context.getString(R.string.preparing))
            tikTokService.logInfo("Bắt đầu workflow follow user by keyword", "Khởi động", "Bắt đầu")

            if (!config.isEnabled) {
                tikTokService.logInfo("Workflow bị tắt", "Follow by keyword đã bị disable", "Dừng")
                return
            }

            if (config.danhSachTuKhoa.isEmpty()) {
                tikTokService.logError("Danh sách từ khóa trống", null)
                return
            }

            // Khởi động TikTok
            tikTokService.logInfo("Đang chuyển về trang Home...", "Về Home", "Tìm tab")
            val result = tikTokService.goHomePage()
            if(result){
                tikTokService.logInfo("Đã ở trang Home", "Thành công", "Về Home")
                startFollowingByKeywords()
            }else{
                tikTokService.logError("Không thể chuyển về trang Home", null)
                return
            }

        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong FollowUserByKeywordWorkflow", e)
        } finally {
            tikTokService.logInfo(
                "Kết thúc workflow",
                "Đã follow: $totalFollowed, Thất bại: $totalFailed",
                "Hoàn tất"
            )
            hideWorkflowStatus()
        }
    }

    /**
     * Bắt đầu quá trình follow theo từ khóa
     */
    private suspend fun startFollowingByKeywords() {
        isRunning = true
        totalFollowed = 0
        totalFailed = 0
        followedUsers.clear()

        Log.d(TAG, "🎯 Bắt đầu follow với ${config.danhSachTuKhoa.size} từ khóa")
        tikTokService.logInfo(
            "Bắt đầu workflow",
            "Tổng số từ khóa: ${config.danhSachTuKhoa.size}",
            "Đang xử lý"
        )

        // Về trang chủ và mở search
        tikTokService.logInfo("Đang mở trang Search...", "Mở Search", "Click Search")
        tikTokService.clickMenuHome()
        delay(3000)
        val searchClicked = tikTokService.clickMenuTopSearch()
        if (!searchClicked) {
            Log.e(TAG, "❌ Không thể mở tab Search")
            tikTokService.logError("Không thể mở tab Search", null)
            return // Dừng nếu không mở được search
        }
        tikTokService.logInfo("Đã mở trang Search", "Thành công", "Mở Search")
        delay(3000)

        // Lặp qua từng từ khóa
        for ((index, keyword) in config.danhSachTuKhoa.withIndex()) {
            if (!isRunning) break

            tikTokService.logInfo(
                "Xử lý từ khóa ${index + 1}/${config.danhSachTuKhoa.size}",
                "Từ khóa: $keyword",
                "Đang tìm kiếm"
            )

            // Tìm kiếm theo từ khóa (bao gồm cả click tab user)
            if (searchByKeyword(keyword)) {
                delay(3000)
                tikTokService.logInfo("Tìm kiếm và chuyển tab Người dùng thành công", "Đã tìm kiếm $keyword", "Đang xử lý")
                delay(Random.nextInt(config.gianCach.first * 1000,config.gianCach.last * 1000 + 1).toLong())
                val targetFollowCount = config.soLuongUser.random()

                tikTokService.logInfo("Bắt đầu follow users", "Mục tiêu: $targetFollowCount users", "Follow users")
                var followedForThisKeyword = 0
                while (isRunning && followedForThisKeyword < targetFollowCount){
                    val followUser = tikTokService.clickNodeByTextOrId(
                        service,
                        textSearch = "Follow",
                        className = "android.widget.Button",
                        logTag = TAG)

                    if(followUser){
                        totalFollowed++
                        followedForThisKeyword++
                        tikTokService.logInfo("Follow thành công ($followedForThisKeyword/$targetFollowCount)", "Đã follow", "Thành công")
                        val delayTime = Random.nextInt(
                            config.gianCach.first * 1000,
                            config.gianCach.last * 1000 + 1
                        )
                        delay(delayTime.toLong())
                    }else{
                        totalFailed++
                        tikTokService.logInfo("Không tìm thấy nút 'Follow', có thể đã follow hết hoặc có lỗi.", "Thất bại", "Dừng từ khóa")
                        break // Thoát vòng lặp cho từ khóa này
                    }
                }
                
                tikTokService.logInfo("Hoàn thành từ khóa: $keyword", "Thành công: $followedForThisKeyword/$targetFollowCount", "Hoàn thành")
            } else {
                tikTokService.logError("Không thể tìm kiếm với từ khóa: $keyword", null)
            }

            // Quay lại để tìm kiếm từ khóa tiếp theo
            if (index < config.danhSachTuKhoa.size - 1) {
                tikTokService.logInfo("Quay lại để tìm từ khóa tiếp theo...", "Quay lại", "Navigation")
                navigateBackToSearch()
                val delayTime = Random.nextInt(
                    config.gianCach.first * 1000,
                    config.gianCach.last * 1000 + 1
                )
                tikTokService.logInfo(
                    "Đợi giãn cách",
                    "Đợi ${delayTime/1000}s trước khi tìm từ khóa tiếp",
                    "Đang đợi"
                )
                delay(delayTime.toLong())
            }
        }
        
        tikTokService.logInfo("Hoàn thành tất cả từ khóa", "Tổng: $totalFollowed users", "Hoàn thành")
    }

    /**
     * Tìm kiếm theo từ khóa
     */
    private suspend fun searchByKeyword(keyword: String): Boolean {
        try {
            Log.d(TAG, "🔍 Tìm kiếm từ khóa: $keyword")
            tikTokService.logInfo("Đang tìm kiếm từ khóa: $keyword", "Tìm kiếm", "Input keyword")

            // 1. Click vào thanh tìm kiếm (nếu cần)
            // Thường sau khi clickMenuTopSearch, search bar đã sẵn sàng
            delay(Random.nextLong(1200, 2000))

            // 2. Nhập từ khóa
            tikTokService.logInfo("Đang nhập từ khóa...", "Nhập text", "Input")
            val editText = findFocusedEditText()
            if (editText == null) {
                Log.e(TAG, "❌ Không tìm thấy EditText để nhập từ khóa.")
                // Thử click lại vào search bar
                findAndClickNodeByClassName("android.widget.EditText")
                delay(1500)
                val newEditText = findFocusedEditText()
                if (newEditText == null) {
                     Log.e(TAG, "❌ Vẫn không tìm thấy EditText sau khi thử lại.")
                     return false
                }
                val textTyped = tikTokService.typeTextNaturally(newEditText, keyword)
                newEditText.recycle()
                if (!textTyped) return false
            } else {
                 val textTyped = tikTokService.typeTextNaturally(editText, keyword)
                 editText.recycle()
                 if (!textTyped) return false
            }

            tikTokService.logInfo("Đã nhập từ khóa: $keyword", "Thành công", "Input text")
            delay(Random.nextLong(4000, 6000))

            // 3. Click nút tìm kiếm một cách chính xác
            tikTokService.logInfo("Đang click nút Tìm kiếm...", "Click Search", "Search button")
            val searchButtonClicked = tikTokService.clickSearchButtonReliably(5000L)
            if (!searchButtonClicked) {
                tikTokService.logError("Click nút Tìm kiếm thất bại. Dừng xử lý từ khóa này.", null)
                return false
            }

            tikTokService.logInfo("Tìm kiếm thành công", "Đã tìm kiếm $keyword", "Đang xử lý")
            delay(Random.nextLong(2500, 4000))

            // 4. Click vào tab "Người dùng"
            tikTokService.logInfo("Đang chuyển tab Người dùng...", "Click tab", "User tab")
            val userTabClicked = findAndClickNode(
                texts = listOf("Users", "Người dùng"),
                className = "android.widget.FrameLayout",
                exactMatch = true
            )
            if (!userTabClicked) {
                tikTokService.logError("Click tab Người dùng thất bại. Dừng xử lý từ khóa này.", null)
                return false
            }
            
            tikTokService.logInfo("Đã chuyển tab Người dùng", "Thành công", "User tab")
            return true

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi khi tìm kiếm: ${e.message}")
            tikTokService.logError("Lỗi khi tìm kiếm từ khóa: $keyword", e)
            return false
        }
    }

    /**
     * Helper function to find and click the first visible node by its class name.
     */
    private fun findAndClickNodeByClassName(className: String): Boolean {
        val root = service.rootInActiveWindow ?: return false
        val allNodes = tikTokService.interaction.getAllNodes(root)
        var clicked = false
        try {
            val targetNode = allNodes.firstOrNull { node ->
                node.className == className && node.isVisibleToUser
            }
            if (targetNode != null) {
                clicked = tikTokService.interaction.clickNearestClickableAncestor(targetNode)
            }
        } finally {
            allNodes.forEach { runCatching { it.recycle() } }
            runCatching { root.recycle() }
        }
        return clicked
    }

    /**
     * Helper function to find and click a node by trying multiple texts and resource IDs.
     */
    private suspend fun findAndClickNode(texts: List<String> = emptyList(), ids: List<String> = emptyList(), className: String? = null, exactMatch: Boolean = false): Boolean {
        for (text in texts) {
            if (tikTokService.clickNodeByTextOrId(service, textSearch = text, className = className, logTag = TAG, clickToNode = true, searchMatchText = exactMatch)) {
                return true
            }
        }
        for (id in ids) {
            if (tikTokService.clickNodeByTextOrId(service, resourceId = id, className = className, logTag = TAG, clickToNode = true)) {
                return true
            }
        }
        return false
    }

    /**
     * Quay lại màn hình search
     */
    private suspend fun navigateBackToSearch() {
        // Quay lại 1 lần để về màn hình tìm kiếm chính
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        delay(3000)
    }

    /**
     * Tìm EditText đang focus
     */
    private fun findFocusedEditText(): AccessibilityNodeInfo? {
        val root = service.rootInActiveWindow ?: return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.className == "android.widget.EditText" && (node.isFocused || node.isAccessibilityFocused)) {
                queue.forEach { it.recycle() }
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
            if (node != root) {
                node.recycle()
            }
        }
        root.recycle()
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
        Log.d(TAG, "🛑 Dừng follow user by keyword workflow")
    }

    private val AccessibilityNodeInfo.isVisibleToUser: Boolean
        get() {
            val bounds = Rect()
            getBoundsInScreen(bounds)
            return isVisibleToUser && !bounds.isEmpty && bounds.width() > 0 && bounds.height() > 0
        }
} 
