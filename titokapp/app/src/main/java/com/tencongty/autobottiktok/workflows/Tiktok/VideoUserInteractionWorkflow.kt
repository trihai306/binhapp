package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.content.Context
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
// import com.tencongty.autobottiktok.core.ViewTreeCache // DISABLED

/**
 * Cấu hình tương tác video theo User
 */
data class VideoUserInteractionConfig(
    // Bật / tắt toàn bộ workflow
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Tương tác video theo User",

    // Danh sách User target
    val danhSachUser: List<String> = emptyList(),

    // Giới hạn số video tương tác (ưu tiên)
    val minVideoLimit: Int = 1,
    val maxVideoLimit: Int = 2,

    // Giới hạn tổng thời gian tương tác video (tùy chọn nếu không dùng giới hạn số video)
    val maxInteractionTime: Int = 300, // giây

    // Thời gian xem video mỗi lần
    val minWatchTime: Int = 3,
    val maxWatchTime: Int = 5,

    // Thả cảm xúc (Like)
    val likeEnabled: Boolean = true,
    val likeProbability: Float = 1.0f,
    val likeDelayMin: Int = 1,
    val likeDelayMax: Int = 3,

    // Theo dõi (Follow)
    val followEnabled: Boolean = true,
    val followProbability: Float = 1.0f,
    val followDelayMin: Int = 1,
    val followDelayMax: Int = 3,

    // Thêm vào yêu thích (Favorite)
    val favoriteEnabled: Boolean = true,
    val favoriteProbability: Float = 1.0f,
    val favoriteDelayMin: Int = 1,
    val favoriteDelayMax: Int = 3,

    // Đăng lại (Repost)
    val repostEnabled: Boolean = true,
    val repostProbability: Float = 1.0f,
    val repostDelayMin: Int = 1,
    val repostDelayMax: Int = 3,

    // Bình luận văn bản
    val commentEnabled: Boolean = true,
    val commentProbability: Float = 1.0f,
    val commentDelayMin: Int = 1,
    val commentDelayMax: Int = 3,
    val commentTag: String? = null,
    val commentContent: List<String> = emptyList(),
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
}

class VideoUserInteractionManager(
    private val service: AccessibilityService,
    private val config: VideoUserInteractionConfig
) {

    companion object {
        private const val TAG = "VideoUserWorkflow"
    }
    private val interaction = BaseAppInteraction(service)
    private val tikTokService = TikTokBaseService(service)
    private val context: Context = service.applicationContext
    private var isRunning = false
    private var processedUsers = 0
    private var successCount = 0
    private var failCount = 0
    private var isCurrentUserFollowed = false
    private val handler = Handler(Looper.getMainLooper())

    suspend fun run() {
        try {
            showWorkflowStatus(context.getString(R.string.preparing))
            tikTokService.logInfo("Bắt đầu workflow Video User Interaction", "Khởi động", "Bắt đầu")

            if (!config.isEnabled) {
                tikTokService.logInfo("Workflow bị tắt", "Workflow đã bị disable", "Dừng")
                return
            }

            if (!tikTokService.startTikTokApp()) {
                tikTokService.logError("Không thể khởi động TikTok, dừng workflow.", null)
                return
            }
            tikTokService.logInfo("Đã khởi động TikTok", "Thành công", "Khởi động app")

            ensureOnHomePage()
            startUserInteraction()

        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong UserInteractionWorkflow", e)
        } finally {
            tikTokService.logInfo(
                "Kết thúc workflow",
                "User đã xử lý: $processedUsers, Thành công: $successCount, Thất bại: $failCount",
                "Hoàn tất"
            )
            hideWorkflowStatus()
        }
    }

    private suspend fun ensureOnHomePage() {
        tikTokService.logInfo("Đang chuyển về Home...", "Home")

        var onHomePage = tikTokService.isMenuHomeVisible()
        repeat(3) {
            if (onHomePage) return
            tikTokService.clickMenuHome()
            delay(1500)
            onHomePage = tikTokService.isMenuHomeVisible()
        }

        if (!onHomePage) {
            tikTokService.logError("Không thể về trang Home, dừng workflow", null)
            throw RuntimeException("Không thể về Home")
        }
    }

    private suspend fun startUserInteraction() {
        isRunning = true
        processedUsers = 0
        successCount = 0
        failCount = 0

        val maxInteractionTimeMs = config.maxInteractionTime * 1000L
        val startTime = System.currentTimeMillis()

        tikTokService.logInfo("Bắt đầu xử lý ${config.danhSachUser.size} user", "", "Bắt đầu")

        for (user in config.danhSachUser) {
            if (!isRunning) break
            processedUsers++
            isCurrentUserFollowed = false

            tikTokService.logInfo("Đang xử lý User: $user", "", "User $processedUsers")


            if (tikTokService.openUserProfileDirectly(user)) {
                delay(2000)
                interactWithUserVideos()

                successCount++
            } else {
                tikTokService.logInfo("Không tìm thấy User: $user", "", "Bỏ qua")
                failCount++
            }

            // Kiểm tra giới hạn thời gian tổng
            if (System.currentTimeMillis() - startTime > maxInteractionTimeMs) {
                tikTokService.logInfo("Đạt giới hạn thời gian workflow", "", "Dừng sớm")
                break
            }

            delay(2000)
            resetInteractionState("chuyển user")
        }
    }

    private suspend fun interactWithUserVideos() {
        val totalVideos = Random.nextInt(config.minVideoLimit, config.maxVideoLimit + 1)
        tikTokService.logInfo("Sẽ xem $totalVideos video", "", "Bắt đầu xem")
        
        // Cập nhật tiến độ ban đầu
        WorkflowOverlayService.updateVideoProgress(context, 0, totalVideos, "Video User")
        
        // click vào video
        delay(2000)
        var clickVideo = tikTokService.clickNodeByRelativeXPath("FrameLayout[0]/ViewPager[0]/FrameLayout[0]/FrameLayout[0]/FrameLayout[0]/GridView[0]/FrameLayout[0]/ImageView[0]")
        if (clickVideo){
            tikTokService.logInfo("Click Video thành công", "", "Đang xem")

            for (i in 1..totalVideos) {
                if (!isRunning) break

                // Cập nhật tiến độ video
                WorkflowOverlayService.updateVideoProgress(context, i, totalVideos, "Video User")

                delay(2000)

                val watchTime = Random.nextInt(config.minWatchTime, config.maxWatchTime + 1) * 1000L
                tikTokService.logInfo("🎬 Video $i/$totalVideos - Xem ${watchTime / 1000}s", context.getString(R.string.action_watching), "")
                delay(watchTime)

                processVideoInteractions()

                if (i < totalVideos) {
                    tikTokService.scrollVideo()
                    delay(3000)
                    resetInteractionState("chuyển video")
                }
            }
        }else{
            tikTokService.logInfo("Chưa có video nào", "", "Không có video nào")
        }
    }

    private suspend fun processVideoInteractions(): Boolean {
        var successCount = 0
        var failCount = 0
        val enabledActions = config.countEnabledActions()

        if (enabledActions == 0) {
            tikTokService.logInfo("Không có hành động nào được bật, bỏ qua video", "Không có action")
            return true
        }

        try {
            val interactionTasks = mutableListOf<suspend () -> Unit>()

            // 1. Thích video
            interactionTasks.add {
                if (shouldPerformAction(config.likeEnabled, config.likeProbability)) {
                    val delayMs = Random.nextInt(config.likeDelayMin, config.likeDelayMax + 1) * 1000L
                    tikTokService.logInfo("[$TAG] Sẽ thích video sau ${delayMs/1000} giây", "Chuẩn bị thả tim")
                    showToast("Chuẩn bị thả tim...")
                    delay(delayMs)
                    val result = executeWithRetry(
                        action = { tikTokService.clickButtonLike() },
                        actionName = "thích video"
                    )
                    if (result) {
                        successCount++
                        tikTokService.logInfo("[$TAG] Đã thích video thành công", context.getString(R.string.action_liking), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logError("[$TAG] Không thể thích video sau các lần thử", null)
                    }
                    delay(Random.nextLong(800, 1500))
                }
            }

            // 2. Theo dõi tài khoản
            interactionTasks.add {
                if (shouldPerformAction(config.followEnabled, config.followProbability) && !isCurrentUserFollowed) {
                    val delayMs = Random.nextInt(config.followDelayMin, config.followDelayMax + 1) * 1000L
                    tikTokService.logInfo("[$TAG] Sẽ theo dõi tài khoản sau ${delayMs/1000} giây", "Chuẩn bị theo dõi")
                    showToast("Chuẩn bị theo dõi...")
                    delay(delayMs)
                    val result = executeWithRetry(
                        action = { tikTokService.clickButtonFollow() },
                        actionName = "theo dõi tài khoản"
                    )
                    if (result) {
                        successCount++
                        isCurrentUserFollowed = true
                        tikTokService.logInfo("[$TAG] Đã theo dõi tài khoản thành công", context.getString(R.string.action_following), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logError("[$TAG] Không thể theo dõi tài khoản sau các lần thử", null)
                    }
                    delay(Random.nextLong(800, 1500))
                }
            }

            // 3. Lưu video
            interactionTasks.add {
                if (shouldPerformAction(config.favoriteEnabled, config.favoriteProbability)) {
                    val delayMs = Random.nextInt(config.favoriteDelayMin, config.favoriteDelayMax + 1) * 1000L
                    tikTokService.logInfo("[$TAG] Sẽ lưu video sau ${delayMs/1000} giây", "Chuẩn bị lưu")
                    showToast("Chuẩn bị lưu video...")
                    delay(delayMs)
                    val result = executeWithRetry(
                        action = { tikTokService.clickButtonSave() },
                        actionName = "lưu video"
                    )
                    if (result) {
                        successCount++
                        tikTokService.logInfo("[$TAG] Đã lưu video thành công", context.getString(R.string.action_favoriting), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logError("[$TAG] Không thể lưu video sau các lần thử", null)
                    }
                    delay(Random.nextLong(800, 1500))
                }
            }

            // 4. Repost video
            interactionTasks.add {
                if (shouldPerformAction(config.repostEnabled, config.repostProbability)) {
                    val delayMs = Random.nextInt(config.repostDelayMin, config.repostDelayMax + 1) * 1000L
                    tikTokService.logInfo("[$TAG] Sẽ repost video sau ${delayMs/1000} giây", "Chuẩn bị repost")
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
                        tikTokService.logInfo("[$TAG] Đã repost video thành công", context.getString(R.string.action_completed), "Hoàn thành")
                    } else {
                        failCount++
                        tikTokService.logInfo("[$TAG] Hành động repost không thực hiện được (ví dụ: không có nút). Bỏ qua.", context.getString(R.string.action_watching), "Repost skipped")
                    }
                    delay(Random.nextLong(800, 1500))
                }
            }

            // 5. Bình luận video
            interactionTasks.add {
                if (shouldPerformAction(config.commentEnabled, config.commentProbability) && config.commentContent.isNotEmpty()) {
                    tikTokService.logInfo("🎯 Comment condition met - kiểm tra video có tắt comment không", "Check comment status")

                    if (isCommentDisabled()) {
                        tikTokService.logInfo("🚫 Video đã tắt comment, bỏ qua bước comment",
                            context.getString(R.string.preparing), "Skip disabled comment")
                    } else if (config.commentContent.isEmpty()) {
                        tikTokService.logInfo("❌ Danh sách comment rỗng, bỏ qua comment cho video này",
                            context.getString(R.string.preparing), "Skip empty comment")
                    } else {
                        val finalCommentList = config.commentContent
                        val delayMs = Random.nextInt(config.commentDelayMin, config.commentDelayMax + 1) * 1000L
                        tikTokService.logInfo("Sẽ bình luận sau ${delayMs/1000} giây", "Chuẩn bị bình luận")
                        delay(delayMs)

                        val finalCommentTag = if (!config.commentTag.isNullOrBlank()) config.commentTag else null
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
                        delay(Random.nextLong(800, 1500))
                    }
                }
            }

            // Xáo trộn và thực hiện các tác vụ
            interactionTasks.shuffle()
            tikTokService.logInfo("Thứ tự tương tác đã được xáo trộn ngẫu nhiên.", "Randomized actions")

            for (task in interactionTasks) {
                task.invoke()
            }

        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi tương tác video", e)
            return false // Return false khi có exception
        }

        // Đánh giá kết quả tương tác
        val successRate = if (enabledActions > 0) successCount.toFloat() / enabledActions else 1.0f
        tikTokService.logInfo("Kết quả tương tác: $successCount/$enabledActions thành công (${(successRate * 100).toInt()}%)", "Hoàn thành tương tác")

        if (successCount == 0 && enabledActions > 0) {
            tikTokService.logInfo("Không có tương tác nào thành công.", "Bỏ qua video")
            return false
        }

        return true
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
            tikTokService.logInfo("🔄 Thử comment lần ${attempt + 1}/3",
                context.getString(R.string.preparing), "Comment attempt ${attempt + 1}")

            val selectedComment = commentList.random()
            val fullCommentContent = if (commentTag != null) {
                "$selectedComment $commentTag"
            } else {
                selectedComment
            }
            val sentCommentContent = fullCommentContent.trim()

            tikTokService.logInfo("📝 Sẽ gửi comment: '$sentCommentContent'",
                context.getString(R.string.preparing), "Prepare comment")

            // Bước 1: Mở comment UI đúng cách
            if (!openCommentUI()) {
                tikTokService.logInfo("❌ Không thể mở comment UI, dọn dẹp và thử lại.",
                    context.getString(R.string.error_workflow), "UI open failed")
                cleanupCommentUI()
                delay(1500)
                continue // Bỏ qua lần thử này, chuyển sang lần tiếp theo
            }

            // Bước 2: Gửi comment (nhập và click send)
            val sendAttemptSuccess = sendCommentToEditText(sentCommentContent)

            // Bước 3: Xác thực và trả về kết quả ngay lập tức
            if (sendAttemptSuccess) {
                tikTokService.logInfo("✅ Đã gửi comment, đang xác thực sự xuất hiện trong UI...",
                    context.getString(R.string.action_commenting), "Verifying comment")
                delay(2500) // Đợi UI cập nhật

                val verificationSuccess = checkCommentAppearedInUI(sentCommentContent, timeout = 4000L)

                // Luôn dọn dẹp UI sau khi đã gửi và kiểm tra
                tikTokService.logInfo("Thực hiện dọn dẹp UI sau khi kiểm tra.", "Post-Verification Cleanup")
                cleanupCommentUI()


                return if (verificationSuccess) {
                    tikTokService.logInfo("✅ Xác thực thành công! Comment đã được đăng.",
                        context.getString(R.string.action_commenting), "Comment verified")
                    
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
                    tikTokService.logInfo("❌ Không thể xác thực comment trong UI. Coi như thất bại và không thử lại.",
                        context.getString(R.string.error_workflow), "Verification failed")
                    Pair(false, sentCommentContent)
                }
            } else {
                tikTokService.logInfo("Gửi comment thất bại (không thể nhập/click send), dọn dẹp và thử lại.",
                    context.getString(R.string.error_workflow), "Send failed")
                cleanupCommentUI() // Dọn dẹp trước khi thử lại
            }

            // Delay trước khi thử lại
            if (attempt < 2) {
                delay(1500)
            }
        }

        tikTokService.logError("❌ Tác vụ bình luận thất bại sau tất cả các lần thử.", null)
        cleanupCommentUI() // Dọn dẹp cuối cùng
        return Pair(false, null)
    }
    
    /**
     * Gửi comment text vào EditText và ấn send (tương tự RandomLiveInteractionWorkflow)
     */
    private suspend fun sendCommentToEditText(commentText: String): Boolean {
        var targetEditText: AccessibilityNodeInfo? = null
        var rootNodeForFallback: AccessibilityNodeInfo? = null
        try {
            tikTokService.logInfo("Đang nhập comment: '$commentText'",
                context.getString(R.string.action_commenting), "Input text")

            // --- Tìm EditText ---
            val textPatterns = listOf("Thêm bình luận", "Add comment", "bình luận", "comment")
            for (pattern in textPatterns) {
                targetEditText = tikTokService.findNodeByTextOrId(service, textSearch = pattern, className = "android.widget.EditText")
                if (targetEditText != null) {
                    tikTokService.logInfo("✅ Tìm thấy EditText theo text: '$pattern'", "Found by text")
                    break
                }
            }
            if (targetEditText == null) {
                tikTokService.logInfo("Fallback: Tìm bất kỳ EditText editable nào", "Fallback search")
                rootNodeForFallback = service.rootInActiveWindow
                if (rootNodeForFallback != null) {
                    val allNodes = interaction.getAllNodes(rootNodeForFallback)
                    targetEditText = allNodes.find {
                        it.getClassNameString() == "android.widget.EditText" &&
                                interaction.isNodeVisible(it) &&
                                it.isEditable
                    }
                    if (targetEditText != null) {
                        tikTokService.logInfo("✅ Fallback tìm thấy EditText editable", "Fallback found")
                    }
                    // Chỉ thu hồi các node không cần thiết, giữ lại root và target
                    val nodesToRecycle = allNodes.filter { it != targetEditText && it != rootNodeForFallback }
                    nodesToRecycle.forEach { interaction.recycleNode(it) }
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
                delay(1000L)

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
            tikTokService.logError("Lỗi khi gửi comment: ${e.message}", e)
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
                tikTokService.logInfo("Info: EditText node có thể đã được recycle.", "Debug Recycle", "Node already gone")
            }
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
            val allNodes = interaction.getAllNodes(root).filter { interaction.isNodeVisible(it) }

            // Tìm nút send tiềm năng (thường là ImageView, clickable và nằm ở cuối màn hình)
            val potentialSendButtons = allNodes.filter {
                it.className == "android.widget.ImageView" &&
                        it.isClickable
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
     * Thử nhiều phương pháp nhập text (bỏ clipboard)
     */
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
    /**
     * Phương pháp 1: Clear text cũ và set text mới
     */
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

    /**
     * Phương pháp 2: Click, focus và set text
     */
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
     * Mở comment UI đúng cách (tương tự TikTokBaseService)
     */
    private suspend fun openCommentUI(): Boolean {
        try {
            // Yêu cầu 1: Dọn dẹp UI ngay khi bắt đầu để đảm bảo trạng thái sạch
            tikTokService.logInfo("Dọn dẹp UI phòng ngừa trước khi mở comment.", "Preemptive Cleanup")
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

            return false
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi mở comment UI: ${e.message}", e)
            return false
        }
    }
    /**
     * Enhanced comment UI cleanup method
     */
    private suspend fun cleanupCommentUI() {
        try {
            tikTokService.logInfo("Bắt đầu dọn dẹp và xác minh thoát khỏi UI bình luận.", "Force-Exiting UI")

            val maxAttempts = 3

            for (attempt in 1..maxAttempts) {
                // Kiểm tra xem EditText hoặc nút Gửi có còn tồn tại không
                var hasEditText = checkCommentEditTextExists(timeout = 1000L)
                var hasSendButton = isSendButtonVisible()

                if (hasEditText || hasSendButton) {
                    tikTokService.logInfo("Giao diện bình luận vẫn còn mở (lần $attempt/$maxAttempts). Nhấn Nút Đóng.",
                        context.getString(R.string.preparing), "Forcing CLOSE ($attempt)")

                    // Nhấn NÚT ĐÓNG để đóng
                    if (!clickCloseButton()) {
                        tikTokService.logError("Không tìm thấy hoặc không click được nút đóng comment.", null)
                    }
                    
                    delay(Random.nextLong(1500, 2000)) // Đợi UI đóng và ổn định

                    // Xác minh lại ngay sau khi nhấn BACK
                    hasEditText = checkCommentEditTextExists(timeout = 500L)
                    hasSendButton = isSendButtonVisible()
                    if (hasEditText || hasSendButton) {
                        tikTokService.logInfo("⚠️ Xác minh: Giao diện bình luận VẪN CÒN sau khi nhấn Đóng.", context.getString(R.string.error_workflow), "Cleanup Verify Fail")
                    } else {
                        tikTokService.logInfo("✅ Xác minh: Giao diện bình luận đã đóng.", context.getString(R.string.action_completed), "Cleanup Verify OK")
                        break // Thoát vòng lặp vì đã sạch
                    }
                } else {
                    tikTokService.logInfo("✅ Giao diện bình luận đã được đóng thành công.",
                        context.getString(R.string.preparing), "UI Cleaned")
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
            tikTokService.logError("Lỗi trong quá trình dọn dẹp UI bình luận: ${e.message}", e)
        }
    }

    private suspend fun clickCloseButton(): Boolean {
        tikTokService.logInfo("Attempting to click close button.", "Cleanup UI")
        // Method 1: Find by resource ID (most reliable if known)
        val closeButtonIds = listOf(
            "com.ss.android.ugc.trill:id/a9r", // Common ID for close button in comment panel
            "com.ss.android.ugc.trill:id/close"
        )
        for (id in closeButtonIds) {
            val node = tikTokService.findNodeByTextOrId(service, resourceId = id)
            if (node != null) {
                val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                node.recycle()
                if (clicked) {
                    tikTokService.logInfo("Successfully clicked close button by ID: $id", "Cleanup UI")
                    return true
                }
            }
        }

        // Method 2: Find by content description
        val root = service.rootInActiveWindow ?: return false
        val allNodes = interaction.getAllNodes(root)
        val closeDescriptions = listOf("Close", "Đóng")
        
        val closeButton = allNodes.find { node ->
            val desc = node.contentDescription?.toString() ?: ""
            closeDescriptions.any { desc.equals(it, ignoreCase = true) } && node.isClickable
        }

        // Recycle all nodes except the one we want to click, and the root.
        allNodes.forEach { if (it != closeButton && it != root) it.recycle() }

        if (closeButton != null) {
            val clicked = closeButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            closeButton.recycle()
            root.recycle()
            if (clicked) {
                 tikTokService.logInfo("Successfully clicked close button by description: ${closeButton.contentDescription}", "Cleanup UI")
                 return true
            }
        } else {
            root.recycle()
        }

        tikTokService.logError("Could not find or click the comment panel close button.", null)
        return false
    }

    private suspend fun isSendButtonVisible(): Boolean {
        val sendTexts = listOf("Send", "Gửi", "Post", "Đăng")
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = interaction.getAllNodes(root).filter { interaction.isNodeVisible(it) }
            var found = false

            for (node in allNodes) {
                val nodeText = node.getTextString()
                if (!nodeText.isNullOrBlank() && sendTexts.any { it.equals(nodeText, ignoreCase = true) }) {
                    if (node.isClickable) {
                        tikTokService.logInfo("Phát hiện nút gửi đang hiển thị: '$nodeText'", "Send button check")
                        found = true
                        break
                    }
                }
            }

            allNodes.forEach { interaction.recycleNode(it) }
            return found
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi kiểm tra nút gửi: ${e.message}", e)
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
                    val allNodes = interaction.getAllNodes(root)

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

            return hasCommentEditText
        } catch (e: Exception) {
            tikTokService.logError("Error in checkCommentEditTextExists: ${e.message}", e)
            return false
        }
    }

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
                    val allNodes = interaction.getAllNodes(root).filter { interaction.isNodeVisible(it) }

                    for (node in allNodes) {
                        val nodeText = node.getTextString()

                        // Kiểm tra BẤT KỲ element nào có chứa nội dung comment
                        if (!nodeText.isNullOrBlank()) {

                            val cleanNodeText = nodeText.trim()

                            // Log debug để xem các text đang có trong UI
                            if (cleanNodeText.isNotEmpty() && cleanNodeText.length < 150) { // Log text dài hơn một chút
                                tikTokService.logInfo("DEBUG: Quét thấy text: '$cleanNodeText' (class: ${node.className})",
                                    context.getString(R.string.preparing), "Scanning text")
                            }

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

    private suspend fun clickCommentButtonWithFallbacks(): Boolean {
        // Thử click nút comment
        val commentButtonTexts = listOf("Bình luận", "Comment", "Thêm bình luận", "Add comment")
        for (text in commentButtonTexts) {
            val result = tikTokService.clickNodeByTextOrId(service, textSearch = text, logTag = "CommentButton")
            if (result) {
                tikTokService.logInfo("✅ Click nút comment theo text thành công: $text",
                    context.getString(R.string.action_commenting), "Comment text clicked")
                return true
            }
        }

        // --- FALLBACK: Tìm kiếm thông minh hơn ---
        tikTokService.logInfo("�� Không tìm thấy nút comment theo Text. Thử tìm kiếm thông minh...",
            context.getString(R.string.preparing), "Smart comment search")
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = interaction.getAllNodes(root).filter { interaction.isNodeVisible(it) }

            // Tìm nút comment tiềm năng (thường là TextView, clickable và nằm ở cuối màn hình)
            val potentialCommentButtons = allNodes.filter {
                it.className == "android.widget.TextView" &&
                        it.isClickable
            }.sortedByDescending {
                // Ưu tiên các nút ở gần cuối màn hình bên phải
                val bounds = Rect()
                it.getBoundsInScreen(bounds)
                bounds.bottom + bounds.right
            }

            if (potentialCommentButtons.isNotEmpty()) {
                tikTokService.logInfo("Tìm thấy ${potentialCommentButtons.size} nút comment tiềm năng. Thử click nút phù hợp nhất.",
                    context.getString(R.string.preparing), "Potential comment buttons found")

                // Thử click vào nút đầu tiên trong danh sách đã sắp xếp
                val bestCandidate = potentialCommentButtons.first()
                val bounds = Rect()
                bestCandidate.getBoundsInScreen(bounds)

                tikTokService.logInfo("Click vào ứng viên tốt nhất: class=${bestCandidate.className}, bounds=$bounds",
                    context.getString(R.string.preparing), "Clicking best candidate")

                val clickResult = bestCandidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)

                // Cleanup
                allNodes.forEach { it.recycle() }

                if (clickResult) {
                    tikTokService.logInfo("✅ Click nút comment (smart search) thành công!",
                        context.getString(R.string.action_commenting), "Smart comment clicked")
                    return true
                }
            } else {
                allNodes.forEach { it.recycle() }
            }
        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi tìm kiếm nút comment thông minh: ${e.message}", e)
        }
        // ------------------------------------

        tikTokService.logError("❌ Không thể tìm thấy nút comment sau tất cả các phương pháp.", null)
        return false
    }

    /**
     * ✅ Method mới: Debug và log chi tiết về UI state để troubleshoot
     */
    private suspend fun debugUIState(prefix: String = "DEBUG") {
        try {
            tikTokService.logInfo("$prefix: Bắt đầu debug UI state",
                context.getString(R.string.preparing), "Debug start")

            val root = service.rootInActiveWindow ?: return
            val allNodes = interaction.getAllNodes(root)

            var editTextCount = 0
            var visibleEditTextCount = 0
            var commentEditTextCount = 0

            for (node in allNodes) {
                val nodeClass = node.getClassNameString()
                if (nodeClass == "android.widget.EditText") {
                    editTextCount++

                    val nodeText = node.getTextString() ?: ""
                    val nodeDesc = node.contentDescription?.toString() ?: ""
                    val nodeId = node.viewIdResourceName ?: ""
                    val isVisible = interaction.isNodeVisible(node)
                    val isEditable = node.isEditable
                    val isClickable = node.isClickable
                    val isFocusable = node.isFocusable

                    if (isVisible) {
                        visibleEditTextCount++

                        tikTokService.logInfo("$prefix EditText #$editTextCount: text='$nodeText', desc='$nodeDesc', id='$nodeId', editable=$isEditable, clickable=$isClickable, focusable=$isFocusable",
                            context.getString(R.string.preparing), "EditText detail")

                        // Check if this looks like comment EditText
                        val hasCommentText = nodeText.contains("bình luận", ignoreCase = true) ||
                                nodeText.contains("comment", ignoreCase = true) ||
                                nodeDesc.contains("bình luận", ignoreCase = true) ||
                                nodeDesc.contains("comment", ignoreCase = true) ||
                                nodeId.contains("comment", ignoreCase = true) ||
                                nodeId.contains("d6g") || nodeId.contains("ewa")

                        if (hasCommentText) {
                            commentEditTextCount++
                            tikTokService.logInfo("$prefix ⭐ COMMENT EditText detected: #$editTextCount",
                                context.getString(R.string.preparing), "Comment EditText")
                        }
                    } else {
                        tikTokService.logInfo("$prefix EditText #$editTextCount: INVISIBLE - text='$nodeText', id='$nodeId'",
                            context.getString(R.string.preparing), "EditText invisible")
                    }
                }
            }

            // Cleanup nodes
            allNodes.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)

            tikTokService.logInfo("$prefix: Summary - Total EditText: $editTextCount, Visible: $visibleEditTextCount, Comment-like: $commentEditTextCount",
                context.getString(R.string.preparing), "Debug summary")

        } catch (e: Exception) {
            tikTokService.logError("$prefix: Lỗi debug UI state: ${e.message}", e)
        }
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
            val allNodes = interaction.getAllNodes(root)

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
     * Thực hiện repost với cleanup khi fail
     */
    private suspend fun performRepostWithCleanup(): Boolean {
        try {
            tikTokService.logInfo("Đang thực hiện repost video", "Repost action")

            val result = tikTokService.clickRepostInShareMenu()

            if (result) {
                tikTokService.logInfo("Repost thành công", context.getString(R.string.action_completed), "Repost OK")
                return true
            } else {
                tikTokService.logInfo("Repost thất bại, đang cleanup UI", context.getString(R.string.error_workflow), "Repost fail")

                // Cleanup: Click vào giữa màn hình để đóng share menu
                val displayMetrics = service.resources.displayMetrics
                val centerX = displayMetrics.widthPixels / 2f
                val centerY = displayMetrics.heightPixels / 2f

                tikTokService.logInfo("Click vào giữa màn hình để đóng menu ($centerX, $centerY)",
                    context.getString(R.string.preparing), "Close menu")

                tikTokService.interaction.clickAtPositionNonBlocking(centerX, centerY, 200) {}
                delay(Random.nextLong(1000, 1500)) // Đợi UI đóng

                // Thêm 1 lần nữa để chắc chắn
                tikTokService.interaction.clickAtPositionNonBlocking(centerX, centerY, 200) {}
                delay(Random.nextLong(500, 800))

                tikTokService.logInfo("Đã cleanup UI sau repost fail", "Cleanup done")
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

    private fun shouldPerformAction(enabled: Boolean, probability: Float): Boolean {
        return enabled && Random.nextFloat() < probability
    }

    private fun showWorkflowStatus(status: String, details: String = "") {
        WorkflowOverlayService.updateStatus(context, status, details)
    }

    private fun showToast(message: String) {
        handler.post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }

    private suspend fun resetInteractionState(reason: String) {
        tikTokService.logInfo("[$TAG] 🔄 Re-initializing services and clearing cache ($reason)...", "Reset state")
        delay(500)
    }

    fun stop() {
        isRunning = false
        tikTokService.logInfo("🛑 Dừng User Interaction workflow", "", "Đã dừng")
    }

}

