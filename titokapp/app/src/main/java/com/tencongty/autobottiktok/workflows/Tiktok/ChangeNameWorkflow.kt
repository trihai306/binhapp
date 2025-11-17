package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay

enum class NameChangeMode {
    NGẪU_NHIÊN, // Lấy tên ngẫu nhiên từ danh sách
    THEO_FILE   // Lấy từ danh sách tên có sẵn
}

enum class NameLocale {
    VIETNAMESE,
    INTERNATIONAL
}

data class ChangeNameConfig(
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Đổi tên",
    val changeMode: NameChangeMode = NameChangeMode.NGẪU_NHIÊN,
    val locale: NameLocale = NameLocale.VIETNAMESE,
    val nameList: List<String> = emptyList() // nếu chọn theo danh sách
)

class ChangeNameManager(
    private val service: AccessibilityService,
    private val config: ChangeNameConfig
) {

    private val context = service.applicationContext
    private val tikTokService = TikTokBaseService(service)
    private var isRunning = false

    suspend fun run() {
        if (!config.isEnabled) return
        isRunning = true

        try {
            showStatus("Chuẩn bị đổi tên")
            tikTokService.logInfo("Bắt đầu thay đổi tên", "Khởi động", "Bắt đầu")
            
            // Đảm bảo đã chuyển đến tab Home với nhiều nỗ lực hơn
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
            delay(1500)
            
            tikTokService.logInfo("Đang mở trang sửa hồ sơ...", "Mở sửa hồ sơ", "Navigation")
            navigateToEditProfile()
            delay(1500)

            val newName = generateNewName()
            if (newName.isNullOrEmpty()) {
                tikTokService.logError("Không có tên hợp lệ để đổi", null)
                return
            }

            tikTokService.logInfo("Đang thay đổi tên thành: $newName", "Thay đổi tên", "Input tên")
            val success = tikTokService.changeProfileName(newName)

            if (success) {
                tikTokService.logInfo("Đổi tên thành công", "Hoàn thành", "Thành công")
            } else {
                tikTokService.logError("Đổi tên thất bại", null)
            }

            tikTokService.logInfo("Workflow thay đổi tên hoàn thành!", "Hoàn thành", "Kết thúc")

        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi đổi tên", e)
        } finally {
            hideStatus()
        }
    }

    private suspend fun navigateToEditProfile() {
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
    }

    private fun generateNewName(): String? {
        return when (config.changeMode) {
            NameChangeMode.NGẪU_NHIÊN -> {
                if (config.locale == NameLocale.VIETNAMESE) {
                    listOf("Bảo", "Thịnh", "An", "Linh", "Khánh", "Minh", "Phúc", "Trúc").random() +
                            " " +
                            listOf("Nguyễn", "Trần", "Lê", "Phạm", "Đặng").random()
                } else {
                    listOf("Emma", "Liam", "Olivia", "Noah", "Sophia", "James").random() +
                            " " +
                            listOf("Smith", "Johnson", "Taylor", "Williams").random()
                }
            }

            NameChangeMode.THEO_FILE -> {
                if (config.nameList.isEmpty()) null else config.nameList.random()
            }
        }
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
