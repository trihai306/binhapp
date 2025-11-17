package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.res.Resources
import android.graphics.Path
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Data class cấu hình theo dõi user gợi ý
 */
data class FollowSuggestedUsersConfig(
    // Cấu hình chung
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Theo dõi User gợi ý",

    // Số lượng user
    val soLuongUser: IntRange = IntRange(1, 1),

    // Giãn cách (giây)
    val gianCach: IntRange = IntRange(3, 5)
)

/**
 * Manager để xử lý workflow theo dõi user gợi ý
 */
class FollowSuggestedUsersManager(
    private val service: AccessibilityService,
    private val config: FollowSuggestedUsersConfig
) {
    companion object {
        private const val TAG = "FollowSuggestedUsers"
    }

    private val tikTokService = TikTokBaseService(service)
    private val context = service.applicationContext
    private var isRunning = false
    private var successCount = 0
    private var failCount = 0
    private val followedUsers = mutableSetOf<String>()

    /**
     * Chạy workflow
     */
    suspend fun run() {
        try {
            val condition = listOf(
                "Tài khoản được đề xuất"
            )
            // Hiển thị overlay
            showWorkflowStatus(context.getString(R.string.preparing))
            tikTokService.logInfo("Bắt đầu workflow follow suggested users", "Khởi động", "Bắt đầu")

            if (!config.isEnabled) {
                tikTokService.logInfo("Workflow bị tắt", "Follow suggested users đã bị disable", "Dừng")
                return
            }

            // Khởi động TikTok
            tikTokService.logInfo("Đang chuyển về trang Home...", "Về Home", "Tìm tab")
            val result = tikTokService.goHomePage()
            if(result){
                tikTokService.logInfo("Đã ở trang Home", "Thành công", "Về Home")
                
                // Điều hướng đến trang Discover để tìm user gợi ý
                tikTokService.logInfo("Đang mở hòm thư...", "Mở hòm thư", "Click Mess")
                if (tikTokService.clickMenuMess()) {
                    delay(3000)
                    tikTokService.logInfo("Đã mở hòm thư", "Thành công", "Mở hòm thư")
                    delay(3000)
                    
                    tikTokService.logInfo("Đang mở trang Hoạt động...", "Mở Hoạt động", "Click Action")
                    if(tikTokService.clickAction()){
                        tikTokService.logInfo("Đã mở trang Hoạt động", "Thành công", "Mở Hoạt động")
                        
                        tikTokService.logInfo("Đang tìm section Tài khoản được đề xuất...", "Tìm section", "Tìm kiếm")
                        val maxScrollAttempts = 10
                        var scrollCount = 0
                        val checkFinding = false
                        while (scrollCount < maxScrollAttempts) {
                            // Scroll to Account suggested
                            val findNode = tikTokService.clickNodeByTextOrId(
                                service,
                                textSearch = "Tài khoản được đề xuất",
                                resourceId = "com.ss.android.ugc.trill:id/oba",
                                className = "android.widget.TextView",
                                clickToNode = false,
                                searchMatchText = true
                            )
                            if(findNode){
                                tikTokService.logInfo("Đã tìm thấy section Tài khoản được đề xuất", "Thành công", "Tìm thấy")
                                break
                            }else{
                                tikTokService.scrollDownTikTokUserList()
                                scrollCount++
                                tikTokService.logInfo("Scroll lần $scrollCount/$maxScrollAttempts", "Scroll", "Tìm thêm")
                            }
                        }
                        
                        // Bắt đầu follow user gợi ý
                        tikTokService.logInfo("Bắt đầu follow users gợi ý...", "Bắt đầu follow", "Xử lý")
                        startFollowingSuggestedUsers()

                    }else{
                        tikTokService.logInfo("Không thể mở trang Hoạt động", "Thất bại", "Mở Hoạt động")
                    }
                } else {
                    tikTokService.logInfo("Không thể mở hòm thư", "Thất bại", "Mở hòm thư")
                    return
                }
            }else{
                tikTokService.logError("Không thể chuyển về trang Home", null)
                return
            }
        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong FollowSuggestedUsersWorkflow", e)
        } finally {
            tikTokService.logInfo(
                "Kết thúc workflow",
                "Đã follow: $successCount, Thất bại: $failCount",
                "Hoàn tất"
            )
            hideWorkflowStatus()
        }
    }

    /**
     * Điều hướng đến trang Discover
     */
    private suspend fun navigateToDiscoverPage(): Boolean {
        try {
            Log.d(TAG, "📱 Điều hướng đến trang Discover")

            // Click vào tab Discover/Khám phá
            var discoverClicked = tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "Discover",
                resourceId = "com.ss.android.ugc.trill:id/apc",
                logTag = TAG
            )

            if (!discoverClicked) {
                // Thử với tiếng Việt
                discoverClicked = tikTokService.clickNodeByTextOrId(
                    service,
                    textSearch = "Khám phá",
                    resourceId = "com.ss.android.ugc.trill:id/apc",
                    logTag = TAG
                )
            }

            if (!discoverClicked) {
                Log.e(TAG, "❌ Không thể click tab Discover")
                return false
            }

            Log.d(TAG, "✅ Đã vào trang Discover")
            return true

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi điều hướng: ${e.message}")
            return false
        }
    }

    /**
     * Bắt đầu follow user gợi ý
     */
    private suspend fun startFollowingSuggestedUsers() {
        isRunning = true
        successCount = 0
        failCount = 0
        followedUsers.clear()

        // Random số lượng user cần follow
        val targetCount = Random.nextInt(
            config.soLuongUser.first,
            config.soLuongUser.last + 1
        )

        Log.d(TAG, "🎯 Mục tiêu follow: $targetCount user gợi ý")
        tikTokService.logInfo(
            "Bắt đầu follow users",
            "Mục tiêu: $targetCount user gợi ý",
            "Đang xử lý"
        )

        var processedCount = 0

        while (isRunning && processedCount < targetCount ) {
            // Tìm section "Suggested accounts" hoặc user gợi ý
            tikTokService.logInfo("Đang tìm users gợi ý...", "Tìm users", "Search")
            val suggestedUsers = findSuggestedUsersAdvanced()

            if (suggestedUsers.isEmpty()) {
                Log.d(TAG, "📜 Không tìm thấy user gợi ý, thử tìm cách khác")
                tikTokService.logInfo("Không tìm thấy users, đang tìm cách khác...", "Tìm cách khác", "Thử lại")
                delay(2000)
                continue
            }

            tikTokService.logInfo("Tìm thấy ${suggestedUsers.size} users gợi ý", "Thành công", "Tìm users")

            // Follow từng user
            for (userNode in suggestedUsers) {
                if (!isRunning || processedCount >= targetCount) break

                val userInfo = extractUserInfo(userNode)
                if (userInfo!=null){
                    tikTokService.logInfo(
                        "Xử lý user $processedCount/$targetCount",
                        "Đang follow: @${userInfo.username}",
                        "Đang xử lý"
                    )
                }else{
                    tikTokService.logInfo(
                        "Xử lý user $processedCount/$targetCount",
                        "Không tìm thấy thông tin user",
                        "Đang xử lý"
                    )
                }
                if (userInfo != null && !followedUsers.contains(userInfo.username)) {
                    processedCount++

                    tikTokService.logInfo(
                        "Xử lý user $processedCount/$targetCount",
                        "Đang follow: @${userInfo.username}",
                        "Đang xử lý"
                    )

                    // Follow user
                    if (followUser(userNode, userInfo)) {
                        successCount++
                        followedUsers.add(userInfo.username)

                        tikTokService.logInfo(
                            "Follow thành công",
                            "Đã follow @${userInfo.username}",
                            "Thành công"
                        )
                    } else {
                        failCount++
                        tikTokService.logInfo(
                            "Follow thất bại",
                            "Không thể follow @${userInfo.username}",
                            "Thất bại"
                        )
                    }

                    // Delay giữa các user
                    if (processedCount < targetCount) {
                        val delayTime = Random.nextInt(
                            config.gianCach.first * 1000,
                            config.gianCach.last * 1000 + 1
                        )

                        tikTokService.logInfo(
                            "Đợi giãn cách",
                            "Đợi ${delayTime/1000}s",
                            "Đang đợi"
                        )

                        delay(delayTime.toLong())
                    }
                }else{
                    tikTokService.logInfo("Bỏ qua user đã follow", "Bỏ qua", "Đã follow")
                }

                userNode.recycle()
            }

            // Nếu chưa đủ, tìm thêm
            if (processedCount < targetCount) {
                tikTokService.logInfo("Scroll để tìm thêm users...", "Scroll", "Tìm thêm")
                scrollForMoreSuggestions()
                delay(2000)
            }
        }

        Log.d(TAG, "✅ Hoàn thành follow: $processedCount/$targetCount user gợi ý")
        tikTokService.logInfo("Hoàn thành follow users", "Thành công: $processedCount/$targetCount", "Hoàn thành")
    }
// Cách sử dụng:
// val users = findSuggestedUsersAdvanced()
// if (users.isNotEmpty()) {
//     Log.d(TAG, "Tìm thấy ${users.size} suggested users")
//     // Xử lý follow users
// } else {
//     Log.w(TAG, "Không tìm thấy suggested users nào")
// }
    /**
     * Tìm các user gợi ý trên màn hình (phiên bản đã sửa lỗi)
     */
    private fun findSuggestedUsers(): List<AccessibilityNodeInfo> {
        val users = mutableListOf<AccessibilityNodeInfo>()
        val root = service.rootInActiveWindow ?: return users

        try {
            Log.d(TAG, "=== BẮT ĐẦU TÌM SUGGESTED USERS ===")

            // Tìm các nút Follow trước
            val followButtons = findFollowButtons(root)
            Log.d(TAG, "Tìm thấy ${followButtons.size} nút Follow")

            // Với mỗi nút Follow, tìm container cha chứa thông tin user
            for (followButton in followButtons) {
                val userContainer = findUserContainer(followButton)
                if (userContainer != null && !users.contains(userContainer)) {
                    users.add(userContainer)
                    Log.d(TAG, "✅ Tìm thấy user container cho nút Follow")
                }
            }

            // Nếu không tìm thấy qua Follow button, thử tìm theo cấu trúc khác
            if (users.isEmpty()) {
                Log.d(TAG, "Không tìm thấy qua Follow button, thử cách khác...")
                val alternativeUsers = findUsersByStructure(root)
                users.addAll(alternativeUsers)
            }

            // Nếu vẫn không có, thử tìm trực tiếp Follow buttons làm user items
            if (users.isEmpty()) {
                Log.d(TAG, "Thử sử dụng Follow buttons làm user items...")
                for (followButton in followButtons) {
                    // Lấy parent gần nhất có đủ thông tin
                    var parent = followButton.parent
                    var level = 0
                    while (parent != null && level < 3) {
                        if (hasUserInfo(parent)) {
                            users.add(parent)
                            Log.d(TAG, "✅ Sử dụng parent level $level làm user item")
                            break
                        }
                        parent = parent.parent
                        level++
                    }
                }
            }

            Log.d(TAG, "=== KẾT THÚC: Tìm thấy ${users.size} users ===")

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi tìm suggested users: ${e.message}")
            e.printStackTrace()
        }

        return users.distinctBy { it.toString() } // Loại bỏ duplicate
    }

    /**
     * Kiểm tra xem node có chứa thông tin user cơ bản không (đơn giản hóa)
     */
    private fun hasUserInfo(node: AccessibilityNodeInfo): Boolean {
        var hasText = false
        var hasButton = false

        fun check(n: AccessibilityNodeInfo, depth: Int = 0) {
            if (depth > 2) return

            val text = n.text?.toString() ?: ""
            if (text.isNotEmpty() && text.length > 1 &&
                !text.equals("Follow", ignoreCase = true) &&
                !text.equals("Theo dõi", ignoreCase = true)) {
                hasText = true
            }

            if (isFollowButton(n)) {
                hasButton = true
            }

            for (i in 0 until n.childCount) {
                val child = n.getChild(i)
                if (child != null) {
                    check(child, depth + 1)
                }
            }
        }

        check(node)
        return hasText && hasButton
    }

    /**
     * Tìm tất cả nút Follow trên màn hình
     */
    private fun findFollowButtons(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val followButtons = mutableListOf<AccessibilityNodeInfo>()

        fun searchRecursive(node: AccessibilityNodeInfo) {
            // Kiểm tra node hiện tại
            if (isFollowButton(node)) {
                followButtons.add(node)
                Log.d(TAG, "Tìm thấy Follow button: text='${node.text}', desc='${node.contentDescription}'")
            }

            // Duyệt các node con
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    searchRecursive(child)
                }
            }
        }

        searchRecursive(root)
        return followButtons
    }

    /**
     * Kiểm tra xem node có phải là nút Follow không
     */
    private fun isFollowButton(node: AccessibilityNodeInfo): Boolean {
        val text = node.text?.toString()?.trim() ?: ""
        val desc = node.contentDescription?.toString()?.trim() ?: ""

        // Danh sách text có thể của nút Follow
        val followTexts = listOf(
            "Follow", "Theo dõi", "FOLLOW", "THEO DÕI",
            "follow", "theo dõi", "+Follow", "+Theo dõi"
        )

        // Kiểm tra text và description
        val isFollowText = followTexts.any {
            text.equals(it, ignoreCase = true) || desc.equals(it, ignoreCase = true)
        }

        // Không được là "Following" hoặc "Đang theo dõi"
        val isNotFollowing = !text.contains("Following", ignoreCase = true) &&
                !text.contains("Đang theo dõi", ignoreCase = true) &&
                !desc.contains("Following", ignoreCase = true) &&
                !desc.contains("Đang theo dõi", ignoreCase = true)

        // Phải là clickable
        val isClickable = node.isClickable

        return isFollowText && isNotFollowing && isClickable
    }

    /**
     * Tìm container cha chứa thông tin user từ nút Follow
     */
    private fun findUserContainer(followButton: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = followButton
        var level = 0
        val maxLevel = 5 // Giới hạn số level để tránh đi quá xa

        while (current != null && level < maxLevel) {
            current = current.parent
            level++

            if (current != null && isValidUserContainer(current)) {
                Log.d(TAG, "Tìm thấy user container ở level $level")
                return current
            }
        }

        Log.w(TAG, "Không tìm thấy user container cho Follow button")
        return null
    }

    /**
     * Kiểm tra xem node có phải là container hợp lệ của user không
     */
    private fun isValidUserContainer(node: AccessibilityNodeInfo): Boolean {
        var hasAvatar = false
        var hasText = false
        var hasFollowButton = false
        var avatarCount = 0
        var textCount = 0

        // Duyệt tất cả node con để tìm các thành phần
        fun checkChildren(parent: AccessibilityNodeInfo, depth: Int = 0) {
            if (depth > 4) return // Giới hạn độ sâu để tránh đi quá xa

            for (i in 0 until parent.childCount) {
                val child = parent.getChild(i)
                if (child != null) {
                    val className = child.className?.toString() ?: ""
                    val resourceId = child.viewIdResourceName ?: ""
                    val text = child.text?.toString() ?: ""
                    val desc = child.contentDescription?.toString() ?: ""

                    // Kiểm tra avatar - Mở rộng điều kiện
                    if (className == "android.widget.ImageView") {
                        avatarCount++

                        // Điều kiện mở rộng cho avatar
                        if (resourceId.contains("avatar", ignoreCase = true) ||
                            resourceId.contains("profile", ignoreCase = true) ||
                            resourceId.contains("user", ignoreCase = true) ||
                            resourceId.contains("head", ignoreCase = true) ||
                            resourceId.contains("photo", ignoreCase = true) ||
                            desc.contains("avatar", ignoreCase = true) ||
                            desc.contains("profile", ignoreCase = true) ||
                            // Hoặc nếu là ImageView đầu tiên trong container (thường là avatar)
                            avatarCount == 1) {
                            hasAvatar = true
                            Log.d(TAG, "✅ Tìm thấy avatar: resourceId='$resourceId', desc='$desc'")
                        }
                    }

                    // Kiểm tra text (TextView với nội dung có ý nghĩa)
                    if (className == "android.widget.TextView") {
                        textCount++

                        if (text.isNotEmpty() && text.length > 1 &&
                            !text.equals("Follow", ignoreCase = true) &&
                            !text.equals("Theo dõi", ignoreCase = true) &&
                            !text.equals("Following", ignoreCase = true) &&
                            !text.equals("Đang theo dõi", ignoreCase = true)) {
                            hasText = true
                            Log.d(TAG, "✅ Tìm thấy username/text: '$text'")
                        }
                    }

                    // Kiểm tra Follow button
                    if (isFollowButton(child)) {
                        hasFollowButton = true
                        Log.d(TAG, "✅ Tìm thấy Follow button trong container")
                    }

                    // Đệ quy check các node con
                    checkChildren(child, depth + 1)
                }
            }
        }

        checkChildren(node)

        Log.d(TAG, "Container check: avatar=$hasAvatar($avatarCount ImageViews), text=$hasText($textCount TextViews), follow=$hasFollowButton")

        // Nới lỏng điều kiện: chỉ cần có text và follow button
        // Avatar có thể không detect được do cấu trúc UI phức tạp
        return hasText && hasFollowButton
    }

    /**
     * Tìm user theo cấu trúc thay thế (khi không tìm thấy qua Follow button)
     */
    private fun findUsersByStructure(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val users = mutableListOf<AccessibilityNodeInfo>()

        // Tìm các RecyclerView hoặc ListView có thể chứa user list
        fun findListContainers(node: AccessibilityNodeInfo) {
            val className = node.className?.toString() ?: ""

            if (className.contains("RecyclerView", ignoreCase = true) ||
                className.contains("ListView", ignoreCase = true) ||
                className.contains("ViewGroup", ignoreCase = true)) {

                // Kiểm tra các item con
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i)
                    if (child != null && isValidUserContainer(child)) {
                        users.add(child)
                        Log.d(TAG, "✅ Tìm thấy user bằng cấu trúc thay thế")
                    }
                }
            }

            // Đệ quy tìm trong các node con
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    findListContainers(child)
                }
            }
        }

        findListContainers(root)
        return users
    }

    /**
     * Debug: In ra cấu trúc UI để phân tích
     */
    private fun debugUIStructure() {
        val root = service.rootInActiveWindow ?: return
        Log.d(TAG, "=== DEBUG UI STRUCTURE ===")

        fun printNode(node: AccessibilityNodeInfo, depth: Int) {
            val indent = "  ".repeat(depth)
            val className = node.className?.toString() ?: "null"
            val text = node.text?.toString() ?: ""
            val desc = node.contentDescription?.toString() ?: ""
            val resourceId = node.viewIdResourceName ?: ""
            val bounds = node.getBoundsInScreen(Rect()).toString()

            if (text.isNotEmpty() || desc.isNotEmpty() ||
                className.contains("ImageView") ||
                className.contains("Button") ||
                resourceId.isNotEmpty()) {

                Log.d("UIDebug", "$indent$className | text='$text' | desc='$desc' | id='$resourceId' | bounds=$bounds | clickable=${node.isClickable}")
            }

            // Giới hạn depth để tránh log quá dài
            if (depth < 6) {
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i)
                    if (child != null) {
                        printNode(child, depth + 1)
                    }
                }
            }
        }

        printNode(root, 0)
    }

    /**
     * Tìm user suggestions với nhiều chiến lược
     */
    private fun findSuggestedUsersAdvanced(): List<AccessibilityNodeInfo> {
        val users = mutableListOf<AccessibilityNodeInfo>()

        // Debug UI structure trước
        debugUIStructure()

        // Chiến lược 1: Tìm qua text "Tài khoản được đề xuất"
        val suggestedSection = findSuggestedAccountsSection()
        if (suggestedSection != null) {
            val usersInSection = findUsersInSection(suggestedSection)
            users.addAll(usersInSection)
            Log.d(TAG, "Tìm thấy ${usersInSection.size} users trong section 'Tài khoản được đề xuất'")
        }

        // Chiến lược 2: Tìm tất cả user có Follow button
        if (users.isEmpty()) {
            val allUsers = findSuggestedUsers()
            users.addAll(allUsers)
            Log.d(TAG, "Fallback: Tìm thấy ${allUsers.size} users với Follow button")
        }

        // Chiến lược 3: Tìm theo resource ID pattern
        if (users.isEmpty()) {
            val usersByResource = findUsersByResourcePattern()
            users.addAll(usersByResource)
            Log.d(TAG, "Fallback 2: Tìm thấy ${usersByResource.size} users theo resource pattern")
        }

        return users
    }

    /**
     * Tìm section "Tài khoản được đề xuất"
     */
    private fun findSuggestedAccountsSection(): AccessibilityNodeInfo? {
        val root = service.rootInActiveWindow ?: return null

        fun search(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val text = node.text?.toString() ?: ""
            val desc = node.contentDescription?.toString() ?: ""

            if (text.contains("Tài khoản được đề xuất", ignoreCase = true) ||
                text.contains("Suggested accounts", ignoreCase = true) ||
                desc.contains("Tài khoản được đề xuất", ignoreCase = true) ||
                desc.contains("Suggested accounts", ignoreCase = true)) {

                // Trả về parent container thay vì text node
                return node.parent ?: node
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    val result = search(child)
                    if (result != null) return result
                }
            }

            return null
        }

        return search(root)
    }

    /**
     * Tìm users trong một section cụ thể
     */
    private fun findUsersInSection(section: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val users = mutableListOf<AccessibilityNodeInfo>()

        // Tìm tất cả Follow buttons trong section này
        val followButtons = mutableListOf<AccessibilityNodeInfo>()

        fun findFollowsInSection(node: AccessibilityNodeInfo) {
            if (isFollowButton(node)) {
                followButtons.add(node)
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    findFollowsInSection(child)
                }
            }
        }

        findFollowsInSection(section)

        // Tìm container cho mỗi Follow button
        for (followButton in followButtons) {
            val container = findUserContainer(followButton)
            if (container != null) {
                users.add(container)
            }
        }

        return users
    }

    /**
     * Tìm users theo resource ID pattern
     */
    private fun findUsersByResourcePattern(): List<AccessibilityNodeInfo> {
        val users = mutableListOf<AccessibilityNodeInfo>()
        val root = service.rootInActiveWindow ?: return users

        fun search(node: AccessibilityNodeInfo) {
            val resourceId = node.viewIdResourceName ?: ""

            // Tìm theo pattern resource ID của TikTok
            if (resourceId.contains("user_item", ignoreCase = true) ||
                resourceId.contains("suggest", ignoreCase = true) ||
                resourceId.contains("recommendation", ignoreCase = true) ||
                resourceId.contains("follow_item", ignoreCase = true)) {

                if (isValidUserContainer(node)) {
                    users.add(node)
                    Log.d(TAG, "Tìm thấy user theo resource pattern: $resourceId")
                }
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    search(child)
                }
            }
        }

        search(root)
        return users
    }

    /**
     * Tìm và mở section Suggested accounts
     */
    private suspend fun findAndOpenSuggestedSection(): Boolean {
        try {
            // Tìm section "Suggested accounts" hoặc "Tài khoản gợi ý"
            var sectionClicked = tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "Suggested accounts",
                logTag = TAG
            )

            if (!sectionClicked) {
                sectionClicked = tikTokService.clickNodeByTextOrId(
                    service,
                    textSearch = "Tài khoản gợi ý",
                    logTag = TAG
                )
            }

            if (!sectionClicked) {
                // Thử tìm "See all" hoặc "Xem tất cả"
                sectionClicked = tikTokService.clickNodeByTextOrId(
                    service,
                    textSearch = "See all",
                    logTag = TAG
                )

                if (!sectionClicked) {
                    sectionClicked = tikTokService.clickNodeByTextOrId(
                        service,
                        textSearch = "Xem tất cả",
                        logTag = TAG
                    )
                }
            }

            return sectionClicked

        } catch (e: Exception) {
            Log.e(TAG, "Lỗi tìm suggested section: ${e.message}")
            return false
        }
    }

    /**
     * Trích xuất thông tin user
     */
    private fun extractUserInfo(node: AccessibilityNodeInfo): UserInfo? {
        var username: String? = null
        var displayName: String? = null

        val queue = mutableListOf(node)

        while (queue.isNotEmpty()) {
            val current = queue.removeAt(0)

            if (current.className == "android.widget.TextView") {
                val text = current.text?.toString() ?: ""

                if (text.isNotEmpty() && !text.contains("Follow", true)) {
                    // Username thường bắt đầu bằng @
                    if (text.startsWith("@")) {
                        username = text.substring(1)
                    } else if (username == null) {
                        // Có thể là display name
                        displayName = text
                    }
                }
            }

            // Thêm node con
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }

        // Nếu có username hoặc display name thì return
        return if (username != null || displayName != null) {
            UserInfo(username ?: displayName!!, displayName)
        } else {
            null
        }
    }

    /**
     * Follow user
     */
    private suspend fun followUser(userNode: AccessibilityNodeInfo, userInfo: UserInfo): Boolean {
        try {
            // Cách 1: Click trực tiếp vào nút Follow trong node
            if (clickFollowButtonInNode(userNode)) {
                delay(3000)
                return true
            }

            // Cách 2: Click vào user để mở profile rồi follow
            if (clickUserToOpenProfile(userNode)) {
                delay(3000) // Đợi profile load

                // Follow từ profile
                val followed = followFromProfile()

                // Quay lại
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                delay(3000)

                return followed
            }

            return false

        } catch (e: Exception) {
            Log.e(TAG, "Lỗi follow user: ${e.message}")
            return false
        }
    }

    /**
     * Click nút Follow trong node
     */
    private fun clickFollowButtonInNode(node: AccessibilityNodeInfo): Boolean {
        val queue = mutableListOf(node)

        while (queue.isNotEmpty()) {
            val current = queue.removeAt(0)

            val text = current.text?.toString() ?: ""
            val desc = current.contentDescription?.toString() ?: ""

            if ((text == "Follow" || text == "Theo dõi" ||
                        desc == "Follow" || desc == "Theo dõi") &&
                current.isClickable) {

                val clicked = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    Log.d(TAG, "✅ Đã click Follow button")
                    return true
                }
            }

            // Thêm node con
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }

        return false
    }

    /**
     * Click vào user để mở profile
     */
    private fun clickUserToOpenProfile(node: AccessibilityNodeInfo): Boolean {
        // Click vào avatar hoặc username
        val queue = mutableListOf(node)

        while (queue.isNotEmpty()) {
            val current = queue.removeAt(0)

            // Avatar hoặc username
            if ((current.className == "android.widget.ImageView" &&
                        current.viewIdResourceName?.contains("avatar") == true) ||
                (current.className == "android.widget.TextView" &&
                        current.text?.toString()?.isNotEmpty() == true &&
                        !current.text.toString().contains("Follow", true))) {

                if (current.isClickable) {
                    return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
            }

            // Thêm node con
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }

        // Fallback: click vào container
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /**
     * Follow từ trang profile
     */
    private fun followFromProfile(): Boolean {
        // Tìm và click nút Follow
        val followButton = tikTokService.findNodeByTextOrId(
            service,
            textSearch = "Follow",
            resourceId = "com.ss.android.ugc.trill:id/lzd",
            logTag = TAG
        )

        if (followButton == null) {
            // Thử với tiếng Việt
            val followButtonVi = tikTokService.findNodeByTextOrId(
                service,
                textSearch = "Theo dõi",
                logTag = TAG
            )

            if (followButtonVi != null) {
                val clicked = followButtonVi.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                followButtonVi.recycle()
                return clicked
            }
        } else {
            val clicked = followButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            followButton.recycle()
            return clicked
        }

        return false
    }

    /**
     * Scroll để tìm thêm user gợi ý
     */
    private suspend fun scrollForMoreSuggestions(): Boolean {
        Log.d(TAG, "📜 Scroll để tìm thêm user gợi ý")
        return scrollDownTikTokUserList()
    }

    /**
     * Data class chứa thông tin user
     */
    data class UserInfo(
        val username: String,
        val displayName: String? = null
    )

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
        Log.d(TAG, "🛑 Dừng follow suggested users workflow")
    }
    suspend fun scrollDownTikTokUserList(): Boolean {
        try {
            val displayMetrics = Resources.getSystem().displayMetrics
            val width = displayMetrics.widthPixels
            val height = displayMetrics.heightPixels

            Log.d(TAG, "TikTok scroll - Screen: ${width}x${height}")
            tikTokService.logInfo("Đang scroll để tìm thêm users...", "Scroll", "Tìm thêm")

            // Tọa độ scroll trong vùng danh sách user (tránh header và bottom nav)
            val startX = width / 2f  // Giữa màn hình
            val startY = height * 0.8f  // Bắt đầu từ 80% chiều cao (gần cuối danh sách)
            val endX = width / 2f    // Không đổi X
            val endY = height * 0.3f // Kết thúc ở 30% chiều cao (gần header)

            val result = performSwipeGesture(startX, startY, endX, endY, 600)
            if (result) {
                tikTokService.logInfo("Scroll thành công", "Thành công", "Scroll")
            } else {
                tikTokService.logInfo("Scroll thất bại", "Thất bại", "Scroll")
            }
            return result

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi scroll TikTok user list: ${e.message}")
            tikTokService.logError("Lỗi khi scroll", e)
            return false
        }
    }
    /**
     * Thực hiện gesture swipe với tọa độ cụ thể
     */
    private suspend fun performSwipeGesture(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        duration: Long
    ): Boolean {
        try {
            Log.d(TAG, "Swipe from (${startX.toInt()}, ${startY.toInt()}) to (${endX.toInt()}, ${endY.toInt()}) in ${duration}ms")

            val path = Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }

            val gestureBuilder = GestureDescription.Builder()
            val stroke = GestureDescription.StrokeDescription(path, 0, duration)
            gestureBuilder.addStroke(stroke)

            var gestureResult = false
            val callback = object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    Log.d(TAG, "✅ Swipe gesture completed")
                    gestureResult = true
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    Log.e(TAG, "❌ Swipe gesture cancelled")
                    gestureResult = false
                }
            }

            val dispatched = service.dispatchGesture(gestureBuilder.build(), callback, null)
            Log.d(TAG, "Gesture dispatched: $dispatched")

            // Chờ gesture hoàn thành
            delay(duration + 200)

            return dispatched && gestureResult

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi perform swipe: ${e.message}")
            return false
        }
    }
}
