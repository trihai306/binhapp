package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.core.BaseAppInteraction
// import com.tencongty.autobottiktok.core.ViewTreeCache // DISABLED
import com.tencongty.autobottiktok.core.getClassNameString
import com.tencongty.autobottiktok.core.getTextString
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import kotlin.random.Random
import android.graphics.Rect

data class VideoTargetInteractionConfig(
    val name: String,
    val linkList: List<String>,

    val limitVideoFrom: Int = 1,
    val limitVideoTo: Int = Int.MAX_VALUE,

    val viewFrom: Int,
    val viewTo: Int,

    val enableFollow: Boolean,
    val followRate: Float,
    val followGapFrom: Int,
    val followGapTo: Int,

    val enableFavorite: Boolean,
    val favoriteRate: Float,
    val favoriteGapFrom: Int,
    val favoriteGapTo: Int,

    val enableRepost: Boolean,
    val repostRate: Float,
    val repostGapFrom: Int,
    val repostGapTo: Int,

    val enableEmotion: Boolean,
    val emotionRate: Float,
    val emotionGapFrom: Int,
    val emotionGapTo: Int,

    val enableComment: Boolean,
    val commentRate: Float,
    val commentGapFrom: Int,
    val commentGapTo: Int,
    val commentTag: Boolean,
    val commentTagValue: String?,
    val commentContents: List<String>,
    val commentPlaceholder: String?,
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
        if (enableEmotion) count++
        if (enableFollow) count++
        if (enableFavorite) count++
        if (enableRepost) count++
        if (enableComment) count++
        return count
    }
}
class VideoTargetInteractionWorkflow(
    private val service: AccessibilityService,
    private val config: VideoTargetInteractionConfig
) {
    private var interaction = BaseAppInteraction(service)
    private var tikTokService = TikTokBaseService(service)
    private val ctx = service.applicationContext
    private val logTag = "VideoTargetInteraction"
    private val handler = Handler(Looper.getMainLooper())

    suspend fun run(): Boolean {
        tikTokService.logInfo("[$logTag] >>> WORKFLOW STARTED with config: $config", "Start", config.name)
        tikTokService.logInfo("Bắt đầu workflow Video Target Interaction", "Khởi động", "Bắt đầu")
        showStatus(ctx.getString(R.string.preparing), config.name)
        tikTokService.logInfo("[$logTag] Bắt đầu workflow: ${config.name}", config.name)

        if (config.linkList.isEmpty()) {
            tikTokService.logError("[$logTag] Danh sách link/user trống, dừng workflow", null)
            hideStatus()
            return false
        }

        var anySuccess = false
        val totalLinks = config.linkList.size
        for ((index, link) in config.linkList.withIndex()) {
            val currentTask = "Task ${index + 1}/$totalLinks"
            tikTokService.logInfo("[$logTag] Bắt đầu $currentTask: '$link'")

            try {
                if (processSingleVideoInteraction(link, currentTask)) {
                    anySuccess = true
                }
            } catch (e: Exception) {
                tikTokService.logError("[$logTag] Lỗi không xác định khi xử lý '$link': ${e.message}", e)
            }

            if (index < totalLinks - 1) {
                tikTokService.logInfo("[$logTag] Hoàn thành '$link'. Điều hướng về Home để chuẩn bị cho tác vụ tiếp theo.")
                tikTokService.clickMenuHome()
                delay(2000)
                resetInteractionState("chuyển link/user")
            }
        }

        tikTokService.logInfo("[$logTag] Hoàn thành toàn bộ workflow. Kết quả: ${if (anySuccess) "Thành công" else "Thất bại"}", ctx.getString(R.string.action_completed))
        hideStatus()
        return anySuccess
    }

    private suspend fun processSingleVideoInteraction(url: String, taskIdentifier: String): Boolean {
        try {
            tikTokService.logInfo("[$logTag] $taskIdentifier: Mở URL video đơn", url)
            showStatus(ctx.getString(R.string.action_opening), "Video URL")

            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            
            // Chờ video tải xong một cách thông minh
            try {
                if (!tikTokService.waitForVideoPage()) {
                    tikTokService.logError("[$logTag] Không thể tải video từ URL: $url. Bỏ qua.", null)
                    resetInteractionState("lỗi tải video")
                    return false
                }
            } catch (e: IllegalStateException) {
                // Xử lý lỗi "Already in the pool!" một cách nhẹ nhàng
                tikTokService.logError("[$logTag] Lỗi khi chờ trang video (có thể do recycle node): ${e.message}. Tạm thời bỏ qua và tiếp tục.", e)
                // Coi như trang đã tải xong và tiếp tục, nhưng có thể gặp lỗi sau đó.
            }


            val watchMs = Random.nextLong(config.viewFrom * 1000L, config.viewTo * 1000L + 1)
            tikTokService.logInfo("[$logTag] Xem trong ${watchMs / 1000}s", ctx.getString(R.string.action_watching))
            delay(watchMs)

            // Làm mới trạng thái ngay trước khi tương tác để đảm bảo các node là mới nhất
            resetInteractionState("trước khi tương tác video")

            val interactionSuccess = processInteractions()
            if (!interactionSuccess) {
                tikTokService.logInfo("[$logTag] Tương tác với video $url thất bại.")
            }
            cleanupCommentUI()
            delay(1000)
            return interactionSuccess
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Lỗi khi xử lý URL video $url", e)
            return false
        }
    }

    private suspend fun processInteractions(): Boolean {
        var successCount = 0
        var failCount = 0
        val enabledActions = config.countEnabledActions()

        if (enabledActions == 0) {
            tikTokService.logInfo("[$logTag] Không có hành động nào được bật, bỏ qua video",
                ctx.getString(R.string.action_watching), "Không có action")
            return true
        }

        try {
            val interactionTasks = mutableListOf<suspend () -> Unit>()

            // 1. Tác vụ Thích video
            interactionTasks.add {
                if (shouldPerformAction(config.enableEmotion, config.emotionRate, "LIKE VIDEO")) {
                    val delayMs = Random.nextInt(config.emotionGapFrom, config.emotionGapTo + 1) * 1000L
                    tikTokService.logInfo("[$logTag] Sẽ thích video sau ${delayMs/1000} giây", ctx.getString(R.string.preparing), "Chuẩn bị thả tim")
                    showToast("Chuẩn bị thả tim...")
                    delay(delayMs)

                    val result = executeWithRetry(
                        action = { tikTokService.clickButtonLike() },
                        actionName = "thích video"
                    )

                    if (result) {
                        successCount++
                        tikTokService.logInfo("[$logTag] Đã thích video thành công", ctx.getString(R.string.action_liking), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logError("[$logTag] Không thể thích video sau các lần thử", null)
                    }
                    delay(Random.nextLong(800, 1500))
                }
            }

            // 2. Tác vụ Theo dõi tài khoản
            interactionTasks.add {
                if (shouldPerformAction(config.enableFollow, config.followRate, "FOLLOW USER")) {
                    val delayMs = Random.nextInt(config.followGapFrom, config.followGapTo + 1) * 1000L
                    tikTokService.logInfo("[$logTag] Sẽ theo dõi tài khoản sau ${delayMs/1000} giây", ctx.getString(R.string.preparing), "Chuẩn bị theo dõi")
                    showToast("Chuẩn bị theo dõi...")
                    delay(delayMs)

                    val result = executeWithRetry(
                        action = { tikTokService.clickButtonFollow() },
                        actionName = "theo dõi tài khoản"
                    )

                    if (result) {
                        successCount++
                        tikTokService.logInfo("[$logTag] Đã theo dõi tài khoản thành công", ctx.getString(R.string.action_following), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logError("[$logTag] Không thể theo dõi tài khoản sau các lần thử", null)
                    }
                    delay(Random.nextLong(800, 1500))
                }
            }

            // 3. Tác vụ Lưu video
            interactionTasks.add {
                if (shouldPerformAction(config.enableFavorite, config.favoriteRate, "SAVE VIDEO")) {
                    val delayMs = Random.nextInt(config.favoriteGapFrom, config.favoriteGapTo + 1) * 1000L
                    tikTokService.logInfo("[$logTag] Sẽ lưu video sau ${delayMs/1000} giây", ctx.getString(R.string.preparing), "Chuẩn bị lưu")
                    showToast("Chuẩn bị lưu video...")
                    delay(delayMs)

                    val result = executeWithRetry(
                        action = { tikTokService.clickButtonSave() },
                        actionName = "lưu video"
                    )

                    if (result) {
                        successCount++
                        tikTokService.logInfo("[$logTag] Đã lưu video thành công", ctx.getString(R.string.action_favoriting), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logError("[$logTag] Không thể lưu video sau các lần thử", null)
                    }
                    delay(Random.nextLong(800, 1500))
                }
            }

            // 4. Tác vụ Repost video
            interactionTasks.add {
                if (shouldPerformAction(config.enableRepost, config.repostRate, "REPOST VIDEO")) {
                    val delayMs = Random.nextInt(config.repostGapFrom, config.repostGapTo + 1) * 1000L
                    tikTokService.logInfo("[$logTag] Sẽ repost video sau ${delayMs/1000} giây", ctx.getString(R.string.preparing), "Chuẩn bị repost")
                    showToast("Chuẩn bị repost...")
                    delay(delayMs)

                    val result = performRepostWithCleanup()
                    if(result){
                        val checkRepost = tikTokService.clickNodeByTextOrId(service,"Đăng lại để giới thiệu bài đăng này cho người khác", searchMatchText = true, clickToNode = false)
                        if(checkRepost){
                            tikTokService.clickNodeByTextOrId(service, textSearch = "OK", searchMatchText = true)
                        }
                    }
                    if (result) {
                        successCount++
                        tikTokService.logInfo("[$logTag] Đã repost video thành công", ctx.getString(R.string.action_completed), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logInfo("[$logTag] Hành động repost không thực hiện được (ví dụ: không có nút). Bỏ qua.", ctx.getString(R.string.action_watching), "Repost skipped")
                    }

                    delay(Random.nextLong(800, 1500))
                }
            }

            // 5. Tác vụ Bình luận video
            interactionTasks.add {
                if (shouldPerformAction(config.enableComment, config.commentRate, "COMMENT VIDEO")) {
                    tikTokService.logInfo("[$logTag] 🎯 Comment condition met - kiểm tra video có tắt comment không", ctx.getString(R.string.preparing), "Check comment status")

                    if (isCommentDisabled()) {
                        tikTokService.logInfo("[$logTag] 🚫 Video đã tắt comment, bỏ qua bước comment", ctx.getString(R.string.preparing), "Skip disabled comment")
                        showToast("Video đã tắt bình luận")
                    } else if (config.commentContents.isEmpty()) {
                        tikTokService.logInfo("[$logTag] ❌ Danh sách comment rỗng, bỏ qua comment cho video này", ctx.getString(R.string.preparing), "Skip empty comment")
                        showToast("Danh sách bình luận rỗng")
                    } else {
                        val finalCommentList = config.commentContents

                        val delayMs = Random.nextInt(config.commentGapFrom, config.commentGapTo + 1) * 1000L
                        tikTokService.logInfo("[$logTag] Sẽ bình luận sau ${delayMs/1000} giây", ctx.getString(R.string.preparing), "Chuẩn bị bình luận")
                        showToast("Chuẩn bị bình luận...")
                        delay(delayMs)

                        val finalCommentTag = if (config.commentTag && !config.commentTagValue.isNullOrBlank()) config.commentTagValue else null

                        val result = performCommentAction(finalCommentList, finalCommentTag)

                        if (result.first) {
                            successCount++
                            val tagInfo = if (finalCommentTag != null) " (tag: $finalCommentTag)" else ""
                            val actualComment = result.second ?: "unknown"
                            tikTokService.logInfo("[$logTag] ✅ Đã bình luận thành công: '$actualComment'$tagInfo", ctx.getString(R.string.action_commenting), "Hoàn thành")
                        } else {
                            failCount++
                            tikTokService.logError("[$logTag] Không thể bình luận sau 3 lần thử", null)
                        }
                        delay(Random.nextLong(800, 1500))
                    }
                }
            }

            // Xáo trộn thứ tự các tác vụ
            interactionTasks.shuffle()
            tikTokService.logInfo("[$logTag] Thứ tự tương tác đã được xáo trộn ngẫu nhiên.", ctx.getString(R.string.preparing), "Randomized actions")

            // Thực hiện các tác vụ theo thứ tự ngẫu nhiên
            for (task in interactionTasks) {
                task.invoke()
            }

        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Lỗi khi thực hiện tương tác với video", e)
            return false // Return false khi có exception
        }

        // Đánh giá kết quả tương tác
        val successRate = if (enabledActions > 0) successCount.toFloat() / enabledActions else 1.0f

        tikTokService.logInfo("[$logTag] Kết quả tương tác: $successCount/$enabledActions thành công (${(successRate * 100).toInt()}%)",
            ctx.getString(R.string.action_completed), "Hoàn thành tương tác")

        if (successRate < 0.3f && enabledActions > 1) {
            tikTokService.logInfo("[$logTag] Tỷ lệ thành công quá thấp (${(successRate * 100).toInt()}%), bỏ qua video này",
                ctx.getString(R.string.error_workflow), "Bỏ qua video")
            return false
        }

        if (successCount == 0 && enabledActions > 0) {
            tikTokService.logInfo("[$logTag] Không có tương tác nào thành công, bỏ qua video này",
                ctx.getString(R.string.error_workflow), "Bỏ qua video")
            return false
        }

        return true
    }

    private suspend fun resetInteractionState(reason: String) {
        tikTokService.logInfo("[$logTag] 🔄 Bắt đầu làm mới trạng thái tương tác ($reason)...", ctx.getString(R.string.preparing), "Reset state")

        // Clear our custom cache
        // ViewTreeCache.clearCache() // DISABLED

        // Re-initialize services to ensure they don't hold stale references, especially the interaction helper
        interaction = BaseAppInteraction(service)
        tikTokService = TikTokBaseService(service)

        // Attempt to recycle all known nodes from the current view tree to encourage a full refresh from the OS
        val root = service.rootInActiveWindow
        if (root != null) {
            val allNodes = interaction.getAllNodes(root)
            tikTokService.logInfo("[$logTag] Thu hồi ${allNodes.size} node con và node gốc.", "Resetting", "Recycling nodes")
            allNodes.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)
        } else {
            tikTokService.logInfo("[$logTag] Root window là null, không thể thu hồi node.", "Resetting", "No root")
        }

        // A crucial delay to allow the accessibility service to process the changes and provide a new, fresh node tree.
        delay(1500) // Increased from 500ms to 1500ms for more stability

        tikTokService.logInfo("[$logTag] ✅ Làm mới trạng thái hoàn tất.", ctx.getString(R.string.preparing), "Reset Done")
    }

    private fun shouldPerformAction(enabled: Boolean, probability: Float, actionName: String = "Unknown"): Boolean {
        if (!enabled) {
            return false
        }

        val randomValue = Random.nextFloat()
        val shouldPerform = randomValue < probability

        tikTokService.logInfo("[$logTag] $actionName: Random=${(randomValue * 100).toInt()}%, Probability=${(probability * 100).toInt()}%, Thực hiện=${if (shouldPerform) "CÓ" else "KHÔNG"}",
            ctx.getString(R.string.preparing), "Check xác suất")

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
                tikTokService.logInfo("[$logTag] Thực hiện $actionName (lần $attempt/$totalAttempts)",
                    ctx.getString(R.string.preparing), "Thử $actionName #$attempt")

                val result = action()
                if (result) {
                    tikTokService.logInfo("[$logTag] $actionName thành công ở lần $attempt",
                        ctx.getString(R.string.action_completed), "Thành công")
                    return true
                } else {
                    tikTokService.logInfo("[$logTag] $actionName thất bại ở lần $attempt",
                        ctx.getString(R.string.error_workflow), "Thất bại #$attempt")
                }
            } catch (e: Exception) {
                tikTokService.logError("[$logTag] Lỗi khi thực hiện $actionName lần $attempt: ${e.message}", e)
            }

            attempt++

            if (attempt <= totalAttempts) {
                val retryDelay = Random.nextLong(1000, 2000)
                tikTokService.logInfo("[$logTag] Chờ ${retryDelay/1000}s trước khi thử lại $actionName",
                    ctx.getString(R.string.preparing), "Delay retry")
                delay(retryDelay)
            }
        }

        tikTokService.logError("[$logTag] $actionName thất bại sau $totalAttempts lần thử", null)
        return false
    }

    private suspend fun performRepostWithCleanup(): Boolean {
        try {
            tikTokService.logInfo("Đang thực hiện repost video", ctx.getString(R.string.preparing), "Repost action")

            val result = tikTokService.clickRepostInShareMenu()

            if (result) {
                tikTokService.logInfo("Repost thành công", ctx.getString(R.string.action_completed), "Repost OK")
                return true
            } else {
                tikTokService.logInfo("Repost thất bại, đang cleanup UI", ctx.getString(R.string.error_workflow), "Repost fail")

                // Cleanup: Click vào giữa màn hình để đóng share menu
                val displayMetrics = service.resources.displayMetrics
                val centerX = displayMetrics.widthPixels / 2f
                val centerY = displayMetrics.heightPixels / 2f

                tikTokService.logInfo("Click vào giữa màn hình để đóng menu ($centerX, $centerY)",
                    ctx.getString(R.string.preparing), "Close menu")

                tikTokService.interaction.clickAtPositionNonBlocking(centerX, centerY, 200) {}
                delay(Random.nextLong(1000, 1500)) // Đợi UI đóng

                // Thêm 1 lần nữa để chắc chắn
                tikTokService.interaction.clickAtPositionNonBlocking(centerX, centerY, 200) {}
                delay(Random.nextLong(500, 800))

                tikTokService.logInfo("Đã cleanup UI sau repost fail", ctx.getString(R.string.preparing), "Cleanup done")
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

    private suspend fun checkCommentEditTextExists(timeout: Long = 2000L): Boolean {
        try {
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
                                tikTokService.logInfo("[$logTag] ✅ Phát hiện EditText comment: text='$nodeText', desc='$nodeDesc', id='$nodeId'",
                                    ctx.getString(R.string.preparing), "Found comment box")
                                hasCommentEditText = true
                                break
                            } else if (nodeClass == "android.widget.EditText") {
                                // Debug log tất cả EditText để troubleshoot
                                tikTokService.logInfo("[$logTag] DEBUG: EditText khác: text='$nodeText', desc='$nodeDesc', id='$nodeId'",
                                    ctx.getString(R.string.preparing), "Other EditText")
                            }
                        }
                    }

                    // Cleanup nodes
                    allNodes.forEach { interaction.recycleNode(it) }

                    if (hasCommentEditText) break

                    delay(300) // Check interval
                } catch (e: Exception) {
                    tikTokService.logError("[$logTag] Error checking comment EditText: ${e.message}", e)
                    break
                }
            }

            // Recycle the root node only after the loop is done
            if (root.parent != null) { // Check if it's still valid before recycling
                interaction.recycleNode(root)
            }


            tikTokService.logInfo("[$logTag] Kết quả kiểm tra comment EditText: $hasCommentEditText",
                ctx.getString(R.string.preparing), "Check result")

            return hasCommentEditText
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Error in checkCommentEditTextExists: ${e.message}", e)
            return false
        }
    }

    private suspend fun performCommentAction(
        commentList: List<String>,
        commentTag: String?
    ): Pair<Boolean, String?> {
        for (attempt in 1..3) {
            tikTokService.logInfo("[$logTag] 🔄 Thử comment lần ${attempt + 1}/3",
                ctx.getString(R.string.preparing), "Comment attempt ${attempt + 1}")

            val selectedComment = commentList.random()
            val fullCommentContent = if (commentTag != null) {
                "$selectedComment $commentTag"
            } else {
                selectedComment
            }
            val sentCommentContent = fullCommentContent.trim()

            tikTokService.logInfo("[$logTag] 📝 Sẽ gửi comment: '$sentCommentContent'",
                ctx.getString(R.string.preparing), "Prepare comment")

            // Bước 1: Mở comment UI đúng cách
            if (!openCommentUI()) {
                tikTokService.logInfo("[$logTag] ❌ Không thể mở comment UI, dọn dẹp và thử lại.",
                    ctx.getString(R.string.error_workflow), "UI open failed")
                cleanupCommentUI()
                delay(1500)
                continue // Bỏ qua lần thử này, chuyển sang lần tiếp theo
            }

            // Bước 2: Gửi comment (nhập và click send)
            val sendAttemptSuccess = sendCommentToEditText(sentCommentContent)

            // Bước 3: Xác thực và trả về kết quả ngay lập tức
            if (sendAttemptSuccess) {
                tikTokService.logInfo("[$logTag] ✅ Đã gửi comment, đang xác thực sự xuất hiện trong UI...",
                    ctx.getString(R.string.action_commenting), "Verifying comment")
                delay(2500) // Đợi UI cập nhật

                val verificationSuccess = checkCommentAppearedInUI(sentCommentContent, timeout = 4000L)

                // Luôn dọn dẹp UI sau khi đã gửi và kiểm tra
                tikTokService.logInfo("[$logTag] Thực hiện dọn dẹp UI sau khi kiểm tra.", ctx.getString(R.string.preparing), "Post-Verification Cleanup")
                cleanupCommentUI()


                return if (verificationSuccess) {
                    tikTokService.logInfo("[$logTag] ✅ Xác thực thành công! Comment đã được đăng.",
                        ctx.getString(R.string.action_commenting), "Comment verified")
                    
                    // Kiểm tra xem có cần xóa comment sau khi hoàn thành không
                    if (config.deleteCommentAfterDone) {
                        tikTokService.logInfo("[$logTag] 🗑️ Cần xóa comment sau khi hoàn thành, đang thực hiện...", ctx.getString(R.string.action_commenting), "Delete comment")
                        
                        // Gọi API để xóa comment
                        val deleteSuccess = tikTokService.deleteCommentAfterPosting(sentCommentContent, config.contentGroupId, config.bearerToken)
                        if (deleteSuccess) {
                            tikTokService.logInfo("[$logTag] ✅ Đã xóa comment thành công: '$sentCommentContent'", ctx.getString(R.string.action_commenting), "Comment deleted")
                        } else {
                            tikTokService.logInfo("[$logTag] ⚠️ Không thể xóa comment: '$sentCommentContent'", ctx.getString(R.string.action_commenting), "Delete failed")
                        }
                    }
                    
                    Pair(true, sentCommentContent)
                } else {
                    tikTokService.logInfo("[$logTag] ❌ Không thể xác thực comment trong UI. Coi như thất bại và không thử lại.",
                        ctx.getString(R.string.error_workflow), "Verification failed")
                    Pair(false, sentCommentContent)
                }
            } else {
                tikTokService.logInfo("[$logTag] Gửi comment thất bại (không thể nhập/click send), dọn dẹp và thử lại.",
                    ctx.getString(R.string.error_workflow), "Send failed")
                cleanupCommentUI() // Dọn dẹp trước khi thử lại
            }

            // Delay trước khi thử lại
            if (attempt < 2) {
                delay(1500)
            }
        }

        tikTokService.logError("[$logTag] ❌ Tác vụ bình luận thất bại sau tất cả các lần thử.", null)
        cleanupCommentUI() // Dọn dẹp cuối cùng
        return Pair(false, null)
    }

    private suspend fun openCommentUI(): Boolean {
        try {
            // Yêu cầu 1: Dọn dẹp UI ngay khi bắt đầu để đảm bảo trạng thái sạch
            tikTokService.logInfo("[$logTag] Dọn dẹp UI phòng ngừa trước khi mở comment.", ctx.getString(R.string.preparing), "Preemptive Cleanup")
            cleanupCommentUI()
            delay(500) // Chờ một chút sau khi dọn dẹp

            tikTokService.logInfo("[$logTag] Đang mở comment UI",
                ctx.getString(R.string.preparing), "Open comment UI")

            // Lần 1: Mở comment UI
            var success = clickCommentButtonWithFallbacks()

            if (success) {
                // Đợi comment UI xuất hiện
                delay(1500L)

                val hasEditText = checkCommentEditTextExists(timeout = 2000L)
                if (hasEditText) {
                    tikTokService.logInfo("[$logTag] ✅ Comment UI đã mở (lần 1)",
                        ctx.getString(R.string.action_commenting), "UI opened")

                    // Kiểm tra trạng thái bàn phím
                    if (tikTokService.isKeyboardVisible()) {
                        tikTokService.logInfo("[$logTag] ⌨️ Bàn phím đã hiện, thực hiện back để reset UI.", "Debug Keyboard", "Resetting UI")

                        // Nhấn back để đóng bàn phím và UI
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                        delay(1500L) // Chờ UI ổn định

                        // Lần 2: Mở lại comment UI
                        tikTokService.logInfo("[$logTag] Mở lại comment UI sau khi reset.", ctx.getString(R.string.preparing), "Re-opening UI")
                        success = clickCommentButtonWithFallbacks()

                        if (success) {
                            delay(1500L)
                            val hasEditTextAfterReset = checkCommentEditTextExists(timeout = 2000L)
                            if (hasEditTextAfterReset) {
                                tikTokService.logInfo("[$logTag] ✅ Mở lại comment UI thành công.", ctx.getString(R.string.action_commenting), "Re-opened OK")
                                return true
                            } else {
                                tikTokService.logInfo("[$logTag] ❌ Mở lại comment UI thất bại (không tìm thấy EditText).", ctx.getString(R.string.error_workflow), "Re-open failed")
                                return false
                            }
                        } else {
                             tikTokService.logInfo("[$logTag] ❌ Không thể click lại nút comment sau khi reset.", ctx.getString(R.string.error_workflow), "Re-click failed")
                            return false
                        }

                    } else {
                        tikTokService.logInfo("[$logTag] ✅ Comment UI mở, bàn phím không hiện. Tiếp tục.", "Debug Keyboard", "Keyboard Not Visible")
                        return true
                    }
                } else {
                    tikTokService.logInfo("[$logTag] ❌ Click comment thành công nhưng EditText không xuất hiện.",
                        ctx.getString(R.string.preparing), "EditText missing")
                }
            } else {
                tikTokService.logInfo("[$logTag] ❌ Không thể click nút comment",
                    ctx.getString(R.string.preparing), "Click failed")
            }

            return false
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Lỗi khi mở comment UI: ${e.message}", e)
            return false
        }
    }

    private suspend fun sendCommentToEditText(commentText: String): Boolean {
        var targetEditText: AccessibilityNodeInfo? = null
        var rootNodeForFallback: AccessibilityNodeInfo? = null
        try {
            tikTokService.logInfo("[$logTag] Đang nhập comment: '$commentText'",
                ctx.getString(R.string.action_commenting), "Input text")

            // --- Tìm EditText ---
            val textPatterns = listOf("Thêm bình luận", "Add comment", "bình luận", "comment")
            for (pattern in textPatterns) {
                targetEditText = tikTokService.findNodeByTextOrId(service, textSearch = pattern, className = "android.widget.EditText")
                if (targetEditText != null) {
                    tikTokService.logInfo("[$logTag] ✅ Tìm thấy EditText theo text: '$pattern'", ctx.getString(R.string.preparing), "Found by text")
                    break
                }
            }
            if (targetEditText == null) {
                tikTokService.logInfo("[$logTag] Fallback: Tìm bất kỳ EditText editable nào", ctx.getString(R.string.preparing), "Fallback search")
                rootNodeForFallback = service.rootInActiveWindow
                if (rootNodeForFallback != null) {
                    val allNodes = interaction.getAllNodes(rootNodeForFallback)
                    targetEditText = allNodes.find {
                        it.getClassNameString() == "android.widget.EditText" &&
                                interaction.isNodeVisible(it) &&
                                it.isEditable
                    }
                    if (targetEditText != null) {
                        tikTokService.logInfo("[$logTag] ✅ Fallback tìm thấy EditText editable", ctx.getString(R.string.preparing), "Fallback found")
                    }
                    // Chỉ thu hồi các node không cần thiết, giữ lại root và target
                    val nodesToRecycle = allNodes.filter { it != targetEditText && it != rootNodeForFallback }
                    nodesToRecycle.forEach { interaction.recycleNode(it) }
                }
            }

            if (targetEditText == null) {
                tikTokService.logInfo("[$logTag] ❌ Không tìm thấy EditText comment sau tất cả các phương pháp", ctx.getString(R.string.preparing), "EditText not found")
                return false
            }

            // --- Nhập và Gửi ---
            val inputSuccess = tryMultipleInputMethods(targetEditText, commentText)

            if (inputSuccess) {
                tikTokService.logInfo("[$logTag] ✅ Nhập comment thành công", ctx.getString(R.string.action_commenting), "Input success")
                delay(1000L)

                val sendSuccess = clickSendButton()
                if (sendSuccess) {
                    tikTokService.logInfo("[$logTag] ✅ Gửi comment thành công", ctx.getString(R.string.action_commenting), "Send success")
                    return true // Thoát với thành công
                } else {
                    tikTokService.logInfo("[$logTag] ❌ Nhập thành công nhưng không tìm thấy nút send", ctx.getString(R.string.preparing), "Send button missing")
                }
            } else {
                tikTokService.logInfo("[$logTag] ❌ Không thể nhập comment vào EditText", ctx.getString(R.string.preparing), "Input failed")
            }

            return false // Các trường hợp thất bại khác
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Lỗi khi gửi comment: ${e.message}", e)
            return false
        } finally {
            try {
                // Nếu fallback được sử dụng, thu hồi root sẽ thu hồi luôn cả targetEditText
                if (rootNodeForFallback != null) {
                    rootNodeForFallback.recycle()
                } else if (targetEditText != null) {
                    // Nếu chỉ tìm thấy targetEditText (không qua fallback), chỉ thu hồi nó
                    targetEditText.recycle()
                }
            } catch (e: IllegalStateException) {
                tikTokService.logInfo("[$logTag] Info: EditText node có thể đã được recycle.", "Debug Recycle", "Node already gone")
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
        var success = false
        try {
            // Clear text cũ
            val clearArgs = Bundle()
            clearArgs.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
            delay(300)

            // Set text mới
            val setArgs = Bundle()
            setArgs.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)) {
                tikTokService.logInfo("[$logTag] ✅ Clear và set text thành công",
                    ctx.getString(R.string.action_commenting), "Method 1 OK")
                success = true
            }
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] ❌ Lỗi tryClearAndSetText: ${e.message}", e)
            success = false
        }
        return success
    }

    private suspend fun tryClickFocusAndSetText(node: AccessibilityNodeInfo, text: String): Boolean {
        var success = false
        try {
            // Click vào EditText
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            delay(500)

            // Focus
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            delay(300)

            // Set text
            val args = Bundle()
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                tikTokService.logInfo("[$logTag] ✅ Click, focus và set text thành công",
                    ctx.getString(R.string.action_commenting), "Method 2 OK")
                success = true
            }
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] ❌ Lỗi tryClickFocusAndSetText: ${e.message}", e)
            success = false
        }
        return success
    }

    private suspend fun clickSendButton(): Boolean {
        // Thử tìm theo text
        val sendTexts = listOf("Send", "Gửi", "Post", "Đăng")
        for (text in sendTexts) {
            val result = tikTokService.clickNodeByTextOrId(service, textSearch = text, logTag = "SendButton")
            if (result) {
                tikTokService.logInfo("[$logTag] ✅ Click nút send theo text thành công: $text",
                    ctx.getString(R.string.action_commenting), "Send text clicked")
                return true
            }
        }

        // --- FALLBACK: Tìm kiếm thông minh hơn ---
        tikTokService.logInfo("[$logTag] 🔍 Không tìm thấy nút send theo Text. Thử tìm kiếm thông minh...",
            ctx.getString(R.string.preparing), "Smart send search")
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
                tikTokService.logInfo("[$logTag] Tìm thấy ${potentialSendButtons.size} nút send tiềm năng. Thử click nút phù hợp nhất.",
                    ctx.getString(R.string.preparing), "Potential buttons found")

                // Thử click vào nút đầu tiên trong danh sách đã sắp xếp
                val bestCandidate = potentialSendButtons.first()
                val bounds = Rect()
                bestCandidate.getBoundsInScreen(bounds)

                tikTokService.logInfo("[$logTag] Click vào ứng viên tốt nhất: class=${bestCandidate.className}, bounds=$bounds",
                    ctx.getString(R.string.preparing), "Clicking best candidate")

                val clickResult = bestCandidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)

                // Cleanup
                allNodes.forEach { it.recycle() }

                if (clickResult) {
                    tikTokService.logInfo("[$logTag] ✅ Click nút send (smart search) thành công!",
                        ctx.getString(R.string.action_commenting), "Smart send clicked")
                    return true
                }
            } else {
                allNodes.forEach { it.recycle() }
            }
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Lỗi khi tìm kiếm nút send thông minh: ${e.message}", e)
        }
        // ------------------------------------

        tikTokService.logError("[$logTag] ❌ Không thể tìm thấy nút send sau tất cả các phương pháp.", null)
        return false
    }

    private suspend fun isCommentDisabled(): Boolean {
        var isDisabled = false
        try {
            val root = service.rootInActiveWindow
            if (root == null) {
                return false
            }

            tikTokService.logInfo("[$logTag] 🔍 Kiểm tra video có tắt comment không...",
                ctx.getString(R.string.preparing), "Check comment disabled")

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
                        tikTokService.logInfo("[$logTag] 🚫 Phát hiện video đã tắt comment: '$nodeText'",
                            ctx.getString(R.string.preparing), "Comment disabled detected")
                        isDisabled = true
                        break
                    }
                }
            }

            // Cleanup nodes
            allNodes.forEach { interaction.recycleNode(it) }
            // interaction.recycleNode(root) // Lỗi, root đã được recycle trong allNodes

            if (isDisabled) {
                tikTokService.logInfo("[$logTag] 🚫 Video đã tắt comment, bỏ qua bước comment",
                    ctx.getString(R.string.preparing), "Skip disabled comment")
            } else {
                tikTokService.logInfo("[$logTag] ✅ Video cho phép comment, tiếp tục",
                    ctx.getString(R.string.preparing), "Comment allowed")
            }
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Lỗi khi kiểm tra comment disabled: ${e.message}", e)
            isDisabled = false // Nếu lỗi thì coi như không tắt comment
        }
        return isDisabled
    }

    private suspend fun cleanupCommentUI() {
        try {
            tikTokService.logInfo("[$logTag] Bắt đầu dọn dẹp và xác minh thoát khỏi UI bình luận.", ctx.getString(R.string.preparing), "Force-Exiting UI")

            val maxAttempts = 3

            for (attempt in 1..maxAttempts) {
                // Kiểm tra xem EditText hoặc nút Gửi có còn tồn tại không
                var hasEditText = checkCommentEditTextExists(timeout = 1000L)
                var hasSendButton = isSendButtonVisible()

                if (hasEditText || hasSendButton) {
                    tikTokService.logInfo("[$logTag] Giao diện bình luận vẫn còn mở (lần $attempt/$maxAttempts). Nhấn BACK.",
                        ctx.getString(R.string.preparing), "Forcing BACK ($attempt)")

                    // Nhấn BACK để đóng
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    delay(Random.nextLong(1500, 2000)) // Đợi UI đóng và ổn định

                    // Xác minh lại ngay sau khi nhấn BACK
                    hasEditText = checkCommentEditTextExists(timeout = 500L)
                    hasSendButton = isSendButtonVisible()
                    if (hasEditText || hasSendButton) {
                        tikTokService.logInfo("[$logTag] ⚠️ Xác minh: Giao diện bình luận VẪN CÒN sau khi nhấn BACK.", ctx.getString(R.string.error_workflow), "BACK Verify Fail")
                    } else {
                        tikTokService.logInfo("[$logTag] ✅ Xác minh: Giao diện bình luận đã đóng sau khi nhấn BACK.", ctx.getString(R.string.action_completed), "BACK Verify OK")
                        break // Thoát vòng lặp vì đã sạch
                    }
                } else {
                    tikTokService.logInfo("[$logTag] ✅ Giao diện bình luận đã được đóng thành công.",
                        ctx.getString(R.string.preparing), "UI Cleaned")
                    break // Thoát vòng lặp vì đã sạch
                }
            }

            // Click vào giữa màn hình để đảm bảo focus đã quay về video
            val displayMetrics = service.resources.displayMetrics
            val centerX = displayMetrics.widthPixels / 2f
            val centerY = displayMetrics.heightPixels / 2f
            tikTokService.interaction.clickAtPositionNonBlocking(centerX, centerY, 150) {}
            delay(500)

        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Lỗi trong quá trình dọn dẹp UI bình luận: ${e.message}", e)
        }
    }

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
                        tikTokService.logInfo("[$logTag] Phát hiện nút gửi đang hiển thị: '$nodeText'", ctx.getString(R.string.preparing), "Send button check")
                        found = true
                        break
                    }
                }
            }

            allNodes.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)
            return found
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Lỗi khi kiểm tra nút gửi: ${e.message}", e)
            return false
        }
    }

    private suspend fun checkCommentAppearedInUI(commentContent: String, timeout: Long = 3000L): Boolean {
        return try {
            val root = service.rootInActiveWindow ?: return false

            // Làm sạch nội dung để so sánh (loại bỏ emoji, space thừa)
            val cleanCommentContent = commentContent.trim()

            tikTokService.logInfo("[$logTag] Bắt đầu tìm kiếm comment trong UI: '$cleanCommentContent'",
                ctx.getString(R.string.preparing), "Search comment")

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
                                tikTokService.logInfo("[$logTag] DEBUG: Quét thấy text: '$cleanNodeText' (class: ${node.className})",
                                    ctx.getString(R.string.preparing), "Scanning text")
                            }

                            // Chỉ cần nội dung trên UI chứa comment của mình là đủ
                            // Ví dụ: UI có thể hiển thị "Tên Của Bạn: Hay quá!"
                            // và comment của mình là "Hay quá!"
                            if (cleanNodeText.contains(cleanCommentContent, ignoreCase = true)) {

                                tikTokService.logInfo("[$logTag] ✅ Tìm thấy comment trong element: class=${node.className}, text='$cleanNodeText'",
                                    ctx.getString(R.string.action_commenting), "Comment found")
                                commentFound = true
                                // Không recycle node ở đây vì vòng lặp sẽ làm
                                break // Thoát vòng lặp for khi đã tìm thấy
                            }
                        }
                    }

                    // Cleanup nodes
                    allNodes.forEach { interaction.recycleNode(it) }

                    if (commentFound) break // Thoát vòng lặp while khi đã tìm thấy

                    delay(500) // Check interval
                } catch (e: Exception) {
                    tikTokService.logError("[$logTag] Lỗi khi quét UI tìm comment: ${e.message}", e)
                    break
                }
            }
             // Recycle root ở đây, sau khi vòng lặp kết thúc
            if (root.parent != null) {
                interaction.recycleNode(root)
            }


            val resultText = if (commentFound) "ĐÃ TÌM THẤY" else "KHÔNG TÌM THẤY"
            val searchTime = System.currentTimeMillis() - startTime
            tikTokService.logInfo("[$logTag] Kết quả tìm comment '$cleanCommentContent': $resultText (trong ${searchTime}ms)",
                ctx.getString(R.string.preparing), "Search result")

            if (!commentFound) {
                tikTokService.logInfo("[$logTag] ❌ Không tìm thấy comment '$cleanCommentContent' trong UI sau ${searchTime}ms. Có thể comment chưa được hiển thị hoặc bị ẩn.",
                    ctx.getString(R.string.error_workflow), "Comment not found")
            }

            commentFound
        } catch (e: Exception) {
            tikTokService.logError("[$logTag] Lỗi nghiêm trọng trong checkCommentAppearedInUI: ${e.message}", e)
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

    private fun showToast(message: String) {
        handler.post {
            Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showStatus(status: String, details: String = "") {
        WorkflowOverlayService.updateStatus(ctx, status, details)
    }

    private fun hideStatus() {
        WorkflowOverlayService.hideOverlay(ctx)
    }

}
