package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.core.BaseAppInteraction
import com.tencongty.autobottiktok.core.getClassNameString
import com.tencongty.autobottiktok.core.getTextString
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import android.graphics.Rect
// import com.tencongty.autobottiktok.core.ViewTreeCache // DISABLED
import com.tencongty.autobottiktok.service.TikTokBaseService
import kotlin.math.abs

data class VideoKeywordInteractionConfig(
    val isEnabled: Boolean = true,
    val actionName: String = "Keyword Video Interaction",  // Changed from tenHanhDong
    val limitMode: String = "video", // "video" or "time"
    val maxInteractionTime: Int = 300, // seconds, for "time" mode
    val maxVideosPerKeyword: Int = 5, // for "video" mode

    // Keyword settings
    val keywordList: List<String> = emptyList(),  // Changed from danhSachTuKhoa

    // Video selection and watch time
    val minVideoIndex: Int = 1,
    val maxVideoIndex: Int = 5,
    val minWatchTime: Int = 5, // seconds
    val maxWatchTime: Int = 15, // seconds

    // Interaction settings
    val likeEnabled: Boolean = true,
    val likeProbability: Float = 1.0f,
    val likeDelayMin: Int = 1, // seconds
    val likeDelayMax: Int = 3, // seconds

    val favoriteEnabled: Boolean = true,
    val favoriteProbability: Float = 0.8f,
    val favoriteDelayMin: Int = 1, // seconds
    val favoriteDelayMax: Int = 3, // seconds

    val commentEnabled: Boolean = true,
    val commentProbability: Float = 0.7f,
    val commentDelayMin: Int = 3, // seconds
    val commentDelayMax: Int = 7, // seconds
    val commentContent: List<String> = emptyList(),
    val commentTag: String? = null,
    val commentTagEnabled: Boolean = false,
    val deleteCommentAfterDone: Boolean = false, // delete_comment_after_done
    val contentGroupId: Int = 1, // content_Group_id từ JSON
    val bearerToken: String? = null // bearer token cho API calls
) {
    /**
     * Count number of enabled actions in config
     * @return Number of enabled actions (Like, Save, Comment only)
     */
    fun countEnabledActions(): Int {
        var count = 0
        if (likeEnabled) count++
        if (favoriteEnabled) count++
        if (commentEnabled) count++
        return count
    }
}

class VideoKeywordInteractionManager(
    private val service: AccessibilityService,
    private val config: VideoKeywordInteractionConfig
) {
    private var tikTokService = TikTokBaseService(service)
    private var interaction = BaseAppInteraction(service)
    private val logTag = "VideoKeywordInteraction"
    private val context = service.applicationContext
    private val handler = Handler(Looper.getMainLooper())

    suspend fun run() {
        if (!config.isEnabled || config.keywordList.isEmpty()) {
            tikTokService.logInfo("[$logTag] Workflow disabled or no keywords, skipping.")
            return
        }
        showToast("Starting keyword interaction workflow")
        // Hiển thị overlay với status cụ thể
        showWorkflowStatus("Script 2: Tương tác video theo từ khóa", "Đang khởi động...")
        tikTokService.logInfo("Bắt đầu workflow Video Keyword Interaction", "Khởi động", "Bắt đầu")

        // ❌ BỎ LOGIC KHỞI ĐỘNG APP - App đã được khởi động từ MainActivity
        // if (!tikTokService.startTikTokApp()) {
        //     tikTokService.logError("Không thể khởi động TikTok, dừng workflow.", null)
        //     return
        // }
        tikTokService.logInfo("App đã sẵn sàng, bỏ qua khởi động lại", "Thành công", "App ready")

        // Đảm bảo đã chuyển đến tab Home với nhiều nỗ lực hơn
        showWorkflowStatus("Script 2: Tương tác video theo từ khóa", "Đang chuyển về trang Home...")
        tikTokService.logInfo("Đang cố gắng chuyển đến tab Home...", "Tìm tab Home", "Tìm tab Home")
        showToast("Đang về trang Home")
        var onHomePage = tikTokService.isMenuHomeVisible()
        var attempts = 0
        val maxHomeAttempts = 3

        while (!onHomePage && attempts < maxHomeAttempts) {
            // Kiểm tra TikTok đang chạy trước khi thử về Home
            if (!tikTokService.ensureTikTokIsRunning()) {
                tikTokService.logError("TikTok không đang chạy, không thể về Home", null)
                break
            }
            
            attempts++
            tikTokService.logInfo("Thử về Home lần $attempts/$maxHomeAttempts", "Về Home ($attempts)")
            if (tikTokService.clickMenuHome()) {
                tikTokService.logInfo("Đã click menu Home, chờ kiểm tra...", "Kiểm tra Home")
                delay(1500)
                onHomePage = tikTokService.isMenuHomeVisible()
            }

            if (!onHomePage) {
                tikTokService.logInfo("Click menu Home không thành công, thử click bằng tọa độ.", "Thử tọa độ Home")
                if (tikTokService.findHomeButtonAndClickByCoordinate()) {
                    tikTokService.logInfo("Đã click Home bằng tọa độ, chờ kiểm tra...", "Kiểm tra Home")
                    delay(1500)
                    onHomePage = tikTokService.isMenuHomeVisible()
                }
            }

            if (onHomePage) {
                tikTokService.logInfo("Đã ở trang Home.", "Ở trang Home")
                break
            } else {
                tikTokService.logInfo("Vẫn chưa ở trang Home sau lần thử $attempts.", context.getString(R.string.error_workflow), "Lỗi về Home")
                if (attempts < maxHomeAttempts) delay(2000)
            }
        }

        if (!onHomePage) {
            tikTokService.logError("Không thể chuyển về trang Home sau $maxHomeAttempts lần thử. Dừng workflow.", null)
            return
        }

        showWorkflowStatus("Script 2: Tương tác video theo từ khóa", "Đang tương tác video...")
        tikTokService.logInfo("[$logTag] Starting workflow: ${config.actionName}", "Bắt đầu", "Bắt đầu")
        try {
            if (!prepareAndNavigateToSearch()) {
                tikTokService.logInfo("[$logTag] Cannot navigate to search page. Stopping workflow.")
                showToast("Error: Cannot access search page")
                return
            }

            for ((index, keyword) in config.keywordList.withIndex()) {
                if (keyword.isBlank()) continue

                tikTokService.logInfo("[$logTag] Processing keyword: '$keyword' (${index + 1}/${config.keywordList.size})")
                showToast("Đang xử lý từ khóa: '$keyword'")
                
                if (performSearchAndSelectVideo(keyword)) {
                    // Tương tác với số lượng video đã cấu hình cho từ khóa này
                    interactWithVideosForKeyword(keyword)
                    
                    // Sau khi hoàn thành tương tác với tất cả video của từ khóa, quay lại trang tìm kiếm
                    if (index < config.keywordList.size - 1) {
                        tikTokService.logInfo("[$logTag] Hoàn thành từ khóa '$keyword', quay lại trang tìm kiếm cho từ khóa tiếp theo.")
                        if (!navigateBackToSearch()) {
                            tikTokService.logError("Không thể quay lại trang tìm kiếm. Dừng workflow.", null)
                            break
                        }
                        resetInteractionState("chuyển từ khóa")
                    }
                } else {
                    tikTokService.logInfo("[$logTag] Không tìm thấy video cho từ khóa '$keyword' hoặc không thể chọn video.")
                    // Nếu không tìm thấy video, vẫn cần quay lại trang tìm kiếm cho từ khóa tiếp theo
                    if (index < config.keywordList.size - 1) {
                        if (!navigateBackToSearch()) {
                            tikTokService.logError("Không thể quay lại trang tìm kiếm. Dừng workflow.", null)
                            break
                        }
                        resetInteractionState("chuyển từ khóa")
                    }
                }
            }
        } catch (e: Exception) {
            tikTokService.logInfo("[$logTag] Lỗi nghiêm trọng trong quá trình thực thi: ${e.message}")
            showToast("Lỗi nghiêm trọng, dừng workflow")
        } finally {
            tikTokService.logInfo("[$logTag] Workflow kết thúc. Đã điều hướng về Home.")
            showToast("Kết thúc workflow")
            hideWorkflowStatus()
        }
    }

    private suspend fun prepareAndNavigateToSearch(): Boolean {
        showToast("Vào trang tìm kiếm...")
        var iconSearch = tikTokService.clickNodeByRelativeXPath("FrameLayout[0]/FrameLayout[1]/LinearLayout[0]/FrameLayout[0]/FrameLayout[0]/ImageView[1]")
        if(!iconSearch){
            tikTokService.logInfo("[$logTag] Không thể click vào icon tìm kiếm.")
            return false
        }
        
        delay(2000) // Chờ trang tìm kiếm tải
        return true
    }

    private suspend fun navigateBackToSearch(): Boolean {
        tikTokService.logInfo("[$logTag] Đang quay lại trang tìm kiếm...")
        showToast("Quay lại trang tìm kiếm...")
        
        var searchInputFound = false
        val maxBackAttempts = 5
        
        for (attempt in 1..maxBackAttempts) {
            // Kiểm tra xem đã ở trang tìm kiếm chưa
            val editSearch = tikTokService.findNodeByRelativeXPath("RelativeLayout[0]/RelativeLayout[0]/FrameLayout[2]/EditText[0]")
            if (editSearch != null) {
                editSearch.recycle()
                searchInputFound = true
                tikTokService.logInfo("[$logTag] Đã ở trang tìm kiếm (lần kiểm tra $attempt).")
                break
            }

            // Nếu chưa ở trang tìm kiếm, thực hiện back
            tikTokService.logInfo("[$logTag] Chưa thấy ô tìm kiếm, thực hiện Back (lần $attempt/$maxBackAttempts).")
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(2000) // Chờ UI ổn định
        }

        if (!searchInputFound) {
            tikTokService.logError("Không thể quay lại ô tìm kiếm sau $maxBackAttempts lần thử.", null)
            showToast("Lỗi: Không thể quay lại trang tìm kiếm")
            return false
        }

        tikTokService.logInfo("[$logTag] Đã quay lại trang tìm kiếm thành công.")
        return true
    }

    private suspend fun performSearchAndSelectVideo(keyword: String): Boolean {
        tikTokService.logInfo("[$logTag] Thực hiện tìm kiếm với từ khóa: '$keyword'")
        showToast("Tìm kiếm: '$keyword'")
        val editSearch = tikTokService.findNodeByRelativeXPath("RelativeLayout[0]/RelativeLayout[0]/FrameLayout[2]/EditText[0]")

        if (editSearch == null) {
            tikTokService.logError("Không tìm thấy ô nhập liệu tìm kiếm.", null)
            return false
        }

        val inputSuccess = tikTokService.inputText(editSearch, keyword)
        editSearch.recycle() // Đừng quên recycle node sau khi dùng

        if (!inputSuccess) {
            tikTokService.logError("Nhập từ khóa '$keyword' vào ô tìm kiếm thất bại.", null)
            return false
        }

        delay(1000) // Chờ một chút sau khi nhập

        // 🧹 CLEAR CACHE sau khi nhập text để lấy UI MỚI
        tikTokService.logInfo("🧹 Clear cache sau khi nhập keyword để lấy UI mới", 
            context.getString(R.string.preparing), "Clear cache")
        clearAccessibilityCache()
        
        tikTokService.logInfo("✅ Đã clear cache, sẵn sàng tìm nút search", 
            context.getString(R.string.preparing), "Cache cleared")

        // ✅ Click vào node có text="Search" để thực hiện tìm kiếm
        tikTokService.logInfo("🔍 Tìm và click vào node có text='Search'...", 
            context.getString(R.string.preparing), "Find search button")
        
        // Tìm node có text = "Search" (English only)
        var searchBtnNode: AccessibilityNodeInfo? = null
        try {
            val root = service.rootInActiveWindow
            if (root != null) {
                val allNodes = interaction.getAllVisibleNodes(root)
                for (node in allNodes) {
                    val nodeText = node.getTextString() ?: ""
                    if (nodeText.equals("Search", ignoreCase = true) && 
                        node.isClickable && 
                        interaction.isNodeVisible(node)) {
                        searchBtnNode = node
                        tikTokService.logInfo("✅ Tìm thấy node có text='Search': class=${node.getClassNameString()}", 
                            context.getString(R.string.preparing), "Found search node")
                        break
                    }
                }
                // Cleanup các node không dùng
                allNodes.filter { it != searchBtnNode }.forEach { interaction.recycleNode(it) }
                interaction.recycleNode(root)
            }
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi tìm node search: ${e.message}", e)
        }
        
        if (searchBtnNode == null) {
            tikTokService.logError("Không tìm thấy node có text='Search'", null)
            return false
        }
        
        // Lấy tọa độ của node search
        val bounds = Rect()
        searchBtnNode.getBoundsInScreen(bounds)
        val centerX = bounds.centerX().toFloat()
        val centerY = bounds.centerY().toFloat()
        
        tikTokService.logInfo("📍 Tọa độ node Search: x=$centerX, y=$centerY", 
            context.getString(R.string.preparing), "Search coordinates")
        
        searchBtnNode.recycle()
        
        // Click vào tọa độ bằng gesture
        tikTokService.logInfo("👆 Click vào tọa độ node Search...", 
            context.getString(R.string.preparing), "Click by coordinates")
        
        var clickSuccess = false
        tikTokService.interaction.clickAtPositionNonBlocking(centerX, centerY, 100) { success ->
            clickSuccess = success
        }
        delay(300) // Đợi callback hoàn thành
        
        if (!clickSuccess) {
            tikTokService.logError("Không thể click vào tọa độ node search", null)
            return false
        }
        
        tikTokService.logInfo("✅ Đã click vào node search thành công bằng tọa độ", 
            context.getString(R.string.preparing), "Search clicked")
        delay(2500) // Chờ kết quả tải
        showToast("Chuyển sang tab Video")
        val btnVideo = tikTokService.clickNodeByTextOrId(service, textSearch ="Video", className = "android.widget.FrameLayout")
        if(!btnVideo){
            tikTokService.logError("Không tìm thấy nút video bằng XPath.", null)
            return false
        }
        delay(10000) // Chờ kết quả tải
        showToast("Mở video đầu tiên")
        //mở video đầu tiên:
        val firstVideo = tikTokService.clickNodeByRelativeXPath("ViewGroup[0]/ViewPager[0]/LinearLayout[0]/FrameLayout[0]/ViewGroup[0]/ViewGroup[0]/FrameLayout[0]/GridView[0]/Button[0]")
        if(!firstVideo){
            tikTokService.logError("Không tìm thấy nút video đầu tiên bằng XPath.", null)
            return false
        }
        delay(2500)
        return true
    }

    private suspend fun interactWithVideosForKeyword(keyword: String) {
        val videosToInteract = if (config.limitMode == "video") {
            config.maxVideosPerKeyword
        } else {
            5 // fallback, hoặc một giá trị mặc định khác
        }

        if (videosToInteract <= 0) return

        tikTokService.logInfo("[$logTag] Bắt đầu tương tác với $videosToInteract video cho từ khóa '$keyword'")
        
        // Cập nhật tiến độ ban đầu
        WorkflowOverlayService.updateVideoProgress(context, 0, videosToInteract, "Video Keyword")

        var interactedVideosCount = 0
        var consecutiveSponsoredSkips = 0
        while (interactedVideosCount < videosToInteract) {
            // Kiểm tra TikTok đang chạy trước mỗi video
            if (!tikTokService.ensureTikTokIsRunning()) {
                tikTokService.logError("TikTok không đang chạy, không thể tiếp tục workflow", null)
                break
            }
            
            // Thêm cơ chế chống lặp vô hạn nếu toàn video tài trợ
            if (consecutiveSponsoredSkips > 10) {
                tikTokService.logError("[$logTag] Đã bỏ qua 10 video tài trợ liên tiếp. Dừng tương tác với từ khóa này.", null)
                showToast("Quá nhiều video tài trợ, dừng lại.")
                break
            }

            // Find sponsored video (English only)
            val sponsoredNode = tikTokService.findNodeByTextOrId(service, textSearch = "Sponsored", className = "android.widget.TextView")
            if (sponsoredNode != null) {
                sponsoredNode.recycle()
                tikTokService.logInfo("[$logTag] Video được tài trợ. Bỏ qua và lướt video tiếp theo.")
                showToast("Video được tài trợ, bỏ qua.")
                consecutiveSponsoredSkips++
                
                val scrollSuccess = tikTokService.executeWithTikTokCheck("scrollVideoWithRetry") {
                    scrollVideoWithRetry()
                } ?: false
                
                if (!scrollSuccess) {
                    tikTokService.logError("[$logTag] Không thể scroll sang video tiếp theo, dừng tương tác.", null)
                    break
                }
                
                // 🧹 CLEAR CACHE sau khi SCROLL bỏ qua video tài trợ
                tikTokService.logInfo("🧹 Clear cache sau khi bỏ qua video tài trợ", 
                    context.getString(R.string.preparing), "Clear cache")
                clearAccessibilityCache()
                
                delay(Random.nextLong(1500, 3000))
                resetInteractionState("bỏ qua video tài trợ")
                continue // Bỏ qua lần lặp này
            }

            // Nếu không phải video tài trợ, reset bộ đếm
            consecutiveSponsoredSkips = 0

            val status = "Từ khóa '$keyword': Video ${interactedVideosCount + 1}/$videosToInteract"
            showWorkflowStatus(status)
            tikTokService.logInfo("[$logTag] $status")

            // 1. Xem video
            val currentVideo = interactedVideosCount + 1
            val watchTime = Random.nextLong(config.minWatchTime * 1000L, config.maxWatchTime * 1000L)
            tikTokService.logInfo("🎬 Video $currentVideo/$videosToInteract - Xem ${watchTime / 1000}s", 
                context.getString(R.string.action_watching), "$currentVideo/$videosToInteract")
            showToast("Video $currentVideo/$videosToInteract")
            delay(watchTime)

            // 2. Tương tác với video hiện tại
            val interactionSuccess = tikTokService.executeWithTikTokCheck("processInteractions") {
                processInteractions()
            } ?: false
            
            if (!interactionSuccess) {
                tikTokService.logInfo("[$logTag] Tương tác với video ${interactedVideosCount + 1} thất bại, tiếp tục với video tiếp theo.")
            }

            // Đã hoàn thành xử lý một video hợp lệ
            interactedVideosCount++
            
            // Cập nhật tiến độ video
            WorkflowOverlayService.updateVideoProgress(context, interactedVideosCount, videosToInteract, "Video Keyword")

            // 3. Chuyển sang video tiếp theo nếu đây không phải là video cuối cùng
            if (interactedVideosCount < videosToInteract) {
                tikTokService.logInfo("[$logTag] Lướt sang video tiếp theo (${interactedVideosCount} -> ${interactedVideosCount + 1}).")
                showToast("Lướt video tiếp theo")
                
                val scrollSuccess = tikTokService.executeWithTikTokCheck("scrollVideoWithRetry") {
                    scrollVideoWithRetry()
                } ?: false
                
                if (!scrollSuccess) {
                    tikTokService.logError("[$logTag] Không thể scroll sang video tiếp theo, dừng tương tác với từ khóa '$keyword'", null)
                    break // Dừng tương tác với từ khóa này nếu không thể scroll
                }
                
                // 🧹 CLEAR CACHE sau khi SCROLL sang video mới
                tikTokService.logInfo("🧹 Clear cache sau khi scroll sang video mới", 
                    context.getString(R.string.preparing), "Clear cache")
                clearAccessibilityCache()
                
                delay(Random.nextLong(1500, 3000)) // Chờ video tiếp theo tải
                resetInteractionState("chuyển video")
            }
        }

        tikTokService.logInfo("[$logTag] Hoàn thành tương tác với $interactedVideosCount video cho từ khóa '$keyword'")
    }

    private fun showWorkflowStatus(status: String, details: String = "") {
        WorkflowOverlayService.updateStatus(context, status, details)
    }

    private fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }

    private suspend fun processInteractions(): Boolean {
        var successCount = 0
        var failCount = 0
        val enabledActions = config.countEnabledActions()

        if (enabledActions == 0) {
            tikTokService.logInfo("Không có hành động nào được bật, bỏ qua video",
                context.getString(R.string.action_watching), "Không có action")
            return true
        }
        
        try {
            // Tạo một danh sách các tác vụ tương tác
            val interactionTasks = mutableListOf<suspend () -> Unit>()

            // 1. Tác vụ Thích video
            interactionTasks.add {
                if (shouldPerformAction(config.likeEnabled, config.likeProbability, "LIKE VIDEO")) {
                    val delayMs = Random.nextInt(config.likeDelayMin, config.likeDelayMax + 1) * 1000L
                    tikTokService.logInfo("Sẽ thích video sau ${delayMs/1000} giây", "Chuẩn bị thả tim")
                    showToast("Chuẩn bị thả tim...")
                    delay(delayMs)

                    // 🧹 CLEAR CACHE trước khi LIKE
                    tikTokService.logInfo("🧹 Clear cache trước khi Like video", 
                        context.getString(R.string.preparing), "Clear cache")
                    clearAccessibilityCache()
                    
                    // Hiển thị countdown: "Thực hiện like (3, 2, 1)"
                    WorkflowOverlayService.showActionCountdown(
                        context = context,
                        actionName = "Thực hiện like",
                        seconds = 3,
                        onTick = { secondsLeft ->
                            tikTokService.logInfo("⏳ Thực hiện like ($secondsLeft giây)",
                                context.getString(R.string.preparing), "Countdown: $secondsLeft")
                        }
                    )

                    val result = executeWithRetry(
                        action = { tikTokService.clickButtonLike() },
                        actionName = "thích video"
                    )

                    if (result) {
                        successCount++
                        tikTokService.logInfo("Đã thích video thành công", context.getString(R.string.action_liking), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logError("Không thể thích video sau các lần thử", null)
                    }

                    // 🧹 CLEAR CACHE sau khi LIKE xong
                    tikTokService.logInfo("🧹 Clear cache sau khi Like xong", 
                        context.getString(R.string.preparing), "Clear cache")
                    clearAccessibilityCache()

                    delay(Random.nextLong(800, 1500))
                }
            }

            // 2. Tác vụ Lưu video
            interactionTasks.add {
                if (shouldPerformAction(config.favoriteEnabled, config.favoriteProbability, "SAVE VIDEO")) {
                    val delayMs = Random.nextInt(config.favoriteDelayMin, config.favoriteDelayMax + 1) * 1000L
                    tikTokService.logInfo("Sẽ lưu video sau ${delayMs/1000} giây", "Chuẩn bị lưu")
                    showToast("Chuẩn bị lưu video...")
                    delay(delayMs)

                    // 🧹 CLEAR CACHE trước khi SAVE
                    tikTokService.logInfo("🧹 Clear cache trước khi Save video", 
                        context.getString(R.string.preparing), "Clear cache")
                    clearAccessibilityCache()
                    
                    // Hiển thị countdown: "Thực hiện lưu video (3, 2, 1)"
                    WorkflowOverlayService.showActionCountdown(
                        context = context,
                        actionName = "Thực hiện lưu video",
                        seconds = 3,
                        onTick = { secondsLeft ->
                            tikTokService.logInfo("⏳ Thực hiện lưu video ($secondsLeft giây)",
                                context.getString(R.string.preparing), "Countdown: $secondsLeft")
                        }
                    )

                    val result = executeWithRetry(
                        action = { tikTokService.clickButtonSave() },
                        actionName = "lưu video"
                    )

                    if (result) {
                        successCount++
                        tikTokService.logInfo("Đã lưu video thành công", context.getString(R.string.action_favoriting), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logError("Không thể lưu video sau các lần thử", null)
                    }

                    // 🧹 CLEAR CACHE sau khi SAVE xong
                    tikTokService.logInfo("🧹 Clear cache sau khi Save xong", 
                        context.getString(R.string.preparing), "Clear cache")
                    clearAccessibilityCache()

                    delay(Random.nextLong(800, 1500))
                }
            }

            // 3. Tác vụ Bình luận video
            interactionTasks.add {
                if (shouldPerformAction(config.commentEnabled, config.commentProbability, "COMMENT VIDEO")) {
                    tikTokService.logInfo("🎯 Comment condition met - kiểm tra video có tắt comment không", "Check comment status")

                    if (isCommentDisabled()) {
                        tikTokService.logInfo("🚫 Video đã tắt comment, bỏ qua bước comment",
                            context.getString(R.string.preparing), "Skip disabled comment")
                        showToast("Video đã tắt bình luận")
                    } else if (config.commentContent.isEmpty()) {
                        tikTokService.logInfo("❌ Danh sách comment rỗng, bỏ qua comment cho video này",
                            context.getString(R.string.preparing), "Skip empty comment")
                        showToast("Danh sách bình luận rỗng")
                    } else {
                        val finalCommentList = config.commentContent

                        val delayMs = Random.nextInt(config.commentDelayMin, config.commentDelayMax + 1) * 1000L
                        tikTokService.logInfo("Sẽ bình luận sau ${delayMs/1000} giây", "Chuẩn bị bình luận")
                        showToast("Chuẩn bị bình luận...")
                        delay(delayMs)
                        
                        // Hiển thị countdown: "Thực hiện comment (3, 2, 1)"
                        WorkflowOverlayService.showActionCountdown(
                            context = context,
                            actionName = "Thực hiện comment",
                            seconds = 3,
                            onTick = { secondsLeft ->
                                tikTokService.logInfo("⏳ Thực hiện comment ($secondsLeft giây)",
                                    context.getString(R.string.preparing), "Countdown: $secondsLeft")
                            }
                        )

                        val finalCommentTag = if (config.commentTagEnabled && !config.commentTag.isNullOrBlank()) {
                            config.commentTag
                        } else null

                        val result = performCommentAction(finalCommentList, finalCommentTag)

                        if (result.first) {
                            successCount++
                            val tagInfo = if (finalCommentTag != null) " (tag: $finalCommentTag)" else ""
                            val actualComment = result.second ?: "unknown"
                            tikTokService.logInfo("✅ Đã bình luận thành công: '$actualComment'$tagInfo", context.getString(R.string.action_commenting), "Hoàn thành")
                        } else {
                            failCount++
                            tikTokService.logError("Không thể bình luận sau 3 lần thử", null)
                        }

                        // 🧹 CLEAR CACHE sau khi COMMENT xong
                        tikTokService.logInfo("🧹 Clear cache sau khi Comment xong", 
                            context.getString(R.string.preparing), "Clear cache")
                        clearAccessibilityCache()

                        delay(Random.nextLong(800, 1500))
                    }
                }
            }

            // Xáo trộn thứ tự các tác vụ
            interactionTasks.shuffle()
            tikTokService.logInfo("Thứ tự tương tác đã được xáo trộn ngẫu nhiên.", "Randomized actions")

            // Thực hiện các tác vụ theo thứ tự ngẫu nhiên
            for (task in interactionTasks) {
                task.invoke()
            }

        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi thực hiện tương tác với video", e)
            return false
        }

        val successRate = if (enabledActions > 0) successCount.toFloat() / enabledActions else 1.0f

        tikTokService.logInfo("Kết quả tương tác: $successCount/$enabledActions thành công (${(successRate * 100).toInt()}%)",
            context.getString(R.string.action_completed), "Hoàn thành tương tác")

        if (successRate < 0.3f && enabledActions > 1) {
            tikTokService.logInfo("Tỷ lệ thành công quá thấp (${(successRate * 100).toInt()}%), bỏ qua video này",
                context.getString(R.string.error_workflow), "Bỏ qua video")
            return false
        }

        if (successCount == 0 && enabledActions > 0) {
            tikTokService.logInfo("Không có tương tác nào thành công, bỏ qua video này",
                context.getString(R.string.error_workflow), "Bỏ qua video")
            return false
        }

        return true
    }

    private fun shouldPerformAction(enabled: Boolean, probability: Float, actionName: String = "Unknown"): Boolean {
        if (!enabled) {
            return false
        }

        val randomValue = Random.nextFloat()
        val shouldPerform = randomValue < probability

        tikTokService.logInfo("$actionName: Random=${(randomValue * 100).toInt()}%, Probability=${(probability * 100).toInt()}%, Thực hiện=${if (shouldPerform) "CÓ" else "KHÔNG"}",
            context.getString(R.string.preparing), "Check xác suất")

        return shouldPerform
    }

    private suspend fun executeWithRetry(
        action: suspend () -> Boolean,
        actionName: String,
        maxRetries: Int = 2
    ): Boolean {
        var attempt = 1
        val totalAttempts = maxRetries + 1

        repeat(totalAttempts) {
            try {
                tikTokService.logInfo("Thực hiện $actionName (lần $attempt/$totalAttempts)",
                    context.getString(R.string.preparing), "Thử $actionName #$attempt")
                if (attempt > 1) {
                    showToast("Thử lại: $actionName (lần $attempt)")
                }

                val result = action()
                if (result) {
                    tikTokService.logInfo("$actionName thành công ở lần $attempt",
                        context.getString(R.string.action_completed), "Thành công")
                    return true
                } else {
                    tikTokService.logInfo("$actionName thất bại ở lần $attempt",
                        context.getString(R.string.error_workflow), "Thất bại #$attempt")
                }
            } catch (e: Exception) {
                tikTokService.logError("Lỗi khi thực hiện $actionName lần $attempt: ${e.message}", e)
            }

            attempt++

            if (attempt <= totalAttempts) {
                val retryDelay = Random.nextLong(1000, 2000)
                tikTokService.logInfo("Chờ ${retryDelay/1000}s trước khi thử lại $actionName",
                    context.getString(R.string.preparing), "Delay retry")
                delay(retryDelay)
            }
        }

        tikTokService.logError("$actionName thất bại sau $totalAttempts lần thử", null)
        showToast("Lỗi: $actionName thất bại")
        return false
    }

    private suspend fun scrollVideoWithRetry(): Boolean {
        // Hiển thị countdown: "Scroll video (3, 2, 1)"
        WorkflowOverlayService.showActionCountdown(
            context = context,
            actionName = "Scroll video",
            seconds = 3,
            onTick = { secondsLeft ->
                tikTokService.logInfo("⏳ Scroll video ($secondsLeft giây)",
                    context.getString(R.string.preparing), "Countdown: $secondsLeft")
            }
        )
        
        // Kiểm tra TikTok đang chạy trước khi scroll
        if (!tikTokService.ensureTikTokIsRunning()) {
            return false
        }
        
        return executeWithRetry(
            action = {
                tikTokService.scrollVideo()
                true
            },
            actionName = "scroll video",
            maxRetries = 2
        )
    }

    private fun performServiceGestureScroll(): Boolean {
        return try {
            val displayMetrics = context.resources.displayMetrics
            val screenHeight = displayMetrics.heightPixels.toFloat()
            val screenWidth = displayMetrics.widthPixels.toFloat()

            if (screenWidth <= 0 || screenHeight <= 0) {
                return false
            }

            val startX = (screenWidth * 0.5f) + Random.nextInt(-30, 31)
            val startY = screenHeight * 0.75f
            val endX = (screenWidth * 0.5f) + Random.nextInt(-30, 31)
            val endY = screenHeight * 0.25f

            if (!isValidCoordinates(startX, startY, endX, endY, screenWidth, screenHeight)) {
                return false
            }

            performSingleGesture(startX,startY,endX,endY)
        } catch (e: Exception) {
            tikTokService.logError("Lỗi service gesture scroll", e)
            false
        }
    }

    private fun performSingleGesture(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ): Boolean {
        return try {
            val path = createSmoothScrollPath(startX, startY, endX, endY)
            val duration = Random.nextLong(500, 800)
            val stroke = GestureDescription.StrokeDescription(path, 0, duration)
            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(stroke)
            val gesture = gestureBuilder.build()
            val latch = CountDownLatch(1)
            var gestureSuccess = false

            val dispatchResult = service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        super.onCompleted(gestureDescription)
                        gestureSuccess = true
                        latch.countDown()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        super.onCancelled(gestureDescription)
                        gestureSuccess = false
                        latch.countDown()
                    }
                },
                null
            )
            if (!dispatchResult) {
                return false
            }
            latch.await(2, TimeUnit.SECONDS)
            return gestureSuccess
        } catch (e: Exception) {
            false
        }
    }

    private fun createSmoothScrollPath(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ): Path {
        val path = Path()
        path.moveTo(startX, startY)
        val controlX1 = startX + Random.nextFloat() * 20 - 10
        val controlY1 = startY + (endY - startY) * 0.3f
        val controlX2 = endX + Random.nextFloat() * 20 - 10
        val controlY2 = startY + (endY - startY) * 0.7f
        path.cubicTo(controlX1, controlY1, controlX2, controlY2, endX, endY)
        return path
    }

    private fun isValidCoordinates(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        screenWidth: Float,
        screenHeight: Float
    ): Boolean {
        return startX >= 0 && startX <= screenWidth &&
                startY >= 0 && startY <= screenHeight &&
                endX >= 0 && endX <= screenWidth &&
                endY >= 0 && endY <= screenHeight &&
                abs(endY - startY) >= 100
    }
    
    private suspend fun checkCommentEditTextExists(timeout: Long = 2000L): Boolean {
        return try {
            val root = service.rootInActiveWindow ?: return false

            var hasCommentEditText = false
            val startTime = System.currentTimeMillis()

            while (System.currentTimeMillis() - startTime < timeout) {
                try {
                    val allNodes = interaction.getAllVisibleNodes(root)

                    for (node in allNodes) {
                        val nodeText = node.getTextString() ?: ""
                        val nodeClass = node.getClassNameString()
                        val nodeDesc = node.contentDescription?.toString() ?: ""
                        val nodeId = node.viewIdResourceName ?: ""

                        // ✅ Improved: Check EditText with multiple methods (English only)
                        if (nodeClass == "android.widget.EditText" && interaction.isNodeVisible(node)) {

                            // Method 1: Check text content (English only)
                            val hasCommentText = nodeText.contains("Add comment", ignoreCase = true) ||
                                                 nodeText.contains("comment", ignoreCase = true)

                            // Method 2: Check content description (English only)
                            val hasCommentDesc = nodeDesc.contains("comment", ignoreCase = true)

                            // Method 3: Kiểm tra resource ID patterns
                            val hasCommentId = nodeId.contains("comment", ignoreCase = true) ||
                                nodeId.contains("d6g") || nodeId.contains("ewa") ||
                                nodeId.contains("input") || nodeId.contains("edit")

                            // Method 4: Kiểm tra EditText có thể input và trong context comment UI
                            val isInputtableEditText = node.isEditable &&
                                (node.isFocusable || node.isClickable)

                            val isCommentEditText = hasCommentText || hasCommentDesc || hasCommentId ||
                                (isInputtableEditText && (hasCommentText || hasCommentDesc))

                            if (isCommentEditText) {
                                tikTokService.logInfo("✅ Phát hiện EditText comment: text='$nodeText', desc='$nodeDesc', id='$nodeId'",
                                context.getString(R.string.preparing), "Found comment box")
                            hasCommentEditText = true
                            break
                            } else if (nodeClass == "android.widget.EditText") {
                                // Debug log tất cả EditText để troubleshoot
                                tikTokService.logInfo("DEBUG: EditText khác: text='$nodeText', desc='$nodeDesc', id='$nodeId'",
                                    context.getString(R.string.preparing), "Other EditText")
                            }
                        }
                    }

                    // Cleanup nodes
                    allNodes.forEach { interaction.recycleNode(it) }

                    if (hasCommentEditText) break

                    delay(300) // Check interval
                } catch (e: Exception) {
                    tikTokService.logError("Error checking comment EditText: ${e.message}", e)
                    break
                }
            }

            interaction.recycleNode(root)

            tikTokService.logInfo("Kết quả kiểm tra comment EditText: $hasCommentEditText",
                context.getString(R.string.preparing), "Check result")

            hasCommentEditText
        } catch (e: Exception) {
            tikTokService.logError("Error in checkCommentEditTextExists: ${e.message}", e)
            false
        }
    }

    /**
     * Thực hiện comment action với logic đơn giản để tránh VerifyError
     * @return Pair<success, commentContent>
     */
    /**
     * LOGIC COMMENT MỚI THEO YÊU CẦU (Script 2):
     * 1. Kiểm tra có "Add comment" chưa → Nếu chưa thì click "Read or add comments"
     * 2. Gắn nội dung vào EditText
     * 3. Clear cache toàn bộ → Tìm "Post comment" (retry 3 lần)
     * 4. Click "Post comment"
     * 5. BACK → Clear UI → Kiểm tra không còn "Add comment" → Hoàn thành
     * 
     * @return Pair<success, commentContent>
     */
    private suspend fun performCommentAction(
        commentList: List<String>, 
        commentTag: String?
    ): Pair<Boolean, String?> {
        try {
            // 🧹 CLEAR CACHE trước khi COMMENT
            tikTokService.logInfo("🧹 Clear cache trước khi Comment", 
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()

            val selectedComment = commentList.random()
            val fullCommentContent = if (commentTag != null) "$selectedComment $commentTag" else selectedComment
            val sentCommentContent = fullCommentContent.trim()
            
            tikTokService.logInfo("📝 Sẽ gửi comment: '$sentCommentContent'", 
                context.getString(R.string.preparing), "Prepare comment")

            // ===== BƯỚC 1: KIỂM TRA VÀ MỞ COMMENT UI =====
            tikTokService.logInfo("🔍 BƯỚC 1: Kiểm tra có 'Add comment' EditText chưa...", 
                context.getString(R.string.preparing), "Check EditText")
            
            var hasAddComment = checkCommentEditTextExists(timeout = 1000L)
            
            if (!hasAddComment) {
                tikTokService.logInfo("⚠️ CHƯA CÓ 'Add comment' → Click 'Read or add comments'", 
                    context.getString(R.string.preparing), "Open comment UI")
                
                // Click vào nút comment
                val clickSuccess = clickCommentButtonWithFallbacks()
                if (!clickSuccess) {
                    tikTokService.logInfo("❌ Không thể click nút comment", 
                        context.getString(R.string.error_workflow), "Click failed")
                    return Pair(false, null)
                }
                
                // Đợi UI hiện "Add comment" EditText
                tikTokService.logInfo("⏳ Đợi UI hiện 'Add comment' EditText...", 
                    context.getString(R.string.preparing), "Wait for UI")
                delay(1500L)
                
                // 🧹 CLEAR CACHE sau khi mở comment UI để đọc node MỚI từ dialog
                tikTokService.logInfo("🧹 Clear cache sau khi mở comment UI", 
                    context.getString(R.string.preparing), "Clear cache")
                clearAccessibilityCache()
                
                hasAddComment = checkCommentEditTextExists(timeout = 3000L)
                if (!hasAddComment) {
                    tikTokService.logInfo("❌ Không thấy 'Add comment' EditText sau khi click", 
                        context.getString(R.string.error_workflow), "EditText not found")
                    return Pair(false, null)
                }
                
                tikTokService.logInfo("✅ UI đã hiện 'Add comment' EditText", 
                    context.getString(R.string.preparing), "UI ready")
                
                // ⌨️ KIỂM TRA BÀN PHÍM CÓ HIỆN KHÔNG
                tikTokService.logInfo("🔍 Kiểm tra bàn phím có hiện không...", 
                    context.getString(R.string.preparing), "Check keyboard")
                
                if (tikTokService.isKeyboardVisible()) {
                    tikTokService.logInfo("⚠️ BÀN PHÍM ĐANG HIỆN → BACK 1 lần để reset", 
                        context.getString(R.string.preparing), "Reset keyboard")
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    delay(1500L)
                    
                    // 🧹 CLEAR CACHE sau BACK để đọc UI mới
                    tikTokService.logInfo("🧹 Clear cache sau BACK", 
                        context.getString(R.string.preparing), "Clear cache")
                    clearAccessibilityCache()
                    
                    tikTokService.logInfo("✅ Đã BACK, bàn phím đã đóng", 
                        context.getString(R.string.preparing), "Keyboard closed")
                } else {
                    tikTokService.logInfo("✅ Bàn phím KHÔNG HIỆN → OK, tiếp tục", 
                        context.getString(R.string.preparing), "Keyboard OK")
                }
            } else {
                tikTokService.logInfo("✅ ĐÃ CÓ 'Add comment' → Bỏ qua click nút comment", 
                    context.getString(R.string.preparing), "EditText exists")
            }

            // ===== BƯỚC 2: GẮN NỘI DUNG VÀO EDITTEXT =====
            tikTokService.logInfo("📝 BƯỚC 2: Gắn nội dung vào 'Add comment' EditText", 
                context.getString(R.string.action_commenting), "Input text")
            
            val inputSuccess = inputCommentToEditText(sentCommentContent)
            if (!inputSuccess) {
                tikTokService.logInfo("❌ Không thể nhập text vào EditText", 
                    context.getString(R.string.error_workflow), "Input failed")
                return Pair(false, null)
            }
            
            tikTokService.logInfo("✅ Đã gắn nội dung thành công: '$sentCommentContent'", 
                context.getString(R.string.action_commenting), "Text input OK")

            // ===== BƯỚC 3: TÌM VÀ CLICK NÚT "POST COMMENT" (RETRY 3 LẦN) =====
            tikTokService.logInfo("🔍 BƯỚC 3: Tìm nút 'Post comment' (thử tối đa 3 lần)", 
                context.getString(R.string.preparing), "Find Post button")
            
            var postButtonClicked = false
            for (attempt in 1..3) {
                tikTokService.logInfo("🔄 Lần $attempt/3: Tìm 'Post comment' (hàm tự clear cache)", 
                    context.getString(R.string.preparing), "Attempt $attempt")
                
                // Tìm nút "Post comment" (hàm này sẽ tự clear cache)
                val found = clickPostCommentButton()
                if (found) {
                    tikTokService.logInfo("✅ Đã click nút 'Post comment' thành công (lần $attempt)", 
                        context.getString(R.string.action_commenting), "Post clicked")
                    postButtonClicked = true
                    break
            } else {
                    tikTokService.logInfo("⚠️ Chưa tìm thấy nút 'Post comment' (lần $attempt/3)", 
                        context.getString(R.string.preparing), "Not found")
                    delay(500L) // Đợi 500ms trước khi thử lại
                }
            }
            
            if (!postButtonClicked) {
                tikTokService.logInfo("❌ Không tìm thấy nút 'Post comment' sau 3 lần thử", 
                    context.getString(R.string.error_workflow), "Post button not found")
                return Pair(false, null)
            }

            // ===== HOÀN THÀNH - Đợi comment được post =====
            tikTokService.logInfo("⏳ Đợi comment được post...", 
                context.getString(R.string.preparing), "Wait for post")
            delay(1500L) // Đợi comment được post
            
            tikTokService.logInfo("✅ Hoàn thành comment: '$sentCommentContent'", 
                context.getString(R.string.action_commenting), "Comment done")
            
            return Pair(true, sentCommentContent)
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi trong quá trình comment: ${e.message}", e)
            return Pair(false, null)
        }
    }

    /**
     * Mở comment UI đúng cách, có xử lý reset nếu bàn phím hiện lên bất thường.
     */
    private suspend fun openCommentUI(): Boolean {
        return try {
            tikTokService.logInfo("Đang mở comment UI",
                context.getString(R.string.preparing), "Open comment UI")

            // Lần 1: Mở comment UI
            var success = clickCommentButtonWithFallbacks()

            if (success) {
                // Đợi comment UI xuất hiện
                delay(1500L)

                val hasEditText = checkCommentEditTextExists(timeout = 2000L)
                if (hasEditText) {
                    tikTokService.logInfo("✅ Comment UI đã mở (lần 1)",
                        context.getString(R.string.action_commenting), "UI opened")

                    // Kiểm tra trạng thái bàn phím
                    if (tikTokService.isKeyboardVisible()) {
                        tikTokService.logInfo("⌨️ Bàn phím đã hiện, thực hiện back để reset UI.", "Debug Keyboard", "Resetting UI")

                        // Nhấn back để đóng bàn phím và UI
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                        delay(1500L) // Chờ UI ổn định

                        // Lần 2: Mở lại comment UI
                        tikTokService.logInfo("Mở lại comment UI sau khi reset.", "Re-opening UI")
                        success = clickCommentButtonWithFallbacks()

                        if (success) {
                            delay(1500L)
                            val hasEditTextAfterReset = checkCommentEditTextExists(timeout = 2000L)
                            if (hasEditTextAfterReset) {
                                tikTokService.logInfo("✅ Mở lại comment UI thành công.", context.getString(R.string.action_commenting), "Re-opened OK")
                                return true
                            } else {
                                tikTokService.logInfo("❌ Mở lại comment UI thất bại (không tìm thấy EditText).", context.getString(R.string.error_workflow), "Re-open failed")
                                return false
                            }
                        } else {
                             tikTokService.logInfo("❌ Không thể click lại nút comment sau khi reset.", context.getString(R.string.error_workflow), "Re-click failed")
                            return false
                        }

                    } else {
                        tikTokService.logInfo("✅ Comment UI mở, bàn phím không hiện. Tiếp tục.", "Debug Keyboard", "Keyboard Not Visible")
                        return true
                    }
                } else {
                    tikTokService.logInfo("❌ Click comment thành công nhưng EditText không xuất hiện.",
                        context.getString(R.string.preparing), "EditText missing")
                }
            } else {
                tikTokService.logInfo("❌ Không thể click nút comment",
                    context.getString(R.string.preparing), "Click failed")
            }

            false
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi mở comment UI: ${e.message}", e)
            false
        }
    }

    private suspend fun tryMultipleInputMethods(editTextNode: AccessibilityNodeInfo, text: String): Boolean {
        // Phương pháp 1: Clear và set text trực tiếp
        if (tryClearAndSetText(editTextNode, text)) {
            return true
        }
        
        // Phương pháp 2: Click, focus và set text
        if (tryClickFocusAndSetText(editTextNode, text)) {
            return true
        }
        
        return false
    }

    private suspend fun sendCommentToEditText(commentText: String): Boolean {
        var targetEditText: AccessibilityNodeInfo? = null
        try {
            tikTokService.logInfo("Đang nhập comment: '$commentText'",
                context.getString(R.string.action_commenting), "Input text")

            // --- Find EditText (English only) ---
            val textPatterns = listOf("Add comment", "comment")
            for (pattern in textPatterns) {
                targetEditText = tikTokService.findNodeByTextOrId(service, textSearch = pattern, className = "android.widget.EditText")
                if (targetEditText != null) {
                    tikTokService.logInfo("✅ Tìm thấy EditText theo text: '$pattern'", "Found by text")
                    break
                }
            }
            if (targetEditText == null) {
                tikTokService.logInfo("Fallback: Tìm bất kỳ EditText editable nào", "Fallback search")
                val root = service.rootInActiveWindow
                if (root != null) {
                    try {
                        val allNodes = interaction.getAllVisibleNodes(root)
                        val foundNode = allNodes.find {
                            it.getClassNameString() == "android.widget.EditText" &&
                            interaction.isNodeVisible(it) &&
                            it.isEditable
                        }
                        // Gán node tìm được, nhưng không recycle các node khác ở đây
                        targetEditText = foundNode
                        
                        if (targetEditText != null) {
                            tikTokService.logInfo("✅ Fallback tìm thấy EditText editable", "Fallback found")
                            // Không recycle các node khác, để BaseAppInteraction quản lý
                        } else {
                             // Recycle all if nothing found
                            allNodes.forEach { interaction.recycleNode(it) }
                        }
                    } finally {
                        interaction.recycleNode(root)
                    }
                }
            }

            if (targetEditText == null) {
                tikTokService.logInfo("❌ Không tìm thấy EditText comment sau tất cả các phương pháp", "EditText not found")
                return false
            }

            // --- Nhập và Gửi ---
            val inputSuccess = tryMultipleInputMethods(targetEditText, commentText)

            if (inputSuccess) {
                tikTokService.logInfo("✅ Nhập comment thành công", context.getString(R.string.action_commenting), "Input success")
                delay(500L)

                // Focus vào EditText để trigger keyboard (KHÔNG BACK ra nữa!)
                tikTokService.logInfo("🎯 FOCUS vào EditText để trigger bàn phím", context.getString(R.string.preparing), "Focus EditText")
                targetEditText.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                delay(500L)

                // Click vào EditText để đảm bảo keyboard hiện
                tikTokService.logInfo("📝 Click vào EditText để trigger bàn phím", context.getString(R.string.preparing), "Click EditText")
                targetEditText.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                delay(800L)

                // Kiểm tra bàn phím có hiện không
                if (tikTokService.isKeyboardVisible()) {
                    tikTokService.logInfo("✅ Bàn phím đã hiện, tiếp tục tìm nút Post comment", context.getString(R.string.preparing), "Keyboard visible")
                } else {
                    tikTokService.logInfo("⚠️ Bàn phím chưa hiện, nhưng vẫn tiếp tục tìm nút Post comment", context.getString(R.string.preparing), "Keyboard not visible")
                }

                delay(500L) // Đợi UI ổn định

                val sendSuccess = clickSendButton()
                if (sendSuccess) {
                    tikTokService.logInfo("✅ Gửi comment thành công", context.getString(R.string.action_commenting), "Send success")
                    return true // Thoát với thành công
                } else {
                    tikTokService.logInfo("❌ Nhập thành công nhưng không tìm thấy nút send", "Send button missing")
                }
            } else {
                tikTokService.logInfo("❌ Không thể nhập comment vào EditText", "Input failed")
            }

            return false // Các trường hợp thất bại khác
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi gử  i comment: ${e.message}", e)
            return false
        } finally {
            // Chỉ recycle node nếu nó thực sự được tìm thấy và chưa được recycle
            try {
                if (targetEditText?.parent != null) { // Kiểm tra node còn hợp lệ
                    targetEditText.recycle()
                }
            } catch (e: IllegalStateException) {
                // Lỗi này có thể xảy ra nếu node đã bị recycle ở nơi khác, có thể bỏ qua
                tikTokService.logInfo("Info: EditText node có thể đã được recycle.", "Debug Recycle", "Node already gone")
            }
        }
    }

    private suspend fun clickCommentButtonWithFallbacks(): Boolean {
        // Thử click nút comment
        var success = tikTokService.clickButtonComment(timeout = 3000L)
        
        if (!success) {
            // Fallback: Tìm theo English text "Read or add comments"
            success = tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "Read or add comments",
                logTag = "CommentUI"
            )
        }
        
        if (!success) {
            // Fallback 2: Tìm theo content description
            success = tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "comment",
                logTag = "CommentUI"
            )
        }
        return success
    }

    private suspend fun tryClearAndSetText(node: AccessibilityNodeInfo, text: String): Boolean {
        return try {
            // Clear text cũ
            val clearArgs = Bundle()
            clearArgs.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
            delay(300)
            
            // Set text mới
            val setArgs = Bundle()
            setArgs.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            val result = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)
            
            if (result) {
                tikTokService.logInfo("✅ Clear và set text thành công", 
                    context.getString(R.string.action_commenting), "Method 1 OK")
                true
            } else false
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi tryClearAndSetText: ${e.message}", e)
            false
        }
    }
    
    private suspend fun tryClickFocusAndSetText(node: AccessibilityNodeInfo, text: String): Boolean {
        return try {
            // Click vào EditText
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            delay(500)
            
            // Focus
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            delay(300)
            
            // Set text
            val args = Bundle()
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            val result = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            
            if (result) {
                tikTokService.logInfo("✅ Click, focus và set text thành công", 
                    context.getString(R.string.action_commenting), "Method 2 OK")
                true
            } else false
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi tryClickFocusAndSetText: ${e.message}", e)
            false
        }
    }

    /**
     * Tìm và click nút Send comment theo Content Description
     */
    /**
     * LOGIC MỚI: Click vào "Add comment" theo tọa độ → Nhập text → BACK
     */
    private suspend fun inputCommentToEditText(commentText: String): Boolean {
        var targetEditText: AccessibilityNodeInfo? = null
        try {
            tikTokService.logInfo("🔍 BƯỚC 1: Tìm EditText 'Add comment'...",
                context.getString(R.string.action_commenting), "Find EditText")

            // Find EditText (English only)
            val textPatterns = listOf("Add comment", "comment")
            for (pattern in textPatterns) {
                targetEditText = tikTokService.findNodeByTextOrId(service, textSearch = pattern, className = "android.widget.EditText")
                if (targetEditText != null) {
                    tikTokService.logInfo("✅ Tìm thấy EditText theo text: '$pattern'", "Found by text")
                    break
                }
            }
            
            if (targetEditText == null) {
                // Fallback: Tìm bất kỳ EditText editable nào
                tikTokService.logInfo("⚠️ Fallback: Tìm bất kỳ EditText editable nào", "Fallback search")
                val root = service.rootInActiveWindow
                if (root != null) {
                    try {
                        val allNodes = interaction.getAllVisibleNodes(root)
                        targetEditText = allNodes.find {
                            it.getClassNameString() == "android.widget.EditText" &&
                            interaction.isNodeVisible(it) &&
                            it.isEditable
                        }
                        allNodes.filter { it != targetEditText }.forEach { interaction.recycleNode(it) }
                    } finally {
                        interaction.recycleNode(root)
                    }
                }
            }

            if (targetEditText == null) {
                tikTokService.logInfo("❌ Không tìm thấy EditText", "EditText not found")
                return false
            }

            // BƯỚC 2: Lấy tọa độ và click vào EditText
            val bounds = Rect()
            targetEditText.getBoundsInScreen(bounds)
            val centerX = bounds.centerX().toFloat()
            val centerY = bounds.centerY().toFloat()
            
            tikTokService.logInfo("📍 BƯỚC 2: Tọa độ EditText: x=$centerX, y=$centerY", 
                context.getString(R.string.action_commenting), "EditText coordinates")
            
            tikTokService.logInfo("👆 Click vào EditText theo tọa độ...", 
                context.getString(R.string.action_commenting), "Click EditText")
            
            var clickSuccess = false
            interaction.clickAtPositionNonBlocking(centerX, centerY, 100) { success ->
                clickSuccess = success
            }
            delay(500) // Đợi click và keyboard xuất hiện
            
            if (!clickSuccess) {
                tikTokService.logInfo("⚠️ Click tọa độ thất bại, thử nhập trực tiếp", 
                    context.getString(R.string.action_commenting), "Click failed, try direct")
            } else {
                tikTokService.logInfo("✅ Click vào EditText thành công", 
                    context.getString(R.string.action_commenting), "Click OK")
            }

            // BƯỚC 3: Nhập text vào EditText
            tikTokService.logInfo("📝 BƯỚC 3: Nhập text: '$commentText'", 
                context.getString(R.string.action_commenting), "Input text")
            
            val bundle = Bundle()
            bundle.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, commentText)
            val inputSuccess = targetEditText.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)
            
            targetEditText.recycle()
            
            if (!inputSuccess) {
                tikTokService.logInfo("❌ Nhập text thất bại", "Input failed")
                return false
            }
            
            tikTokService.logInfo("✅ Nhập text thành công: '$commentText'", 
                context.getString(R.string.action_commenting), "Input success")
            delay(800L)

            // BƯỚC 4: BACK về
            tikTokService.logInfo("⬅️ BƯỚC 4: BACK về để hiện nút Post comment", 
                context.getString(R.string.action_commenting), "BACK")
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(1000L) // Đợi UI ổn định
            
            // 🧹 Clear cache sau BACK
            tikTokService.logInfo("🧹 Clear cache sau BACK", 
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()
            
            tikTokService.logInfo("✅ Hoàn thành nhập text và BACK về", 
                context.getString(R.string.action_commenting), "Ready for Post")
            
            return true
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi nhập text: ${e.message}", e)
            return false
        } finally {
            try {
                if (targetEditText?.parent != null) {
                    targetEditText.recycle()
                }
            } catch (e: IllegalStateException) {
                // Node đã được recycle
            }
        }
    }
    
    /**
     * NEW FUNCTION: Click on "Add comment" EditText to trigger UI
     */
    private suspend fun clickAddCommentEditText(): Boolean {
        try {
            tikTokService.logInfo("🔍 Find 'Add comment' EditText to click...",
                context.getString(R.string.preparing), "Find EditText")

            // Find EditText (English only)
            val textPatterns = listOf("Add comment", "comment")
            for (pattern in textPatterns) {
                val editText = tikTokService.findNodeByTextOrId(service, textSearch = pattern, className = "android.widget.EditText")
                if (editText != null) {
                    tikTokService.logInfo("✅ Found EditText by text: '$pattern'", 
                        context.getString(R.string.preparing), "Found by text")
                    
                    // Click on EditText
                    val clicked = editText.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    editText.recycle()
                    
                    if (clicked) {
                        tikTokService.logInfo("✅ Clicked on EditText successfully", 
                            context.getString(R.string.preparing), "Clicked")
                        return true
                    } else {
                        tikTokService.logInfo("❌ Failed to click on EditText", 
                            context.getString(R.string.preparing), "Click failed")
                    }
                }
            }
            
            // Fallback: Find any editable EditText
            tikTokService.logInfo("⚠️ Fallback: Find any editable EditText", 
                context.getString(R.string.preparing), "Fallback search")
            val root = service.rootInActiveWindow
            if (root != null) {
                try {
                    val allNodes = interaction.getAllVisibleNodes(root)
                    val editText = allNodes.find {
                        it.getClassNameString() == "android.widget.EditText" &&
                        interaction.isNodeVisible(it) &&
                        it.isEditable
                    }
                    
                    if (editText != null) {
                        tikTokService.logInfo("✅ Found editable EditText", 
                            context.getString(R.string.preparing), "Found editable")
                        
                        val clicked = editText.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        
                        // Cleanup
                        allNodes.forEach { interaction.recycleNode(it) }
                        interaction.recycleNode(root)
                        
                        if (clicked) {
                            tikTokService.logInfo("✅ Clicked on EditText successfully (fallback)", 
                                context.getString(R.string.preparing), "Clicked")
                            return true
                        }
                    } else {
                        allNodes.forEach { interaction.recycleNode(it) }
                        interaction.recycleNode(root)
                    }
                } catch (e: Exception) {
                    tikTokService.logError("❌ Error finding EditText: ${e.message}", e)
                    try {
                        interaction.recycleNode(root)
                    } catch (_: Exception) {}
                }
            }
            
            tikTokService.logInfo("❌ Cannot find EditText to click", 
                context.getString(R.string.preparing), "EditText not found")
            return false
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Error clicking EditText: ${e.message}", e)
            return false
        }
    }
    
    /**
     * NEW FUNCTION: Find and click "Post comment" button
     * ✅ PRIORITY: Find button with BOTH "post" AND "comment"
     * ✅ EXCLUDE: Buttons with "read", "add", "see" (those open comment UI, not submit)
     * ✅ CLEAR CACHE before clicking to ensure finding correct node
     */
    private suspend fun clickPostCommentButton(): Boolean {
        try {
            // 🧹 CLEAR CACHE TOÀN BỘ trước khi tìm
            tikTokService.logInfo("🧹 Clear cache trước khi tìm nút Post comment", 
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()
            
            tikTokService.logInfo("🔍 Tìm Button chứa 'post' + loại trừ 'read/add/see'", 
                context.getString(R.string.preparing), "Search Post button")
            
            val root = service.rootInActiveWindow ?: return false
            val allNodes = interaction.getAllVisibleNodes(root)
            
            var targetButton: AccessibilityNodeInfo? = null
            var bestScore = 0  // Điểm ưu tiên: càng cao càng đúng
            
            for (node in allNodes) {
                val nodeClass = node.getClassNameString()
                val nodeText = node.getTextString() ?: ""
                val nodeDesc = node.contentDescription?.toString() ?: ""
                
                // ✅ Kiểm tra: Phải là Button
                if (nodeClass == "android.widget.Button" && 
                    node.isClickable && 
                    interaction.isNodeVisible(node)) {
                    
                    val textLower = nodeText.lowercase()
                    val descLower = nodeDesc.lowercase()
                    val combined = "$textLower $descLower"
                    
                    // ❌ LOẠI TRỪ: Các button mở comment UI
                    val isExcluded = combined.contains("read") || 
                                     combined.contains("add") || 
                                     combined.contains("see") ||
                                     combined.contains("view")
                    
                    if (isExcluded) {
                        tikTokService.logInfo("⏭️ Bỏ qua Button (chứa read/add/see): text='$nodeText', desc='$nodeDesc'", 
                            context.getString(R.string.preparing), "Skip button")
                        continue
                    }
                    
                    // 🎯 TÍNH ĐIỂM ƯU TIÊN
                    var score = 0
                    
                    val hasPost = combined.contains("post")
                    val hasComment = combined.contains("comment")
                    val hasSend = combined.contains("send")
                    val hasSubmit = combined.contains("submit")
                    
                    // Ưu tiên cao nhất: Có "post" + "comment"
                    if (hasPost && hasComment) score = 100
                    // Ưu tiên cao: Chỉ có "post"
                    else if (hasPost) score = 80
                    // Ưu tiên trung bình: "send" hoặc "submit"
                    else if (hasSend || hasSubmit) score = 50
                    
                    // Chỉ chấp nhận button có score > 0
                    if (score > 0 && score > bestScore) {
                        tikTokService.logInfo("✅ Tìm thấy Button (score=$score): text='$nodeText', desc='$nodeDesc'", 
                            context.getString(R.string.preparing), "Found button")
                        
                        // Recycle button cũ nếu có
                        if (targetButton != null && targetButton != node) {
                            interaction.recycleNode(targetButton)
                        }
                        
                        targetButton = node
                        bestScore = score
                        
                        // Nếu tìm thấy button điểm cao nhất (100) thì dừng luôn
                        if (score == 100) break
                    }
                }
            }
            
            // Cleanup các node khác
            allNodes.filter { it != targetButton }.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)
            
            if (targetButton != null) {
                tikTokService.logInfo("🎯 Chọn button tốt nhất (score=$bestScore) để click", 
                    context.getString(R.string.preparing), "Best button")
                
                // Click button
                val clicked = targetButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                targetButton.recycle()
                
                if (clicked) {
                    tikTokService.logInfo("✅ Đã click nút Post comment thành công!", 
                        context.getString(R.string.action_commenting), "Clicked")
                    return true
                } else {
                    tikTokService.logError("❌ Click thất bại", null)
                    return false
                }
            } else {
                tikTokService.logError("❌ Không tìm thấy Button Post comment phù hợp", null)
                return false
            }
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi tìm/click Post comment button: ${e.message}", e)
            return false
        }
    }
    
    /**
     * NEW FUNCTION: BACK and check if "Add comment" is gone
     * ✅ PRE-CHECK: If already at video screen (has "Add comment") → SKIP cleanup
     * BACK → Clear UI → Check if "Add comment" exists → If not = Done
     */
    private suspend fun cleanupCommentUINew() {
        try {
            // 🔍 PRE-CHECK: Already at video screen?
            tikTokService.logInfo("🔍 Check if already at video screen...", 
                context.getString(R.string.preparing), "Pre-check")
            
            val alreadyOnVideoScreen = checkCommentEditTextExists(timeout = 800L)
            
            if (alreadyOnVideoScreen) {
                tikTokService.logInfo("✅ ALREADY AT VIDEO SCREEN - NO cleanup needed, skip BACK", 
                    context.getString(R.string.preparing), "Already on video screen")
                return // Already at video screen, no cleanup needed
            }
            
            // ⚠️ NOT AT VIDEO SCREEN → Need to BACK
            tikTokService.logInfo("⚠️ NOT at video screen → Start BACK to cleanup", 
                context.getString(R.string.preparing), "Start cleanup")
            
            val maxAttempts = 5
            
            for (attempt in 1..maxAttempts) {
                tikTokService.logInfo("🔄 Attempt $attempt/$maxAttempts: BACK → Clear cache → Check 'Add comment'", 
                    context.getString(R.string.preparing), "Cleanup $attempt")
                
                // 1. BACK
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                delay(Random.nextLong(1500, 2000))
                
                // 2. Clear cache
                tikTokService.logInfo("🧹 Clear cache UI (attempt $attempt)", 
                    context.getString(R.string.preparing), "Clear cache")
                interaction.recycleAllTrackedNodes()
                delay(300)
                
                // 3. Check if "Add comment" still exists (to know if we're back at home)
                tikTokService.logInfo("🔍 Check if 'Add comment' exists (to know if back at home)...", 
                    context.getString(R.string.preparing), "Check Add comment")
                
                val hasAddComment = checkCommentEditTextExists(timeout = 1000L)
                
                if (hasAddComment) {
                    tikTokService.logInfo("⚠️ STILL HAS 'Add comment' - Still in video, continue BACK (attempt $attempt/$maxAttempts)", 
                        context.getString(R.string.preparing), "Still in video")
                    // Continue loop to BACK more
                } else {
                    tikTokService.logInfo("✅ NO 'Add comment' - BACK AT HOME, stop BACK!", 
                        context.getString(R.string.action_completed), "Cleanup done - at home")
                    break // At home, exit loop
                }
            }
            
            // Final check
            val finalCheck = checkCommentEditTextExists(timeout = 500L)
            if (finalCheck) {
                tikTokService.logInfo("⚠️ After $maxAttempts BACK attempts still has 'Add comment' - Still in video, continue anyway", 
                    context.getString(R.string.preparing), "Still in video")
            } else {
                tikTokService.logInfo("✅ Final check: Back at home (no 'Add comment')", 
                    context.getString(R.string.action_completed), "Ready - at home")
            }
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi trong quá trình cleanup: ${e.message}", e)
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
            
            // 4. Đợi 800ms để AccessibilityService cập nhật dữ liệu mới (tăng từ 500ms)
            delay(800)
            tikTokService.logInfo("✅ Đã clear cache và đợi UI ổn định", 
                context.getString(R.string.preparing), "Ready")
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi clear accessibility cache: ${e.message}", e)
        }
    }
    
    /**
     * ✅ HÀM MỚI: Lấy root node mới với retry logic
     * Đảm bảo lấy được UI mới nhất sau khi scroll/mở dialog
     * @param maxRetries Số lần thử lại tối đa
     * @param retryDelay Delay giữa các lần thử (ms)
     * @return AccessibilityNodeInfo? Root node mới hoặc null nếu thất bại
     */
    private suspend fun getFreshRootNode(maxRetries: Int = 3, retryDelay: Long = 500L): AccessibilityNodeInfo? {
        for (attempt in 1..maxRetries) {
            try {
                // Clear cache trước mỗi lần thử
                if (attempt > 1) {
                    tikTokService.logInfo("🔄 Lần $attempt/$maxRetries: Clear cache và lấy root mới...", 
                        context.getString(R.string.preparing), "Retry $attempt")
                    
                    // Recycle root cũ nếu có
                    try {
                        service.rootInActiveWindow?.recycle()
                    } catch (_: Exception) {}
                    
                    delay(retryDelay)
                }
                
                val root = service.rootInActiveWindow
                if (root != null) {
                    tikTokService.logInfo("✅ Đã lấy root node mới thành công (lần $attempt)", 
                        context.getString(R.string.preparing), "Root obtained")
                    return root
                } else {
                    tikTokService.logInfo("⚠️ Root node null (lần $attempt/$maxRetries), thử lại...", 
                        context.getString(R.string.preparing), "Root null")
                }
            } catch (e: Exception) {
                tikTokService.logError("❌ Lỗi khi lấy root node (lần $attempt): ${e.message}", e)
            }
            
            if (attempt < maxRetries) {
                delay(retryDelay)
            }
        }
        
        tikTokService.logError("❌ Không thể lấy root node mới sau $maxRetries lần thử", null)
        return null
    }
    
    /**
     * Tìm và click nút Send comment theo Content Description
     * SỬ DỤNG CLEAR CACHE TOÀN DIỆN để đảm bảo tìm thấy node
     */
    private suspend fun clickSendButton(): Boolean {
        // 🧹 CLEAR CACHE TOÀN DIỆN - Giống ElementDetectorSimple.kt
        clearAccessibilityCache()
        
        // Tìm theo Content Description "Post comment" + Class Button
        tikTokService.logInfo("🔍 Tìm nút 'Post comment' (Button) - SAU KHI CLEAR CACHE TOÀN DIỆN", 
            context.getString(R.string.preparing), "Search Post comment")
        
        val result = tikTokService.clickNodeByTextOrId(
            service, 
            textSearch = "Post comment",           // Content Description
            className = "android.widget.Button",   // Class name
            searchMatchText = false,               // Contains, không cần exact match
            logTag = "PostCommentButton"           // Log tag
        )
        
        if (result) {
            tikTokService.logInfo("✅ Click nút 'Post comment' thành công!", 
                context.getString(R.string.action_commenting), "Post comment clicked")
            return true
        }
        
        tikTokService.logError("❌ Không tìm thấy nút 'Post comment'", null)
        return false
    }

    // REMOVED resetCommentUIState() - no longer needed

    private suspend fun resetInteractionState(reason: String) {
        tikTokService.logInfo("[$logTag] 🔄 Re-initializing services and clearing cache ($reason)...", "Reset state")
        
        // 🧹 CLEAR CACHE TOÀN BỘ
        clearAccessibilityCache()
        
        interaction = BaseAppInteraction(service)
        tikTokService = TikTokBaseService(service)
        
        tikTokService.logInfo("[$logTag] ✅ Đã reset state và clear cache", "Reset done")
        delay(500) // Delay nhỏ sau khi clear cache
    }

    private suspend fun findAndClickCloseButton(): Boolean {
        // Find Close button (English only)
        val close = tikTokService.clickNodeByTextOrId(service, textSearch = "Close", className = "android.widget.ImageView")
        return close
    }

    private suspend fun isCloseButtonVisible(): Boolean {
        // Find Close button (English only)
        val node = tikTokService.findNodeByTextOrId(service, textSearch = "Close", className = "android.widget.ImageView")
        val found = node != null
        node?.recycle()
        return found
    }

    // REMOVED cleanupCommentUI() - WRONG logic (same as old Random workflow)
    // Only use cleanupCommentUINew() after commenting
    
    
    /**
     * Kiểm tra xem còn nút Post comment không (giống RandomVideoInteractionWorkflow)
     */
    private suspend fun checkPostCommentButtonExists(timeout: Long = 1000L): Boolean {
        return try {
            val root = service.rootInActiveWindow ?: return false
            var hasPostButton = false
            val startTime = System.currentTimeMillis()
            
            while (System.currentTimeMillis() - startTime < timeout) {
                try {
                    val allNodes = interaction.getAllVisibleNodes(root)
                    
                    for (node in allNodes) {
                        val nodeDesc = node.contentDescription?.toString() ?: ""
                        val nodeClass = node.getClassNameString()
                        
                        // Tìm button với content-desc: "Post comment"
                        if (nodeDesc.equals("Post comment", ignoreCase = true) &&
                            (nodeClass == "android.widget.Button" || nodeClass == "android.widget.ImageView") &&
                            node.isClickable &&
                            interaction.isNodeVisible(node)) {
                            tikTokService.logInfo("🔴 Tìm thấy Post comment button: class=$nodeClass, desc='$nodeDesc'", 
                                context.getString(R.string.preparing), "Found button")
                            hasPostButton = true
                            break
                        }
                    }
                    
                    // Cleanup nodes
                    allNodes.forEach { interaction.recycleNode(it) }
                    
                    if (hasPostButton) break
                    
                    delay(200) // Short interval
        } catch (e: Exception) {
                    tikTokService.logError("Error checking Post comment button: ${e.message}", e)
                    break
                }
            }
            
            interaction.recycleNode(root)
            hasPostButton
        } catch (e: Exception) {
            tikTokService.logError("Error in checkPostCommentButtonExists: ${e.message}", e)
            false
        }
    }
    
    private fun showToast(message: String) {
        handler.post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Kiểm tra video có tắt bình luận không
     * Nếu phát hiện video tắt comment → BACK về → Clear cache → Kiểm tra nút Home
     * @return true nếu video đã tắt comment, false nếu có thể comment
     */
    private suspend fun isCommentDisabled(): Boolean {
        return try {
            val root = service.rootInActiveWindow ?: return false

            tikTokService.logInfo("🔍 Kiểm tra video có tắt comment không...",
                context.getString(R.string.preparing), "Check comment disabled")

            var commentDisabled = false
            val allNodes = interaction.getAllVisibleNodes(root)

            for (node in allNodes) {
                val nodeText = node.getTextString() ?: ""
                val nodeClass = node.getClassNameString()
                val nodeDesc = node.contentDescription?.toString() ?: ""

                if (nodeClass == "android.widget.TextView" && interaction.isNodeVisible(node)) {
                    // Check text patterns for comment disabled (English only)
                    val hasDisabledText = 
                        nodeText.contains("comments disabled", ignoreCase = true) ||
                        nodeText.contains("disabled comments", ignoreCase = true) ||
                        nodeText.contains("comment is disabled", ignoreCase = true) ||
                        nodeText.contains("comments are disabled", ignoreCase = true) ||
                        nodeText.contains("commenting disabled", ignoreCase = true) ||
                        nodeText.contains("comments turned off", ignoreCase = true) ||
                        nodeText.contains("comments have been disabled", ignoreCase = true) ||
                        nodeText.contains("author disabled comments", ignoreCase = true) ||
                        nodeText.contains("creator disabled comments", ignoreCase = true) ||
                        nodeText.contains("no comments allowed", ignoreCase = true) ||
                        nodeText.contains("comments not allowed", ignoreCase = true) ||
                        nodeDesc.contains("comments disabled", ignoreCase = true) ||
                        nodeDesc.contains("commenting disabled", ignoreCase = true) ||
                        nodeDesc.contains("comments turned off", ignoreCase = true)

                    if (hasDisabledText) {
                        tikTokService.logInfo("🚫 Phát hiện video đã tắt comment: '$nodeText'",
                            context.getString(R.string.preparing), "Comment disabled detected")
                        commentDisabled = true
                        break
                    }
                }
            }

            // Cleanup nodes
            allNodes.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)

            if (commentDisabled) {
                tikTokService.logInfo("🚫 Video đã tắt comment, bắt đầu quay về...",
                    context.getString(R.string.preparing), "Bỏ qua video tắt comment")
                
                // ⬅️ BACK về
                tikTokService.logInfo("⬅️ BACK về từ video tắt comment...",
                    context.getString(R.string.preparing), "BACK")
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                
                // ⏳ Đợi 2 giây
                tikTokService.logInfo("⏳ Đợi 2 giây sau khi BACK...",
                    context.getString(R.string.preparing), "Wait 2s")
                delay(2000)
                
                // 🧹 Clear cache
                tikTokService.logInfo("🧹 Clear cache sau khi BACK...",
                    context.getString(R.string.preparing), "Clear cache")
                clearAccessibilityCache()
                
                // 🔍 Tìm nút Home
                tikTokService.logInfo("🔍 Kiểm tra có nút Home không...",
                    context.getString(R.string.preparing), "Check Home button")
                val hasHomeButton = tikTokService.isMenuHomeVisible()
                
                if (hasHomeButton) {
                    tikTokService.logInfo("✅ Tìm thấy nút Home, sẵn sàng tiếp tục workflow",
                        context.getString(R.string.preparing), "Home button found")
                } else {
                    tikTokService.logInfo("⚠️ Không tìm thấy nút Home, thử click về Home...",
                        context.getString(R.string.preparing), "Try go to Home")
                    
                    // Thử click về Home
                    if (tikTokService.clickMenuHome()) {
                        tikTokService.logInfo("✅ Đã click về Home thành công",
                            context.getString(R.string.preparing), "Go to Home success")
                        delay(1500)
                    } else if (tikTokService.findHomeButtonAndClickByCoordinate()) {
                        tikTokService.logInfo("✅ Đã click về Home bằng tọa độ thành công",
                            context.getString(R.string.preparing), "Go to Home by coordinate")
                        delay(1500)
                    } else {
                        tikTokService.logInfo("❌ Không thể về Home, tiếp tục anyway",
                            context.getString(R.string.preparing), "Cannot go to Home")
                    }
                }
            } else {
                tikTokService.logInfo("✅ Video cho phép comment, tiếp tục",
                    context.getString(R.string.preparing), "Comment allowed")
            }

            commentDisabled
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi kiểm tra comment disabled: ${e.message}", e)
            false // Nếu lỗi thì coi như không tắt comment
        }
    }

    /**
     * Kiểm tra xem nút "Gửi" có hiển thị trên màn hình không.
     * @return true nếu nút gửi đang hiển thị.
     */
    private suspend fun isSendButtonVisible(): Boolean {
        val sendTexts = listOf("Send", "Gửi", "Post", "Đăng")
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = interaction.getAllVisibleNodes(root)
            var found = false
            
            for (node in allNodes) {
                val nodeText = node.getTextString()
                if (!nodeText.isNullOrBlank() && sendTexts.any { it.equals(nodeText, ignoreCase = true) }) {
                    if (interaction.isNodeVisible(node) && node.isClickable) {
                        tikTokService.logInfo("Phát hiện nút gửi đang hiển thị: '$nodeText'", "Send button check")
                        found = true
                        break
                    }
                }
            }
            
            allNodes.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)
            return found
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi kiểm tra nút gửi: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Kiểm tra xem comment đã xuất hiện trong UI chưa bằng cách tìm bất kỳ element nào có chứa nội dung.
     */
    private suspend fun checkCommentAppearedInUI(commentContent: String, timeout: Long = 3000L): Boolean {
        return try {
            val root = service.rootInActiveWindow ?: return false
            
            // Làm sạch nội dung để so sánh (loại bỏ emoji, space thừa)
            val cleanCommentContent = commentContent.trim()
            
            tikTokService.logInfo("Bắt đầu tìm kiếm comment trong UI: '$cleanCommentContent'", 
                context.getString(R.string.preparing), "Search comment")

            var commentFound = false
            val startTime = System.currentTimeMillis()

            while (System.currentTimeMillis() - startTime < timeout) {
                try {
                    val allNodes = interaction.getAllVisibleNodes(root)

                    for (node in allNodes) {
                        val nodeText = node.getTextString()
                        
                        // Kiểm tra BẤT KỲ element nào có chứa nội dung comment
                        if (interaction.isNodeVisible(node) && !nodeText.isNullOrBlank()) {
                            
                            val cleanNodeText = nodeText.trim()
                            
                            // Log debug để xem các text đang có trong UI
                            if (cleanNodeText.isNotEmpty() && cleanNodeText.length < 150) { // Log text dài hơn một chút
                                tikTokService.logInfo("DEBUG: Quét thấy text: '$cleanNodeText' (class: ${node.className})", 
                                    context.getString(R.string.preparing), "Scanning text")
                            }
                            
                            // Chỉ cần nội dung trên UI chứa comment của mình là đủ
                            // Ví dụ: UI có thể hiển thị "Tên Của Bạn: Hay quá!"
                            // và comment của mình là "Hay quá!"
                            if (cleanNodeText.contains(cleanCommentContent, ignoreCase = true)) {
                                
                                tikTokService.logInfo("✅ Tìm thấy comment trong element: class=${node.className}, text='$cleanNodeText'", 
                                    context.getString(R.string.action_commenting), "Comment found")
                                commentFound = true
                                break // Thoát vòng lặp for khi đã tìm thấy
                            }
                        }
                    }

                    // Cleanup nodes
                    allNodes.forEach { interaction.recycleNode(it) }

                    if (commentFound) break // Thoát vòng lặp while khi đã tìm thấy

                    delay(500) // Check interval
                } catch (e: Exception) {
                    tikTokService.logError("Lỗi khi quét UI tìm comment: ${e.message}", e)
                    break
                }
            }

            interaction.recycleNode(root)
            
            val resultText = if (commentFound) "ĐÃ TÌM THẤY" else "KHÔNG TÌM THẤY"
            val searchTime = System.currentTimeMillis() - startTime
            tikTokService.logInfo("Kết quả tìm comment '$cleanCommentContent': $resultText (trong ${searchTime}ms)", 
                context.getString(R.string.preparing), "Search result")
            
            if (!commentFound) {
                tikTokService.logInfo("❌ Không tìm thấy comment '$cleanCommentContent' trong UI sau ${searchTime}ms. Có thể comment chưa được hiển thị hoặc bị ẩn.", 
                    context.getString(R.string.error_workflow), "Comment not found")
            }
            
            commentFound
        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong checkCommentAppearedInUI: ${e.message}", e)
            false
        }
    }

}
