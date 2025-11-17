package com.tencongty.autobottiktok.workflows.Tiktok

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.core.BaseAppInteraction
import com.tencongty.autobottiktok.service.TikTokBaseService
import com.tencongty.autobottiktok.service.WorkflowOverlayService
import com.tencongty.autobottiktok.websocket.WebSocketManager
import kotlinx.coroutines.delay
import com.tencongty.autobottiktok.manager.ProxyManager.callHttpWithoutProxy
import org.json.JSONObject
import kotlin.random.Random

// Định nghĩa cấu hình login
data class LoginConfig(
    val user: String,
    val email: String,
    val pass: String,
    val otp: String,
    val twoFactorEnabled: Boolean = false,
    val backupCodes: List<String> = emptyList()
)


class LoginWorkflow(
    private val service: AccessibilityService,
    private val loginConfig: LoginConfig
) {
    private val interaction = BaseAppInteraction(service)
    private val tikTokService = TikTokBaseService(service)
    private val context = service.applicationContext
    suspend fun run() {
        try {
            // 1. thực hiện đóng ứng dụng trước khi đăng nhập
            showWorkflowStatus("Chuẩn bị đăng nhập...")
            tikTokService.logInfo("Bắt đầu workflow đăng nhập", "Khởi động", "Bắt đầu")
            delay(3000L)
            
            // 2. gọi work flow login
            tikTokService.logInfo("Bắt đầu quy trình đăng nhập", "Đăng nhập", "Xử lý")
            runLoginByEmailUserPassLogic()
            delay(Random.nextLong(3000,4000))
            
            tikTokService.logInfo("Xử lý popup sau đăng nhập...", "Popup", "Xử lý")
            var notNow = tikTokService.clickNodeByTextOrId(service, textSearch = "Not now", clickToNode = false)
            if(notNow){
                var notNow = tikTokService.clickNodeByTextOrId(service, textSearch = "Not now")
                tikTokService.logInfo("Đã xử lý popup 'Not now'", "Thành công", "Popup")
            }else{
                delay(Random.nextLong(3000,4000))
                var thoatGoogle = tikTokService.clickNodeByTextOrId(service, textSearch = "Thoát", clickToNode = false)
                if(thoatGoogle){
                    var thoatGoogle = tikTokService.clickNodeByTextOrId(service, textSearch = "Thoát")
                    tikTokService.logInfo("Đã xử lý popup 'Thoát'", "Thành công", "Popup")
                }
            }
            delay(Random.nextLong(3000,4000))
            tikTokService.logInfo("Hoàn thành workflow đăng nhập", "Thành công", "Hoàn thành")
            showWorkflowStatus("Hoàn thành workflow!")
        } catch (e: Exception) {
            logError("Lỗi nghiêm trọng trong LoginByEmailUserPassLogic tích hợp", e)
        } finally {
            hideWorkflowStatus()
        }
    }

    // --- Logic đăng nhập
    private suspend fun runLoginByEmailUserPassLogic() {
        delay(3000L)
        tikTokService.logInfo("Đang xử lý popup Google...", "Popup Google", "Xử lý")
        tryCloseGoogleLogInPopup()
        delay(3000L)
        
        tikTokService.logInfo("Đang click đăng nhập bằng User/Email...", "Click login", "Navigation")
        clickLoginByUserOrEmail()
        delay(3000)
        
        tikTokService.logInfo("Đang xử lý popup số điện thoại...", "Popup phone", "Xử lý")
        tryClosePhoneNumberLoginInPopup()
        delay(3000)
        
        tikTokService.logInfo("Đang click đăng nhập bằng Email/Username...", "Click email", "Navigation")
        clickLoginByEmailOrUserName()
        delay(3000)
        
        tikTokService.logInfo("Đang tìm ô nhập Email/Username...", "Tìm EditText", "Input")
        val editTextUserNameNode: AccessibilityNodeInfo? =
            tikTokService.findEditTextNode("Email hoặc TikTok ID")
        delay(3000)
        
        if (loginConfig.user.isNotEmpty()) {
            tikTokService.logInfo("Đang nhập Username: ${loginConfig.user}", "Nhập text", "Input")
            editTextUserNameNode?.let {
                val args = Bundle()
                args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    loginConfig.user
                )
                it.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
        } else {
            tikTokService.logInfo("Đang nhập Email: ${loginConfig.email}", "Nhập text", "Input")
            editTextUserNameNode?.let {
                val args = Bundle()
                args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    loginConfig.email
                )
                it.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
        }
        delay(3000)

        // ẩn bàn phím
        tikTokService.logInfo("Đang ẩn bàn phím...", "Ẩn keyboard", "UI")
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        delay(3000)
        
        //interaction.clickNodeRobust(service,"com.ss.android.ugc.trill:id/dq8")
        //tikTokService.strategyCoordinateClick()
        //clickContinue()
        tikTokService.logInfo("Đang click nút Tiếp tục...", "Click Continue", "Button")
        val clickContinue = tikTokService.clickNodeByXPath("FrameLayout[0]/FrameLayout[0]/FrameLayout[0]/LinearLayout[0]/Button[0]")
        if(!clickContinue){
            delay(3000)
            tikTokService.clickNodeByTextOrId(service, textSearch = "Tiếp tục", resourceId = "com.ss.android.ugc.trill:id/dwc", className = "android.widget.Button" )
        }
        delay(3000)
        
        tikTokService.logInfo("Đang tìm ô nhập mật khẩu...", "Tìm EditText", "Input")
        val editTextPasswordNode: AccessibilityNodeInfo? =
            tikTokService.findEditTextNode("Mật khẩu")
        delay(3000)
        
        if (loginConfig.pass.isNotEmpty()) {
            tikTokService.logInfo("Đang nhập mật khẩu", "Nhập password", "Input")
            editTextPasswordNode?.let {
                val args = Bundle()
                args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    loginConfig.pass
                )
                it.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
        } else {
            tikTokService.logInfo("Đang nhập OTP", "Nhập OTP", "Input")
            editTextPasswordNode?.let {
                val args = Bundle()
                args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    loginConfig.otp
                )
                it.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
        }
        delay(3000)

        // ẩn bàn phím
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

        // giải 2capcha
        // solveWithSafetyNet()
        delay(3000)
        //tikTokService.strategyCoordinateClick()
        val clickContinue2 = tikTokService.clickNodeByXPath("FrameLayout[0]/FrameLayout[0]/FrameLayout[0]/LinearLayout[0]/Button[0]")
        if (clickContinue2){
            tikTokService.clickNodeByTextOrId(service, textSearch = "Tiếp tục", resourceId = "com.ss.android.ugc.trill:id/dt0", className = "android.widget.Button" )
        }
        else {
            delay(3000)
            tikTokService.clickNodeByTextOrId(service, textSearch = "Tiếp tục", resourceId = "com.ss.android.ugc.trill:id/dwc", className = "android.widget.Button" )
        }
        tikTokService.logInfo("CapchaResolve", "Đang điền 2FA", "Kiểm tra 2FA")
        delay(3000)
        val check2Fa = tikTokService.clickNodeByTextOrId(service, textSearch = "Ứng dụng xác thực", className = "android.widget.TextView", clickToNode = false)
        if (check2Fa) {
            delay(5000)
            
            // Xử lý 2FA: ưu tiên sử dụng backup codes nếu có
            val otpToken = if (loginConfig.twoFactorEnabled && loginConfig.backupCodes.isNotEmpty()) {
                // Sử dụng backup code đầu tiên
                // Fallback về 2fa.live service
                val getRes: String? = callHttpWithoutProxy(
                    url = "https://2fa.live/tok/"+loginConfig.backupCodes[0],
                    method = "GET"
                )
                if (getRes == null) {
                    Log.e("LoginWorkflow", "❌ GET 2FA token FAILED")
                    return
                }
                val bodyString = getRes
                val wrapper = JSONObject(bodyString)
                wrapper.optString("token")

            } else {
                // Fallback về 2fa.live service
                val getRes: String? = callHttpWithoutProxy(
                    url = "https://2fa.live/tok/"+loginConfig.otp,
                    method = "GET"
                )
                if (getRes == null) {
                    Log.e("LoginWorkflow", "❌ GET 2FA token FAILED")
                    return
                }
                val bodyString = getRes
                val wrapper = JSONObject(bodyString)
                wrapper.optString("token")
            }
            Log.e("BackUpCode","✅ Sử dụng backup code: ${otpToken}")
            if (otpToken.isNullOrBlank()) {
                Log.e("LoginWorkflow", "❌ Không thể lấy được OTP token")
                return
            }

            val editTextOTPNode: AccessibilityNodeInfo? =tikTokService.findFocusedEditText()
            delay(3000)
            editTextOTPNode?.let {
                val args = Bundle()
                args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    otpToken
                )
                it.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }

            delay(3000)
            tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "Tin tưởng thiết bị này để bỏ qua xác minh 2",
                className = "android.widget.TextView"
            )
            delay(3000)
            val checkContinue = tikTokService.clickNodeByTextOrId(service, textSearch = "Tiếp tục", className = "android.widget.Button")
            delay(5000)
            if (checkContinue) {
                tikTokService.logInfo("CapchaResolve", "Đã điền 2FA", "Kiểm tra 2FA")
            }
        }

    }
//    fun solveWithSafetyNet() {
//        SafetyNet.getClient(activity)
//            .verifyWithRecaptcha(RECAPTCHA_SITE_KEY)
//            .addOnSuccessListener { response: SafetyNetApi.RecaptchaTokenResponse ->
//                val userResponseToken = response.tokenResult
//                if (!userResponseToken.isNullOrEmpty()) {
//                    // Gửi token này lên server để verify
//                    injectRecaptchaResponse(userResponseToken)
//                }
//            }
//            .addOnFailureListener { e ->
//                Log.e("TAG", "SafetyNet error", e)
//            }
//    }

    private fun injectRecaptchaResponse(token: String) {
        val root = service.rootInActiveWindow ?: return
        // giả sử input reCAPTCHA có id resource là recaptcha_input
        val nodes = root.findAccessibilityNodeInfosByViewId("com.yourapp:id/recaptcha_input")
        if (nodes.isNotEmpty()) {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, token)
            }
            nodes[0].performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            // sau đó bấm nút submit nếu cần
            val submit = root.findAccessibilityNodeInfosByViewId("com.yourapp:id/btn_submit")
            if (submit.isNotEmpty()) submit[0].performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
    }


    private suspend fun openAccountSwitcher(): Boolean {
        tikTokService.logInfo("Mở trình chuyển tài khoản", "", "Account switcher")
        repeat(3) {
            if (tikTokService.clickUserAvatarOnProfileHeader()) {
                delay(3000)
                return true
            }
            delay(1000)
        }
        return false
    }

    private suspend fun clickHoSoTaiKhoan() {
        tikTokService.clickNodeByTextOrId(
            service,
            textSearch = "Hồ sơ",
            resourceId = "com.ss.android.ugc.trill:id/kck",
            searchMatchText = true,
            logTag = "Login"
        )
    }

    private suspend fun clickLoginByUserOrEmail() {
        tikTokService.clickNodeByTextOrId(
            service,
            textSearch = "Sử dụng số điện thoại/email/tên người dùng",
            resourceId = "com.ss.android.ugc.trill:id/cgw",
            logTag = "Login"
        )
    }

    private suspend fun tryCloseGoogleLogInPopup() {
        var tryCloseGoogleLogInPopup = tikTokService.clickNodeByTextOrId(
            service,
            textSearch = "Thoát",
            resourceId = "//android.widget.TextView[@text=\"Thoát\"]",
            logTag = "Login",
            clickToNode = false
        )
        tikTokService.logInfo(
            "Mở Thêm tryCloseGoogleLogInPopup:$tryCloseGoogleLogInPopup",
            "",
            "Thêm tài khoản"
        )
        if (tryCloseGoogleLogInPopup) {
            tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "Thoát",
                resourceId = "//android.widget.TextView[@text=\"Thoát\"]",
                logTag = "Login",
                clickToNode = true
            )
        }
    }

    private suspend fun tryClosePhoneNumberLoginInPopup() {
        val result = tikTokService.clickNodeByTextOrId(
            service,
            textSearch = "KHÔNG TÀI KHOẢN NÀO TRONG SỐ CÁC TÀI KHOẢN TRÊN",
            resourceId = "com.google.android.gms:id/cancel",
            searchMatchText = true,
            logTag = "Login",
            clickToNode = false
        )
        if (result) {
            tikTokService.logInfo(
                "Đóng đề xuất số điện thoại",
                "Có đề xuất số điện thoại",
                "đóng đề xuất"
            )
            tikTokService.clickNodeByTextOrId(
                service,
                textSearch = "KHÔNG TÀI KHOẢN NÀO TRONG SỐ CÁC TÀI KHOẢN TRÊN",
                resourceId = "com.google.android.gms:id/cancel",
                searchMatchText = true,
                logTag = "Login",
                clickToNode = true
            )
        }
    }

    private suspend fun clickLoginByEmailOrUserName() {
        tikTokService.clickNodeByTextOrId(
            service,
            textSearch = "Email/tên người dùng",
            className = "android.widget.TextView",
            logTag = "Login"
        )
    }

    private suspend fun clickContinue() {
        tikTokService.clickNodeByTextOrId(
            service,
            textSearch = "Tiếp tục",
            resourceId = "com.ss.android.ugc.trill:id/dt0",
            className = "android.widget.Button",
            searchMatchText = true,
            logTag = "Login"
        )
    }

    // --- Overlay helper ---
    private fun showWorkflowStatus(status: String, details: String = "") {
        WorkflowOverlayService.updateStatus(context, status, details)
    }

    private fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }

    private fun logError(message: String, e: Exception?) {
        val errorMessage = if (e != null) "$message: ${e.message}" else message
        WebSocketManager.sendLog(errorMessage)
    }
}
