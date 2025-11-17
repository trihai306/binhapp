package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.core.BaseAppInteraction
import com.tencongty.autobottiktok.core.getClassNameString
import com.tencongty.autobottiktok.core.getTextString
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import kotlin.random.Random

data class VideoFriendInteractionConfig(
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
    val followEnabled: Boolean,
    val followProbability: Float,
    val followDelayMin: Int,
    val followDelayMax: Int,
    val favoriteEnabled: Boolean,
    val favoriteProbability: Float,
    val favoriteDelayMin: Int,
    val favoriteDelayMax: Int,
    val repostEnabled: Boolean,
    val repostProbability: Float,
    val repostDelayMin: Int,
    val repostDelayMax: Int,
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
        if (followEnabled) count++
        if (favoriteEnabled) count++
        if (repostEnabled) count++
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
class FriendInteractionWorkflow(
    private val service: AccessibilityService,
    private val config: VideoFriendInteractionConfig
) {
    private val handler = Handler(Looper.getMainLooper())
    private val interaction = BaseAppInteraction(service)
    private val tikTokService = TikTokBaseService(service)
    // Giữ tham chiếu đến context của service
    private val context = service.applicationContext

    suspend fun run() {
        try {
            // Hiển thị overlay
            showWorkflowStatus(context.getString(R.string.preparing))
            tikTokService.logInfo("Bắt đầu workflow Friend Interaction", "Khởi động", "Bắt đầu")
            
            // Đảm bảo đã chuyển đến tab Home với nhiều nỗ lực hơn
            tikTokService.logInfo("Đang cố gắng chuyển đến tab Home...", context.getString(R.string.preparing), "Tìm tab Home")
            var onHomePage = tikTokService.isMenuHomeVisible()
            var attempts = 0
            val maxHomeAttempts = 3 // Số lần thử tối đa để về Home

            while (!onHomePage && attempts < maxHomeAttempts) {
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
                return
            }

            // Nếu đã ở trang Home, bắt đầu tương tác video
            tikTokService.logInfo("Bắt đầu quy trình tương tác video.", context.getString(R.string.preparing), "Bắt đầu")
            performVideoInteractions()

        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong quy trình RandomVideoInteractionWorkflow", e)
        } finally {
            tikTokService.logInfo("Kết thúc workflow, ẩn overlay.", context.getString(R.string.action_completed), "Hoàn tất")
            hideWorkflowStatus()
        }
    }
    // Phương thức ẩn overlay
    private fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }
    /**
     * Kiểm tra và xử lý video live - detect chính xác video live thực sự
     * @return true nếu là video live và đã scroll qua, false nếu không phải live
     */
    private suspend fun SwipToLive(): Boolean {
        tikTokService.logInfo(
            "🔍 Kiểm tra video có phải live stream không...",
            context.getString(R.string.preparing), "Check live video"
        )
        showToast("Kiểm tra video live")

        // Method mới: Kiểm tra chính xác video live
        val isActualLiveVideo = tikTokService.clickNodeByTextOrId(service, textSearch = "Nhấn để xem LIVE", clickToNode = false)

        if (isActualLiveVideo) {
            tikTokService.logInfo(
                "🔴 XÁC NHẬN video live thực sự, đang scroll qua...",
                context.getString(R.string.action_watching), "Confirmed live"
            )
            showToast("Phát hiện video live, lướt qua")

            // Scroll qua video live thay vì click vào
            val scrollSuccess = tikTokService.scrollVideos()
            if (scrollSuccess) {
                tikTokService.logInfo(
                    "⏭️ Đã scroll qua video live thành công",
                    context.getString(R.string.action_watching), "Scrolled past live"
                )
                delay(2000) // Đợi video mới load
                return true
            } else {
                tikTokService.logError("❌ Không thể scroll qua video live", null)
                return false
            }
        } else {
            tikTokService.logInfo(
                "✅ Không phải video live, tiếp tục xử lý bình thường",
                context.getString(R.string.preparing), "Not live video"
            )
            // Không phải video live
            return false
        }
    }


    /**
     * Kiểm tra chính xác video có phải live stream thực sự không
     * @return true nếu đây là video live thực sự, false nếu chỉ là overlay/suggestion
     */
    private suspend fun isActualLiveVideo(): Boolean {
        return try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = interaction.getAllVisibleNodes(root)

            var hasLiveText = false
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
                        context.getString(R.string.preparing), "Live text found")
                }
            }

            // Cleanup nodes
            allNodes.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)

            // Logic quyết định: Cần có text "Nhấn để xem LIVE" VÀ ít nhất 2 indicators khác
            val isLiveVideo = hasLiveText

            tikTokService.logInfo("📊 Live detection result: hasLiveText=$hasLiveText, total=$totalLiveElements → isLive=$isLiveVideo",
                context.getString(R.string.preparing), "Live detection")

            if (isLiveVideo) {
                tikTokService.logInfo("🔴 CONFIRMED: Đây là video live thực sự (text)",
                    context.getString(R.string.preparing), "Live confirmed")
            } else {
                tikTokService.logInfo("✅ NOT LIVE: Chỉ là overlay/suggestion (text=$hasLiveText,)",
                    context.getString(R.string.preparing), "Not live")
            }

            isLiveVideo
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi kiểm tra live video: ${e.message}", e)
            false // Nếu lỗi thì coi như không phải live
        }
    }

    /**
     * Scroll video với retry logic
     */
    private suspend fun scrollVideoWithRetry(): Boolean {
        return executeWithRetry(
            action = {
                tikTokService.scrollVideo()
                true // tikTokService.scrollVideo() trả về Unit, nên ta return true
            },
            actionName = "scroll video",
            maxRetries = 2
        )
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

            // Delay trước khi thử lại (trừ lần cuối)
            if (attempt <= totalAttempts) {
                val retryDelay = Random.nextLong(1000, 2000)
                tikTokService.logInfo("Chờ ${retryDelay/1000}s trước khi thử lại $actionName",
                    context.getString(R.string.preparing), "Delay retry")
                delay(retryDelay)
            }
        }

        tikTokService.logError("$actionName thất bại sau $totalAttempts lần thử", null)
        return false
    }

    /**
     * Hiển thị Toast message trên UI thread
     */
    private fun showToast(message: String) {
        handler.post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    // Phương thức hiển thị overlay
    private fun showWorkflowStatus(status: String, details: String = "") {
        // Gửi thông tin tới overlay service
        WorkflowOverlayService.updateStatus(context, status, details)
    }
    private suspend fun performVideoInteractions() {
        // Hiển thị tên workflow nếu có
        val workflowName = config.name ?: "Random Video Interaction"
        tikTokService.logInfo("Bắt đầu workflow: $workflowName", context.getString(R.string.preparing))

        // Điều hướng đến tab phù hợp dựa trên suggestion_type
        navigateToProperTab()
        delay(3000)
        //tikTokService.tapCenterOfScreen("performVideoInteractions")
        val checkFriend = tikTokService.clickNodeByTextOrId(service, textSearch = "Hãy follow bạn bè để xem video của họ", className = "android.widget.TextView", clickToNode = false)
        if(checkFriend){
            showToast("Tài khoản không có bạn bè, dừng workflow")
            return
        }else{
            tikTokService.tapCenterOfScreen("Tap center of Screen to hide Live area")
        }
        // Kiểm tra xem sử dụng time limit hay video count
        if (config.isTimeLimitMode()) {
            performTimeBasedInteractions()
        } else {
            performVideoCountBasedInteractions()
        }
    }

    /**
     * Thực hiện tương tác dựa trên số lượng video
     */
    private suspend fun performVideoCountBasedInteractions() {
        // Số lượng video cần tương tác dựa trên cấu hình
        val numVideos = Random.nextInt(config.minVideoIndex, config.maxVideoIndex + 1)
        tikTokService.logInfo("Sẽ tương tác với $numVideos video", context.getString(R.string.preparing))
        
        // Cập nhật tiến độ ban đầu
        WorkflowOverlayService.updateVideoProgress(context, 0, numVideos, "Video Bạn Bè")

        // Thực hiện tương tác với từng video
        for (i in 1..numVideos) {
            // Cập nhật tiến độ video
            WorkflowOverlayService.updateVideoProgress(context, i, numVideos, "Video Bạn Bè")
            
            tikTokService.logInfo("🎬 Video $i/$numVideos", context.getString(R.string.action_watching), "")

            if (!processCurrentVideo()) {
                tikTokService.logInfo("Bỏ qua video hiện tại", context.getString(R.string.action_watching), "Skip video")

                delay(2000) // Chờ video mới load
                continue
            }

            // Xác định thời gian xem
            val watchTime = Random.nextInt(config.minWatchTime, config.maxWatchTime + 1) * 1000L
            tikTokService.logInfo("👀 Xem ${watchTime/1000}s", context.getString(R.string.action_watching), "")
            delay(watchTime)

            // Xử lý các hành động tương tác
            processInteractions()

            // Nếu đây không phải video cuối cùng thì lướt sang video tiếp theo
            if (i < numVideos) {
                tikTokService.scrollVideo()
                delay(2000) // Chờ video mới load
            }
        }

        tikTokService.logInfo("Hoàn thành tương tác với ${numVideos} video", context.getString(R.string.action_completed))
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
        tikTokService.logInfo("Sẽ tương tác trong ${timeLimitMs/1000} giây", context.getString(R.string.preparing))

        var videoCount = 0
        while (System.currentTimeMillis() < endTime) {
            videoCount++
            tikTokService.logInfo("Đang xử lý video $videoCount (thời gian còn lại: ${(endTime - System.currentTimeMillis())/1000}s)",
                context.getString(R.string.action_watching), "Video $videoCount")
            delay(3000)

            val checkFriend = tikTokService.clickNodeByTextOrId(service, textSearch = "Hãy follow bạn bè để xem video của họ", className = "android.widget.TextView", clickToNode = false)
            if(checkFriend){
                showToast("Tài khoản không có bạn bè, dừng workflow")
                return
            }else{
                tikTokService.scrollVideo()
            }

            if (!processCurrentVideo()) {
                tikTokService.logInfo("Bỏ qua video hiện tại", context.getString(R.string.action_watching), "Skip video")
                tikTokService.scrollVideo()
                delay(2000) // Chờ video mới load
                continue
            }

            // Xem video
            val watchTime = Random.nextInt(config.minWatchTime, config.maxWatchTime + 1) * 1000L
            tikTokService.logInfo("Xem video trong ${watchTime/1000} giây", context.getString(R.string.action_watching), "Thời gian: ${watchTime/1000}s")
            delay(watchTime)

            // Thực hiện tương tác
            processInteractions()

            // Kiểm tra thời gian còn lại trước khi scroll
            if (System.currentTimeMillis() < endTime) {
                tikTokService.scrollVideo()
                delay(2000) // Chờ video mới load
            }
        }

        tikTokService.logInfo("Hoàn thành tương tác với $videoCount video trong ${timeLimitMs/1000} giây",
            context.getString(R.string.action_completed))
    }
    /**
     * Xử lý và kiểm tra video hiện tại có hợp lệ không
     * @return true nếu video hợp lệ, false nếu cần bỏ qua
     */
    private suspend fun processCurrentVideo(): Boolean {
        // Kiểm tra video có phải live stream không
        if (SwipToLive()) {
            tikTokService.logInfo("Video đang live, chuyển sang video khác")
            return false
        }

        // Kiểm tra video có phải ads follower không
        if (SwipToFollower()) {
            tikTokService.logInfo("Video đang đề xuất follower, chuyển sang video khác")
            return false
        }

        return true
    }
    private suspend fun SwipToFollower():Boolean{
        val videoIsFollower = tikTokService.clickNodeByTextOrId(
            service,
            textSearch = "Vuốt lên để bỏ qua",
            resourceId = "com.ss.android.ugc.trill:id/u0m",
            searchMatchText = false,
            logTag = "RandomVideoInteraction",
            clickToNode = false
        )
        if (videoIsFollower){
            val scrollSuccess = tikTokService.scrollVideos()
            if (scrollSuccess) {
                tikTokService.logInfo(
                    "⏭️ Đã scroll qua video IsFollower hành công",
                    context.getString(R.string.action_watching), "Scrolled past live"
                )
                delay(2000) // Đợi video mới load
                return false
            } else {
                tikTokService.logError("❌ Không thể scroll qua videoIsFollower", null)
                return true
            }
        }
        return false
    }
    fun countEnabledActions(): Int {
        var count = 0
        if (config.likeEnabled) count++
        if (config.followEnabled) count++
        if (config.favoriteEnabled) count++
        if (config.repostEnabled) count++
        if (config.commentEnabled) count++
        return count
    }
    private suspend fun processInteractions() {
        try {
            // Xử lý thích video
            if (shouldPerformAction(config.likeEnabled, config.likeProbability)) {
                val delayMs = Random.nextInt(config.likeDelayMin, config.likeDelayMax + 1) * 1000L
                tikTokService.logInfo("Sẽ thích video sau ${delayMs/1000} giây", context.getString(R.string.preparing), "Chuẩn bị thả tim")
                delay(delayMs)

                tikTokService.logInfo("Nhấn nút thích", context.getString(R.string.action_liking), "Click nút tim")
                val result = tikTokService.clickButtonLike()
                if (result) {
                    tikTokService.logInfo("Đã thích video thành công", context.getString(R.string.action_liking), "Hoàn thành")
                } else {
                    tikTokService.logInfo("Không thể thích video", context.getString(R.string.action_liking), "Thất bại")
                }

                delay(Random.nextLong(800, 1500))
            }

            // Xử lý theo dõi tài khoản
            if (shouldPerformAction(config.followEnabled, config.followProbability)) {
                val delayMs = Random.nextInt(config.followDelayMin, config.followDelayMax + 1) * 1000L
                tikTokService.logInfo("Sẽ theo dõi tài khoản sau ${delayMs/1000} giây", context.getString(R.string.preparing), "Chuẩn bị theo dõi")
                delay(delayMs)

                tikTokService.logInfo("Đang theo dõi tài khoản", context.getString(R.string.action_following))
                tikTokService.clickButtonFollow()
                tikTokService.logInfo("Đã theo dõi tài khoản", context.getString(R.string.action_following), "Hoàn thành")

                delay(Random.nextLong(800, 1500))
            }

            // Xử lý bookmark/favorite video
            if (shouldPerformAction(config.favoriteEnabled, config.favoriteProbability)) {
                val delayMs = Random.nextInt(config.favoriteDelayMin, config.favoriteDelayMax + 1) * 1000L
                tikTokService.logInfo("Sẽ lưu video sau ${delayMs/1000} giây", context.getString(R.string.preparing), "Chuẩn bị lưu")
                delay(delayMs)

                tikTokService.logInfo("Đang lưu video", context.getString(R.string.action_favoriting))
                val result = tikTokService.clickButtonSave()
                if (result) {
                    tikTokService.logInfo("Đã lưu video thành công", context.getString(R.string.action_favoriting), "Hoàn thành")
                } else {
                    tikTokService.logInfo("Không thể lưu video", context.getString(R.string.action_favoriting), "Thất bại")
                }

                delay(Random.nextLong(800, 1500))
            }

            // Xử lý comment
            tikTokService.logInfo("DEBUG: Comment config - enabled: ${config.commentEnabled}, content size: ${config.commentContent.size}, probability: ${config.commentProbability}", context.getString(R.string.preparing), "Debug comment")

            if (shouldPerformAction(config.commentEnabled, config.commentProbability, "COMMENT VIDEO")) {
                tikTokService.logInfo("🎯 Comment condition met - kiểm tra video có tắt comment không", context.getString(R.string.preparing), "Check comment status")

                if (isCommentDisabled()) {
                    tikTokService.logInfo("🚫 Video đã tắt comment, bỏ qua bước comment", context.getString(R.string.preparing), "Skip disabled comment")
                    showToast("Video đã tắt bình luận")
                } else if (config.commentContent.isEmpty()) {
                    tikTokService.logInfo("❌ Danh sách comment rỗng, bỏ qua comment cho video này", context.getString(R.string.preparing), "Skip empty comment")
                    showToast("Danh sách bình luận rỗng")
                } else {
                    val finalCommentList = config.commentContent
                    tikTokService.logInfo("DEBUG: Using comment list with ${finalCommentList.size} items", context.getString(R.string.preparing), "Debug comment")

                    val delayMs = Random.nextInt(config.commentDelayMin, config.commentDelayMax + 1) * 1000L
                    tikTokService.logInfo("Sẽ bình luận sau ${delayMs/1000} giây", context.getString(R.string.preparing), "Chuẩn bị bình luận")
                    showToast("Chuẩn bị bình luận...")
                    delay(delayMs)

                    val finalCommentTag = if (config.commentTagEnabled && !config.commentTag.isNullOrBlank()) config.commentTag else null

                    val result = performCommentAction(finalCommentList, finalCommentTag)

                    if (result.first) {
                        val tagInfo = if (finalCommentTag != null) " (tag: $finalCommentTag)" else ""
                        val actualComment = result.second ?: "unknown"
                        tikTokService.logInfo("✅ Đã bình luận thành công: '$actualComment'$tagInfo", context.getString(R.string.action_commenting), "Hoàn thành")
                    } else {
                        tikTokService.logError("Không thể bình luận sau 3 lần thử", null)
                    }
                    delay(Random.nextLong(800, 1500))
                }
            } else {
                tikTokService.logInfo("DEBUG: Comment condition NOT met - skipping comment", context.getString(R.string.preparing), "Debug comment")
            }

            if (shouldPerformAction(config.repostEnabled, config.repostProbability, "REPOST VIDEO")) {
                val delayMs = Random.nextInt(config.repostDelayMin, config.repostDelayMax + 1) * 1000L
                tikTokService.logInfo("Sẽ repost video sau ${delayMs/1000} giây", context.getString(R.string.preparing), "Chuẩn bị repost")

                delay(delayMs)

                // Thực hiện repost không có retry. Nếu không có nút, nó sẽ thất bại và được cleanup.
                val result = performRepostWithCleanup()
                if(result){
                    val checkRepost = tikTokService.clickNodeByTextOrId(service,"Đăng lại để giới thiệu bài đăng này cho người khác", searchMatchText = true, clickToNode = false)
                    if(checkRepost){
                        tikTokService.clickNodeByTextOrId(service, textSearch = "OK", searchMatchText = true)
                    }
                }
                if (result) {
                    tikTokService.logInfo("Đã repost video thành công", context.getString(R.string.action_completed), "Hoàn thành")
                } else {
                    // performRepostWithCleanup() đã tự log lý do thất bại (không tìm thấy nút, etc)
                    tikTokService.logInfo("Hành động repost không thực hiện được (ví dụ: không có nút). Bỏ qua.", context.getString(R.string.action_watching), "Repost skipped")
                }

                delay(Random.nextLong(800, 1500))
            }
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi thực hiện tương tác với video", e)
        }
    }

    /**
     * Thực hiện repost với cleanup khi fail
     */
    private suspend fun performRepostWithCleanup(): Boolean {
        try {
            tikTokService.logInfo("Đang thực hiện repost video", context.getString(R.string.preparing), "Repost video")

            val result = tikTokService.clickRepostInShareMenu()

            if (result) {
                tikTokService.logInfo("Repost thành công", context.getString(R.string.action_completed), "Repost thành công")
                return true
            } else {
                tikTokService.logInfo("Repost thất bại, đang cleanup UI", context.getString(R.string.error_workflow), "Repost thất bại")

                // Cleanup: Click vào giữa màn hình để đóng share menu
                val displayMetrics = service.resources.displayMetrics
                val centerX = displayMetrics.widthPixels / 2f
                val centerY = displayMetrics.heightPixels / 2f

                tikTokService.logInfo("Click vào giữa màn hình để đóng menu ($centerX, $centerY)",
                    context.getString(R.string.preparing), "")

                tikTokService.interaction.clickAtPositionNonBlocking(centerX, centerY, 200) {}
                delay(Random.nextLong(1000, 1500)) // Đợi UI đóng

                // Thêm 1 lần nữa để chắc chắn
                tikTokService.interaction.clickAtPositionNonBlocking(centerX, centerY, 200) {}
                delay(Random.nextLong(500, 800))

                tikTokService.logInfo("Đã cleanup UI sau repost fail", context.getString(R.string.preparing), "")
                return false
            }
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi thực hiện repost: ${e.message}", e)

            // Emergency cleanup
            try {
                val displayMetrics = service.resources.displayMetrics
                val centerX = displayMetrics.widthPixels / 2f
                val centerY = displayMetrics.heightPixels / 2f
                tikTokService.interaction.clickAtPositionNonBlocking(centerX, centerY, 200) {}
                delay(1000)
            } catch (cleanupException: Exception) {
                tikTokService.logError("Lỗi emergency cleanup: ${cleanupException.message}", cleanupException)
            }

            return false
        }
    }

    /**
     * Thực hiện comment action với logic đơn giản để tránh VerifyError
     * @return Pair<success, commentContent>
     */
    private suspend fun performCommentAction(
        commentList: List<String>,
        commentTag: String?
    ): Pair<Boolean, String?> {
        for (attempt in 1..3) {
            tikTokService.logInfo("🔄 Thử comment lần $attempt/3",
                context.getString(R.string.preparing), "Comment attempt $attempt")

            val selectedComment = commentList.random()
            val fullCommentContent = if (commentTag != null) "$selectedComment $commentTag" else selectedComment
            val sentCommentContent = fullCommentContent.trim()

            tikTokService.logInfo("📝 Sẽ gửi comment: '$sentCommentContent'",
                context.getString(R.string.preparing), "Prepare comment")

            if (!openCommentUI()) {
                tikTokService.logInfo("❌ Không thể mở comment UI, dọn dẹp và thử lại.",
                    context.getString(R.string.error_workflow), "UI open failed")
                cleanupCommentUI()
                delay(1500)
                continue // Bỏ qua lần thử này, chuyển sang lần tiếp theo
            }

            val sendAttemptSuccess = sendCommentToEditText(sentCommentContent)

            if (sendAttemptSuccess) {
                tikTokService.logInfo("Gửi comment thành công. Chờ 3 giây để xác minh trên UI...",
                    context.getString(R.string.action_commenting), "Verifying Comment")
                delay(3000) // Đợi UI cập nhật

                val verificationSuccess = checkCommentAppearedInUI(sentCommentContent)

                // Luôn dọn dẹp UI sau khi đã gửi và kiểm tra
                tikTokService.logInfo("Thực hiện dọn dẹp UI sau khi kiểm tra.", context.getString(R.string.preparing), "Post-Verification Cleanup")
                cleanupCommentUI()

                return if (verificationSuccess) {
                    tikTokService.logInfo("✅ Xác minh thành công! Comment đã xuất hiện trên UI.", context.getString(R.string.action_commenting), "Comment Verified")
                    
                    // Kiểm tra xem có cần xóa comment sau khi hoàn thành không
                    if (config.deleteCommentAfterDone) {
                        tikTokService.logInfo("🗑️ Cần xóa comment sau khi hoàn thành, đang thực hiện...", context.getString(R.string.action_commenting), "Delete comment")
                        
                        // Gọi API để xóa comment
                        val deleteSuccess = tikTokService.deleteCommentAfterPosting(sentCommentContent, config.contentGroupId, config.bearerToken)
                        if (deleteSuccess) {
                            tikTokService.logInfo("✅ Đã xóa comment thành công: '$sentCommentContent'", context.getString(R.string.action_commenting), "Comment deleted")
                        } else {
                            tikTokService.logInfo("⚠️ Không thể xóa comment: '$sentCommentContent'", context.getString(R.string.action_commenting), "Delete failed")
                        }
                    }
                    
                    Pair(true, sentCommentContent)
                } else {
                    tikTokService.logError("❌ Xác minh thất bại! Comment không xuất hiện trên UI.", null)
                    Pair(false, sentCommentContent) // Trả về thất bại nếu không xác minh được
                }
            } else {
                tikTokService.logInfo("Gửi comment thất bại (không thể nhập/click send), dọn dẹp và thử lại.",
                    context.getString(R.string.error_workflow), "Send failed")
                cleanupCommentUI() // Dọn dẹp trước khi thử lại
                delay(1500)
            }
        }

        tikTokService.logError("❌ Tác vụ bình luận thất bại sau tất cả các lần thử.", null)
        return Pair(false, null)
    }
    private suspend fun sendCommentToEditText(commentText: String): Boolean {
        var targetEditText: AccessibilityNodeInfo? = null
        try {
            tikTokService.logInfo("Đang nhập comment: '$commentText'",
                context.getString(R.string.action_commenting), "Input text")

            // --- Tìm EditText ---
            val textPatterns = listOf("Thêm bình luận", "Add comment", "bình luận", "comment")
            for (pattern in textPatterns) {
                targetEditText = tikTokService.findNodeByTextOrId(service, textSearch = pattern, className = "android.widget.EditText")
                if (targetEditText != null) {
                    tikTokService.logInfo("✅ Tìm thấy EditText theo text: '$pattern'", context.getString(R.string.preparing), "Found by text")
                    break
                }
            }
            if (targetEditText == null) {
                tikTokService.logInfo("Fallback: Tìm bất kỳ EditText editable nào", context.getString(R.string.preparing), "Fallback search")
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
                            tikTokService.logInfo("✅ Fallback tìm thấy EditText editable", context.getString(R.string.preparing), "Fallback found")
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
                tikTokService.logInfo("❌ Không tìm thấy EditText comment sau tất cả các phương pháp", context.getString(R.string.preparing), "EditText not found")
                return false
            }

            // --- Nhập và Gửi ---
            val inputSuccess = tryMultipleInputMethods(targetEditText, commentText)

            if (inputSuccess) {
                tikTokService.logInfo("✅ Nhập comment thành công", context.getString(R.string.action_commenting), "Input success")
                delay(1000L)

                val sendSuccess = clickSendButton()
                if (sendSuccess) {
                    tikTokService.logInfo("✅ Gửi comment thành công", context.getString(R.string.action_commenting), "Send success")
                    return true // Thoát với thành công
                } else {
                    tikTokService.logInfo("❌ Nhập thành công nhưng không tìm thấy nút send", context.getString(R.string.preparing), "Send button missing")
                }
            } else {
                tikTokService.logInfo("❌ Không thể nhập comment vào EditText", context.getString(R.string.preparing), "Input failed")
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
     * Tìm và click nút send comment
     */
    private suspend fun clickSendButton(): Boolean {
        // Thử tìm theo text
        val sendTexts = listOf("Send", "Gửi", "Post", "Đăng")
        for (text in sendTexts) {
            val result = tikTokService.clickNodeByTextOrId(service, textSearch = text, logTag = "SendButton")
            if (result) {
                tikTokService.logInfo("✅ Click nút send theo text thành công: $text",
                    context.getString(R.string.action_commenting), "Send text clicked")
                return true
            }
        }

        // --- FALLBACK: Tìm kiếm thông minh hơn ---
        tikTokService.logInfo("🔍 Không tìm thấy nút send theo Text. Thử tìm kiếm thông minh...",
            context.getString(R.string.preparing), "Smart send search")
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = interaction.getAllVisibleNodes(root)

            // Tìm nút send tiềm năng (thường là ImageView, clickable và nằm ở cuối màn hình)
            val potentialSendButtons = allNodes.filter {
                it.className == "android.widget.ImageView" &&
                        it.isClickable &&
                        interaction.isNodeVisible(it)
            }.sortedByDescending {
                // Ưu tiên các nút ở gần cuối màn hình bên phải
                val bounds = Rect()
                it.getBoundsInScreen(bounds)
                bounds.bottom + bounds.right
            }

            if (potentialSendButtons.isNotEmpty()) {
                tikTokService.logInfo("Tìm thấy ${potentialSendButtons.size} nút send tiềm năng. Thử click nút phù hợp nhất.",
                    context.getString(R.string.preparing), "Potential buttons found")

                // Thử click vào nút đầu tiên trong danh sách đã sắp xếp
                val bestCandidate = potentialSendButtons.first()
                val bounds = Rect()
                bestCandidate.getBoundsInScreen(bounds)

                tikTokService.logInfo("Click vào ứng viên tốt nhất: class=${bestCandidate.className}, bounds=$bounds",
                    context.getString(R.string.preparing), "Clicking best candidate")

                val clickResult = bestCandidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)

                // Cleanup
                allNodes.forEach { it.recycle() }

                if (clickResult) {
                    tikTokService.logInfo("✅ Click nút send (smart search) thành công!",
                        context.getString(R.string.action_commenting), "Smart send clicked")
                    return true
                }
            } else {
                allNodes.forEach { it.recycle() }
            }
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi tìm kiếm nút send thông minh: ${e.message}", e)
        }
        // ------------------------------------

        tikTokService.logError("❌ Không thể tìm thấy nút send sau tất cả các phương pháp.", null)
        return false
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
    /**
     * Mở comment UI đúng cách, có xử lý reset nếu bàn phím hiện lên bất thường.
     */
    private suspend fun openCommentUI(): Boolean {
        return try {
            // Yêu cầu 1: Dọn dẹp UI ngay khi bắt đầu để đảm bảo trạng thái sạch
            tikTokService.logInfo("Dọn dẹp UI phòng ngừa trước khi mở comment.", context.getString(R.string.preparing), "Preemptive Cleanup")
            cleanupCommentUI()
            delay(500) // Chờ một chút sau khi dọn dẹp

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
                        tikTokService.logInfo("Mở lại comment UI sau khi reset.", context.getString(R.string.preparing), "Re-opening UI")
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
    /**
     * Kiểm tra cụ thể có EditText comment không
     * Cải thiện: Sử dụng multiple fallback methods để detect EditText
     */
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

                        // ✅ Cải thiện: Kiểm tra EditText với nhiều method
                        if (nodeClass == "android.widget.EditText" && interaction.isNodeVisible(node)) {

                            // Method 1: Kiểm tra text content
                            val hasCommentText = nodeText.contains("Thêm bình luận", ignoreCase = true) ||
                                    nodeText.contains("Add comment", ignoreCase = true) ||
                                    nodeText.contains("bình luận", ignoreCase = true) ||
                                    nodeText.contains("comment", ignoreCase = true)

                            // Method 2: Kiểm tra content description
                            val hasCommentDesc = nodeDesc.contains("bình luận", ignoreCase = true) ||
                                    nodeDesc.contains("comment", ignoreCase = true)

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
    private suspend fun clickCommentButtonWithFallbacks(): Boolean {
        // Thử click nút comment
        var success = tikTokService.clickButtonComment(timeout = 3000L)

        if (!success) {
            // Fallback: Tìm và click theo resource ID
            success = tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "Comment",
                resourceId = "com.ss.android.ugc.trill:id/comment_btn",
                className = "android.widget.Button",
                logTag = "CommentUI"
            )
        }

        if (!success) {
            // Fallback 2: Tìm theo content description
            success = tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "bình luận",
                logTag = "CommentUI"
            )
        }
        return success
    }

    /**
     * Kiểm tra video có tắt bình luận không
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
                    val hasDisabledText = nodeText.contains("đã tắt bình luận", ignoreCase = true) ||
                            nodeText.contains("tắt bình luận", ignoreCase = true) ||
                            nodeText.contains("bình luận đã tắt", ignoreCase = true) ||
                            nodeText.contains("bình luận bị tắt", ignoreCase = true) ||
                            nodeText.contains("không thể bình luận", ignoreCase = true) ||
                            nodeText.contains("không cho phép bình luận", ignoreCase = true) ||
                            nodeText.contains("bình luận đã bị vô hiệu hóa", ignoreCase = true) ||
                            nodeText.contains("tác giả đã tắt bình luận", ignoreCase = true) ||
                            nodeText.contains("chủ video đã tắt bình luận", ignoreCase = true) ||
                            // English patterns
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
                            // Content description cũng kiểm tra
                            nodeDesc.contains("đã tắt bình luận", ignoreCase = true) ||
                            nodeDesc.contains("tắt bình luận", ignoreCase = true) ||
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
                tikTokService.logInfo("🚫 Video đã tắt comment, bỏ qua bước comment",
                    context.getString(R.string.preparing), "Skip disabled comment")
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
     * Enhanced comment UI cleanup method
     */
    private suspend fun cleanupCommentUI() {
        try {
            tikTokService.logInfo("Kiểm tra và đóng comment UI thông minh", context.getString(R.string.preparing), "Cleanup UI")

            val maxAttempts = 2
            val checkTimeout = 800L // Very short timeout

            for (attempt in 1..maxAttempts) {
                // Quick check for EditText
                val hasEditText = checkEditTextExists(checkTimeout)

                if (hasEditText) {
                    tikTokService.logInfo("Phát hiện EditText (lần $attempt/$maxAttempts). Đóng comment UI.",
                        context.getString(R.string.preparing), "Close UI $attempt")

                    // Close comment UI
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    delay(1200L) // Wait for UI to close
                } else {
                    tikTokService.logInfo("Không có EditText, comment UI đã sạch (lần $attempt).",
                        context.getString(R.string.preparing), "UI clean")
                    return // Exit early if no EditText found
                }
            }

            // Force cleanup if still has issues
            tikTokService.logInfo("Force cleanup comment UI", context.getString(R.string.preparing), "Force cleanup")
            repeat(2) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                delay(600L)
            }

        } catch (e: Exception) {
            tikTokService.logError("Error in cleanupCommentUI: ${e.message}", e)
        }
    }
    /**
     * Kiểm tra nhanh có EditText hiển thị không (để phát hiện comment UI)
     */
    private suspend fun checkEditTextExists(timeout: Long = 1000L): Boolean {
        return try {
            val root = service.rootInActiveWindow ?: return false

            // Kiểm tra nhanh có EditText không với timeout ngắn
            var hasEditText = false
            val startTime = System.currentTimeMillis()

            while (System.currentTimeMillis() - startTime < timeout) {
                try {
                    val allNodes = interaction.getAllNodes(root)

                    for (node in allNodes) {
                        if (node.getClassNameString() == "android.widget.EditText" &&
                            interaction.isNodeVisible(node)&& node.getTextString().contains("Thêm bình luận...")) {
                            hasEditText = true
                            break
                        }
                    }

                    // Cleanup nodes
                    allNodes.forEach { interaction.recycleNode(it) }

                    if (hasEditText) break

                    delay(200) // Short interval check
                } catch (e: Exception) {
                    tikTokService.logError("Error checking EditText: ${e.message}", e)
                    break
                }
            }

            interaction.recycleNode(root)
            hasEditText
        } catch (e: Exception) {
            tikTokService.logError("Error in checkEditTextExists: ${e.message}", e)
            false
        }
    }

    /**
     * Xác định có nên thực hiện một hành động dựa trên xác suất
     */
    private fun shouldPerformAction(enabled: Boolean, probability: Float, actionName: String = "Unknown"): Boolean {
        if (!enabled) {
            tikTokService.logInfo("$actionName bị tắt", context.getString(R.string.preparing), "Disabled")
            return false
        }

        val randomValue = Random.nextFloat()
        val shouldPerform = randomValue < probability

        tikTokService.logInfo("$actionName: Random=${(randomValue * 100).toInt()}%, Probability=${(probability * 100).toInt()}%, Thực hiện=${if (shouldPerform) "CÓ" else "KHÔNG"}",
            context.getString(R.string.preparing), "Check xác suất")

        return shouldPerform
    }

    /**
     * Điều hướng đến tab phù hợp dựa trên suggestion_type
     */
    private suspend fun navigateToProperTab() {
        when (config.suggestionType.lowercase()) {
            "following" -> {
                tikTokService.logInfo("Chuyển đến tab Following", context.getString(R.string.preparing), "Following tab")
                // Logic chuyển đến tab Following nếu cần
                tikTokService.clickNodeByTextOrId(service, textSearch = "Bạn bè", className = "android.widget.TextView")
                delay(2000)
            }
            "friend" -> {
                tikTokService.logInfo("Chuyển đến tab friend", context.getString(R.string.preparing), "Following tab")
                // Logic chuyển đến tab Following nếu cần
                tikTokService.clickNodeByTextOrId(service, textSearch = "Bạn bè", className = "android.widget.TextView")
                delay(2000)
            }
            else -> {
                tikTokService.logInfo("Suggestion type không xác định: ${config.suggestionType}, sử dụng mặc định",
                    context.getString(R.string.preparing), "Default tab")
            }
        }
    }
}