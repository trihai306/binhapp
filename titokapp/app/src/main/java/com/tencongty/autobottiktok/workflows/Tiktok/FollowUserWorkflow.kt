package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import kotlin.random.Random
import android.os.Handler
import com.tencongty.autobottiktok.core.BaseAppInteraction

/**
 * Data class cấu hình theo dõi người dùng
 */
data class FollowUserConfig(
    // Cấu hình chung
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Theo dõi User",

    // Danh sách người dùng
    val danhSachNguoiDung: List<String> = listOf(),

    // Số lượng user
    val soLuongUser: IntRange = IntRange(1, 2),

    // Giãn cách (giây)
    val gianCach: IntRange = IntRange(3, 5),

    // Tùy chọn
    val thoatKhiFollowFail: Boolean = true,
    val exit_fail_count: Int = 1,
    val moLinkBangTimKiem:Boolean = false
)

/**
 * Manager để xử lý workflow theo dõi người dùng
 */
class FollowUserManager(
    private val service: AccessibilityService,
    private val config: FollowUserConfig
) {
    companion object {
        private const val TAG = "FollowUserWorkflow"
    }

    private var tikTokService = TikTokBaseService(service)
    private val context = service.applicationContext
    private var isRunning = false
    private var successCount = 0
    private var failCount = 0
    private val handler = Handler(Looper.getMainLooper())
    private val logTag = "FollowUserManager"
    private var interaction = BaseAppInteraction(service)
    /**
     * Chạy workflow
     */
    suspend fun run() {
        try {
            // Hiển thị overlay
            showWorkflowStatus(context.getString(R.string.preparing))
            tikTokService.showToast("Bắt đầu workflow theo dõi người dùng.")
            tikTokService.logInfo("Bắt đầu workflow follow user", "Khởi động", "Bắt đầu")

            if (!config.isEnabled) {
                tikTokService.logInfo(
                    "Workflow bị tắt",
                    "Follow User workflow đã bị disable",
                    "Dừng"
                )
                return
            }

            if (config.danhSachNguoiDung.isEmpty()) {
                tikTokService.logError("Danh sách người dùng trống", null)
                return
            }
            
            tikTokService.logInfo("Đang chuyển về trang Home...", "Về Home", "Tìm tab")
            val result = tikTokService.goHomePage()
            if (result) {
                tikTokService.logInfo("Đã ở trang Home", "Thành công", "Về Home")
                if(config.moLinkBangTimKiem){
                    tikTokService.logInfo("Sử dụng phương pháp tìm kiếm", "Tìm kiếm", "Phương pháp")
                    startFollowingUsersBySearch()
                }else{
                    tikTokService.logInfo("Sử dụng phương pháp mở profile trực tiếp", "Mở profile", "Phương pháp")
                    startFollowingUsers()
                }
            } else {
                tikTokService.logError("Không thể chuyển về trang Home", null)
                return
            }

        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong FollowUserWorkflow", e)
        } finally {
            tikTokService.logInfo(
                "Kết thúc workflow",
                "Thành công: $successCount, Thất bại: $failCount",
                "Hoàn tất"
            )
            hideWorkflowStatus()
        }
    }

    /**
     * Bắt đầu quá trình follow users
     */
    private suspend fun startFollowingUsers() {
        isRunning = true
        successCount = 0
        failCount = 0

        // Random số lượng user cần follow
        val targetUserCount = Random.nextInt(
            config.soLuongUser.first,
            config.soLuongUser.last + 1
        )

        Log.d(TAG, "🎯 Mục tiêu follow: $targetUserCount người dùng")
        tikTokService.logInfo(
            "Bắt đầu follow",
            "Mục tiêu: $targetUserCount người dùng",
            "Đang xử lý"
        )
        tikTokService.showToast("Bắt đầu theo dõi $targetUserCount người dùng.")

        var processedCount = 0

        for (username in config.danhSachNguoiDung) {
            if (!isRunning || processedCount >= targetUserCount) break

            tikTokService.logInfo(
                "Xử lý user ${processedCount + 1}/$targetUserCount",
                "Username: @$username",
                "Đang xử lý"
            )

            var retry = 0
            var success = false
            while (retry < config.exit_fail_count && !success) {
                tikTokService.logInfo("Thử lần ${retry + 1} cho @$username")

                tikTokService.logInfo("Đang mở profile @$username...", "Mở profile", "Navigation")
                val profileOpened = tikTokService.openUserProfileDirectly(username)
                delay(3000)

                if (profileOpened) {
                    tikTokService.logInfo("Đã mở profile @$username", "Thành công", "Mở profile")
                    if (performFollow(username)) {
                        tikTokService.showToast("Đã theo dõi thành công @$username.")
                        tikTokService.logInfo("Follow thành công @$username", "Thành công", "Follow")
                        successCount++
                        success = true
                        break
                    } else {
                        retry++
                        failCount++
                        tikTokService.showToast("Theo dõi @$username thất bại (lần $retry).")
                        tikTokService.logInfo("Follow thất bại @$username (lần $retry)", "Thất bại", "Follow")
                    }
                } else {
                    retry++
                    failCount++
                    tikTokService.showToast("Không thể mở trang @$username (lần $retry).")
                    tikTokService.logInfo("Không thể mở profile @$username (lần $retry)", "Thất bại", "Mở profile")
                }

                if (config.thoatKhiFollowFail && failCount >= config.exit_fail_count) {
                    tikTokService.logInfo("Dừng workflow do thất bại $failCount lần", "Dừng", "Dừng")
                    return
                }

                delay(1500)
            }

            processedCount++
            tikTokService.logInfo("Quay lại để xử lý user tiếp theo...", "Quay lại", "Navigation")
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(1500)
        }

        Log.d(TAG, "✅ Hoàn thành: Success=$successCount, Fail=$failCount")
        tikTokService.logInfo("Hoàn thành follow users", "Thành công: $successCount, Thất bại: $failCount", "Hoàn thành")
        tikTokService.showToast("Hoàn thành: ${successCount} thành công, ${failCount} thất bại.")
    }
    /**
     * Bắt đầu quá trình follow users
     */
    private suspend fun startFollowingUsersBySearch() {
        try {
            tikTokService.logInfo("Bắt đầu follow users bằng tìm kiếm", "Khởi động", "Tìm kiếm")
            
            if (!prepareAndNavigateToSearch()) {
                tikTokService.logInfo("[$logTag] Không thể điều hướng đến trang tìm kiếm. Dừng workflow.")
                tikTokService.logError("Không thể điều hướng đến trang tìm kiếm", null)
                showToast("Lỗi: Không thể vào trang tìm kiếm")
                return
            }

            tikTokService.logInfo("Đã vào trang tìm kiếm", "Thành công", "Tìm kiếm")

            for ((index, keyword) in config.danhSachNguoiDung.withIndex()) {
                if (keyword.isBlank()) continue

                tikTokService.logInfo(
                    "Xử lý từ khóa ${index + 1}/${config.danhSachNguoiDung.size}",
                    "Từ khóa: '$keyword'",
                    "Đang tìm kiếm"
                )
                showToast("Đang xử lý từ khóa: '$keyword'")

                if (performSearchAndSelectVideo(keyword)) {
                    tikTokService.logInfo("Hoàn thành xử lý từ khóa: '$keyword'", "Thành công", "Từ khóa")

                    // Sau khi hoàn thành tương tác với tất cả video của từ khóa, quay lại trang tìm kiếm
                    if (index < config.danhSachNguoiDung.size - 1) {
                        tikTokService.logInfo("[$logTag] Hoàn thành từ khóa '$keyword', quay lại trang tìm kiếm cho từ khóa tiếp theo.")
                        tikTokService.logInfo("Quay lại trang tìm kiếm cho từ khóa tiếp theo...", "Quay lại", "Navigation")
                        if (!navigateBackToSearch()) {
                            tikTokService.logError("Không thể quay lại trang tìm kiếm. Dừng workflow.", null)
                            break
                        }
                        resetInteractionState("chuyển từ khóa")
                    }
                } else {
                    tikTokService.logInfo("[$logTag] Không tìm thấy video cho từ khóa '$keyword' hoặc không thể chọn video.")
                    tikTokService.logInfo("Không thể xử lý từ khóa: '$keyword'", "Thất bại", "Từ khóa")
                    // Nếu không tìm thấy user, vẫn cần quay lại trang tìm kiếm cho từ khóa tiếp theo
                    if (index < config.danhSachNguoiDung.size - 1) {
                        if (!navigateBackToSearch()) {
                            tikTokService.logError("Không thể quay lại trang tìm kiếm. Dừng workflow.", null)
                            break
                        }
                        resetInteractionState("chuyển từ khóa")
                    }
                }
            }
            
            tikTokService.logInfo("Hoàn thành tất cả từ khóa", "Thành công", "Hoàn thành")
        } catch (e: Exception) {
            tikTokService.logInfo("[$logTag] Lỗi nghiêm trọng trong quá trình thực thi: ${e.message}")
            tikTokService.logError("Lỗi nghiêm trọng trong quá trình thực thi", e)
            showToast("Lỗi nghiêm trọng, dừng workflow")
        }
    }
    private suspend fun resetInteractionState(reason: String) {
        tikTokService.logInfo("[$logTag] 🔄 Re-initializing services and clearing cache ($reason)...", "Reset state")
        interaction = BaseAppInteraction(service)
        val root = service.rootInActiveWindow
        if (root != null) {
            val allNodes = interaction.getAllNodes(root)
            allNodes.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)
        }
        tikTokService = TikTokBaseService(service)
        delay(500) // Delay nhỏ sau khi clear cache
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
        tikTokService.logInfo("Đang tìm kiếm từ khóa: '$keyword'", "Tìm kiếm", "Input keyword")
        showToast("Tìm kiếm: '$keyword'")
        
        val editSearch = tikTokService.findNodeByRelativeXPath("RelativeLayout[0]/RelativeLayout[0]/FrameLayout[2]/EditText[0]")

        if (editSearch == null) {
            tikTokService.logError("Không tìm thấy ô nhập liệu tìm kiếm.", null)
            return false
        }

        tikTokService.logInfo("Đang nhập từ khóa vào ô tìm kiếm...", "Nhập text", "Input")
        val inputSuccess = tikTokService.inputText(editSearch, keyword)
        editSearch.recycle() // Đừng quên recycle node sau khi dùng

        if (!inputSuccess) {
            tikTokService.logError("Nhập từ khóa '$keyword' vào ô tìm kiếm thất bại.", null)
            return false
        }

        tikTokService.logInfo("Đã nhập từ khóa: '$keyword'", "Thành công", "Input text")
        delay(1000) // Chờ một chút sau khi nhập

        // ấn vào nút tìm kiếm
        tikTokService.logInfo("Đang click nút tìm kiếm...", "Click Search", "Search button")
        val searchBtnNode = tikTokService.clickNodeByRelativeXPath("RelativeLayout[0]/RelativeLayout[0]/FrameLayout[3]/Button[0]")
        if(!searchBtnNode){
            tikTokService.logError("Không tìm thấy nút tìm kiếm bằng XPath.", null)
            // Có thể thử thêm phương pháp tìm kiếm khác ở đây nếu cần
            return false
        }
        
        tikTokService.logInfo("Đã click nút tìm kiếm", "Thành công", "Search button")
        delay(2500) // Chờ kết quả tải
        
        showToast("Chuyển sang tab Người dùng")
        tikTokService.logInfo("Đang chuyển tab Người dùng...", "Click tab", "User tab")
        val btnVideo = tikTokService.clickNodeByTextOrId(service, textSearch ="Người dùng", className = "android.widget.FrameLayout")
        if(!btnVideo){
            tikTokService.logError("Không tìm thấy nút Người dùng", null)
            return false
        }
        
        tikTokService.logInfo("Đã chuyển tab Người dùng", "Thành công", "User tab")
        showToast("Đợi 10s để tải danh sách người dùng...")
        tikTokService.logInfo("Đang đợi danh sách người dùng tải...", "Đợi tải", "Loading")
        delay(10000) // Chờ kết quả tải
        
        showToast("Follow người dùng ngẫu nhiên")
        tikTokService.logInfo("Bắt đầu follow người dùng...", "Follow", "Xử lý")
        
        //Follow
        val firstFollow = tikTokService.clickNodeByRelativeXPath("ViewGroup[0]/ViewPager[0]/LinearLayout[1]/FrameLayout[0]/ViewGroup[0]/ViewGroup[0]/FrameLayout[0]/RecyclerView[0]/Button[0]/RelativeLayout[0]/FrameLayout[1]/Button[0]")
        if(firstFollow){
            showToast("Đã thực hiện Follow người đầu tiên")
            tikTokService.logInfo("Follow người đầu tiên thành công", "Thành công", "Follow")
        }else{
            delay(6000)
            showToast("Người đầu tiên đã follow, thực hiện follow random")
            tikTokService.logInfo("Người đầu tiên đã follow, thực hiện follow random", "Đã follow", "Follow")
            tikTokService.scrollDownTikTokUserList()
            delay(3000)
            val tryFollow = tikTokService.clickNodeByTextOrId(service, textSearch ="Follow", className = "android.widget.Button", searchMatchText = true)
            delay(3000)
            if(!tryFollow){
                tikTokService.logError("Đã thực hiện Follow hết rồi", null)
                return false
            }else{
                showToast("Đã thực hiện Follow")
                tikTokService.logInfo("Follow random thành công", "Thành công", "Follow")
            }
        }
        delay(2500)
        return true
    }

    private suspend fun prepareAndNavigateToSearch(): Boolean {
        showToast("Vào trang tìm kiếm...")
        tikTokService.logInfo("Đang vào trang tìm kiếm...", "Vào Search", "Navigation")
        
        var iconSearch = tikTokService.clickNodeByRelativeXPath("FrameLayout[0]/FrameLayout[1]/LinearLayout[0]/FrameLayout[0]/FrameLayout[0]/ImageView[1]")
        if(!iconSearch){
            tikTokService.logInfo("[$logTag] Không thể click vào icon tìm kiếm.")
            tikTokService.logError("Không thể click vào icon tìm kiếm", null)
            return false
        }

        tikTokService.logInfo("Đã click icon tìm kiếm", "Thành công", "Click icon")
        delay(2000) // Chờ trang tìm kiếm tải
        tikTokService.logInfo("Đã vào trang tìm kiếm", "Thành công", "Vào Search")
        return true
    }

    private fun showToast(message: String) {
        handler.post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    /**
     * Thực hiện follow user
     */
    private suspend fun performFollow(username: String): Boolean {
        try {
            tikTokService.logInfo("Kiểm tra trạng thái follow cho @$username...")

            // 1. Kiểm tra xem đã follow chưa bằng cách tìm các chỉ báo rõ ràng

            // 2. Nếu chưa follow, tìm nút "Follow" để click
            val followButtonTexts = listOf("Follow", "Theo dõi")
            var followButton: AccessibilityNodeInfo? = null

            for (text in followButtonTexts) {
                followButton = tikTokService.findNodeByTextOrId(
                    service,
                    textSearch = text,
                    className = "android.widget.TextView",
                    searchMatchText = true,
                    logTag = TAG
                )
                if (followButton != null) break
            }
            // 3. Click nút Follow nếu tìm thấy
            if (followButton == null) {
                tikTokService.logError("Không tìm thấy nút 'Follow' cho @$username.", null)
                tikTokService.logAllElementsOnScreen()
                return false
            }

            tikTokService.logInfo("Tìm thấy nút 'Follow', đang thực hiện click...")
            val clicked = tikTokService.interaction.clickNearestClickableAncestor(followButton)
            followButton.recycle()

            if (!clicked) {
                tikTokService.logError("Click vào nút 'Follow' thất bại.", null)
                return false
            }

            tikTokService.logInfo("Click 'Follow' thành công. Đợi xử lý...")
            delay(2500)

            // 4. Xử lý dialog tài khoản riêng tư
            handleFollowDialog()

            return true

        } catch (e: Exception) {
            tikTokService.logError("Lỗi nghiêm trọng trong performFollow: ${e.message}", e)
            return false
        }
    }

    /**
     * Xử lý dialog khi follow (nếu có)
     */
    private suspend fun handleFollowDialog(): Boolean {
        val dialogButtons = listOf("OK", "Đồng ý")
        for (buttonText in dialogButtons) {
            val buttonNode = tikTokService.findNodeByTextOrId(
                service,
                textSearch = buttonText,
                className = "android.widget.Button",
                searchMatchText = true,
                timeout = 500
            )
            if (buttonNode != null) {
                tikTokService.logInfo("Phát hiện dialog, nhấn '$buttonText'.")
                val clicked = tikTokService.interaction.clickNode(buttonNode)
                buttonNode.recycle()
                return clicked
            }
        }
        tikTokService.logInfo("Không tìm thấy dialog nào.")
        return true // Không có dialog cũng coi như OK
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
        Log.d(TAG, "🛑 Dừng follow user workflow")
    }
}

/**
 * Extension IntRange để random
 */
private fun IntRange.random(): Int {
    return Random.nextInt(this.first, this.last + 1)
}
