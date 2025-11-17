package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay

data class ChangeBioConfig(
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Đổi tiểu sử",
    val bioList: List<String> = emptyList() // Danh sách nội dung bio (từ dropdown)
)

class ChangeBioManager(
    private val service: AccessibilityService,
    private val config: ChangeBioConfig
) {

    private val context = service.applicationContext
    private val tikTokService = TikTokBaseService(service)

    suspend fun run() {
        if (!config.isEnabled) return
        if (config.bioList.isEmpty()) {
            tikTokService.logError("Không có nội dung tiểu sử để thay đổi", null)
            return
        }

        val bioText = config.bioList.random()

        showStatus("Đổi tiểu sử", "Nội dung: $bioText")
        tikTokService.logInfo("Bắt đầu thay đổi tiểu sử", "Khởi động", "Bắt đầu")

        try {
            /// Đảm bảo đã chuyển đến tab Home với nhiều nỗ lực hơn
            tikTokService.logInfo("Đang chuyển về trang Home...", "Về Home", "Tìm tab")
            var onHomePage = tikTokService.isMenuHomeVisible()
            var attempts = 0
            val maxHomeAttempts = 3 // Số lần thử tối đa để về Home

            while (!onHomePage && attempts < maxHomeAttempts) {
                attempts++
                if (tikTokService.clickMenuHome()) {
                    delay(1500) // Chờ UI cập nhật
                    onHomePage = tikTokService.isMenuHomeVisible()
                }

                if (!onHomePage) {
                    if (tikTokService.findHomeButtonAndClickByCoordinate()) {
                        delay(1500) // Chờ UI cập nhật
                        onHomePage = tikTokService.isMenuHomeVisible()
                    }
                }

                if (onHomePage) {
                    tikTokService.logInfo("Đã ở trang Home", "Thành công", "Về Home")
                    break
                } else {
                    if (attempts < maxHomeAttempts) delay(2000) // Chờ trước khi thử lại
                }
            }

            tikTokService.logInfo("Đang mở trang Profile...", "Mở Profile", "Click Profile")
            tikTokService.clickMenuProfile()
            tikTokService.logInfo("Đang tìm nút Sửa hồ sơ...", "Tìm nút sửa", "Tìm nút")

            val firstAttemptSuccess = tikTokService.clickNodeByRelativeXPath("TabHost[0]/FrameLayout[0]/FrameLayout[0]/RelativeLayout[0]/LinearLayout[0]/LinearLayout[1]/FrameLayout[0]/LinearLayout[0]/LinearLayout[0]/LinearLayout[0]/LinearLayout[1]/LinearLayout[2]/Button[0]")

            if (!firstAttemptSuccess) {
                val secondAttemptSuccess = tikTokService.clickNodeByRelativeXPath("TabHost[0]/FrameLayout[0]/FrameLayout[0]/RelativeLayout[0]/LinearLayout[1]/FrameLayout[0]/LinearLayout[0]/LinearLayout[0]/LinearLayout[0]/LinearLayout[0]/RelativeLayout[0]/LinearLayout[1]/LinearLayout[0]/Button[0]")

                if (!secondAttemptSuccess) {
                    tikTokService.clickNodeByTextOrId(service,textSearch = "Sửa hồ sơ", className = "android.widget.Button", searchMatchText = true)
                }
            }

            tikTokService.logInfo("Đã mở trang sửa hồ sơ", "Thành công", "Mở sửa hồ sơ")
            delay(3000)
            
            tikTokService.logInfo("Đang tìm ô nhập tiểu sử...", "Tìm ô nhập", "Tìm EditText")
            tikTokService.clickNodeByIndex(54)
            delay(3000)

            val editText = tikTokService.findFocusedEditText()
            if (editText == null) {
                tikTokService.logError("Không tìm thấy ô nhập Tiểu sử", null)
                return
            }

            tikTokService.logInfo("Đã tìm thấy ô nhập tiểu sử", "Thành công", "Tìm EditText")
            delay(1500)
            
            tikTokService.logInfo("Đang xóa nội dung cũ...", "Xóa nội dung", "Clear text")
            tikTokService.clearEditText(editText)
            delay(1500)
            
            tikTokService.logInfo("Đang nhập tiểu sử mới: $bioText", "Nhập text", "Input text")
            tikTokService.inputText(editText,bioText)
            delay(1000)

            // Click Lưu
            tikTokService.logInfo("Đang lưu tiểu sử...", "Lưu", "Click Lưu")
            val saved = tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "Lưu",
                logTag = "ChangeBio",
                clickToNode = true
            )
            delay(3000)
            if (saved) {
                tikTokService.logInfo("Đã cập nhật tiểu sử thành công", "Hoàn thành", "Thành công")
            } else {
                tikTokService.logError("Không thể lưu tiểu sử", null)
            }

            tikTokService.logInfo("Workflow thay đổi tiểu sử hoàn thành!", "Hoàn thành", "Kết thúc")

        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi đổi tiểu sử", e)
        } finally {
            hideStatus()
        }
    }

    private fun showStatus(status: String, detail: String = "") {
        WorkflowOverlayService.updateStatus(context, status, detail)
    }

    private fun hideStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }
}
