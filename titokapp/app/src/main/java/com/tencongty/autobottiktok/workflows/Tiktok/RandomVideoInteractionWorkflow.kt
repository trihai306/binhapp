package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.core.BaseAppInteraction
// import com.tencongty.autobottiktok.core.ViewTreeCache // DISABLED
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlin.random.Random
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.core.getClassNameString
import com.tencongty.autobottiktok.core.getTextString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs

data class VideoInteractionConfig(
    // Trường mới từ JSON API
    val name: String? = null, // name
    val suggestionType: String = "suggest", // suggestion_type
    val limitMode: String = "video", // limit_mode
    val limitTimeFrom: Int? = null, // limit_time_from (seconds)
    val limitTimeTo: Int? = null, // limit_time_to (seconds)

    // Các trường hiện tại
    val targetVideoId: String? = null,
    val minVideoIndex: Int,
    val maxVideoIndex: Int,
    val minWatchTime: Int,
    val maxWatchTime: Int,
    val likeEnabled: Boolean,
    val likeProbability: Float,
    val likeDelayMin: Int,
    val likeDelayMax: Int,
    val favoriteEnabled: Boolean,
    val favoriteProbability: Float,
    val favoriteDelayMin: Int,
    val favoriteDelayMax: Int,
    val commentEnabled: Boolean,
    val commentProbability: Float,
    val commentDelayMin: Int,
    val commentDelayMax: Int,
    val commentContent: List<String> = emptyList(),
    val commentTag: String? = null, // comment_tag_value

    // Trường mới từ JSON API
    val commentTagEnabled: Boolean = false, // comment_tag (boolean)
    val commentPlaceholder: String? = null, // comment_placeholder
    val userList: List<String>? = null, // user_list
    val deleteCommentAfterDone: Boolean = false, // delete_comment_after_done
    val contentGroupId: Int = 1, // content_Group_id từ JSON
    val bearerToken: String? = null // bearer token cho API calls
) {
    /**
     * Đếm số lượng hành động đã được bật trong cấu hình
     * @return Số lượng hành động được bật
     */
    fun countEnabledActions(): Int {
        var count = 0
        if (likeEnabled) count++
        if (favoriteEnabled) count++
        if (commentEnabled) count++
        return count
    }

    /**
     * Kiểm tra xem có sử dụng giới hạn thời gian thay vì số lượng video không
     * @return true nếu limit_mode = "time" và có giá trị limit_time
     */
    fun isTimeLimitMode(): Boolean {
        return limitMode == "time" && limitTimeFrom != null && limitTimeTo != null
    }

    /**
     * Lấy thời gian giới hạn ngẫu nhiên (giây)
     * @return thời gian giới hạn hoặc null nếu không dùng time limit
     */
    fun getRandomTimeLimit(): Long? {
        return if (isTimeLimitMode() && limitTimeFrom != null && limitTimeTo != null) {
            Random.nextInt(limitTimeFrom, limitTimeTo + 1).toLong() * 1000L
        } else null
    }
}

class RandomVideoInteractionWorkflow(
    private val service: AccessibilityService,
    private val config: VideoInteractionConfig
){
    private val handler = Handler(Looper.getMainLooper())
    private var interaction = BaseAppInteraction(service)
    private var tikTokService = TikTokBaseService(service)

    val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main
    )
    // Giữ tham chiếu đến context của service
    private val context = service.applicationContext

    // Tracking variables
    private var skippedVideos = 0
    private var consecutiveFailures = 0
    private val maxConsecutiveFailures = config.maxVideoIndex // Dừng workflow nếu 5 video liên tiếp không tương tác được

    suspend fun run() {
        try {
            // Hiển thị overlay với status cụ thể
            showWorkflowStatus("Script 1: Tương tác video ngẫu nhiên", "Đang khởi động...")
            tikTokService.logInfo("Bắt đầu workflow Random Video Interaction", "Khởi động", "Bắt đầu")
            
            // Đảm bảo đã chuyển đến tab Home với nhiều nỗ lực hơn
            showWorkflowStatus("Script 1: Tương tác video ngẫu nhiên", "Đang chuyển về trang Home...")
            tikTokService.logInfo("Đang cố gắng chuyển đến tab Home...", "Tìm tab Home", "Tìm tab Home")
            var onHomePage = tikTokService.isMenuHomeVisible()
            var attempts = 0
            val maxHomeAttempts = 3 // Số lần thử tối đa để về Home

            while (!onHomePage && attempts < maxHomeAttempts) {
                // Kiểm tra TikTok đang chạy trước khi thử về Home
                if (!tikTokService.ensureTikTokIsRunning()) {
                    tikTokService.logError("TikTok không đang chạy, không thể về Home", null)
                    break
                }
                
                attempts++
                tikTokService.logInfo("Thử về Home lần $attempts/$maxHomeAttempts", context.getString(R.string.preparing), "Về Home ($attempts)")
                if (tikTokService.clickMenuHome()) {
                    tikTokService.logInfo("Đã click menu Home, chờ kiểm tra...", context.getString(R.string.preparing), "Kiểm tra Home")
                    delay(1500) // Chờ UI cập nhật
                    onHomePage = tikTokService.isMenuHomeVisible()
                }

                if (!onHomePage) {
                    tikTokService.logInfo("Click menu Home không thành công hoặc chưa về Home, thử click bằng tọa độ.", context.getString(R.string.preparing), "Thử tọa độ Home")
                    if (tikTokService.findHomeButtonAndClickByCoordinate()) {
                        tikTokService.logInfo("Đã click Home bằng tọa độ, chờ kiểm tra...", context.getString(R.string.preparing), "Kiểm tra Home")
                        delay(1500) // Chờ UI cập nhật
                        onHomePage = tikTokService.isMenuHomeVisible()
                    }
                }

                if (onHomePage) {
                    tikTokService.logInfo("Đã ở trang Home.", context.getString(R.string.preparing), "Ở trang Home")
                    break
                } else {
                    tikTokService.logInfo("Vẫn chưa ở trang Home sau lần thử $attempts.", context.getString(R.string.error_workflow), "Lỗi về Home")
                    if (attempts < maxHomeAttempts) delay(2000) // Chờ trước khi thử lại
                }
            }

            if (!onHomePage) {
                tikTokService.logError("Không thể chuyển về trang Home sau $maxHomeAttempts lần thử. Dừng workflow.", null)
                tikTokService.logInfo("Không thể chuyển về trang Home", "Không thể chuyển về trang Home", "Thất bại")
                return
            }

            // Nếu đã ở trang Home, bắt đầu tương tác video
            showWorkflowStatus("Script 1: Tương tác video ngẫu nhiên", "Đang tương tác video...")
            tikTokService.logInfo("Bắt đầu quy trình tương tác video.", "Bắt đầu", "Bắt đầu")
            performVideoInteractions()

        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong quy trình RandomVideoInteractionWorkflow", e)
        } finally {
            tikTokService.logInfo("Kết thúc workflow, ẩn overlay.", context.getString(R.string.action_completed), "Hoàn tất")
            hideWorkflowStatus()
        }
    }
    /**
     * Kiểm tra và xử lý video live - detect chính xác video live thực sự
     * @return true nếu là video live và đã scroll qua, false nếu không phải live
     */
    private suspend fun SwipToLive(): Boolean {
        return executeWithRetry(
            action = {
                tikTokService.logInfo("🔍 Kiểm tra video có phải live stream không...",
                    context.getString(R.string.preparing), "Kiểm tra có phải video live không")

                // Method mới: Kiểm tra chính xác video live
                val isActualLiveVideo = isActualLiveVideo()

                if (isActualLiveVideo) {
                    tikTokService.logInfo("🔴 XÁC NHẬN video live thực sự, đang scroll qua...",
                        context.getString(R.string.action_watching), "Bỏ qua video live")

                    // Scroll qua video live thay vì click vào
                    val scrollSuccess = scrollVideoWithRetry()
                    if (scrollSuccess) {
                        tikTokService.logInfo("⏭️ Đã scroll qua video live thành công",
                            context.getString(R.string.action_watching), "Đã chuyển video")
                        delay(2000) // Đợi video mới load
                        return@executeWithRetry true
                    } else {
                        tikTokService.logError("❌ Không thể scroll qua video live", null)
                        return@executeWithRetry false
                    }
                } else {
                    // Không phải video live
                    return@executeWithRetry false
                }
            },
            actionName = "kiểm tra và xử lý video live stream",
            maxRetries = 1 // Chỉ thử lại 1 lần cho việc kiểm tra
        )
    }

    /**
     * Kiểm tra chính xác video có phải live stream thực sự không
     * @return true nếu đây là video live thực sự, false nếu chỉ là overlay/suggestion
     */
    private suspend fun isActualLiveVideo(): Boolean {
        return try {
            // 🧹 CLEAR CACHE trước khi check live để đọc UI mới nhất
            tikTokService.logInfo("🧹 Clear cache trước khi check live stream",
                context.getString(R.string.preparing), "Clear cache")
            clearAccessibilityCache()
            
            // ⏳ Đợi thêm để đảm bảo UI video mới đã load hoàn toàn
            tikTokService.logInfo("⏳ Đợi UI ổn định sau khi clear cache",
                context.getString(R.string.preparing), "Wait for UI stable")
            
            // Hiển thị countdown: "Đợi UI ổn định (3, 2, 1)"
            WorkflowOverlayService.showActionCountdown(
                context = context,
                actionName = "Đợi UI ổn định",
                seconds = 3,
                onTick = { secondsLeft ->
                    tikTokService.logInfo("⏳ Đợi UI ổn định ($secondsLeft giây)",
                        context.getString(R.string.preparing), "Countdown: $secondsLeft")
                }
            )
            delay(1000L)
            
            tikTokService.logInfo("✅ Đã clear cache và đợi UI ổn định, bắt đầu scan live indicators",
                context.getString(R.string.preparing), "Cache cleared")
            
            val root = service.rootInActiveWindow ?: return false
            val allNodes = interaction.getAllVisibleNodes(root)

            var hasLiveText = false
            var hasLiveIndicators = 0
            var totalLiveElements = 0

            tikTokService.logInfo("🔍 Scanning ${allNodes.size} UI elements for live indicators...",
                context.getString(R.string.preparing), "Live scan")

            for (node in allNodes) {
                val nodeText = node.getTextString() ?: ""
                val nodeClass = node.getClassNameString()
                val nodeDesc = node.contentDescription?.toString() ?: ""
                val nodeId = node.viewIdResourceName ?: ""

                if (!interaction.isNodeVisible(node)) continue

                // 1. Kiểm tra text "Nhấn để xem LIVE" 
                if (nodeText.contains("Nhấn để xem LIVE", ignoreCase = true) ||
                    nodeText.contains("Tap to watch LIVE", ignoreCase = true)) {
                    hasLiveText = true
                    totalLiveElements++
                    tikTokService.logInfo("📺 Found live text: '$nodeText'",
                        context.getString(R.string.preparing), "")
                }

                // 2. Kiểm tra các indicators khác của video live
                if (nodeText.contains("LIVE", ignoreCase = true) && nodeText.length < 20) {
                    hasLiveIndicators++
                    tikTokService.logInfo("🔴 Found LIVE indicator: '$nodeText'",
                        context.getString(R.string.preparing), "")
                }

                // 3. Kiểm tra resource ID có thể liên quan đến live
                if (nodeId.contains("live", ignoreCase = true) ||
                    nodeId.contains("tlb") ||
                    nodeId.contains("broadcast", ignoreCase = true)) {
                    hasLiveIndicators++
                    tikTokService.logInfo("🆔 Found live resource ID: '$nodeId'",
                        context.getString(R.string.preparing), "")
                }

                // 4. Kiểm tra content description
                if (nodeDesc.contains("live", ignoreCase = true) && nodeDesc.length < 50) {
                    hasLiveIndicators++
                    tikTokService.logInfo("📝 Found live description: '$nodeDesc'",
                        context.getString(R.string.preparing), "")
                }
            }

            // Cleanup nodes
            allNodes.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)

            // Logic quyết định: Cần có text "Nhấn để xem LIVE" VÀ ít nhất 2 indicators khác
            val isLiveVideo = hasLiveText && hasLiveIndicators >= 2

            tikTokService.logInfo("📊 Live detection result: hasLiveText=$hasLiveText, indicators=$hasLiveIndicators, total=$totalLiveElements → isLive=$isLiveVideo",
                context.getString(R.string.preparing), "")

            if (isLiveVideo) {
                tikTokService.logInfo("🔴 CONFIRMED: Đây là video live thực sự (text + $hasLiveIndicators indicators)",
                    context.getString(R.string.preparing), "")
            } else {
                tikTokService.logInfo("✅ NOT LIVE: Chỉ là overlay/suggestion (text=$hasLiveText, indicators=$hasLiveIndicators)",
                    context.getString(R.string.preparing), "")
            }

            isLiveVideo
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi kiểm tra live video: ${e.message}", e)
            false // Nếu lỗi thì coi như không phải live
        }
    }

    /**
     * Scroll video với retry logic và phương pháp tối ưu
     * ✅ MỖI LẦN SCROLL ĐỀU CLEAR TOÀN BỘ CACHE
     */
    private suspend fun scrollVideoWithRetry(): Boolean {
        // 🧹 CLEAR CACHE TRƯỚC KHI SCROLL
        tikTokService.logInfo("🧹 Clear cache TRƯỚC KHI scroll video", 
            context.getString(R.string.preparing), "Clear cache before scroll")
        clearAccessibilityCache()
        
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
        
        return executeWithRetry(
            action = {
                // Thử phương pháp scroll tối ưu trước
                val optimizedScroll = performOptimizedScroll()
                if (optimizedScroll) {
                    tikTokService.logInfo("✅ Scroll tối ưu thành công", context.getString(R.string.action_scrolling), "")
                    
                    // 🧹 CLEAR CACHE SAU KHI SCROLL THÀNH CÔNG
                    delay(500L) // Đợi scroll hoàn thành
                    tikTokService.logInfo("🧹 Clear cache SAU KHI scroll thành công", 
                        context.getString(R.string.preparing), "Clear cache after scroll")
                    clearAccessibilityCache()
                    
                    return@executeWithRetry true
                }
                
                // Fallback về phương pháp cũ
                tikTokService.logInfo("Scroll tối ưu thất bại, thử phương pháp cũ", context.getString(R.string.action_scrolling), "")
                tikTokService.scrollVideos()
                
                // 🧹 CLEAR CACHE SAU KHI SCROLL (phương pháp cũ)
                delay(500L) // Đợi scroll hoàn thành
                tikTokService.logInfo("🧹 Clear cache SAU KHI scroll (phương pháp cũ)", 
                    context.getString(R.string.preparing), "Clear cache after scroll")
                clearAccessibilityCache()
                
                true
            },
            actionName = "scroll video",
            maxRetries = 2
        )
    }

    /**
     * Phương pháp scroll tối ưu với tỉ lệ cao
     */
    private fun performOptimizedScroll(): Boolean {
        return try {
            val displayMetrics = context.resources.displayMetrics
            val screenHeight = displayMetrics.heightPixels.toFloat()
            val screenWidth = displayMetrics.widthPixels.toFloat()

            // Tọa độ tối ưu cho scroll video TikTok
            val startX = screenWidth * 0.5f
            val startY = screenHeight * 0.9f  // Bắt đầu từ 90% màn hình (rất gần bottom)
            val endX = screenWidth * 0.5f
            val endY = screenHeight * 0.1f    // Kết thúc ở 10% màn hình (rất gần top)

            tikTokService.logInfo("Scroll tối ưu: ($startX,$startY) → ($endX,$endY)")

            val path = Path()
            path.moveTo(startX, startY)
            path.lineTo(endX, endY)

            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 1000)) // Duration 1 giây

            val result = service.dispatchGesture(gestureBuilder.build(), null, null)
            
            if (result) {
                tikTokService.logInfo("✅ Scroll tối ưu đã được dispatch", context.getString(R.string.action_scrolling), "")
            } else {
                tikTokService.logInfo("❌ Scroll tối ưu dispatch thất bại", context.getString(R.string.action_scrolling), "")
            }
            
            result
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi thực hiện scroll tối ưu: ${e.message}", e)
            false
        }
    }

    private suspend fun performVideoInteractions() {
        // Hiển thị tên workflow nếu có
        val workflowName = config.name ?: "Random Video Interaction"
        tikTokService.logInfo("Bắt đầu workflow: $workflowName", context.getString(R.string.preparing))

        // Kiểm tra xem sử dụng time limit hay video count
        if (config.isTimeLimitMode()) {
            tikTokService.logInfo("Chế độ tương tác theo thời gian", "Chế độ tương tác theo thời gian", "")
            performTimeBasedInteractions()
        } else {
            tikTokService.logInfo("Chế độ tương tác theo số video", "Chế độ tương tác theo số video", "")
            performVideoCountBasedInteractions()
        }
    }

    /**
     * Thực hiện tương tác dựa trên giới hạn thời gian
     */
    private suspend fun performTimeBasedInteractions() {
        val timeLimitMs = config.getRandomTimeLimit()
        if (timeLimitMs == null) {
            tikTokService.logError("Cấu hình time limit không hợp lệ", null)
            return
        }

        val endTime = System.currentTimeMillis() + timeLimitMs
        tikTokService.logInfo("Will interact for ${timeLimitMs/1000} seconds","Will interact for ${timeLimitMs/1000} seconds")

        var videoCount = 0
        var validVideoCount = 0 // Count videos actually processed (not live/ads)

        while (System.currentTimeMillis() < endTime) {
            // Kiểm tra TikTok đang chạy trước mỗi video
            if (!tikTokService.ensureTikTokIsRunning()) {
                tikTokService.logError("TikTok không đang chạy, không thể tiếp tục workflow", null)
                break
            }
            
            videoCount++
            tikTokService.logInfo("🎬 Processing video $videoCount (valid: $validVideoCount, time remaining: ${(endTime - System.currentTimeMillis())/1000}s)",
                context.getString(R.string.action_watching), "Video $videoCount")

            val videoResult = tikTokService.executeWithTikTokCheck("processCurrentVideo") {
                processCurrentVideo()
            } ?: VideoProcessResult.SKIP_OTHER
            when (videoResult) {
                VideoProcessResult.SKIP_LIVE -> {
                    tikTokService.logInfo("⏭️ Video live đã auto-scroll, tiếp tục video tiếp theo",
                        context.getString(R.string.action_watching), "Bỏ qua live")
                    skippedVideos++
                    // Không cần scroll thêm vì SwipToLive() đã scroll rồi
                    continue // Tiếp tục loop mà không scroll
                }
                VideoProcessResult.SKIP_OTHER -> {
                    tikTokService.logInfo("⏭️ Bỏ qua video khác (cần scroll thủ công)",
                        context.getString(R.string.action_watching), "Skip other")
                    skippedVideos++
                    // Cần scroll thủ công cho loại này
                }
                VideoProcessResult.VALID -> {
                    validVideoCount++
                    tikTokService.logInfo("✅ Valid video, starting interaction",
                        context.getString(R.string.action_watching), "")

                    // Watch video
                    val watchTime = Random.nextInt(config.minWatchTime, config.maxWatchTime + 1) * 1000L
                    startWatchCountdown(
                        scope = serviceScope,
                        context = context, // or applicationContext
                        watchTimeMs = watchTime,
                        onTick = { s ->
                            // if you want to log
                            tikTokService.logInfo(
                                "👀 Watching video for $s seconds",
                                context.getString(R.string.action_watching),
                                "Thời gian: ${s}s"
                            )
                        }
                    )
                    delay(watchTime)

                    // Thực hiện tương tác
                    val interactionSuccess = processInteractions()
                    if (!interactionSuccess) {
                        consecutiveFailures++
                        tikTokService.logInfo("❌ Tương tác thất bại (${consecutiveFailures}/$maxConsecutiveFailures)",
                            context.getString(R.string.action_watching), "")

                        // Dừng workflow nếu quá nhiều video liên tiếp không tương tác được
                        if (consecutiveFailures >= maxConsecutiveFailures) {
                            tikTokService.logError("🛑 Quá nhiều video liên tiếp không tương tác được ($consecutiveFailures/$maxConsecutiveFailures). Dừng workflow.", null)
                            break
                        }
                    } else {
                        consecutiveFailures = 0 // Reset khi tương tác thành công
                        tikTokService.logInfo("✅ Tương tác thành công, reset failure counter",
                            context.getString(R.string.action_watching), "")
                    }
                }
            }

            // Scroll sang video tiếp theo nếu còn thời gian (chỉ cho VALID và SKIP_OTHER)
            if (System.currentTimeMillis() < endTime &&
                (videoResult == VideoProcessResult.VALID || videoResult == VideoProcessResult.SKIP_OTHER)) {
                // KHÔNG CẦN cleanup vì đã cleanup sau khi comment rồi (cleanupCommentUINew)
                
                val scrollSuccess = tikTokService.executeWithTikTokCheck("scrollVideoWithRetry") {
                    scrollVideoWithRetry()
                } ?: false
                
                if (!scrollSuccess) {
                    tikTokService.logError("Không thể scroll sang video tiếp theo", null)
                    break // Dừng workflow nếu không thể scroll
                }
                tikTokService.logInfo("➡️ Chuyển video tiếp theo",
                    "Đang lướt", "")

                // ✅ Cache đã được clear trong scrollVideoWithRetry() rồi, không cần clear lại
                
                // ⏳ ĐỢI ĐỦ LÂU để video mới load hoàn toàn trước khi check live stream
                tikTokService.logInfo("⏳ Đợi video mới load hoàn toàn",
                    context.getString(R.string.preparing), "Wait for video load")
                
                // Hiển thị countdown: "Đợi video load (3, 2, 1)"
                WorkflowOverlayService.showActionCountdown(
                    context = context,
                    actionName = "Đợi video load",
                    seconds = 3,
                    onTick = { secondsLeft ->
                        tikTokService.logInfo("⏳ Đợi video load ($secondsLeft giây)",
                            context.getString(R.string.preparing), "Countdown: $secondsLeft")
                    }
                )
                
                tikTokService.logInfo("✅ Video mới đã load, sẵn sàng kiểm tra live stream",
                    context.getString(R.string.preparing), "Ready for live check")
            }
        }

        tikTokService.logInfo("🏁 Completed time-based interaction: $videoCount total videos, $validVideoCount valid videos, $skippedVideos skipped videos",
            context.getString(R.string.action_completed))
    }

    /**
     * Thực hiện tương tác dựa trên số lượng video
     */
    private suspend fun performVideoCountBasedInteractions() {
        // Số lượng video cần tương tác dựa trên cấu hình
        val numVideos = Random.nextInt(config.minVideoIndex, config.maxVideoIndex + 1)
        tikTokService.logInfo("🎯 Sẽ tương tác với $numVideos video hợp lệ", context.getString(R.string.preparing))
        
        // Cập nhật tiến độ ban đầu
        WorkflowOverlayService.updateVideoProgress(context, 0, numVideos, "Video Random")

        var totalVideoChecked = 0 // Tổng số video đã kiểm tra
        var validVideoProcessed = 0 // Số video hợp lệ đã xử lý

        // Thực hiện tương tác với từng video
        while (validVideoProcessed < numVideos) {
            // Kiểm tra TikTok đang chạy trước mỗi video
            if (!tikTokService.ensureTikTokIsRunning()) {
                tikTokService.logError("TikTok không đang chạy, không thể tiếp tục workflow", null)
                break
            }
            
            interaction.recycleAllTrackedNodes()    
            totalVideoChecked++
            tikTokService.logInfo("🎬 Video $totalVideoChecked (hoàn thành: $validVideoProcessed/$numVideos)",
                context.getString(R.string.action_watching), "$validVideoProcessed/$numVideos")

            val videoResult = tikTokService.executeWithTikTokCheck("processCurrentVideo") {
                processCurrentVideo()
            } ?: VideoProcessResult.SKIP_OTHER
            when (videoResult) {
                VideoProcessResult.SKIP_LIVE -> {
                    tikTokService.logInfo("⏭️ Video live đã auto-scroll, tiếp tục video tiếp theo",
                        context.getString(R.string.action_watching), "Bỏ qua Live")
                    skippedVideos++
                    // Không cần scroll thêm vì SwipToLive() đã scroll rồi
                    continue // Tiếp tục loop mà không scroll
                }
                VideoProcessResult.SKIP_OTHER -> {
                    tikTokService.logInfo("⏭️ Bỏ qua video khác (cần scroll thủ công)",
                        context.getString(R.string.action_watching), "Skip other")
                    skippedVideos++
                    // Cần scroll thủ công cho loại này
                }
                VideoProcessResult.VALID -> {
                    validVideoProcessed++ // Tăng trước khi log
                    
                    // Update video progress to overlay
                    WorkflowOverlayService.updateVideoProgress(context, validVideoProcessed, numVideos, "Video Random")
                    
                    tikTokService.logInfo("✅ Valid video: $validVideoProcessed/$numVideos",
                        context.getString(R.string.action_watching), "")

                    // Determine watch time
                    val watchTime = Random.nextInt(config.minWatchTime, config.maxWatchTime + 1) * 1000L

                    // Start countdown for watching
                    startWatchCountdown(
                        scope = serviceScope,
                        context = context, // or applicationContext
                        watchTimeMs = watchTime,
                        onTick = { s ->
                            // if you want to log
                            tikTokService.logInfo(
                                "👀 Watching ${s}s",
                                context.getString(R.string.action_watching),
                                ""
                            )
                        },
                        onFinish = {
                            tikTokService.logInfo(
                                "✅ Finished watching",
                                context.getString(R.string.action_watching),
                                ""
                            )
                        }
                    )
                    delay(watchTime)

                    // Process interaction actions
                    val interactionSuccess = processInteractions()
                    if (!interactionSuccess) {
                        consecutiveFailures++
                        tikTokService.logInfo("❌ Tương tác thất bại (${consecutiveFailures}/$maxConsecutiveFailures)",
                            context.getString(R.string.action_watching), "Interaction failed")

                        // Dừng workflow nếu quá nhiều video liên tiếp không tương tác được
                        if (consecutiveFailures >= maxConsecutiveFailures) {
                            tikTokService.logError("🛑 Quá nhiều video hợp lệ liên tiếp không tương tác được ($consecutiveFailures/$maxConsecutiveFailures). Dừng workflow.", null)
                            break
                        }
                    } else {
                        consecutiveFailures = 0 // Reset khi tương tác thành công
                        tikTokService.logInfo("✅ Tương tác thành công, reset failure counter",
                            context.getString(R.string.action_watching), "Success")
                    }
                    
                }
            }

            // Nếu chưa đủ video hợp lệ thì scroll sang video tiếp theo (chỉ cho VALID và SKIP_OTHER)
            if (validVideoProcessed < numVideos &&
                (videoResult == VideoProcessResult.VALID || videoResult == VideoProcessResult.SKIP_OTHER)) {
                // KHÔNG CẦN cleanup vì đã cleanup sau khi comment rồi (cleanupCommentUINew)
                
                val scrollSuccess = tikTokService.executeWithTikTokCheck("scrollVideoWithRetry") {
                    scrollVideoWithRetry()
                } ?: false
                
                if (!scrollSuccess) {
                    tikTokService.logError("Không thể scroll sang video tiếp theo", null)
                    break // Dừng workflow nếu không thể scroll
                }
                tikTokService.logInfo("➡️ Chuyển video tiếp theo",
                    "Đang lướt", "")
                
                // 🧹 CLEAR TOÀN BỘ CACHE sau khi scroll để đọc UI video mới
                tikTokService.logInfo("🧹 Clear toàn bộ cache sau khi scroll sang video mới",
                    context.getString(R.string.preparing), "Clear cache after scroll")
                clearAccessibilityCache()
                
                // ⏳ ĐỢI ĐỦ LÂU để video mới load hoàn toàn trước khi check live stream
                tikTokService.logInfo("⏳ Đợi video mới load hoàn toàn",
                    context.getString(R.string.preparing), "Wait for video load")
                
                // Hiển thị countdown: "Đợi video load (3, 2, 1)"
                WorkflowOverlayService.showActionCountdown(
                    context = context,
                    actionName = "Đợi video load",
                    seconds = 3,
                    onTick = { secondsLeft ->
                        tikTokService.logInfo("⏳ Đợi video load ($secondsLeft giây)",
                            context.getString(R.string.preparing), "Countdown: $secondsLeft")
                    }
                )
                
                tikTokService.logInfo("✅ Video mới đã load, sẵn sàng kiểm tra live stream",
                    context.getString(R.string.preparing), "Ready for live check")
            }
        }

        tikTokService.logInfo("🏁 Completed count-based: Checked $totalVideoChecked videos, processed $validVideoProcessed/$numVideos valid videos, skipped $skippedVideos videos",
            context.getString(R.string.action_completed))
    }

    /**
     * Đếm ngược theo giây và cập nhật overlay.
     * @param scope  CoroutineScope còn sống theo vòng đời (Service/Activity)
     * @param context Context để gửi broadcast tới WorkflowOverlayService
     * @param watchTimeMs thời gian xem (ms)
     * @param onTick  callback mỗi giây (secondsLeft)
     * @param onFinish callback khi kết thúc
     */
    fun startWatchCountdown(
        scope: CoroutineScope,
        context: Context,
        watchTimeMs: Long,
        onTick: ((Int) -> Unit)? = null,
        onFinish: (() -> Unit)? = null
    ) {
        val totalSeconds = (watchTimeMs / 1000).toInt().coerceAtLeast(0)

        scope.launch(Dispatchers.Main) {
            for (secondsLeft in totalSeconds downTo 1) {
                // Update overlay
                WorkflowOverlayService.updateStatus(
                    context,
                    status = "Watching video",
                    details = "Time remaining: ${secondsLeft}s"
                )
                // Allow you to log/display additional info as needed
                onTick?.invoke(secondsLeft)

                delay(1000)
            }

            // Completed
            WorkflowOverlayService.updateStatus(
                context,
                status = "Completed",
                details = "Watched ${totalSeconds}s"
            )
            onFinish?.invoke()
        }
    }

    /**
     * Enum để phân biệt các loại kết quả xử lý video
     */
    enum class VideoProcessResult {
        VALID,           // Video hợp lệ, có thể tương tác
        SKIP_LIVE,       // Bỏ qua vì live stream
        SKIP_OTHER       // Bỏ qua vì lý do khác
    }

    /**
     * Xử lý và kiểm tra video hiện tại có hợp lệ không
     * @return VideoProcessResult để phân biệt loại skip
     */
    private suspend fun processCurrentVideo(): VideoProcessResult {
        // 🧹 CLEAR CACHE TRƯỚC KHI CHECK LIVE STREAM để đảm bảo đọc UI video mới nhất
        // Lưu ý: Cache đã được clear sau khi scroll, nhưng clear thêm một lần nữa để đảm bảo
        tikTokService.logInfo("🧹 Clear cache TRƯỚC KHI check live stream để đảm bảo đọc UI video mới nhất",
            context.getString(R.string.preparing), "Pre-clear cache")
        clearAccessibilityCache()
        
        // ⏳ Đợi thêm một chút để đảm bảo UI đã ổn định sau khi clear cache
        delay(500L)
        
        // Kiểm tra video có phải live stream không - nếu có sẽ tự động scroll qua
        if (SwipToLive()) {
            tikTokService.logInfo("🔴 Video live đã được scroll qua tự động",
                context.getString(R.string.action_watching), "Bỏ qua Live")
            return VideoProcessResult.SKIP_LIVE
        }

        // ✅ Đã bỏ logic kiểm tra "Follow down"
        return VideoProcessResult.VALID
    }

    /**
     * Thực hiện một hành động với cơ chế retry
     * @param action Hành động cần thực hiện
     * @param actionName Tên hành động (để log)
     * @param maxRetries Số lần thử lại tối đa (mặc định 2)
     * @return true nếu thành công, false nếu fail sau tất cả lần thử
     */
    private suspend fun executeWithRetry(
        action: suspend () -> Boolean,
        actionName: String,
        maxRetries: Int = 2
    ): Boolean {
        var attempt = 1
        val totalAttempts = maxRetries + 1

        repeat(totalAttempts) {
            try {

                if (attempt > 1) {
                    tikTokService.logInfo("Thực hiện $actionName (lần $attempt/$totalAttempts)",
                        context.getString(R.string.preparing), "Thử $actionName #$attempt")
                }

                val result = action()
                if (result) {
                    tikTokService.logInfo("$actionName thành công ở lần $attempt",
                        context.getString(R.string.action_completed), "Thành công")
                    return true
                }
            } catch (e: Exception) {
                tikTokService.logError("Lỗi khi thực hiện $actionName lần $attempt: ${e.message}", e)
            }

            attempt++

            // Delay trước khi thử lại (trừ lần cuối)
            if (attempt <= totalAttempts) {
                val retryDelay = Random.nextLong(1000, 2000)
                delay(retryDelay)
            }
        }

        return false
    }

    /**
     * Xử lý tương tác với video hiện tại
     * @return true nếu tương tác thành công, false nếu cần bỏ qua video này
     */
    private suspend fun processInteractions(): Boolean {
        var successCount = 0
        var failCount = 0
        val enabledActions = config.countEnabledActions()
        
        // Nếu không có hành động nào được bật thì return true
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
                    tikTokService.logInfo("Sẽ thích video sau ${delayMs/1000} giây", context.getString(R.string.preparing), "Chuẩn bị thả tim")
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
                        tikTokService.logInfo("Liked video successfully", context.getString(R.string.action_liking), "Completed")
                    } else {
                        failCount++
                        tikTokService.logError("Không thể thích video sau các lần thử", null)
                    }
                    delay(1000L) // Delay sau action
                }
            }

            // 2. Tác vụ Lưu video
            interactionTasks.add {
                if (shouldPerformAction(config.favoriteEnabled, config.favoriteProbability, "SAVE VIDEO")) {
                    val delayMs = Random.nextInt(config.favoriteDelayMin, config.favoriteDelayMax + 1) * 1000L
                    tikTokService.logInfo("Sẽ lưu video sau ${delayMs/1000} giây", context.getString(R.string.preparing), "Chuẩn bị lưu")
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
                        tikTokService.logInfo("Saved video successfully", context.getString(R.string.action_favoriting), "Completed")
                    } else {
                        failCount++
                        tikTokService.logError("Không thể lưu video sau các lần thử", null)
                    }
                    delay(1000L) // Delay sau action
                }
            }

            // 3. Tác vụ Bình luận video
            interactionTasks.add {
                tikTokService.logInfo("DEBUG: Comment config - enabled: ${config.commentEnabled}, content size: ${config.commentContent.size}, probability: ${config.commentProbability}", context.getString(R.string.preparing), "Debug comment")
                
                if (shouldPerformAction(config.commentEnabled, config.commentProbability, "COMMENT VIDEO")) {
                    tikTokService.logInfo("🎯 Comment condition met - kiểm tra video có tắt comment không", context.getString(R.string.preparing), "Check comment status")
                    
                    if (isCommentDisabled()) {
                        tikTokService.logInfo("🚫 Video đã tắt comment, bỏ qua bước comment", context.getString(R.string.preparing), "bỏ qua bước comment")

                    } else if (config.commentContent.isEmpty()) {
                        tikTokService.logInfo("❌ Danh sách comment rỗng, bỏ qua comment cho video này", context.getString(R.string.preparing), "Danh sách comment rỗng")

                    } else {
                        val finalCommentList = config.commentContent
                        
                        val delayMs = Random.nextInt(config.commentDelayMin, config.commentDelayMax + 1) * 1000L

                        startWatchCountdown(
                            scope = serviceScope,
                            context = context, // hoặc applicationContext
                            watchTimeMs = delayMs,
                            onTick = { s ->
                                // nếu muốn log
                                tikTokService.logInfo("Sẽ bình luận sau ${s/1000} giây", context.getString(R.string.preparing), "Chuẩn bị bình luận")
                            }
                        )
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

                        val finalCommentTag = if (config.commentTagEnabled && !config.commentTag.isNullOrBlank()) config.commentTag else null
                        
                        val result = performCommentAction(finalCommentList, finalCommentTag)
                        
                        if (result.first) {
                            successCount++
                            val tagInfo = if (finalCommentTag != null) " (tag: $finalCommentTag)" else ""
                            val actualComment = result.second ?: "unknown"
                            tikTokService.logInfo("✅ Commented successfully: '$actualComment'$tagInfo", context.getString(R.string.action_commenting), "Completed")
                        } else {
                            failCount++
                            tikTokService.logError("Không thể bình luận sau 3 lần thử", null)
                        }
                        delay(Random.nextLong(800, 1500))
                    }
                } else {
                    tikTokService.logInfo("DEBUG: Comment condition NOT met - skipping comment", context.getString(R.string.preparing), "Bỏ qua bình luận")
                }
            }

            // Thực hiện các tác vụ theo thứ tự cố định: Like → Save → Comment
            tikTokService.logInfo("Thực hiện tương tác theo thứ tự: Like → Lưu → Comment")

            // Thực hiện các tác vụ theo thứ tự đã định
            for (task in interactionTasks) {
                task.invoke()
            }

        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi thực hiện tương tác với video", e)
            return false // Return false khi có exception
        }
        
        // Đánh giá kết quả tương tác
        val successRate = if (enabledActions > 0) successCount.toFloat() / enabledActions else 1.0f

        tikTokService.logInfo("Kết quả tương tác: $successCount/$enabledActions thành công (${(successRate * 100).toInt()}%)",
            context.getString(R.string.action_completed), "Interaction completed")

        // Nếu quá nhiều lỗi (dưới 30% thành công) thì bỏ qua video này
        if (successRate < 0.3f && enabledActions > 1) {
            tikTokService.logInfo("Tỷ lệ thành công quá thấp (${(successRate * 100).toInt()}%), bỏ qua video này",
                "Tỷ lệ thành công quá thấp", "Bỏ qua video")
            return false
        }

        // Nếu tất cả đều fail thì cũng bỏ qua
        if (successCount == 0 && enabledActions > 0) {
            tikTokService.logInfo("Không có tương tác nào thành công, bỏ qua video này",
                context.getString(R.string.error_workflow), "Bỏ qua video")
            return false
        }

        return true // Video được tương tác thành công
    }

    /**
     * Xác định có nên thực hiện một hành động dựa trên xác suất
     * - Nếu probability = 100% (1.0f hoặc >= 0.99f) → luôn thực hiện (không random)
     * - Nếu probability < 100% → sử dụng random đơn giản
     */
    private fun shouldPerformAction(enabled: Boolean, probability: Float, actionName: String = "Unknown"): Boolean {
        if (!enabled) {
            tikTokService.logInfo("$actionName bị tắt", context.getString(R.string.preparing), "Disabled")
            return false
        }

        // ✅ FIX: Xử lý cả floating point precision và giá trị >= 0.99f (99%+) → coi như 100%
        // Nếu probability >= 0.99f (99%+) → luôn thực hiện (không cần random)
        // Điều này đảm bảo rằng khi user set 100% (1.0f) hoặc 99%+ thì luôn thực hiện
        if (probability >= 0.99f) {
            val probabilityPercent = (probability * 100).toInt()
            tikTokService.logInfo("$actionName: Probability=${probabilityPercent}% (>=99%), Thực hiện=CÓ (100% - luôn thực hiện, bỏ qua random)",
                context.getString(R.string.preparing), "100% probability")
            return true
        }

        // Nếu probability < 99% → sử dụng random đơn giản
        val randomValue = kotlin.random.Random.nextFloat()
        val shouldPerform = randomValue < probability
        val probabilityPercent = (probability * 100).toInt()
        val randomPercent = (randomValue * 100).toInt()

        tikTokService.logInfo("$actionName: Probability=${probabilityPercent}%, Random=${randomPercent}%, Thực hiện=${if (shouldPerform) "CÓ" else "KHÔNG"}",
            context.getString(R.string.preparing), "Kiểm tra xác suất")

        return shouldPerform
    }

    // Phương thức hiển thị overlay
    private fun showWorkflowStatus(status: String, details: String = "") {
        // Gửi thông tin tới overlay service
        WorkflowOverlayService.updateStatus(context, status, details)
    }

    // Phương thức ẩn overlay
    private fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }

    /**
     * Kiểm tra cụ thể có EditText comment không
     * Cải thiện: Sử dụng multiple fallback methods để detect EditText
     * ✅ CẢI TIẾN: Clear cache trước khi kiểm tra để tránh cache cũ
     */
    private suspend fun checkCommentEditTextExists(timeout: Long = 2000L, skipCacheClear: Boolean = false): Boolean {
        return try {
            // ✅ TỐI ƯU: Chỉ clear cache 1 lần trước khi bắt đầu tìm (không clear trong vòng lặp)
            if (!skipCacheClear) {
                // Chỉ recycle root cũ, không clear ViewTreeCache
                try {
                    service.rootInActiveWindow?.recycle()
                } catch (_: Exception) {}
                delay(200L) // Giảm delay
            }
            
            val root = service.rootInActiveWindow ?: return false

            var hasCommentEditText = false
            val startTime = System.currentTimeMillis()

            while (System.currentTimeMillis() - startTime < timeout) {
                try {
                    val allNodes = interaction.getAllVisibleNodes(root)

                    for (node in allNodes) {
                        val nodeText = node.getTextString() ?: ""
                        val nodeClass = node.getClassNameString()
                        val nodeId = node.viewIdResourceName ?: ""
                        val nodeDesc = node.contentDescription?.toString() ?: ""

                        // ✅ Cải thiện: Kiểm tra EditText với nhiều method
                        if (nodeClass == "android.widget.EditText" && interaction.isNodeVisible(node)) {
                            // Method 1: Kiểm tra resource ID (quan trọng nhất - ID của comment EditText)
                            val isCommentEditTextById = nodeId.contains("d6o") || 
                                                       nodeId.contains("comment") ||
                                                       nodeId.contains("add_comment")
                            
                            // Method 2: Kiểm tra placeholder text "Add comment" (chỉ khi EditText rỗng)
                            // Lưu ý: Sau khi nhập text, EditText sẽ có nội dung comment, không còn "Add comment"
                            val hasPlaceholderText = nodeText.contains("Add comment", ignoreCase = true) ||
                                                    nodeText.contains("Add a comment", ignoreCase = true)
                            
                            // Method 3: Kiểm tra hint text hoặc content description
                            val hasCommentHint = nodeDesc.contains("comment", ignoreCase = true) ||
                                                nodeDesc.contains("add comment", ignoreCase = true)
                            
                            // Nếu có placeholder text HOẶC có resource ID đúng HOẶC có hint → đây là comment EditText
                            val isCommentEditText = isCommentEditTextById || hasPlaceholderText || hasCommentHint

                            if (isCommentEditText) {
                                tikTokService.logInfo("✅ Phát hiện EditText comment: text='$nodeText', id='$nodeId', desc='$nodeDesc'",
                                    context.getString(R.string.preparing), "Found comment box")
                                hasCommentEditText = true
                                break
                            } else if (nodeClass == "android.widget.EditText") {
                                // Debug log tất cả EditText để troubleshoot
                                tikTokService.logInfo("DEBUG: EditText khác: text='$nodeText', id='$nodeId', desc='$nodeDesc'",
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

            tikTokService.logInfo("Kết quả kiểm tra comment EditText: $hasCommentEditText")

            hasCommentEditText
        } catch (e: Exception) {
            tikTokService.logError("Error in checkCommentEditTextExists: ${e.message}", e)
            false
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
                    // Kiểm tra các pattern text cho comment bị tắt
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
                    context.getString(R.string.preparing), "")
            }

            commentDisabled
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi kiểm tra comment disabled: ${e.message}", e)
            false // Nếu lỗi thì coi như không tắt comment
        }
    }

    // ĐÃ XÓA cleanupCommentUI() vì logic SAI và không còn được sử dụng
    // Chỉ dùng cleanupCommentUINew() sau khi comment xong

    
    /**
     * LOGIC COMMENT MỚI - CLICK EDITTEXT TRƯỚC → NHẬP TEXT → BACK → CLEAR → TÌM NÚT POST:
     * 1. Kiểm tra có "Add comment" EditText chưa → Nếu chưa thì click "Read or add comments"
     * 2. Click vào EditText "Add comment" để trigger/focus (TRƯỚC KHI nhập)
     * 3. Gắn nội dung vào EditText
     * 4. BACK ra để đóng keyboard/UI
     * 5. Clear cache sau khi BACK
     * 6. Delay 3s → Tìm nút "Post comment" (retry 3 lần với debug logging)
     * 7. Click nút "Post comment"
     * 8. BACK → Clear UI → Kiểm tra không còn "Add comment" → Hoàn thành
     * 
     * DEBUG: Hàm sẽ log TẤT CẢ các nodes tương tác tìm thấy để debug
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
                
                // ✅ SỬ DỤNG detectUIChange: Đợi UI load hoàn toàn (thay vì delay cố định)
                tikTokService.logInfo("⏳ Đợi UI load hoàn toàn sau khi click comment button...", 
                    context.getString(R.string.preparing), "Wait for UI load")
                
                // Đợi UI thay đổi
                var previousHash: Int? = null
                var changeDetected = false
                val changeStartTime = System.currentTimeMillis()
                while (System.currentTimeMillis() - changeStartTime < 5000L && !changeDetected) {
                    val (hasChanged, currentHash) = tikTokService.detectUIChange(previousHash)
                    if (hasChanged && previousHash != null) {
                        changeDetected = true
                        tikTokService.logInfo("✅ UI đã thay đổi sau khi click comment", 
                            context.getString(R.string.preparing), "UI changed")
                        delay(1500L) // Đợi UI ổn định
                        break
                    }
                    previousHash = currentHash
                    delay(300L)
                }
                
                if (!changeDetected) {
                    tikTokService.logInfo("⚠️ UI không thay đổi rõ ràng nhưng vẫn tiếp tục...", 
                        context.getString(R.string.preparing), "No clear change")
                    delay(4000L) // Fallback delay
                }
                
                // Tìm EditText sau khi UI đã load
                hasAddComment = checkCommentEditTextExists(timeout = 5000L, skipCacheClear = true)
                
                if (!hasAddComment) {
                    tikTokService.logInfo("❌ Không thấy 'Add comment' EditText sau khi UI đã load", 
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
                    
                    // ✅ TỐI ƯU: Chỉ recycle root, không clear ViewTreeCache
                    try {
                        service.rootInActiveWindow?.recycle()
                    } catch (_: Exception) {}
                    delay(300L)
                    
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

            // ⏳ CHỜ NGẮN SAU KHI TÌM THẤY "ADD COMMENT" ĐỂ UI ỔN ĐỊNH
            tikTokService.logInfo("⏳ Chờ 1 giây để UI 'Add comment' ổn định trước khi click...", 
                context.getString(R.string.preparing), "Wait for UI stable")
            delay(1000L)

            // ===== BƯỚC 2: CLICK VÀO EDITTEXT "ADD COMMENT" ĐỂ TRIGGER/FOCUS =====
            tikTokService.logInfo("🖱️ BƯỚC 2: Click vào EditText 'Add comment' để trigger/focus", 
                context.getString(R.string.preparing), "Click EditText")
            
            // Tìm và click vào EditText "Add comment" TRƯỚC KHI nhập text
            val clickEditTextSuccess = clickAddCommentEditText()
            if (clickEditTextSuccess) {
                tikTokService.logInfo("✅ Đã click vào EditText 'Add comment'", 
                    context.getString(R.string.preparing), "EditText clicked")
                delay(1000L) // Đợi UI trigger/focus
            } else {
                tikTokService.logInfo("⚠️ Không click được vào EditText, bỏ qua BACK sau này", 
                    context.getString(R.string.preparing), "Click EditText failed")
            }

            // ===== BƯỚC 3: GẮN NỘI DUNG VÀO EDITTEXT =====
            tikTokService.logInfo("📝 BƯỚC 3: Gắn nội dung vào 'Add comment' EditText", 
                context.getString(R.string.action_commenting), "Input text")
            
            // ✅ TỐI ƯU: Không clear cache trước khi nhập text (đã clear rồi)
            
            val inputSuccess = inputCommentToEditText(sentCommentContent)
            if (!inputSuccess) {
                tikTokService.logInfo("❌ Không thể nhập text vào EditText", 
                    context.getString(R.string.error_workflow), "Input failed")
                cleanupCommentUINew()
                return Pair(false, null)
            }
            
            tikTokService.logInfo("✅ Đã gắn nội dung thành công: '$sentCommentContent'", 
                context.getString(R.string.action_commenting), "Text input OK")

            // ===== BƯỚC 4: BACK RA ĐỂ ĐÓNG KEYBOARD/UI (CHỈ KHI ĐÃ CLICK EDITTEXT) =====
            if (clickEditTextSuccess) {
                tikTokService.logInfo("⬅️ BƯỚC 4: BACK ra để đóng keyboard/UI (đã click EditText)", 
                    context.getString(R.string.preparing), "BACK")
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                delay(1000L)
                tikTokService.logInfo("✅ Đã BACK", 
                    context.getString(R.string.preparing), "BACK done")
            } else {
                tikTokService.logInfo("⏭️ BỎ QUA BƯỚC 4: BACK (không click EditText nên không cần BACK)", 
                    context.getString(R.string.preparing), "Skip BACK")
            }

            // ⏳ CHỜ ĐỦ LÂU ĐỂ UI LOAD NÚT "POST COMMENT"
            tikTokService.logInfo("⏳ Chờ 4 giây để UI load nút 'Post comment'...", 
                context.getString(R.string.preparing), "Wait for UI")
            delay(4000L)

            // ===== BƯỚC 6: TÌM VÀ CLICK NÚT "POST COMMENT" (RETRY 3 LẦN) =====
            tikTokService.logInfo("🔍 BƯỚC 6: Tìm nút 'Post comment' (thử tối đa 3 lần)", 
                context.getString(R.string.preparing), "Find Post button")
            
            var postButtonClicked = false
            for (attempt in 1..3) {
                tikTokService.logInfo("🔄 Lần $attempt/3: Tìm 'Post comment'...", 
                    context.getString(R.string.preparing), "Attempt $attempt")
                
                // ✅ TỐI ƯU: Không clear cache mỗi lần, chỉ recycle root nếu cần
                if (attempt > 1) {
                    try {
                        service.rootInActiveWindow?.recycle()
                    } catch (_: Exception) {}
                    delay(500L) // Đợi ngắn trước khi thử lại
                }
                
                // Tìm nút "Post comment"
                val found = clickPostCommentButton()
                if (found) {
                    tikTokService.logInfo("✅ Đã click nút 'Post comment' thành công (lần $attempt)", 
                        context.getString(R.string.action_commenting), "Post clicked")
                    postButtonClicked = true
                    break
                } else {
                    tikTokService.logInfo("⚠️ Chưa tìm thấy nút 'Post comment' (lần $attempt/3)", 
                        context.getString(R.string.preparing), "Not found")
                    delay(1500L) // Đợi lâu hơn trước khi thử lại
                }
            }
            
            if (!postButtonClicked) {
                tikTokService.logInfo("❌ Không tìm thấy nút 'Post comment' sau 3 lần thử", 
                    context.getString(R.string.error_workflow), "Post button not found")
                cleanupCommentUINew()
                return Pair(false, null)
            }

            // ===== BƯỚC 7: HOÀN THÀNH =====
            // ✅ KHÔNG CẦN GỌI cleanupCommentUINew() nữa vì clickPostCommentButton() đã xử lý BACK rồi
            // clickPostCommentButton() đã kiểm tra và BACK (nếu có "Add comment") hoặc không BACK (nếu đã về màn video)
            tikTokService.logInfo("✅ Completed comment: '$sentCommentContent'", 
                context.getString(R.string.action_commenting), "Comment done")
            
            return Pair(true, sentCommentContent)
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi trong quá trình comment: ${e.message}", e)
            cleanupCommentUINew()
            return Pair(false, null)
        }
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

    private suspend fun clickCommentButtonWithFallbacks(): Boolean{
        // ✅ TỐI ƯU: Không clear cache trước khi click (không cần thiết)
        
        // Thử click nút comment
        var success = tikTokService.clickButtonComment(timeout = 3000L)
        
        if (!success) {
            // Fallback: Tìm và click theo text (English only)
            success = tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "Read or add comments",
                logTag = "CommentUI"
            )
        }
        
        if (!success) {
            // Fallback 2: Tìm theo "comment"
            success = tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "comment",
                logTag = "CommentUI"
            )
        }
        return success
    }

    /**
     * HÀM MỚI: Click vào EditText "Add comment" theo TỌA ĐỘ
     * ✅ CẢI TIẾN: Clear cache trước khi tìm để tránh cache cũ
     */
    private suspend fun clickAddCommentEditText(): Boolean {
        try {
            // ✅ TỐI ƯU: Không clear cache (đã clear rồi ở bước trước)
            
            tikTokService.logInfo("🔍 Tìm EditText 'Add comment' để lấy tọa độ...",
                context.getString(R.string.preparing), "Find EditText")

            // Tìm EditText (English only)
            val textPatterns = listOf("Add comment", "comment")
            for (pattern in textPatterns) {
                val editText = tikTokService.findNodeByTextOrId(service, textSearch = pattern, className = "android.widget.EditText")
                if (editText != null) {
                    tikTokService.logInfo("✅ Tìm thấy EditText theo text: '$pattern'", 
                        context.getString(R.string.preparing), "Found by text")
                    
                    // 📍 LẤY TỌA ĐỘ CỦA EDITTEXT
                    val bounds = android.graphics.Rect()
                    editText.getBoundsInScreen(bounds)
                    
                    // Tính tọa độ center
                    val centerX = (bounds.left + bounds.right) / 2f
                    val centerY = (bounds.top + bounds.bottom) / 2f
                    
                    tikTokService.logInfo("📍 Tọa độ EditText: bounds=[${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}], center=($centerX,$centerY)",
                        context.getString(R.string.preparing), "Coordinates")
                    
                    editText.recycle()
                    
                    // 🖱️ CLICK THEO TỌA ĐỘ
                    tikTokService.logInfo("🖱️ Click theo tọa độ ($centerX, $centerY)...",
                        context.getString(R.string.preparing), "Click by coordinates")
                    
                    val clickSuccess = performClickAtCoordinates(centerX, centerY)
                    
                    if (clickSuccess) {
                        tikTokService.logInfo("✅ Click theo tọa độ THÀNH CÔNG",
                            context.getString(R.string.preparing), "Click success")
                        delay(500) // Đợi UI phản hồi
                        return true
                    } else {
                        tikTokService.logInfo("⚠️ Click theo tọa độ THẤT BẠI, thử pattern tiếp theo...",
                            context.getString(R.string.preparing), "Click failed")
                    }
                }
            }
            
            tikTokService.logInfo("⚠️ Không click được vào EditText, BỎ QUA (vì BƯỚC 3 sẽ tự focus khi nhập text)", 
                context.getString(R.string.preparing), "Skip click")
            return false
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi click EditText: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Click tại tọa độ (x, y) bằng Gesture
     */
    private suspend fun performClickAtCoordinates(x: Float, y: Float): Boolean {
        return suspendCancellableCoroutine { continuation ->
            try {
                val path = android.graphics.Path()
                path.moveTo(x, y)
                
                val gestureBuilder = android.accessibilityservice.GestureDescription.Builder()
                val strokeDescription = android.accessibilityservice.GestureDescription.StrokeDescription(
                    path,
                    0,      // startTime = 0ms
                    100     // duration = 100ms (click nhanh)
                )
                
                gestureBuilder.addStroke(strokeDescription)
                val gesture = gestureBuilder.build()
                
                val callback = object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        tikTokService.logInfo("✅ Gesture click hoàn thành",
                            context.getString(R.string.preparing), "Gesture completed")
                        continuation.resume(true)
                    }
                    
                    override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        tikTokService.logInfo("⚠️ Gesture click bị hủy",
                            context.getString(R.string.preparing), "Gesture cancelled")
                        continuation.resume(false)
                    }
                }
                
                val dispatched = service.dispatchGesture(gesture, callback, null)
                
                if (!dispatched) {
                    tikTokService.logInfo("❌ Không thể dispatch gesture",
                        context.getString(R.string.preparing), "Dispatch failed")
                    continuation.resume(false)
                }
                
            } catch (e: Exception) {
                tikTokService.logError("❌ Lỗi khi thực hiện gesture: ${e.message}", e)
                continuation.resume(false)
            }
        }
    }

    /**
     * HÀM MỚI: Chỉ nhập text vào EditText, KHÔNG gửi
     * ✅ CẢI TIẾN: Clear cache trước khi tìm để tránh cache cũ
     */
    private suspend fun inputCommentToEditText(commentText: String): Boolean {
        var targetEditText: AccessibilityNodeInfo? = null
        try {
            // ✅ TỐI ƯU: Không clear cache (đã clear rồi ở bước trước)
            
            tikTokService.logInfo("🔍 Tìm EditText 'Add comment'...",
                context.getString(R.string.action_commenting), "Find EditText")

            // Tìm EditText (English only)
            val textPatterns = listOf("Add comment", "comment")
            for (pattern in textPatterns) {
                targetEditText = tikTokService.findNodeByTextOrId(service, textSearch = pattern, className = "android.widget.EditText")
                if (targetEditText != null) {
                    tikTokService.logInfo("✅ Tìm thấy EditText theo text: '$pattern'", 
                        context.getString(R.string.preparing), "Found by text")
                    break
                }
            }
            
            if (targetEditText == null) {
                // Fallback: Tìm bất kỳ EditText editable nào
                tikTokService.logInfo("⚠️ Fallback: Tìm bất kỳ EditText editable nào", 
                    context.getString(R.string.preparing), "Fallback search")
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
                tikTokService.logInfo("❌ Không tìm thấy EditText", 
                    context.getString(R.string.preparing), "EditText not found")
                return false
            }

            // Nhập text
            tikTokService.logInfo("📝 Nhập text: '$commentText'",
                context.getString(R.string.action_commenting), "Input text")
            
            val inputSuccess = tryMultipleInputMethods(targetEditText, commentText)
            
            if (inputSuccess) {
                tikTokService.logInfo("✅ Nhập text thành công", 
                    context.getString(R.string.action_commenting), "Input success")
                delay(300L) // Delay ngắn để UI cập nhật text
                return true
            } else {
                tikTokService.logInfo("❌ Nhập text thất bại", 
                    context.getString(R.string.error_workflow), "Input failed")
                return false
            }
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
     * HÀM MỚI: Tìm và click nút "Post comment" - LOG CHI TIẾT TẤT CẢ NODE TƯƠNG TÁC ĐỂ DEBUG
     * Tìm cả chữ hoa và chữ thường
     */
    private suspend fun clickPostCommentButton(): Boolean {
        try {
            // ✅ TỐI ƯU: Không clear cache ở đây (đã clear ở bước trước trong performCommentAction)
            // Chỉ đảm bảo có root node mới
            val root = service.rootInActiveWindow ?: return false
            val allNodes = interaction.getAllVisibleNodes(root)
            
            var targetButton: AccessibilityNodeInfo? = null
            var bestScore = 0  // Điểm ưu tiên: càng cao càng đúng
            
            // 📋 LOG TẤT CẢ NODE TƯƠNG TÁC ĐỂ DEBUG
            val allInteractiveNodes = mutableListOf<String>()
            
            tikTokService.logInfo("🔍 Bắt đầu scan TẤT CẢ nodes có thể tương tác...", 
                context.getString(R.string.preparing), "Scan interactive nodes")
            
            for (node in allNodes) {
                val nodeClass = node.getClassNameString()
                val nodeText = node.getTextString() ?: ""
                val nodeDesc = node.contentDescription?.toString() ?: ""
                val nodeId = node.viewIdResourceName ?: ""
                
                // LOG TẤT CẢ NODE CÓ THỂ TƯƠNG TÁC (clickable, editable, scrollable, focusable, etc.)
                val isInteractive = node.isClickable || node.isLongClickable || 
                                   node.isEditable || node.isScrollable || 
                                   node.isFocusable || node.isCheckable
                
                if (isInteractive) {
                    val isVisible = interaction.isNodeVisible(node)
                    val flags = mutableListOf<String>()
                    if (node.isClickable) flags.add("Click")
                    if (node.isLongClickable) flags.add("LongClick")
                    if (node.isEditable) flags.add("Edit")
                    if (node.isScrollable) flags.add("Scroll")
                    if (node.isFocusable) flags.add("Focus")
                    if (node.isCheckable) flags.add("Check")
                    
                    val nodeInfo = "Node[$nodeClass, text='$nodeText', desc='$nodeDesc', id='$nodeId', flags=[${flags.joinToString(",")}], visible=$isVisible]"
                    allInteractiveNodes.add(nodeInfo)
                    tikTokService.logInfo("📌 $nodeInfo", 
                        context.getString(R.string.preparing), "")
                }
                
                // ✅ LOGIC TÌM NÚT POST COMMENT - CHỈ TÌM TRONG BUTTON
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
                        tikTokService.logInfo("⏭️ Bỏ qua Button (chứa read/add/see/view): text='$nodeText', desc='$nodeDesc'", 
                            context.getString(R.string.preparing), "Skip button")
                        continue
                    }
                    
                    // 🎯 TÍNH ĐIỂM ƯU TIÊN
                    var score = 0
                    
                    // METHOD 1: Content Description chính xác "Post comment" (Case-insensitive)
                    if (descLower == "post comment") {
                        score = 150
                        tikTokService.logInfo("🌟 Tìm thấy Button theo DESC chính xác: '$nodeDesc'", 
                            context.getString(R.string.preparing), "Exact desc match")
                    }
                    // METHOD 2: Text chính xác "Post comment" hoặc "POST COMMENT" (Case-insensitive)
                    else if (textLower == "post comment" || textLower == "post") {
                        score = 140
                        tikTokService.logInfo("🌟 Tìm thấy Button theo TEXT chính xác: '$nodeText'", 
                            context.getString(R.string.preparing), "Exact text match")
                    }
                    // METHOD 3: XPath Pattern - Button là child của ViewGroup
                    else if (score == 0) {
                        val parent = node.parent
                        if (parent != null) {
                            val parentClass = parent.getClassNameString()
                            // Button nằm trong ViewGroup
                            if (parentClass == "android.view.ViewGroup") {
                                val hasPost = combined.contains("post")
                                val hasComment = combined.contains("comment")
                                if (hasPost || hasComment) {
                                    score = 120
                                    tikTokService.logInfo("🎯 Tìm thấy Button trong ViewGroup (XPath pattern): text='$nodeText', desc='$nodeDesc'", 
                                        context.getString(R.string.preparing), "XPath pattern")
                                }
                            }
                        }
                    }
                    
                    // METHOD 4: Text/Desc matching (Fallback) - Case-insensitive
                    if (score == 0) {
                        val hasPost = combined.contains("post")
                        val hasComment = combined.contains("comment")
                        val hasSend = combined.contains("send")
                        val hasSubmit = combined.contains("submit")
                        val hasPublish = combined.contains("publish")
                        
                        // Có "post" + "comment"
                        if (hasPost && hasComment) score = 100
                        // Chỉ có "post"
                        else if (hasPost) score = 80
                        // "send" hoặc "submit"
                        else if (hasSend || hasSubmit) score = 50
                        // "publish"
                        else if (hasPublish) score = 40
                    }
                    
                    // Chỉ chấp nhận button có score > 0
                    if (score > 0 && score > bestScore) {
                        tikTokService.logInfo("✅ Tìm thấy Button CANDIDATE (score=$score): text='$nodeText', desc='$nodeDesc'", 
                            context.getString(R.string.preparing), "Found candidate")
                        
                        // Recycle button cũ nếu có
                        if (targetButton != null && targetButton != node) {
                            interaction.recycleNode(targetButton)
                        }
                        
                        targetButton = node
                        bestScore = score
                        
                        // Nếu tìm thấy button điểm cao nhất (150) thì dừng luôn
                        if (score == 150) break
                    }
                }
            }
            
            // 📋 LOG TỔNG KẾT TẤT CẢ NODE TƯƠNG TÁC
            tikTokService.logInfo("📊 TỔNG KẾT: Tìm thấy ${allInteractiveNodes.size} nodes có thể tương tác:", 
                context.getString(R.string.preparing), "Summary")
            for ((index, nodeInfo) in allInteractiveNodes.withIndex()) {
                tikTokService.logInfo("  [$index] $nodeInfo", context.getString(R.string.preparing), "")
            }
            
            // Cleanup các node khác
            allNodes.filter { it != targetButton }.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)
            
            if (targetButton != null) {
                tikTokService.logInfo("🎯 CHỌN BUTTON TốT NHẤT (score=$bestScore) để click", 
                    context.getString(R.string.preparing), "Best button")
                
                // Click button
                val clicked = targetButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                targetButton.recycle()
                
                if (clicked) {
                    tikTokService.logInfo("✅ Đã click nút Post comment thành công!", 
                        context.getString(R.string.action_commenting), "Clicked")
                    
                    // 🔍 KIỂM TRA VÀ BACK VỀ SAU KHI CLICK POST COMMENT
                    delay(1500L) // Đợi comment được post
                    
                    // Kiểm tra có "Add comment" không
                    var hasAddComment = checkCommentEditTextExists(timeout = 1000L, skipCacheClear = true)
                    
                    // ✅ LOGIC: Nếu CHƯA CÓ "Add comment" → KHÔNG BACK (đã về màn video)
                    // Nếu ĐÃ CÓ "Add comment" → BACK để đóng dialog
                    if (hasAddComment) {
                        // Đã có "Add comment" → BACK để đóng dialog comment
                        tikTokService.logInfo("⬅️ Đã có 'Add comment' sau khi post comment → BACK để đóng dialog", 
                            context.getString(R.string.preparing), "BACK after post")
                        
                        val maxBackAttempts = 3
                        for (backAttempt in 1..maxBackAttempts) {
                            tikTokService.logInfo("🔄 BACK lần $backAttempt/$maxBackAttempts để đóng dialog...", 
                                context.getString(R.string.preparing), "BACK attempt $backAttempt")
                            
                            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                            delay(1500L)
                            
                            // Kiểm tra lại xem dialog đã đóng chưa
                            hasAddComment = checkCommentEditTextExists(timeout = 1000L, skipCacheClear = true)
                            
                            if (!hasAddComment) {
                                tikTokService.logInfo("✅ Đã đóng dialog sau khi BACK lần $backAttempt", 
                                    context.getString(R.string.action_completed), "Dialog closed")
                                break // Đã đóng dialog, dừng BACK
                            } else {
                                tikTokService.logInfo("⚠️ Vẫn còn 'Add comment' sau khi BACK lần $backAttempt, tiếp tục BACK...", 
                                    context.getString(R.string.preparing), "Still has Add comment")
                            }
                        }
                    } else {
                        tikTokService.logInfo("✅ Chưa có 'Add comment' sau khi post comment (không cần BACK)", 
                            context.getString(R.string.action_completed), "No Add comment - no BACK")
                    }
                    
                    return true
                } else {
                    tikTokService.logError("❌ Click thất bại", null)
                    return false
                }
            } else {
                tikTokService.logError("❌ Không tìm thấy Button Post comment phù hợp (đã scan ${allInteractiveNodes.size} interactive nodes)", null)
                return false
            }
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi tìm/click Post comment button: ${e.message}", e)
            return false
        }
    }
    
    /**
     * HÀM MỚI: BACK về và kiểm tra đã về màn video chưa
     * ✅ LOGIC ĐÚNG: Sau khi comment xong, kiểm tra xem đã về màn video chưa
     * - Nếu KHÔNG có "Add comment" EditText → đã về màn video (hoặc home) → DỪNG BACK
     * - Nếu CÓ "Add comment" EditText → vẫn trong dialog comment → tiếp tục BACK để đóng dialog
     * 
     * Lưu ý: "Add comment" EditText chỉ xuất hiện trong dialog comment, không có ở màn video chính
     */
    private suspend fun cleanupCommentUINew() {
        try {
            tikTokService.logInfo("🔍 Bắt đầu cleanup sau khi comment...", 
                context.getString(R.string.preparing), "Start cleanup")
            
            // Kiểm tra ngay xem đã về màn video chưa (không còn dialog comment)
            val initialCheck = checkCommentEditTextExists(timeout = 1000L)
            
            if (!initialCheck) {
                // Không có "Add comment" → đã về màn video hoặc home → không cần BACK
                tikTokService.logInfo("✅ Đã về màn video (không có 'Add comment' EditText), không cần BACK", 
                    context.getString(R.string.action_completed), "Already at video screen")
                return
            }
            
            // Có "Add comment" → vẫn trong dialog → cần BACK để đóng
            tikTokService.logInfo("⚠️ Vẫn trong dialog comment (có 'Add comment'), bắt đầu BACK để đóng...", 
                context.getString(R.string.preparing), "Still in dialog")
            
            val maxAttempts = 3
            for (attempt in 1..maxAttempts) {
                tikTokService.logInfo("🔄 Lần $attempt/$maxAttempts: BACK để đóng dialog comment...", 
                    context.getString(R.string.preparing), "BACK attempt $attempt")
                
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                delay(1500L)
                
                // Kiểm tra lại xem dialog đã đóng chưa
                val hasAddComment = checkCommentEditTextExists(timeout = 1000L, skipCacheClear = true)
                
                if (!hasAddComment) {
                    tikTokService.logInfo("✅ Đã đóng dialog sau BACK lần $attempt", 
                        context.getString(R.string.action_completed), "Dialog closed")
                    break
                } else {
                    tikTokService.logInfo("⚠️ Vẫn còn 'Add comment' sau khi BACK lần $attempt, tiếp tục BACK...", 
                        context.getString(R.string.preparing), "Still has Add comment")
                }
            }
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi trong quá trình cleanup: ${e.message}", e)
        }
    }

    /**
     * Clear cache TOÀN DIỆN - ĐÃ XOÁ ViewTreeCache.clearCache() vì gây vấn đề
     * ✅ TỐI ƯU: Chỉ recycle nodes và đợi ngắn, không clear ViewTreeCache
     */
    private suspend fun clearAccessibilityCache() {
        try {
            tikTokService.logInfo("🧹 Clear cache (đã bỏ ViewTreeCache.clearCache())", 
                context.getString(R.string.preparing), "Clear cache")
            
            // 1. Clear tracked nodes trong BaseAppInteraction
            interaction.recycleAllTrackedNodes()
            
            // 2. ✅ ĐÃ XOÁ ViewTreeCache.clearCache() - gây vấn đề load cache màn cũ
            
            // 3. Recycle rootInActiveWindow - QUAN TRỌNG để lấy root MỚI
            try {
                service.rootInActiveWindow?.recycle()
            } catch (_: Exception) {}
            
            // 4. Đợi ngắn để AccessibilityService cập nhật dữ liệu mới
            delay(300) // Giảm từ 800ms xuống 300ms
            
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

}