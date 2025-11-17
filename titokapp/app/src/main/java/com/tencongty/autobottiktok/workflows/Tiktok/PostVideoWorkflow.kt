package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import kotlinx.coroutines.delay
import java.io.File

/**
 * Cấu hình tạo bài viết và đăng video TikTok
 */
data class PostVideoConfig(
    val isEnabled: Boolean = true,
    val tenHanhDong: String = "Tạo bài viết",

    // Thời gian chờ tải video
    val loadVideoMinTime: Int = 200,
    val loadVideoMaxTime: Int = 300,

    // Nội dung bài đăng
    val title: String? = null,
    val description: String? = null,

    // Cấu hình upload video
    val uploadByFilename: Boolean = false,
    val autoCutEnabled: Boolean = false,
    val multiImageEnabled: Boolean = false,
    val deleteAfterUse: Boolean = true,

    // Cấu hình chỉnh sửa
    val editFilterEnabled: Boolean = false,
    val filterList: List<String> = emptyList(),

    // Cấu hình âm nhạc
    val addMusicTrendEnabled: Boolean = false,

    // Chọn ảnh / video (đường dẫn cục bộ)
    val mediaPathList: List<String> = emptyList(),

    // Gắn tên sản phẩm
    val attachTiktokShopTag: Boolean = false,

    // Tùy chọn nâng cao
    val forceRestartApp: Boolean = true
)

class PostVideoManager(
    private val service: AccessibilityService,
    private val config: PostVideoConfig
) {

    private val context = service.applicationContext
    private val tikTokService = TikTokBaseService(service)

    private var isRunning = false

    suspend fun run() {
        if (!config.isEnabled) return

        isRunning = true
        showStatus("Chuẩn bị đăng video")
        tikTokService.logInfo("Bắt đầu workflow đăng video", "Khởi động", "Bắt đầu")

        try {
            if (!tikTokService.startTikTokApp(config.forceRestartApp)) {
                tikTokService.logError("Không thể khởi động TikTok, dừng workflow.", null)
                return
            }
            tikTokService.logInfo("Đã khởi động TikTok", "Thành công", "Khởi động app")
            delay(3000) // Chờ app khởi động xong

            // Đảm bảo đã chuyển đến tab Home với nhiều nỗ lực hơn
            tikTokService.logInfo("Đang cố gắng chuyển đến tab Home...", "Tìm tab Home")
            var onHomePage = tikTokService.isMenuHomeVisible()
            var attempts = 0
            val maxHomeAttempts = 3 // Số lần thử tối đa để về Home

            while (!onHomePage && attempts < maxHomeAttempts) {
                attempts++
                tikTokService.logInfo("Thử về Home lần $attempts/$maxHomeAttempts", "Về Home ($attempts)")
                if (tikTokService.clickMenuHome()) {
                    tikTokService.logInfo("Đã click menu Home, chờ kiểm tra...", "Kiểm tra Home")
                    delay(1500) // Chờ UI cập nhật
                    onHomePage = tikTokService.isMenuHomeVisible()
                }

                if (!onHomePage) {
                    tikTokService.logInfo("Click menu Home không thành công hoặc chưa về Home, thử click bằng tọa độ.", "Thử tọa độ Home")
                    if (tikTokService.findHomeButtonAndClickByCoordinate()) {
                        tikTokService.logInfo("Đã click Home bằng tọa độ, chờ kiểm tra...", "Kiểm tra Home")
                        delay(1500) // Chờ UI cập nhật
                        onHomePage = tikTokService.isMenuHomeVisible()
                    }
                }

                if (onHomePage) {
                    tikTokService.logInfo("Đã ở trang Home.", "Ở trang Home")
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
            tikTokService.logInfo("Bắt đầu quy trình đăng video.", "Bắt đầu")
            //ấn vào nút quay
            tikTokService.logInfo("Đang tìm nút Quay...", "Tìm nút", "Button")
            var quay = tikTokService.clickNodeByTextOrId(service,textSearch = "Quay",className = "android.widget.Button")
            if (!quay) {
                tikTokService.logInfo("Không tìm thấy nút Quay, hủy cập nhật ảnh đại diện", "", "Hủy")
                return
            }
            tikTokService.logInfo("Đã click nút Quay", "Thành công", "Button")
            delay(3000)

            // Thử click vào nút Tải lên với nhiều XPath khác nhau
            tikTokService.logInfo("Đang tìm nút Tải lên...", "Tìm nút", "Upload button")
            var uploadButtonFound = false
            for (i in 2..4) {
                val xpath = "FrameLayout[$i]/RelativeLayout[0]/FrameLayout[1]/FrameLayout[0]"
                tikTokService.logInfo("Thử click nút Tải lên với XPath: $xpath", "Tải lên", "Thử $i")
                if (tikTokService.clickNodeByRelativeXPath(xpath)) {
                    uploadButtonFound = true
                    tikTokService.logInfo("Click thành công với XPath: $xpath", "Tải lên", "Thành công")
                    break // Thoát khỏi vòng lặp khi đã click thành công
                }
                delay(500) // Chờ một chút trước khi thử lại
            }

            if (!uploadButtonFound) {
                tikTokService.logError("Không thể click vào nút Tải lên sau khi thử nhiều lần. Dừng workflow.", null)
                return
            }

            delay(3000)

            val imageCount = config.mediaPathList.size
            if (imageCount == 0) {
                tikTokService.logError("Không có ảnh nào được cung cấp để đăng.", null)
                return
            }

            tikTokService.logInfo("Chuẩn bị chọn $imageCount ảnh.", "Chọn ảnh", "Số lượng: $imageCount")
            for (i in 0 until imageCount) {
                tikTokService.clickNodeByRelativeXPath("GridView[0]/FrameLayout[${i}]/FrameLayout[0]/Button[0]")
                delay(1000) // Chờ một chút giữa các lần click
            }

            // Xử lý auto cut nếu được bật
            if (config.autoCutEnabled) {
                tikTokService.logInfo("Autocut được bật. Tìm và nhấn nút bằng XPath.", "AutoCut", "Bắt đầu")

                // Sử dụng XPath để tìm và nhấn nút autocut
                val clickedAutoCut = tikTokService.clickNodeByTextOrId(service,textSearch = "AutoCut",className = "android.widget.TextView")

                    if (clickedAutoCut) {
                        tikTokService.logInfo("Đã nhấn nút 'Tự động sửa' bằng XPath. Chờ xử lý...", "AutoCut", "Thành công")

                    // Chờ cho đến khi thông báo "Đang xử lý..." biến mất
                    val processingFinished = tikTokService.waitForNodeToDisappear("Đang xử lý...")
                    
                    if (!processingFinished) {
                        tikTokService.logError("Quá trình xử lý AutoCut mất quá nhiều thời gian. Dừng workflow.", null)
                        return
                    }
                    
                    delay(2000) // Thêm một khoảng chờ ngắn sau khi xử lý xong
                    //click vào nút tiếp
                    if (!tikTokService.clickNodeByTextOrId(service,textSearch = "Tiếp",className = "android.widget.Button")) {
                        tikTokService.logError("Không tìm thấy nút 'Tiếp' sau khi autocut. Dừng workflow.", null)
                        return
                    }
                    delay(10000)
                    //rồi có editText là "Thêm mô tả"
                    val description = config.description ?: "Video hay quá"
                    tikTokService.logInfo("Tìm và nhập mô tả: '$description'", "AutoCut", "Nhập mô tả")

                    // Thay thế typeTextIntoField bằng phương pháp an toàn hơn
                    var editTextNode: AccessibilityNodeInfo? = null
                    try {
                        editTextNode = tikTokService.findNodeByTextOrId(service, textSearch = "Thêm mô tả", className = "android.widget.EditText")
                        if (editTextNode != null) {
                            if (!tikTokService.inputText(editTextNode, description)) {
                                tikTokService.logError("Không thể nhập mô tả cho video sau autocut (dùng inputText). Dừng workflow.", null)
                                return
                            }
                        } else {
                            tikTokService.logError("Không tìm thấy ô 'Thêm mô tả' sau autocut. Dừng workflow.", null)
                            return
                        }
                    } finally {
                        editTextNode?.recycle()
                    }

                    delay(3000)

                    // Nhấn nút Đăng để hoàn tất
                    tikTokService.logInfo("Bắt đầu nhấn nút Đăng", "AutoCut", "Đăng video")
                    val dang = tikTokService.clickNodeByTextOrId(service,textSearch = "Đăng",className = "android.widget.Button", searchMatchText = true)
                    if (!dang) {
                        tikTokService.logInfo("Không tìm thấy nút Đăng, hủy đăng video", "", "Hủy")
                        return
                    }
                    delay(5000)
                    // Kết thúc workflow thành công cho luồng autocut
                    return
                } else {
                    tikTokService.logInfo("Không tìm thấy nút bằng XPath. Bỏ qua.", "AutoCut", "Thất bại, bỏ qua")
                }
            }

            // Các bước tiếp theo của workflow, sẽ chạy dù autocut có được bật, tắt, hay thất bại
            delay(5000)
            var tiep = tikTokService.clickNodeByTextOrId(service,textSearch = "Tiếp",className = "android.widget.Button")
            if (!tiep) {
                tikTokService.logInfo("Không tìm thấy nút Tiếp, hủy cập nhật ảnh đại diện", "", "Hủy")
                return
            }
            delay(10000)
            var tiep2 = tikTokService.clickNodeByTextOrId(service,textSearch = "Tiếp",className = "android.widget.Button")
            if (!tiep2) {
                tikTokService.logInfo("Không tìm thấy nút Tiếp, hủy cập nhật ảnh đại diện", "", "Hủy")
                return
            }
            delay(5000)
            //tìm editText Thêm tiêu đề hấp dẫn và nhập nội dung
            val caption = config.title ?: "Video hay quá"
            tikTokService.logInfo("Tìm và nhập tiêu đề: '$caption'", "PostVideo", "Nhập tiêu đề")
            var captionNode: AccessibilityNodeInfo? = null
            try {
                captionNode = tikTokService.findNodeByTextOrId(service, textSearch = "Thêm tiêu đề", className = "android.widget.EditText")
                if (captionNode != null) {
                    if (!tikTokService.inputText(captionNode, caption)) {
                        tikTokService.logError("Không thể nhập tiêu đề cho video (dùng inputText). Dừng workflow.", null)
                        return
                    }
                } else {
                    tikTokService.logError("Không tìm thấy ô 'Thêm tiêu đề'. Dừng workflow.", null)
                    return
                }
            } finally {
                captionNode?.recycle()
            }

            delay(1000)

            val description = config.description ?: "Video hay quá"
            tikTokService.logInfo("Tìm và nhập mô tả: '$description'", "PostVideo", "Nhập mô tả")
            var descriptionNode: AccessibilityNodeInfo? = null
            try {
                descriptionNode = tikTokService.findNodeByTextOrId(service, textSearch = "mô tả", className = "android.widget.EditText")
                if (descriptionNode != null) {
                    if (!tikTokService.inputText(descriptionNode, description)) {
                        tikTokService.logError("Không thể nhập mô tả cho video (dùng inputText). Dừng workflow.", null)
                        return
                    }
                } else {
                    tikTokService.logError("Không tìm thấy ô 'Thêm mô tả'. Dừng workflow.", null)
                    return
                }
            } finally {
                descriptionNode?.recycle()
            }

            delay(1000)

            //Nhấn nút đăng
            var dang = tikTokService.clickNodeByTextOrId(service,textSearch = "Đăng",className = "android.widget.Button", searchMatchText = true)
            if (!dang) {
                tikTokService.logInfo("Không tìm thấy nút Đăng, hủy đăng video", "", "Hủy")
                return
            }
            delay(5000)
        } catch (e: Exception) {
            tikTokService.logError("Lỗi trong PostVideoManager", e)
        } finally {
            // Xóa các tệp media đã sử dụng nếu được cấu hình
            if (config.deleteAfterUse && config.mediaPathList.isNotEmpty()) {
                tikTokService.logInfo("Bắt đầu xóa các ảnh đã sử dụng...", "Dọn dẹp", "${config.mediaPathList.size} tệp")
                config.mediaPathList.forEach { path ->
                    try {
                        val file = File(path)
                        if (file.exists()) {
                            if (file.delete()) {
                                tikTokService.logInfo("Đã xóa: $path", "Dọn dẹp", "Thành công")
                            } else {
                                tikTokService.logInfo("Không thể xóa: $path", "Dọn dẹp", "Thất bại")
                            }
                        } else {
                            tikTokService.logInfo("Tệp không tồn tại, không cần xóa: $path", "Dọn dẹp", "Bỏ qua")
                        }
                    } catch (e: Exception) {
                        tikTokService.logError("Lỗi khi xóa tệp $path", e)
                    }
                }
            }

            hideStatus()
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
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

