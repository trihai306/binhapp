package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import com.tencongty.autobottiktok.R
// import com.tencongty.autobottiktok.core.ViewTreeCache // DISABLED
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import android.graphics.Path
import android.graphics.Rect
import android.accessibilityservice.GestureDescription
import android.os.Bundle
import kotlin.random.Random
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Data class cấu hình tương tác live ngẫu nhiên - Tương thích với JSON API
 */
data class RandomLiveInteractionConfig(
    // Trường từ JSON API
    val name: String? = null, // name
    val limitMode: String = "video", // limit_mode
    val limitVideoFrom: Int = 1, // limit_video_from
    val limitVideoTo: Int = 2, // limit_video_to
    val viewFrom: Int = 3, // view_from (seconds)
    val viewTo: Int = 9, // view_to (seconds)
    
    // Follow configuration
    val enableFollow: Boolean = true, // enable_follow
    val followRate: Int = 100, // follow_rate (percentage)
    val followGapFrom: Int = 1, // follow_gap_from (seconds)
    val followGapTo: Int = 3, // follow_gap_to (seconds)
    
    // Emotion configuration
    val enableEmotion: Boolean = true, // enable_emotion
    val emotionRate: Int = 100, // emotion_rate (percentage)
    val emotionGapFrom: Int = 1, // emotion_gap_from (seconds)
    val emotionGapTo: Int = 3, // emotion_gap_to (seconds)
    
    // Share configuration
    val enableShare: Boolean = false, // enable_share
    val shareRate: Int = 100, // share_rate (percentage)
    val shareGapFrom: Int = 1, // share_gap_from (seconds)
    val shareGapTo: Int = 3, // share_gap_to (seconds)
    
    // Comment configuration
    val enableComment: Boolean = false, // enable_comment
    val commentRate: Int = 100, // comment_rate (percentage)
    val commentGapFrom: Int = 1, // comment_gap_from (seconds)
    val commentGapTo: Int = 3, // comment_gap_to (seconds)
    val commentContent: List<String> = emptyList(), // comment_content
    val deleteCommentAfterDone: Boolean = false, // delete_comment_after_done
    val contentGroupId: Int = 1, // content_Group_id từ JSON
    val bearerToken: String? = null, // bearer token cho API calls
    
    val description: String? = null // description
) {
    /**
     * Kiểm tra có nên thực hiện action dựa trên tỷ lệ phần trăm
     * @param rate Tỷ lệ phần trăm (0-100)
     * @return true nếu nên thực hiện
     */
    fun shouldExecuteAction(rate: Int): Boolean {
        return Random.nextInt(100) < rate
    }
    
    /**
     * Lấy delay ngẫu nhiên trong khoảng
     * @param from Giây bắt đầu
     * @param to Giây kết thúc
     * @return delay in milliseconds
     */
    fun getRandomDelay(from: Int, to: Int): Long {
        return if (to > from) {
            Random.nextLong(from * 1000L, (to + 1) * 1000L)
        } else {
            from * 1000L
        }
    }
    
    /**
     * Lấy số lượng video ngẫu nhiên
     * @return số video trong khoảng limitVideoFrom đến limitVideoTo
     */
    fun getRandomVideoCount(): Int {
        return if (limitVideoTo > limitVideoFrom) {
            Random.nextInt(limitVideoFrom, limitVideoTo + 1)
        } else {
            limitVideoFrom
        }
    }
    
    /**
     * Lấy thời gian xem live ngẫu nhiên
     * @return thời gian xem in milliseconds
     */
    fun getRandomViewTime(): Long {
        return getRandomDelay(viewFrom, viewTo)
    }
    
    /**
     * Đếm số action được enable
     */
    fun getEnabledActionsCount(): Int {
        var count = 0
        if (enableFollow) count++
        if (enableEmotion) count++
        if (enableShare) count++
        if (enableComment) count++
        return count
    }
}

/**
 * Workflow để xử lý tương tác live ngẫu nhiên - Theo pattern của RandomVideoInteractionWorkflow
 */
class RandomLiveInteractionWorkflow(
    private val service: AccessibilityService,
    private val config: RandomLiveInteractionConfig
) {
    companion object {
        private const val TAG = "RandomLiveInteraction"
        
        /**
         * Tạo config từ JSON parameters
         * @param parameters JSON object từ API
         * @return RandomLiveInteractionConfig
         */
        fun fromJsonParameters(parameters: Map<String, Any?>): RandomLiveInteractionConfig {
            return RandomLiveInteractionConfig(
                name = parameters["name"] as? String,
                limitMode = parameters["limit_mode"] as? String ?: "video",
                limitVideoFrom = (parameters["limit_video_from"] as? Number)?.toInt() ?: 1,
                limitVideoTo = (parameters["limit_video_to"] as? Number)?.toInt() ?: 2,
                viewFrom = (parameters["view_from"] as? Number)?.toInt() ?: 3,
                viewTo = (parameters["view_to"] as? Number)?.toInt() ?: 9,
                
                enableFollow = parameters["enable_follow"] as? Boolean ?: false,
                followRate = (parameters["follow_rate"] as? Number)?.toInt() ?: 100,
                followGapFrom = (parameters["follow_gap_from"] as? Number)?.toInt() ?: 1,
                followGapTo = (parameters["follow_gap_to"] as? Number)?.toInt() ?: 3,
                
                enableEmotion = parameters["enable_emotion"] as? Boolean ?: false,
                emotionRate = (parameters["emotion_rate"] as? Number)?.toInt() ?: 100,
                emotionGapFrom = (parameters["emotion_gap_from"] as? Number)?.toInt() ?: 1,
                emotionGapTo = (parameters["emotion_gap_to"] as? Number)?.toInt() ?: 3,
                
                enableShare = parameters["enable_share"] as? Boolean ?: false,
                shareRate = (parameters["share_rate"] as? Number)?.toInt() ?: 100,
                shareGapFrom = (parameters["share_gap_from"] as? Number)?.toInt() ?: 1,
                shareGapTo = (parameters["share_gap_to"] as? Number)?.toInt() ?: 3,
                
                enableComment = parameters["enable_comment"] as? Boolean ?: false,
                commentRate = (parameters["comment_rate"] as? Number)?.toInt() ?: 100,
                commentGapFrom = (parameters["comment_gap_from"] as? Number)?.toInt() ?: 1,
                commentGapTo = (parameters["comment_gap_to"] as? Number)?.toInt() ?: 3,
                commentContent = (parameters["comment_contents"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                deleteCommentAfterDone = parameters["delete_comment_after_done"] as? Boolean ?: false,
                contentGroupId = parameters["content_group_id"] as? Int ?: 1,
                
                description = parameters["description"] as? String
            )
        }
        
        /**
         * Tạo config mẫu từ JSON đã cho
         */
        fun createSampleConfig(): RandomLiveInteractionConfig {
            val sampleParameters = mapOf(
                "name" to "Tương tác live ngẫu nhiên",
                "limit_mode" to "video",
                "limit_video_from" to 1,
                "limit_video_to" to 2,
                "view_from" to 3,
                "view_to" to 9,
                "enable_follow" to true,
                "follow_rate" to 100,
                "follow_gap_from" to 1,
                "follow_gap_to" to 3,
                "enable_emotion" to true,
                "emotion_rate" to 100,
                "emotion_gap_from" to 1,
                "emotion_gap_to" to 3,
                "enable_share" to false,
                "share_rate" to 100,
                "share_gap_from" to 1,
                "share_gap_to" to 3,
                "enable_comment" to true,
                "comment_rate" to 100,
                "comment_gap_from" to 2,
                "comment_gap_to" to 5,
                "comment_contents" to listOf(
                    "Hay quá! 👏",
                    "Tuyệt vời! ❤️",
                    "Cảm ơn bạn đã chia sẻ! 🙏",
                    "Live rất thú vị! 😍",
                    "Chúc bạn một ngày tốt lành! ☀️",
                    "Yêu thích nội dung này! 💖"
                ),
                "delete_comment_after_done" to false,
                "content_group_id" to "1",
                "description" to "Tương tác live ngẫu nhiên"
            )
            return fromJsonParameters(sampleParameters)
        }
    }
    
    private var tikTokService = TikTokBaseService(service)
    private val context = service.applicationContext
    
    // Tracking variables
    private var processedLiveCount = 0
    private var skippedLiveCount = 0
    private var consecutiveFailures = 0
    private val maxConsecutiveFailures = 3 // Dừng nếu 3 live liên tiếp thất bại

    suspend fun run() {
        try {
            // Hiển thị overlay với status cụ thể
            showWorkflowStatus("Script 3: Tương tác live ngẫu nhiên", "Đang khởi động...")
            tikTokService.logInfo("Bắt đầu workflow Random Live Interaction", "Khởi động", "Bắt đầu")

            if (!tikTokService.startTikTokApp()) {
                tikTokService.logError("Không thể khởi động TikTok, dừng workflow.", null)
                return
            }
            tikTokService.logInfo("Đã khởi động TikTok", "Thành công", "Khởi động app")

            // Đảm bảo đã chuyển đến tab Home với nhiều nỗ lực hơn
            showWorkflowStatus("Script 3: Tương tác live ngẫu nhiên", "Đang chuyển về trang Home...")
            tikTokService.logInfo("Đang cố gắng chuyển đến tab Home...", "Tìm tab Home", "Tìm tab Home")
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

            // Bắt đầu quy trình tương tác live
            showWorkflowStatus("Script 3: Tương tác live ngẫu nhiên", "Đang tương tác live...")
            tikTokService.logInfo("Bắt đầu quy trình tương tác live: ${config.name ?: "Random Live"}", "Bắt đầu", "Bắt đầu")
            performLiveInteractions()

        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong RandomLiveInteractionWorkflow", e)
        } finally {
            tikTokService.logInfo("Kết thúc workflow, ẩn overlay.", context.getString(R.string.action_completed), "Hoàn tất")
            hideWorkflowStatus()
        }
    }

    /**
     * Thực hiện tương tác với live streams dựa trên cấu hình
     */
    private suspend fun performLiveInteractions() {
        val targetLiveCount = config.getRandomVideoCount()
        tikTokService.logInfo("🎯 Sẽ tương tác với $targetLiveCount live streams")

        // Tìm live stream đầu tiên
        val firstLiveFound = tikTokService.executeWithTikTokCheck("findAndEnterRandomLive") {
            findAndEnterRandomLive()
        } ?: false
        
        if (!firstLiveFound) {
            tikTokService.logError("❌ Không tìm thấy live stream nào, dừng workflow", null)
            return
        }

        // Đợi UI ổn định
        tikTokService.logInfo("⏳ Đợi UI ổn định sau khi vào live",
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

        // Thực hiện tương tác với từng live
        for (i in 1..targetLiveCount) {
            // Kiểm tra TikTok đang chạy trước mỗi live
            if (!tikTokService.ensureTikTokIsRunning()) {
                tikTokService.logError("TikTok không đang chạy, không thể tiếp tục workflow", null)
                break
            }
            
            tikTokService.logInfo("🔴 Đang xử lý live $i/$targetLiveCount", context.getString(R.string.action_watching), "Live $i/$targetLiveCount")

            // Xem live trong thời gian ngẫu nhiên
            val viewTime = config.getRandomViewTime()
            tikTokService.logInfo("👀 Xem live trong ${viewTime/1000} giây", context.getString(R.string.action_watching), "Thời gian: ${viewTime/1000}s")

            // Thực hiện các action trong live
            val interactionSuccess = tikTokService.executeWithTikTokCheck("performLiveActions") {
                performLiveActions()
            } ?: false
            
            if (!interactionSuccess) {
                consecutiveFailures++
                skippedLiveCount++
                tikTokService.logInfo("❌ Tương tác live thất bại. Sẽ tiếp tục với live tiếp theo.", 
                    context.getString(R.string.action_watching), "Live failed")
            } else {
                consecutiveFailures = 0
                processedLiveCount++
                tikTokService.logInfo("✅ Tương tác live thành công", 
                    context.getString(R.string.action_watching), "Live success")
            }

            // Xem live thêm thời gian
            delay(viewTime)

            // Nếu chưa phải live cuối cùng thì chuyển sang live tiếp theo
            if (i < targetLiveCount) {
                val switchSuccess = tikTokService.executeWithTikTokCheck("switchToNextLive") {
                    switchToNextLive()
                } ?: false
                
                if (!switchSuccess) {
                    tikTokService.logError("❌ Không thể chuyển sang live tiếp theo", null)
                    break
                }
                // Đợi UI ổn định
                tikTokService.logInfo("⏳ Đợi UI ổn định sau khi chuyển live",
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
                
                // XÓA CACHE VÀ KHỞI TẠO LẠI DỊCH VỤ ĐỂ TRÁNH LỖI GIAO DIỆN CŨ
                tikTokService.logInfo("🔄 Re-initializing services and clearing cache for new live...", "Reset state")
                tikTokService = TikTokBaseService(service)
                clearAccessibilityCache() // ✅ SỬ DỤNG HÀM CLEAR CACHE MỚI
                delay(500) // Delay nhỏ sau khi clear cache
            }
        }

        // Thoát khỏi live cuối cùng
        exitLive()
        
        tikTokService.logInfo("🏁 Hoàn thành tương tác: $processedLiveCount/$targetLiveCount live thành công, bỏ qua $skippedLiveCount live", 
            context.getString(R.string.action_completed))
    }

    /**
     * Thực hiện các action trong live (follow, emotion, share, comment)
     * @return true nếu ít nhất 1 action thành công
     */
    private suspend fun performLiveActions(): Boolean {
        var successCount = 0
        var failCount = 0
        val enabledActions = config.getEnabledActionsCount()
        
        if (enabledActions == 0) {
            tikTokService.logInfo("📝 Không có action nào được bật, chỉ xem live", 
                context.getString(R.string.action_watching), "Chỉ xem")
            return true
        }

        try {
            // Action 1: Thả cảm xúc (emotion/heart)
            if (config.enableEmotion && config.shouldExecuteAction(config.emotionRate)) {
                val delayMs = config.getRandomDelay(config.emotionGapFrom, config.emotionGapTo)
                tikTokService.logInfo("❤️ Sẽ thả cảm xúc sau ${delayMs/1000} giây", "Chuẩn bị emotion")
                delay(delayMs)
                
                // Hiển thị countdown: "Thực hiện thả cảm xúc (3, 2, 1)"
                WorkflowOverlayService.showActionCountdown(
                    context = context,
                    actionName = "Thực hiện thả cảm xúc",
                    seconds = 3,
                    onTick = { secondsLeft ->
                        tikTokService.logInfo("⏳ Thực hiện thả cảm xúc ($secondsLeft giây)",
                            context.getString(R.string.preparing), "Countdown: $secondsLeft")
                    }
                )

                if (performHeartReaction()) {
                    successCount++
                    tikTokService.logInfo("✅ Thả cảm xúc thành công", context.getString(R.string.action_liking), "Emotion OK")
                } else {
                    failCount++
                    tikTokService.logError("❌ Không thể thả cảm xúc", null)
                }
            }

            // Action 2: Theo dõi (follow)
            if (config.enableFollow && config.shouldExecuteAction(config.followRate)) {
                val delayMs = config.getRandomDelay(config.followGapFrom, config.followGapTo)
                tikTokService.logInfo("➕ Sẽ theo dõi sau ${delayMs/1000} giây", "Chuẩn bị follow")
                delay(delayMs)
                
                // Hiển thị countdown: "Thực hiện follow (3, 2, 1)"
                WorkflowOverlayService.showActionCountdown(
                    context = context,
                    actionName = "Thực hiện follow",
                    seconds = 3,
                    onTick = { secondsLeft ->
                        tikTokService.logInfo("⏳ Thực hiện follow ($secondsLeft giây)",
                            context.getString(R.string.preparing), "Countdown: $secondsLeft")
                    }
                )

                if (performFollow()) {
                    successCount++
                    tikTokService.logInfo("✅ Theo dõi thành công", context.getString(R.string.action_following), "Follow OK")
                } else {
                    failCount++
                    tikTokService.logError("❌ Không thể theo dõi", null)
                }
            }

            // Action 3: Chia sẻ (share)
            if (config.enableShare && config.shouldExecuteAction(config.shareRate)) {
                val delayMs = config.getRandomDelay(config.shareGapFrom, config.shareGapTo)
                tikTokService.logInfo("🔗 Sẽ chia sẻ sau ${delayMs/1000} giây", "Chuẩn bị share")
                delay(delayMs)
                
                // Hiển thị countdown: "Thực hiện share (3, 2, 1)"
                WorkflowOverlayService.showActionCountdown(
                    context = context,
                    actionName = "Thực hiện share",
                    seconds = 3,
                    onTick = { secondsLeft ->
                        tikTokService.logInfo("⏳ Thực hiện share ($secondsLeft giây)",
                            context.getString(R.string.preparing), "Countdown: $secondsLeft")
                    }
                )

                if (performShare()) {
                    successCount++
                    tikTokService.logInfo("✅ Chia sẻ thành công", context.getString(R.string.action_completed), "Share OK")
                } else {
                    failCount++
                    tikTokService.logError("❌ Không thể chia sẻ", null)
                }
            }

            // Action 4: Bình luận (comment)
            if (config.enableComment && config.shouldExecuteAction(config.commentRate) && config.commentContent.isNotEmpty()) {
                val delayMs = config.getRandomDelay(config.commentGapFrom, config.commentGapTo)
                tikTokService.logInfo("💬 Sẽ bình luận sau ${delayMs/1000} giây", "Chuẩn bị comment")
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

                if (performComment()) {
                    successCount++
                    tikTokService.logInfo("✅ Bình luận thành công", context.getString(R.string.action_commenting), "Comment OK")
                } else {
                    failCount++
                    tikTokService.logError("❌ Không thể bình luận", null)
                }
            }

        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi thực hiện action: ${e.message}", e)
            failCount++ // Ghi nhận là có lỗi xảy ra
        }

        // Đánh giá kết quả
        val totalActionsAttempted = successCount + failCount
        val successRate = if (totalActionsAttempted > 0) successCount.toFloat() / totalActionsAttempted else 1.0f
        tikTokService.logInfo("📊 Kết quả action: $successCount/$totalActionsAttempted thành công (${(successRate * 100).toInt()}%)",
            context.getString(R.string.action_completed), "Action summary")

        // Coi như thành công nếu có ít nhất 1 action thành công hoặc không có action nào được bật
        return successCount > 0 || enabledActions == 0
    }

    // Phương thức hiển thị overlay
    private fun showWorkflowStatus(status: String, details: String = "") {
        WorkflowOverlayService.updateStatus(context, status, details)
    }

    // Phương thức ẩn overlay
    private fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }

    /**
     * Tìm và vào live stream ngẫu nhiên
     * Sử dụng clickNodeByRelativeXPath để tìm và click vào live stream
     */
    private suspend fun findAndEnterRandomLive(): Boolean {
        tikTokService.logInfo("🔍 Tìm kiếm live stream...", "Searching live")
        
        try {
            // Bước 1: Click vào tab Live hoặc tìm live stream indicator
            tikTokService.logInfo("🎯 Tìm và click vào tab Live hoặc live stream", "Find live tab")
            
            // Thử các XPath có thể có cho tab Live hoặc live stream
            
            var xpath ="TabHost[0]/FrameLayout[0]/FrameLayout[0]/FrameLayout[0]/FrameLayout[1]/LinearLayout[0]/FrameLayout[0]/FrameLayout[0]/ImageView[0]"
            
            val success = tikTokService.clickNodeByRelativeXPath(xpath, 3000L)
            if (success) {
                tikTokService.logInfo("✅ Đã click vào live tab/stream thành công", "Live tab found")
            }
            // Đợi live stream load hoàn toàn
            delay(3000L)
            
            tikTokService.logInfo("🎉 Đã tìm và vào live stream thành công", "Live ready")
            return true
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi tìm và vào live stream: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Chuyển sang live tiếp theo
     * TODO: Implement logic để chuyển sang live stream khác
     */
    private suspend fun switchToNextLive(): Boolean {
        tikTokService.logInfo("➡️ Chuyển sang live tiếp theo...", "Switch live")
        
        val success = swipeToNextLive()
        if (success) {
            tikTokService.logInfo("✅ Đã chuyển sang live tiếp theo", context.getString(R.string.action_completed), "Switch OK")
        } else {
            tikTokService.logError("❌ Không thể chuyển sang live tiếp theo", null)
        }
        
        return success
    }

    /**
     * Vuốt để chuyển sang live tiếp theo, tương tự như cuộn video
     */
    private suspend fun swipeToNextLive(): Boolean {
        tikTokService.logInfo("🖐️ Vuốt lên để xem live tiếp theo...", "Swiping up")

        val latch = CountDownLatch(1)
        var swipeSuccess = false

        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                super.onCompleted(gestureDescription)
                tikTokService.logInfo("✅ Cử chỉ vuốt hoàn tất", "Swipe gesture OK")
                swipeSuccess = true
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                super.onCancelled(gestureDescription)
                tikTokService.logError("❌ Cử chỉ vuốt đã bị hủy", null)
                swipeSuccess = false
                latch.countDown()
            }
        }

        try {
            val root = service.rootInActiveWindow ?: run {
                tikTokService.logError("❌ Không thể lấy root window để vuốt", null)
                return false
            }
            val screenBounds = Rect()
            root.getBoundsInScreen(screenBounds)
            root.recycle()

            val startX = screenBounds.centerX().toFloat()
            // Bắt đầu từ 75% cuối màn hình
            val startY = screenBounds.height() * 0.75f 
            // Kết thúc ở 25% đầu màn hình
            val endY = screenBounds.height() * 0.25f 
            
            // Tạo đường dẫn vuốt
            val path = Path()
            path.moveTo(startX, startY)
            path.lineTo(startX, endY)
            
            // Thời gian vuốt ngẫu nhiên (400-600ms)
            val duration = Random.nextLong(400, 601)
            
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
                .build()

            // Thực hiện cử chỉ
            service.dispatchGesture(gesture, callback, null)
            
            // Đợi cử chỉ hoàn tất
            latch.await(duration + 200, TimeUnit.MILLISECONDS)
            
            return swipeSuccess
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi thực hiện cử chỉ vuốt: ${e.message}", e)
            return false
        }
    }
    
    /**
     * Thoát khỏi live stream và đóng ứng dụng (về màn hình chính)
     */
    private suspend fun exitLive() {
        tikTokService.logInfo("🔙 Thoát live stream...", "Exit live")

        // Dùng nút back để thoát khỏi màn hình xem live
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        delay(1500L) // Đợi UI quay về trang For You/Home

        tikTokService.logInfo("📱 Đóng ứng dụng (về màn hình chính)...", context.getString(R.string.action_completed), "Closing app")
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        delay(1000L) // Đợi về màn hình chính
    }

    /**
     * Thả tim/cảm xúc trong live
     * Thực hiện double click 4-5 lần vào màn hình để thả tim
     */
    private suspend fun performHeartReaction(): Boolean {
        tikTokService.logInfo("❤️ Thả tim...", context.getString(R.string.action_liking), "Heart reaction")
        
        try {
            // Lấy kích thước màn hình
            val root = service.rootInActiveWindow ?: run {
                tikTokService.logError("❌ Không thể truy cập root window", null)
                return false
            }
            
            val screenBounds = Rect()
            root.getBoundsInScreen(screenBounds)
            val centerX = screenBounds.centerX().toFloat()
            // Click lên trên 10% từ giữa màn hình để tránh click vào icon khác
            val centerY = screenBounds.centerY().toFloat() - (screenBounds.height() * 0.1f)
            
            // Số lần double click ngẫu nhiên từ 3-10 lần
            val clickCount = Random.nextInt(3, 11) // 3 đến 10 lần
            tikTokService.logInfo("💕 Sẽ double click $clickCount lần để thả tim", context.getString(R.string.action_liking), "Click $clickCount lần")
            
            var successCount = 0
            
            for (i in 1..clickCount) {
                tikTokService.logInfo("💖 Double click lần $i/$clickCount", context.getString(R.string.action_liking), "Click $i")
                
                // Tạo vị trí click ngẫu nhiên xung quanh vị trí đã dịch lên trên (±100px)
                val offsetX = Random.nextInt(-100, 101)
                val offsetY = Random.nextInt(-100, 101)
                val tapX = centerX + offsetX
                val tapY = centerY + offsetY
                
                try {
                    // Thực hiện double tap sử dụng BaseAppInteraction
                    var firstTapSuccess = false
                    var secondTapSuccess = false
                    
                    // Tap đầu tiên
                    tikTokService.interaction.clickAtPositionNonBlocking(tapX, tapY, 50) { success ->
                        firstTapSuccess = success
                    }
                    delay(100) // Delay ngắn giữa 2 tap
                    
                    // Tap thứ hai
                    tikTokService.interaction.clickAtPositionNonBlocking(tapX, tapY, 50) { success ->
                        secondTapSuccess = success
                    }
                    
                    // Đợi callback xử lý
                    delay(200)
                    
                    val success = firstTapSuccess && secondTapSuccess
                    
                    if (success) {
                        successCount++
                        tikTokService.logInfo("✅ Double click $i thành công tại ($tapX, $tapY)", context.getString(R.string.action_liking), "Click OK")
                    } else {
                        tikTokService.logError("❌ Double click $i thất bại tại ($tapX, $tapY)", null)
                    }
                } catch (e: Exception) {
                    tikTokService.logError("❌ Lỗi double click $i: ${e.message}", e)
                }
                
                // Delay ngẫu nhiên giữa các lần double click (300-800ms)
                val delayBetweenClicks = Random.nextLong(300, 801)
                delay(delayBetweenClicks)
            }
            
            root.recycle()
            
            val successRate = successCount.toFloat() / clickCount
            tikTokService.logInfo("📊 Kết quả thả tim: $successCount/$clickCount double click thành công (${(successRate * 100).toInt()}%)", 
                context.getString(R.string.action_liking), "Tổng kết")
            
            // Coi như thành công nếu ít nhất 50% double click thành công
            return successRate >= 0.5f
            
        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi khi thả tim: ${e.message}", e)
            return false
        }
    }

    /**
     * Chia sẻ live
     * TODO: Implement logic để chia sẻ live stream
     */
    private suspend fun performShare(): Boolean {
        tikTokService.logInfo("🔗 Chia sẻ live...", context.getString(R.string.action_completed), "Share live")
        
        // TODO: Implement logic để share live stream
        tikTokService.logInfo("⚠️ TODO: Implement performShare logic", "TODO")
        
        return false // TODO: Thay đổi khi implement xong
    }

    /**
     * Theo dõi người live
     * TODO: Implement logic để follow người đang live
     */
    private suspend fun performFollow(): Boolean {
        tikTokService.logInfo("➕ Theo dõi...", context.getString(R.string.action_following), "Follow user")
        if(!tikTokService.clickNodeByRelativeXPath("FrameLayout[0]/FrameLayout[0]/FrameLayout[0]/ViewPager[0]/FrameLayout[1]/ViewGroup[0]/FrameLayout[1]/FrameLayout[0]/FrameLayout[0]/ViewGroup[0]/ViewGroup[2]/Button[0]/FrameLayout[0]/Button[0]/LinearLayout[0]")){
            tikTokService.logError("❌ Không thể follow người live", null)
            return false
        }
        
        return true 
    }

    /**
     * Clear cache TOÀN DIỆN - ĐÃ XOÁ ViewTreeCache.clearCache() vì gây vấn đề
     * Chỉ recycle root nodes, đợi UI ổn định
     */
    private suspend fun clearAccessibilityCache() {
        try {
            tikTokService.logInfo("🧹 Clear cache (đã bỏ ViewTreeCache.clearCache())", 
                context.getString(R.string.preparing), "Clear cache")
            
            // 1. ✅ ĐÃ XOÁ ViewTreeCache.clearCache() - gây vấn đề load cache màn cũ
            
            // 2. Force recycle tất cả root nodes cũ từ service.windows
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
            
            // 3. Đợi 800ms để AccessibilityService cập nhật dữ liệu mới (tăng từ 500ms)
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
     * Gửi bình luận trong live stream
     * Sử dụng XPath để tìm và click vào ô "Say something..." để mở chat box
     */
    private suspend fun performComment(): Boolean {
        tikTokService.logInfo("💬 Bình luận...", context.getString(R.string.action_commenting), "Comment")

        try {
            // Kiểm tra có danh sách comment không
            if (config.commentContent.isEmpty()) {
                tikTokService.logInfo("📝 Danh sách comment trống, bỏ qua bình luận", context.getString(R.string.action_commenting), "No comments")
                return true // Không coi là lỗi
            }

            val maxAttempts = 3
            for (attempt in 1..maxAttempts) {
                tikTokService.logInfo("💬 Thử bình luận lần $attempt/$maxAttempts...", context.getString(R.string.action_commenting), "Attempt $attempt")
                
                try {
                    // Chọn comment ngẫu nhiên từ danh sách
                    val selectedComment = config.commentContent.random()
                    tikTokService.logInfo("📝 Comment được chọn: '$selectedComment'", context.getString(R.string.action_commenting), "Selected")

                    // Bước 1: Click vào ô "Say something..." để mở chat
                    tikTokService.logInfo("🎯 Click vào ô 'Say something...' để mở chat", context.getString(R.string.action_commenting), "Open chat")

                    // Danh sách các từ khóa có thể khớp (English keywords)
                    val textSearchList = listOf(
                        "Say something...",
                        "Add comment...",
                        "Add a comment...",
                        "Type something...",
                        "Type...",
                        "Type a comment...",
                        "Type",
                        "Write something..."
                    )

                    var clickSuccess = false
                    for (text in textSearchList) {
                        clickSuccess = tikTokService.clickNodeByTextOrId(service, textSearch = text, className = "android.widget.TextView")
                        if (clickSuccess) break
                    }

                    if (!clickSuccess) {
                        tikTokService.logError("❌ Không thể click vào ô nhập comment (lần $attempt)", null)
                        if (attempt < maxAttempts) {
                            delay(1000L)
                            continue
                        } else {
                            return false
                        }
                    }

                    // Đợi chat box mở và keyboard xuất hiện
                    delay(2500L)

                    // Bước 2: Tìm EditText để nhập comment
                    tikTokService.logInfo("📝 Tìm ô nhập text...", context.getString(R.string.action_commenting), "Find input")
                    val editTextNode = tikTokService.findNodeByRelativeXPath("ViewGroup[0]/FrameLayout[0]/EditText[0]")

                    if (editTextNode == null) {
                        tikTokService.logError("❌ Không tìm thấy EditText (lần $attempt)", null)
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) // Quay lại
                        delay(1000L)
                        continue
                    }

                    // Bước 3: Nhập nội dung
                    tikTokService.logInfo("📝 EditText đã focus, bắt đầu nhập nội dung", context.getString(R.string.action_commenting), "Input text")
                    var typeSuccess = false
                    try {
                        val bundle = Bundle()
                        bundle.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, selectedComment)
                        typeSuccess = editTextNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)
                    } catch (e: Exception) {
                        tikTokService.logError("❌ Lỗi khi nhập nội dung (ACTION_SET_TEXT): ${e.message}", e)
                    }
                    editTextNode.recycle()

                    if (!typeSuccess) {
                        tikTokService.logError("❌ Nhập nội dung thất bại (lần $attempt)", null)
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) // Quay lại
                        delay(1000L)
                        continue
                    }

                    tikTokService.logInfo("✅ Đã nhập comment: '$selectedComment'", context.getString(R.string.action_commenting), "Typed")
                    delay(Random.nextLong(500, 1000))

                    // Bước 4: Gửi comment
                    val sendSuccess = tikTokService.clickNodeByRelativeXPath("/FrameLayout[0]/ImageView[0]")
                    if (!sendSuccess) {
                        tikTokService.logError("❌ Không thể gửi comment (lần $attempt)", null)
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) // Quay lại
                        delay(1000L)
                        continue
                    }

                    // Đợi comment được gửi
                    delay(2000L)

                    // Kiểm tra xem có cần xóa comment sau khi hoàn thành không
                    if (config.deleteCommentAfterDone) {
                        tikTokService.logInfo("🗑️ Cần xóa comment sau khi hoàn thành, đang thực hiện...", context.getString(R.string.action_commenting), "Delete comment")
                        
                        // Gọi API để xóa comment
                        val deleteSuccess = tikTokService.deleteCommentAfterPosting(selectedComment, config.contentGroupId, config.bearerToken)
                        if (deleteSuccess) {
                            tikTokService.logInfo("✅ Đã xóa comment thành công: '$selectedComment'", context.getString(R.string.action_commenting), "Comment deleted")
                        } else {
                            tikTokService.logInfo("⚠️ Không thể xóa comment: '$selectedComment'", context.getString(R.string.action_commenting), "Delete failed")
                        }
                    }

                    tikTokService.logInfo("🎉 Hoàn thành bình luận: '$selectedComment'", context.getString(R.string.action_commenting), "Completed")
                    return true // Thoát khỏi hàm nếu thành công

                } catch (e: Exception) {
                    tikTokService.logError("❌ Lỗi trong lúc thử bình luận lần $attempt: ${e.message}", e)
                    // Đóng keyboard/dialog nếu có lỗi và thử lại
                    try {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                        delay(1000L)
                    } catch (ex: Exception) {
                        // Ignore
                    }
                }
            }

            tikTokService.logError("❌ Bình luận thất bại sau $maxAttempts lần thử.", null)
            return false // Trả về false nếu tất cả các lần thử đều thất bại

        } catch (e: Exception) {
            tikTokService.logError("❌ Lỗi nghiêm trọng khi bình luận: ${e.message}", e)
            // Đóng keyboard/dialog nếu có lỗi
            try {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            } catch (ex: Exception) {
                // Ignore
            }
            return false
        }
    }

}
