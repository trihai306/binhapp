package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay

/**
 * Cấu hình chuyển đổi tài khoản TikTok
 */
data class SwitchAccountConfig(
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Chuyển tài khoản TikTok",
    val targetAccountUsername: String, // Username tài khoản cần chuyển sang
    val maxRetry: Int = 3,             // Số lần thử chuyển
    val delayBetweenSteps: Int = 2000  // Delay giữa các bước (ms)
)

class SwitchAccountManager(
    private val service: AccessibilityService,
    private val config: SwitchAccountConfig
) {

    companion object {
        private const val TAG = "SwitchAccountWorkflow"
    }

    private val context = service.applicationContext
    private val tikTokService = TikTokBaseService(service)

    private var isRunning = false

    suspend fun run() {
        try {
            // Hiển thị overlay
            tikTokService.showWorkflowStatus(context.getString(R.string.preparing))
            tikTokService.logInfo("Bắt đầu workflow chuyển tài khoản", "Khởi động", "Bắt đầu")

            if (!config.isEnabled) {
                tikTokService.logInfo("Workflow bị tắt", "Switch Account đã bị disable", "Dừng")
                return
            }

            tikTokService.logInfo("Đang chuyển sang tài khoản: ${config.targetAccountUsername}", "Target account", "Username")
            
            // Bước 1: Đảm bảo đang ở trang Profile
            ensureOnProfilePage()
            
            // Bước 2: Mở trình chuyển tài khoản
            openAccountSwitcher()
            
            // Bước 3: Chọn tài khoản
            val success = selectAccountByUsername(config.targetAccountUsername)
            if (success) {
                tikTokService.logInfo("Đã chuyển sang tài khoản: ${config.targetAccountUsername}", "", "Thành công")
            } else {
                tikTokService.logError("Không tìm thấy tài khoản: ${config.targetAccountUsername}", null)
            }

        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi chuyển tài khoản", e)
        } finally {
            hideStatus()
        }
    }

    private suspend fun ensureOnProfilePage() {
        // Kiểm tra TikTok đang chạy
        if (!tikTokService.ensureTikTokIsRunning()) {
            return
        }
        
        tikTokService.logInfo("Đi tới trang Cá nhân", "", "Mở Profile")
        
        // Hiển thị countdown: "Mở trang Profile (3, 2, 1)"
        WorkflowOverlayService.showActionCountdown(
            context = context,
            actionName = "Mở trang Profile",
            seconds = 3,
            onTick = { secondsLeft ->
                tikTokService.logInfo("⏳ Mở trang Profile ($secondsLeft giây)",
                    context.getString(R.string.preparing), "Countdown: $secondsLeft")
            }
        )
        
        repeat(3) {
            if (!tikTokService.ensureTikTokIsRunning()) {
                return
            }
            
            if (tikTokService.clickMenuProfile()) {
                delay(config.delayBetweenSteps.toLong())
                return
            }
            delay(1000)
        }
    }

    private suspend fun openAccountSwitcher() {
        // Kiểm tra TikTok đang chạy
        if (!tikTokService.ensureTikTokIsRunning()) {
            return
        }
        
        tikTokService.logInfo("Mở trình chuyển tài khoản", "", "Account switcher")
        
        // Hiển thị countdown: "Mở trình chuyển tài khoản (3, 2, 1)"
        WorkflowOverlayService.showActionCountdown(
            context = context,
            actionName = "Mở trình chuyển tài khoản",
            seconds = 3,
            onTick = { secondsLeft ->
                tikTokService.logInfo("⏳ Mở trình chuyển tài khoản ($secondsLeft giây)",
                    context.getString(R.string.preparing), "Countdown: $secondsLeft")
            }
        )
        
        repeat(3) {
            if (!tikTokService.ensureTikTokIsRunning()) {
                return
            }
            
            if (tikTokService.clickUserAvatarOnProfileHeader()) {
                delay(config.delayBetweenSteps.toLong())
                return
            }
            delay(1000)
        }
    }

    private suspend fun selectAccountByUsername(username: String): Boolean {
        // Kiểm tra TikTok đang chạy
        if (!tikTokService.ensureTikTokIsRunning()) {
            return false
        }
        
        tikTokService.logInfo("Tìm và chọn user: $username", "", "Chuyển tài khoản")
        
        // Hiển thị countdown: "Chọn tài khoản (3, 2, 1)"
        WorkflowOverlayService.showActionCountdown(
            context = context,
            actionName = "Chọn tài khoản: $username",
            seconds = 3,
            onTick = { secondsLeft ->
                tikTokService.logInfo("⏳ Chọn tài khoản: $username ($secondsLeft giây)",
                    context.getString(R.string.preparing), "Countdown: $secondsLeft")
            }
        )

        repeat(config.maxRetry) { attempt ->
            // Kiểm tra TikTok đang chạy trước mỗi lần thử
            if (!tikTokService.ensureTikTokIsRunning()) {
                return false
            }
            
            val result = tikTokService.executeWithTikTokCheck("clickNodeByTextOrId") {
                tikTokService.clickNodeByTextOrId(
                    service,
                    textSearch = username,
                    logTag = TAG,
                    clickToNode = true
                )
            } ?: false
            
            if (result) {
                delay(config.delayBetweenSteps.toLong())
                return true
            }

            // Nếu không tìm thấy và chưa phải lần thử cuối, scroll để tìm thêm
            if (attempt < config.maxRetry - 1) {
                // Hiển thị countdown: "Scroll danh sách tài khoản (3, 2, 1)"
                WorkflowOverlayService.showActionCountdown(
                    context = context,
                    actionName = "Scroll danh sách tài khoản",
                    seconds = 3,
                    onTick = { secondsLeft ->
                        tikTokService.logInfo("⏳ Scroll danh sách tài khoản ($secondsLeft giây)",
                            context.getString(R.string.preparing), "Countdown: $secondsLeft")
                    }
                )
                
                tikTokService.executeWithTikTokCheck("scrollForMoreUsers") {
                    tikTokService.scrollForMoreUsers()
                }
                delay(1500)
            }
        }
        return false
    }

    private fun showStatus(status: String, detail: String = "") {
        WorkflowOverlayService.updateStatus(context, status, detail)
    }

    private fun hideStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }

    fun stop() {
        isRunning = false
    }
}
