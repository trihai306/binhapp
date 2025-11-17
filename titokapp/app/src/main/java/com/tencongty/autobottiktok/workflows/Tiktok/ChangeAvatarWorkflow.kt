package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import java.io.File

data class ChangeAvatarConfig(
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Cập nhật ảnh đại diện",
    val imagePaths: List<String> = emptyList(),  // Danh sách ảnh
    val deleteUsedImage: Boolean = false         // Xóa ảnh sau khi dùng
)

class ChangeAvatarManager(
    private val service: AccessibilityService,
    private val config: ChangeAvatarConfig
) {
    private val context = service.applicationContext
    private val tikTokService = TikTokBaseService(service)

    suspend fun run() {
        if (!config.isEnabled) return
        if (config.imagePaths.isEmpty()) {
            tikTokService.logError("Không có ảnh đại diện nào để cập nhật", null)
            return
        }

        showStatus("Đang cập nhật ảnh đại diện")
        tikTokService.logInfo("Bắt đầu cập nhật ảnh đại diện", "Khởi động", "Bắt đầu")

        try {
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
            delay(3000)

            // Mở thẳng trang Sửa hồ sơ bằng Intent để tăng tốc
            tikTokService.logInfo("Đang mở trang Profile...", "Mở Profile", "Click Profile")
            tikTokService.clickMenuProfile()
            delay(3000)
            
            // Mở giao diện chỉnh sửa ảnh đại diện
            tikTokService.logInfo("Đang tìm nút Sửa hồ sơ...", "Tìm nút sửa", "Tìm nút")

            val firstAttemptSuccess = tikTokService.clickNodeByRelativeXPath("TabHost[0]/FrameLayout[0]/FrameLayout[0]/RelativeLayout[0]/LinearLayout[0]/LinearLayout[1]/FrameLayout[0]/LinearLayout[0]/LinearLayout[0]/LinearLayout[0]/LinearLayout[1]/LinearLayout[2]/Button[0]")

            if (!firstAttemptSuccess) {
                val secondAttemptSuccess = tikTokService.clickNodeByRelativeXPath("TabHost[0]/FrameLayout[0]/FrameLayout[0]/RelativeLayout[0]/LinearLayout[1]/FrameLayout[0]/LinearLayout[0]/LinearLayout[0]/LinearLayout[0]/LinearLayout[0]/RelativeLayout[0]/LinearLayout[1]/LinearLayout[0]/Button[0]")

                if (!secondAttemptSuccess) {
                    tikTokService.clickNodeByTextOrId(service,textSearch = "Sửa hồ sơ", className = "android.widget.Button", searchMatchText = true)
                }
            }

            tikTokService.logInfo("Đã mở trang sửa hồ sơ", "Thành công", "Mở sửa hồ sơ")
            delay(2000)

            //ấn vào avatar
            tikTokService.logInfo("Đang click vào avatar...", "Click avatar", "Tìm avatar")
            if(!tikTokService.clickNodeByRelativeXPath("RelativeLayout[0]/ScrollView[0]/RelativeLayout[0]/LinearLayout[0]/RelativeLayout[0]/FrameLayout[0]/ImageView[1]")){
                tikTokService.logInfo("Không thể click vào avatar, dừng workflow", "Lỗi avatar", "Thất bại")
                return
            }
            tikTokService.logInfo("Đã click vào avatar", "Thành công", "Click avatar")
            delay(4000)
            
            //chọn thư viện
            tikTokService.logInfo("Đang mở thư viện ảnh...", "Mở thư viện", "Chọn thư viện")
            if (!tikTokService.clickNodeByRelativeXPath("FrameLayout[0]/ViewGroup[0]/FrameLayout[0]/FrameLayout[0]/LinearLayout[0]/ScrollView[0]/LinearLayout[0]/Button[1]")){
                tikTokService.logInfo("Không thể mở thư viện ảnh, dừng workflow", "Lỗi thư viện", "Thất bại")
                return
            }
            delay(4000)
            
            // Chọn ảnh
            tikTokService.logInfo("Đang chọn ảnh đại diện...", "Chọn ảnh", "Tìm ảnh")
            val clickChonAnh = tikTokService.clickNodeByRelativeXPath("GridView[0]/FrameLayout[0]/FrameLayout[0]/Button[0]")
            if(clickChonAnh){
                tikTokService.logInfo("Đã chọn ảnh đại diện", "Thành công", "Chọn ảnh")
            }else{
                tikTokService.logInfo("Không tìm thấy nút Chọn ảnh, dừng workflow", "Lỗi chọn ảnh", "Thất bại")
                return
            }
            delay(3000)
            
            //ấn nút tiếp
            tikTokService.logInfo("Đang xử lý các bước tiếp theo...", "Xử lý tiếp", "Nút Tiếp")
            val isNextButton = tikTokService.clickTiepButton(context)
            delay(3000)
            val isNextButton2 = tikTokService.clickNodeByTextOrId(service, textSearch = "Tiếp (1)", className = "android.widget.Button", searchMatchText = true)
            delay(3000)
            
            //ấn nút lưu
            tikTokService.logInfo("Đang lưu ảnh đại diện...", "Lưu ảnh", "Nút Lưu")
            val isSaveButton = tikTokService.clickNodeByTextOrId(service, textSearch = "Lưu", className = "android.widget.Button")
            delay(3000)
            
            // Xử lý đăng ảnh
            tikTokService.logInfo("Đang hoàn tất cập nhật...", "Hoàn tất", "Xử lý cuối")
            val clickUnDang= tikTokService.clickNodeByTextOrId(service, textSearch = "Đăng ảnh này lên Nhật ký", className = "android.widget.TextView")
            if(clickUnDang){
                delay(3000)
                val isSaveButton2 = tikTokService.clickNodeByTextOrId(service, textSearch = "Lưu", className = "android.widget.Button")
            }else{
                delay(3000)
                val isSaveButton2 = tikTokService.clickNodeByTextOrId(service, textSearch = "Lưu & đăng", className = "android.widget.Button")
            }

            delay(10000)
            tikTokService.logInfo("Cập nhật ảnh đại diện thành công", "Hoàn thành", "Xong")

            if (config.deleteUsedImage) {
                try {
                    tikTokService.logInfo("Đang xóa ảnh đã sử dụng...", "Xóa ảnh", "Xóa file")
                    File(config.imagePaths.first()).delete()
                    tikTokService.logInfo("Đã xóa ảnh đã dùng", "Thành công", "Đã xóa")
                } catch (e: Exception) {
                    tikTokService.logError("Không thể xóa ảnh: ${config.imagePaths.first()}", e)
                }
            }

            tikTokService.logInfo("Workflow hoàn thành thành công!", "Hoàn thành", "Kết thúc")

        } catch (e: Exception) {
            tikTokService.logError("Lỗi khi cập nhật ảnh đại diện", e)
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
    fun getGridPosition(imagePath: String, imagePaths: List<String>, imagesPerRow: Int = 4): Pair<Int, Int>? {
        val index = imagePaths.indexOf(imagePath)
        if (index == -1) return null  // Ảnh không tồn tại trong danh sách

        val row = index / imagesPerRow
        val col = index % imagesPerRow
        return Pair(row, col)
    }
}
