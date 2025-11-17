package com.tencongty.autobottiktok.service

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import com.tencongty.autobottiktok.core.BaseAppInteraction
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.websocket.WebSocketManager
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.random.Random
import android.graphics.Path
import android.accessibilityservice.GestureDescription
import android.app.Instrumentation
import android.content.ContentValues.TAG
import android.content.Intent
import android.content.res.Resources
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.config.ApiConfig
import com.tencongty.autobottiktok.core.getBoundsRect
import com.tencongty.autobottiktok.core.getClassNameString
import java.util.LinkedList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.CompletableDeferred
import java.util.regex.Pattern
import android.accessibilityservice.AccessibilityService.GestureResultCallback
import android.content.pm.PackageManager
import kotlinx.coroutines.suspendCancellableCoroutine
import android.content.Context
import android.util.DisplayMetrics
import android.view.WindowManager
import com.tencongty.autobottiktok.manager.ProxyManager.callHttpWithoutProxy
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import org.json.JSONObject

open class TikTokBaseService(protected val service: AccessibilityService) {
    val interaction = BaseAppInteraction(service)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun analyzeAndLogCurrentPage(logTag: String = "AnalyzeUI") {
        interaction.analyzeAndLogCurrentPage(logTag)
    }

    // Các package name của TikTok
    private val tikTokPackages = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")

    // Giữ tham chiếu đến context của service
    private val context = service.applicationContext

    /**
     * Click vào một node dựa trên chỉ số của nó trên màn hình, với tùy chọn kiểm tra trang.
     * Nếu `expectedPageIdentifier` được cung cấp, hàm sẽ kiểm tra xem một text/mô tả
     * có tồn tại trên màn hình không trước khi click. Điều này giúp đảm bảo bot
     * đang ở đúng trang. Nếu không, nó sẽ hoạt động như một cú click theo chỉ số thông thường.
     *
     * @param index Chỉ số của node cần click.
     * @param expectedPageIdentifier (Tùy chọn) Một đoạn text đặc trưng của trang để xác thực. Nếu là null, bước kiểm tra sẽ được bỏ qua.
     * @param logTag Tag để ghi log cho hành động này.
     * @return `true` nếu click thành công, ngược lại `false`.
     */
    suspend fun clickNodeByIndex(
        index: Int,
        expectedPageIdentifier: String? = null,
        logTag: String = "TikTokServiceClick"
    ): Boolean {
        // Nếu có định danh trang, hãy kiểm tra nó trước
        if (expectedPageIdentifier != null) {
            logInfo("Checking for page identifier '$expectedPageIdentifier' before clicking index $index", "Verifying Page", "Identifier: $expectedPageIdentifier")

            val onCorrectPage = clickNodeByTextOrId(
                service = service,
                textSearch = expectedPageIdentifier,
                clickToNode = false, // Chỉ kiểm tra, không click
                logTag = logTag
            )

            if (!onCorrectPage) {
                logError("Page check failed. Expected to find '$expectedPageIdentifier', but it was not found. Aborting click.", null)
                logAllElementsOnScreen() // Ghi log toàn bộ màn hình để debug
                return false
            }
            logInfo("Page check successful. Proceeding to click node at index $index", "Clicking node by index", "Index: $index")
        } else {
            // Nếu không có định danh, chỉ ghi log như bình thường
            logInfo("Attempting to click node at index $index (no page check)", "Clicking node by index", "Index: $index")
        }

        // Thực hiện click
        return interaction.clickNodeByIndex(index, logTag)
    }

    suspend fun startTikTokApp(forceRestart: Boolean = true): Boolean {
        try {
            if (forceRestart) {
                // Đảm bảo đóng hoàn toàn TikTok trước khi bắt đầu
                logInfo(
                    "Đang đóng TikTok nếu đang mở để đảm bảo trạng thái sạch.",
                    context.getString(R.string.preparing),
                    "Khởi động lại ứng dụng"
                )
                forceStopTikTok()
            } else {
                val isRunning = tikTokPackages.any { interaction.isAppInForeground(it) }
                if (isRunning) {
                    logInfo("TikTok đã đang chạy, sẽ không khởi động lại.", "Chuẩn bị", "Bỏ qua khởi động lại")
                    return true // Đã chạy, không cần làm gì thêm
                }
                logInfo("TikTok chưa chạy, sẽ khởi động.", "Chuẩn bị", "Khởi động")
            }

            // Mở ứng dụng TikTok
            logInfo("Đang mở TikTok", context.getString(R.string.action_opening_tiktok))
            if (!launchTikTok()) {
                logError("Không thể mở TikTok", null)
                return false
            }
            delay(Random.nextLong(10000,15000))
            return true
        } catch (e: Exception) {
            logError("Lỗi khi khởi động TikTok", e)
            return false
        }
    }

    /**
     * Kiểm tra xem TikTok có đang chạy không
     */
    fun isTikTokRunning(): Boolean {
        return try {
            tikTokPackages.any { interaction.isAppInForeground(it) }
        } catch (e: Exception) {
            logError("Lỗi khi kiểm tra TikTok có đang chạy không", e)
            false
        }
    }

    /**
     * Đảm bảo TikTok đang chạy, nếu không thì mở lại
     * @param maxRetries Số lần thử tối đa
     * @return true nếu TikTok đang chạy, false nếu không thể mở
     */
    suspend fun ensureTikTokIsRunning(maxRetries: Int = 3): Boolean {
        for (attempt in 1..maxRetries) {
            if (isTikTokRunning()) {
                if (attempt > 1) {
                    logInfo("TikTok đã được mở lại thành công sau $attempt lần thử", "Thành công", "App đang chạy")
                }
                return true
            }

            logInfo("TikTok không đang chạy, đang mở lại... (Lần thử $attempt/$maxRetries)", "Đang mở lại TikTok", "Lần thử $attempt")
            
            if (!startTikTokApp(forceRestart = false)) {
                logError("Không thể mở TikTok ở lần thử $attempt", null)
                if (attempt < maxRetries) {
                    delay(2000) // Đợi trước khi thử lại
                }
            } else {
                // Đợi app khởi động xong
                delay(3000)
                if (isTikTokRunning()) {
                    logInfo("TikTok đã được mở lại thành công", "Thành công", "App đang chạy")
                    return true
                }
            }
        }
        
        logError("Không thể đảm bảo TikTok đang chạy sau $maxRetries lần thử", null)
        return false
    }

    /**
     * Thực hiện một thao tác với kiểm tra TikTok đang chạy trước và sau
     * Nếu TikTok bị thoát, tự động mở lại và thử lại thao tác
     * @param actionName Tên thao tác (để log)
     * @param action Thao tác cần thực hiện
     * @param maxRetries Số lần thử tối đa
     * @return Kết quả của thao tác
     */
    suspend fun <T> executeWithTikTokCheck(
        actionName: String,
        maxRetries: Int = 2,
        action: suspend () -> T
    ): T? {
        for (attempt in 1..maxRetries) {
            try {
                // Kiểm tra TikTok đang chạy trước khi thực hiện
                if (!ensureTikTokIsRunning()) {
                    logError("Không thể đảm bảo TikTok đang chạy cho thao tác: $actionName", null)
                    if (attempt < maxRetries) {
                        delay(2000)
                        continue
                    }
                    return null
                }

                // Thực hiện thao tác
                val result = action()

                // Kiểm tra lại sau khi thực hiện
                if (!isTikTokRunning()) {
                    logInfo("TikTok bị thoát sau khi thực hiện $actionName, sẽ thử lại...", "App bị thoát", "Thử lại")
                    if (attempt < maxRetries) {
                        delay(2000)
                        continue
                    }
                }

                return result
            } catch (e: Exception) {
                logError("Lỗi khi thực hiện $actionName (lần thử $attempt/$maxRetries)", e)
                
                // Kiểm tra xem có phải do app bị thoát không
                if (!isTikTokRunning()) {
                    logInfo("TikTok bị thoát trong quá trình thực hiện $actionName, sẽ mở lại và thử lại...", "App bị thoát", "Mở lại")
                    if (attempt < maxRetries) {
                        ensureTikTokIsRunning()
                        delay(2000)
                        continue
                    }
                } else if (attempt < maxRetries) {
                    delay(1000)
                    continue
                }
                
                return null
            }
        }
        
        logError("Không thể thực hiện $actionName sau $maxRetries lần thử", null)
        return null
    }

    suspend fun launchTikTok(): Boolean {
        // Thử khởi động TikTok
        var started = false
        for (packageName in tikTokPackages) {
            logInfo(
                "Đang thử mở $packageName",
                context.getString(R.string.action_opening_tiktok),
                packageName
            )
            if (interaction.startApp(packageName)) {
                started = true
                break
            }
        }

        if (!started) {
            logError("Không thể mở TikTok bằng startApp của BaseAppInteraction", null)
            return false
        } else {
            delay(300L)
            // Kiểm tra xem TikTok đã được mở thành công chưa
            logInfo(
                "Đang chờ TikTok khởi động",
                context.getString(R.string.action_opening_tiktok),
                "Chờ 5 giây..."
            )
            return true
        }
    }

    fun logError(message: String, exception: Exception?) {
        val fullMessage = if (exception != null) "$message: ${exception.message}" else message
        Log.e("TikTokService", fullMessage, exception) // Thêm dòng này
        logger?.log(fullMessage)
        WebSocketManager.sendLog(fullMessage)

        // Cập nhật overlay nếu có lỗi
        showWorkflowStatus("Có lỗi xảy ra", fullMessage)
    }

    // Log helper functions
    fun logInfo(message: String, overlayStatus: String? = null, overlayDetails: String? = "") {
        Log.d("TikTokService", message) // Thêm dòng này
        logger?.log(message)
        WebSocketManager.sendLog(message)

        // Cập nhật overlay nếu cần
        if (overlayStatus != null) {
            showWorkflowStatus(overlayStatus, overlayDetails ?: "")
        }
    }

    fun showToast(message: String, duration: Int = android.widget.Toast.LENGTH_SHORT) {
        mainHandler.post {
            android.widget.Toast.makeText(context, message, duration).show()
        }
    }

    private fun forceStopTikTok() {
        logInfo(
            "Bắt đầu quy trình đóng ứng dụng TikTok",
            context.getString(R.string.preparing),
            "Đóng ứng dụng cũ"
        )

        try {
            // Thử từng package TikTok có thể có
            var success = false
            for (packageName in tikTokPackages) {
                try {
                    @Suppress("DEPRECATION")
                    service.packageManager.getPackageInfo(packageName, 0)
                    // Tìm thấy TikTok đã cài đặt, dùng BaseAppInteraction để đóng app
                    logInfo(
                        "Tìm thấy TikTok đã cài đặt: $packageName",
                        context.getString(R.string.preparing),
                        "Đóng $packageName"
                    )

                    // Sử dụng phương thức forceStopApp mới để mở App Info và nhấn Force Stop
                    success = interaction.forceStopApp(packageName)

                    if (success) {
                        logInfo(
                            "Đã đóng TikTok ($packageName) thành công",
                            context.getString(R.string.preparing),
                            "Đóng thành công"
                        )
                        break
                    }
                } catch (e: Exception) {
                    logger?.log("Không tìm thấy package: $packageName")
                }
            }

            if (!success) {
                logInfo(
                    "Không thể đóng ứng dụng TikTok, tiếp tục quá trình",
                    context.getString(R.string.preparing)
                )
            }
        } catch (e: Exception) {
            logError("Lỗi khi đóng ứng dụng TikTok", e)
        }
    }

    // Phương thức hiển thị overlay
    fun showWorkflowStatus(status: String, details: String = "") {
        // Gửi thông tin tới overlay service
        WorkflowOverlayService.updateStatus(context, status, details)
    }

    // Phương thức ẩn overlay
    fun hideWorkflowStatus() {
        WorkflowOverlayService.hideOverlay(context)
    }

    /**
     * Click vào menu Home - CHỈ tiếng Anh
     */
    suspend fun clickMenuHome(timeout: Long = 5000L): Boolean {
        var result = false
        val latch = CountDownLatch(1)
        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.getClassNameString() == "android.widget.FrameLayout" &&
                        node.getContentDescString() == "Home"
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    interaction.logInfo("✅ Found Home button (FrameLayout, desc: Home)")
                    result = interaction.clickNode(node)
                    interaction.recycleNode(node)
                } else {
                    interaction.logInfo("❌ Home button not found (FrameLayout, desc: Home)")
                }
                latch.countDown()
            }
        )
        try {
            latch.await(timeout + 500, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("clickMenuHome interrupted", e)
        }
        return result
    }

    /**
     * Click vào menu Shop
     */
    fun clickMenuShop(timeout: Long = 5000L): Boolean {
        var result = false
        val latch = CountDownLatch(1)
        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.getClassNameString() == "android.widget.FrameLayout" &&
                        node.getContentDescString() == "Cửa hàng"
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    interaction.logInfo("Tìm thấy nút Shop")
                    result = interaction.clickNode(node)
                    interaction.recycleNode(node)
                } else {
                    interaction.logInfo("Không tìm thấy nút Shop")
                }
                latch.countDown()
            }
        )
        try {
            latch.await(timeout + 500, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("clickMenuShop bị gián đoạn", e)
        }
        return result
    }

    /**
     * Click vào menu Create
     */
    fun clickMenuCreate(timeout: Long = 5000L): Boolean {
        var result = false
        val latch = CountDownLatch(1)
        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.getClassNameString() == "android.widget.Button" &&
                        node.getContentDescString() == "Quay"
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    interaction.logInfo("Tìm thấy nút Create")
                    result = interaction.clickNode(node)
                    interaction.recycleNode(node)
                } else {
                    interaction.logInfo("Không tìm thấy nút Create")
                }
                latch.countDown()
            }
        )
        try {
            latch.await(timeout + 500, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("clickMenuCreate bị gián đoạn", e)
        }
        return result
    }

    /**
     * Click vào menu Mess
     */
    fun clickMenuMess(timeout: Long = 5000L): Boolean {
        var result = false
        val latch = CountDownLatch(1)
        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.getClassNameString() == "android.widget.FrameLayout" &&
                        node.getContentDescString() == "Hộp thư"
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    interaction.logInfo("Tìm thấy nút Mess")
                    result = interaction.clickNode(node)
                    interaction.recycleNode(node)
                } else {
                    interaction.logInfo("Không tìm thấy nút Mess")
                }
                latch.countDown()
            }
        )
        try {
            latch.await(timeout + 500, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("clickMenuMess bị gián đoạn", e)
        }
        return result
    }

    /**
     * Click vào menu Profile
     */
    fun clickMenuProfile(timeout: Long = 5000L): Boolean {
        var result = false
        val latch = CountDownLatch(1)
        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.getClassNameString() == "android.widget.FrameLayout" &&
                        node.getContentDescString() == "Hồ sơ"
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    interaction.logInfo("Tìm thấy nút Profile")
                    result = interaction.clickNode(node)
                    interaction.recycleNode(node)
                } else {
                    interaction.logInfo("Không tìm thấy nút Profile")
                }
                latch.countDown()
            }
        )
        try {
            latch.await(timeout + 500, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("clickMenuProfile bị gián đoạn", e)
        }
        return result
    }

    /**
     *  click vào hoạt động
     */
    fun clickAction(timeout: Long = 5000L): Boolean {
        var result = false
        val latch = CountDownLatch(1)

        // Bước 1: Tìm tất cả node có text chứa "Hoạt động"
        val root = service.rootInActiveWindow
        if (root != null) {
            val allNodes = interaction.getAllNodes(root)
            var foundClickableNode: AccessibilityNodeInfo? = null

            for (node in allNodes) {
                val text = node.getTextString()
                if (text.startsWith("Hoạt động")) {
                    // Nếu node này clickable thì ưu tiên click luôn
                    if (node.isClickable) {
                        foundClickableNode = node
                        break
                    } else {
                        // Nếu không clickable, thử tìm parent clickable
                        var parent = node.parent
                        while (parent != null) {
                            if (parent.isClickable) {
                                foundClickableNode = parent
                                break
                            }
                            parent = parent.parent
                        }
                        if (foundClickableNode != null) break
                    }
                }

            }

            if (foundClickableNode != null) {
                interaction.logInfo("Tìm thấy node Hoạt động, tiến hành click")
                result = interaction.clickNode(foundClickableNode)
                interaction.recycleNode(foundClickableNode)
            } else {
                interaction.logInfo("Không tìm thấy node Hoạt động nào clickable, log các node có text chứa 'Hoạt động' để debug")
                for (node in allNodes) {
                    val text = node.getTextString()
                    if (text.contains("Hoạt động")) {
                        val className = node.getClassNameString()
                        interaction.logDebug("Node chứa 'Hoạt động': class=$className, text='$text', clickable=${node.isClickable}")
                    }
                }
            }
            root.recycle()
            latch.countDown()
        } else {
            interaction.logError("Root node là null, không thể tìm node Hoạt động")
            latch.countDown()
        }

        try {
            latch.await(timeout + 500, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("clickAction bị gián đoạn", e)
        }
        return result
    }

    /**
     * Kiểm tra menu Home có hiển thị không - CHỈ tiếng Anh
     */
    suspend fun isMenuHomeVisible(): Boolean {
        val result = clickNodeByTextOrId(service, textSearch = "Home", className = "android.widget.TextView", clickToNode = false)
        if (result) {
            logInfo("✅ Home button visible")
        } else {
            logInfo("❌ Home button not found")
        }
        return result
    }

    // ❌ REMOVED: waitForMenuHome() - HÀM THỪA, không cần thiết
    // Sử dụng isMenuHomeVisible() thay thế

    /**
     * Lướt video TikTok (vuốt từ dưới lên trên)
     * @param times Số lần lướt
     * @param delayMs Thời gian chờ giữa các lần lướt (ms)
     */
    suspend fun scrollVideos(times: Int = 1, delayMs: Long = 1200L): Boolean {
        try {
            // Lấy kích thước màn hình
            val displayMetrics = service.resources.displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            interaction.logInfo("Scroll video với kích thước màn hình: ${screenWidth}x${screenHeight}")

            var success = false

            // Danh sách các vị trí vuốt có thể thử với nhiều vị trí và phạm vi lướt lớn hơn
            val scrollPositions = listOf(
                // Vị trí giữa màn hình - mặc định
                Pair(screenWidth / 2f, Pair(screenHeight * 0.8f, screenHeight * 0.2f)),
                // Vị trí lệch sang trái
                Pair(screenWidth * 0.3f, Pair(screenHeight * 0.8f, screenHeight * 0.2f)),
                // Vị trí lệch sang phải
                Pair(screenWidth * 0.7f, Pair(screenHeight * 0.8f, screenHeight * 0.2f)),
                // Vị trí thấp hơn với phạm vi rộng hơn
                Pair(screenWidth / 2f, Pair(screenHeight * 0.85f, screenHeight * 0.15f)),
                // Vị trí từ giữa màn hình với phạm vi rộng hơn
                Pair(screenWidth / 2f, Pair(screenHeight * 0.75f, screenHeight * 0.15f))
            )

            for (i in 1..times) {
                var currentScrollSuccess = false

                // Thử từng vị trí trong danh sách
                for ((positionIndex, position) in scrollPositions.withIndex()) {
                    if (currentScrollSuccess) break

                    val (x, yPair) = position
                    val (startY, endY) = yPair

                    interaction.logInfo("Thử vuốt video lần $i, vị trí ${positionIndex + 1}/${scrollPositions.size}: ($x, $startY) -> ($x, $endY)")

                    try {
                        // Tạo đường dẫn cho cử chỉ vuốt với thời gian dài hơn (1000ms thay vì 800ms)
                        val path = Path()
                        path.moveTo(x, startY)
                        path.lineTo(x, endY)
                        val gesture = GestureDescription.Builder()
                            .addStroke(GestureDescription.StrokeDescription(path, 0, 1000L))
                            .build()

                        var swipeGestureSuccess = false
                        val latch = java.util.concurrent.CountDownLatch(1)

                        service.dispatchGesture(
                            gesture,
                            object : AccessibilityService.GestureResultCallback() {
                                override fun onCompleted(gestureDescription: GestureDescription) {
                                    swipeGestureSuccess = true
                                    interaction.logInfo("Cử chỉ vuốt hoàn thành thành công")
                                    latch.countDown()
                                }

                                override fun onCancelled(gestureDescription: GestureDescription) {
                                    swipeGestureSuccess = false
                                    interaction.logInfo("Cử chỉ vuốt bị hủy")
                                    latch.countDown()
                                }
                            },
                            null
                        )

                        // Đợi lâu hơn và check timeout
                        val callbackReceived =
                            latch.await(3000, java.util.concurrent.TimeUnit.MILLISECONDS)

                        if (!callbackReceived) {
                            interaction.logInfo("Timeout chờ callback gesture, coi như thành công và tiếp tục")
                            // Nếu không nhận được callback, coi như gesture đã được gửi thành công
                            swipeGestureSuccess = true
                        }

                        if (swipeGestureSuccess) {
                            interaction.logInfo("Đã thực hiện vuốt tại vị trí ${positionIndex + 1} thành công")
                            currentScrollSuccess = true
                            success = true

                            // Đợi lâu hơn để TikTok xử lý và load video mới
                            delay(1200)

                            break
                        } else {
                            interaction.logInfo("Vuốt video tại vị trí ${positionIndex + 1} thất bại, thử vị trí khác")
                        }
                    } catch (e: Exception) {
                        interaction.logError(
                            "Lỗi khi vuốt ở vị trí ${positionIndex + 1}: ${e.message}",
                            e
                        )
                    }
                    delay(500) // Đợi lâu hơn giữa các lần thử
                }

                // Nếu tất cả các vị trí vuốt không thành công, thử phương pháp đơn giản
                if (!currentScrollSuccess) {
                    interaction.logInfo("Tất cả vị trí vuốt thất bại, thử phương pháp đơn giản")
                    try {
                        // Tạo gesture đơn giản nhất
                        val startY = screenHeight * 0.7f
                        val endY = screenHeight * 0.3f
                        val centerX = screenWidth / 2f

                        val path = Path()
                        path.moveTo(centerX, startY)
                        path.lineTo(centerX, endY)
                        val gesture = GestureDescription.Builder()
                            .addStroke(GestureDescription.StrokeDescription(path, 0, 800L))
                            .build()

                        // Gửi gesture và không đợi callback - coi như thành công
                        service.dispatchGesture(gesture, null, null)

                        // Đợi để gesture hoàn thành
                        delay(1000)

                        currentScrollSuccess = true
                        success = true
                        interaction.logInfo("Đã gửi gesture đơn giản, coi như thành công")

                    } catch (e: Exception) {
                        interaction.logError("Lỗi khi thực hiện gesture đơn giản: ${e.message}", e)
                        // Ngay cả khi có lỗi, vẫn coi như thành công để workflow tiếp tục
                        currentScrollSuccess = true
                        success = true
                        interaction.logInfo("Có lỗi nhưng vẫn tiếp tục workflow")
                    }
                }

                if (!currentScrollSuccess) {
                    interaction.logError("Không thể thực hiện scroll cho lần $i")
                }

                interaction.logInfo("Đợi ${delayMs}ms để video mới tải...")
                delay(delayMs)
            }

            // Thêm thời gian chờ thêm sau khi scroll để đảm bảo video mới được tải
            delay(1000)

            if (!success) {
                interaction.logError("CẢNH BÁO: Không thể scroll video sau nhiều lần thử, vui lòng kiểm tra quyền accessibility")
            }

            return success
        } catch (e: Exception) {
            interaction.logError("Lỗi nghiêm trọng khi scroll video: ${e.message}")
            e.printStackTrace()
            return false
        }
    }

    /**
     * Click vào menu Top Search
     */
    fun clickMenuTopSearch(timeout: Long = 5000L): Boolean {
        var result = false
        val latch = CountDownLatch(1)
        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.getClassNameString() == "android.widget.ImageView" &&
                        (node.getContentDescString().contains("Tìm kiếm", ignoreCase = true) ||
                                node.getContentDescString().contains("Search", ignoreCase = true) ||
                                node.getContentDescString().contains("Khám phá", ignoreCase = true))
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    interaction.logInfo("Tìm thấy nút Top Search (ImageView, desc chứa 'Tìm kiếm/Search/Khám phá')")
                    result = interaction.clickNode(node)
                    interaction.recycleNode(node)
                } else {
                    interaction.logInfo("Không tìm thấy nút Top Search (ImageView, desc chứa 'Tìm kiếm/Search/Khám phá')")
                }
                latch.countDown()
            }
        )
        try {
            latch.await(timeout + 500, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("clickMenuTopSearch bị gián đoạn", e)
        }
        return result
    }

    /**
     * Click vào nút thả tim (BUTTON_LIKE)
     */
    fun clickButtonLike(timeout: Long = 4000L): Boolean {
        val visibleNodes = interaction.getVisibleNodesOnScreen()
        var clicked = false
        try {
            val likeButton = visibleNodes.find { node ->
                interaction.isNodeLive(node) &&
                node.className == "android.widget.Button" &&
                (node.contentDescription?.contains("like", ignoreCase = true) == true)
            }

            if (likeButton != null) {
                logInfo("Tìm thấy nút Like từ các node đang hiển thị.", "Clicking Like", "Node: ${likeButton.contentDescription}")
                clicked = interaction.clickNode(likeButton)
            } else {
                logInfo("Không tìm thấy nút Like trong các node đang hiển thị.", "Clicking Like", "Not Found")
            }
        } finally {
            visibleNodes.forEach { it.recycle() }
        }
        return clicked
    }

    /**
     * Double click (double tap) vào nút thả tim (BUTTON_LIKE)
     */
    fun doubleClickButtonLike(timeout: Long = 4000L): Boolean {
        val latch = java.util.concurrent.CountDownLatch(1)
        var result = false

        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.getClassNameString() == "android.widget.Button" &&
                        node.getContentDescString().contains("Like", ignoreCase = true)
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    interaction.logInfo("Tìm thấy nút like")
                    val doubleTapResult = interaction.doubleTapNode(node)
                    result = doubleTapResult
                    interaction.recycleNode(node)
                } else {
                    interaction.logInfo("Không tìm thấy nút like")
                }
                latch.countDown()
            }
        )

        latch.await(timeout + 500, java.util.concurrent.TimeUnit.MILLISECONDS)
        return result
    }

    /**
     * Click vào nút Follow (BUTTON_FOLLOW) video
     */
    fun clickButtonFollow(timeout: Long = 4000L): Boolean {
        val visibleNodes = interaction.getVisibleNodesOnScreen()
        var clicked = false
        try {
            val followButton = visibleNodes.find { node ->
                interaction.isNodeLive(node) &&
                node.className == "android.widget.Button" &&
                (node.contentDescription?.contains("Follow", ignoreCase = true) == true ||
                 node.contentDescription?.contains("Theo dõi", ignoreCase = true) == true)
            }

            if (followButton != null) {
                logInfo("Tìm thấy nút Follow từ các node đang hiển thị.", "Clicking Follow", "Node: ${followButton.contentDescription}")
                clicked = interaction.clickNode(followButton)
            } else {
                logInfo("Không tìm thấy nút Follow trong các node đang hiển thị.", "Clicking Follow", "Not Found")
            }
        } finally {
            visibleNodes.forEach { it.recycle() }
        }
        return clicked
    }

    /**
     * Click vào nút lưu video (BUTTON_BOOKMARK)
     */
    fun clickButtonSave(timeout: Long = 4000L): Boolean {
        val visibleNodes = interaction.getVisibleNodesOnScreen()
        var clicked = false
        try {
            val saveButton = visibleNodes.find { node ->
                interaction.isNodeLive(node) &&
                node.className == "android.widget.Button" &&
                (node.contentDescription?.contains("favorite", ignoreCase = true) == true ||
                 node.contentDescription?.contains("bookmark", ignoreCase = true) == true)
            }

            if (saveButton != null) {
                logInfo("Tìm thấy nút Save từ các node đang hiển thị.", "Clicking Save", "Node: ${saveButton.contentDescription}")
                clicked = interaction.clickNode(saveButton)
            } else {
                logInfo("Không tìm thấy nút Save trong các node đang hiển thị.", "Clicking Save", "Not Found")
            }
        } finally {
            visibleNodes.forEach { it.recycle() }
        }
        return clicked
    }

    /**
     * Click vào nút chia sẻ (BUTTON_SHARE)
     */
    fun clickButtonShare(timeout: Long = 4000L): Boolean {
        val visibleNodes = interaction.getVisibleNodesOnScreen()
        var clicked = false
        try {
            val shareButton = visibleNodes.find { node ->
                interaction.isNodeLive(node) &&
                node.className == "android.widget.Button" &&
                (node.contentDescription?.contains("Chia sẻ", ignoreCase = true) == true ||
                 node.contentDescription?.contains("share", ignoreCase = true) == true)
            }

            if (shareButton != null) {
                logInfo("Tìm thấy nút Share từ các node đang hiển thị.", "Clicking Share", "Node: ${shareButton.contentDescription}")
                clicked = interaction.clickNode(shareButton)
            } else {
                logInfo("Không tìm thấy nút Share trong các node đang hiển thị.", "Clicking Share", "Not Found")
            }
        } finally {
            visibleNodes.forEach { it.recycle() }
        }
        return clicked
    }

    /**
     * Click vào nút repost trong menu chia sẻ
     */
    suspend fun clickRepostInShareMenu(timeout: Long = 4000L): Boolean {
        if (!clickButtonShare(timeout)) {
            return false
        }

        delay(1000L)

        val success = clickNodeByTextOrId(
            service = service,
            textSearch = "Đăng lại",
            className = "android.widget.TextView",
            timeout = timeout,
            searchMatchText = true,
            logTag = "Bot",
            clickToNode = true
        )

        if (success) {
            interaction.logInfo("Tìm thấy và click nút Repost")
        } else {
            interaction.logInfo("Không tìm thấy nút Repost")
        }

        return success
    }

    /**
     * Click vào nút comment
     */
    fun clickButtonComment(timeout: Long = 4000L): Boolean {
        val visibleNodes = interaction.getVisibleNodesOnScreen()
        var clicked = false
        try {
            val commentButton = visibleNodes.find { node ->
                interaction.isNodeLive(node) &&
                node.className == "android.widget.Button" &&
                (node.contentDescription?.contains("comment", ignoreCase = true) == true)
            }

            if (commentButton != null) {
                logInfo("Tìm thấy nút Comment từ các node đang hiển thị.", "Clicking Comment", "Node: ${commentButton.contentDescription}")
                clicked = interaction.clickNode(commentButton)
            } else {
                logInfo("Không tìm thấy nút Comment trong các node đang hiển thị.", "Clicking Comment", "Not Found")
            }
        } finally {
            visibleNodes.forEach { it.recycle() }
        }
        return clicked
    }



    /**
     * Nhập văn bản vào node
     * @param node Node cần nhập văn bản
     * @param text Văn bản cần nhập
     * @return true nếu thành công
     */
    private fun inputTextToNode(node: AccessibilityNodeInfo?, text: String): Boolean {
        if (node == null) return false

        try {
            // Tạo bundle chứa văn bản
            val arguments = Bundle()
            arguments.putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text
            )

            // Thực hiện hành động SET_TEXT
            return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
        } catch (e: Exception) {
            logger?.log("Lỗi khi nhập văn bản: ${e.message}")
            return false
        }
    }

    /**
     * Đợi bàn phím xuất hiện và nhập văn bản ngay lập tức
     * @param node Node cần nhập văn bản
     * @param text Văn bản cần nhập
     * @param timeout Thời gian chờ tối đa
     * @return true nếu thành công
     */
    private suspend fun waitForKeyboardAndInputText(
        node: AccessibilityNodeInfo?,
        text: String,
        timeout: Long
    ): Boolean {
        if (node == null) return false

        try {
            // Đợi một chút để bàn phím xuất hiện
            logger?.log("Đang đợi bàn phím xuất hiện...")
            delay(1500L)

            // Kiểm tra node còn focused không
            if (!node.isFocused) {
                logger?.log("Node không còn focused, thử focus lại")
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                delay(500)
            }

            // Nhập văn bản ngay khi bàn phím đã sẵn sàng
            logger?.log("Bàn phím đã sẵn sàng, nhập nội dung: $text")
            val inputSuccess = inputTextToNode(node, text)

            if (inputSuccess) {
                logger?.log("Nhập văn bản thành công")
                // Đợi thêm một chút để đảm bảo văn bản được xử lý
                delay(800L)
            } else {
                logger?.log("Nhập văn bản thất bại, thử phương pháp thay thế")
                // Thử phương pháp thay thế
                val fallbackSuccess = tryPasteText(text)
                if (fallbackSuccess) {
                    logger?.log("Nhập văn bản bằng phương pháp thay thế thành công")
                    delay(800L)
                    return true
                }
            }

            return inputSuccess
        } catch (e: Exception) {
            logger?.log("Lỗi khi đợi bàn phím và nhập văn bản: ${e.message}")
            return false
        }
    }

    /**
     * Thử nhập văn bản bằng phương pháp thay thế
     * @param node Node cần nhập văn bản
     * @param text Văn bản cần nhập
     * @return true nếu thành công
     */
    private suspend fun tryPasteText(text: String): Boolean {
        try {
            // Copy text vào clipboard
            val clipboardManager =
                service.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            if (clipboardManager == null) {
                logger?.log("Không thể truy cập clipboard manager")
                return tryInputTextByCharacter(text)
            }

            val clip = android.content.ClipData.newPlainText("comment", text)
            clipboardManager.setPrimaryClip(clip)
            logger?.log("Đã copy text vào clipboard: $text")

            // Thử sử dụng ACTION_PASTE trên focused node
            delay(300)
            val root = service.rootInActiveWindow
            if (root != null) {
                try {
                    val allNodes = interaction.getAllNodes(root)
                    for (node in allNodes) {
                        if (node.getClassNameString() == "android.widget.EditText" && node.isFocused) {
                            val pasteSuccess =
                                node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                            if (pasteSuccess) {
                                logger?.log("Paste text thành công vào EditText focused")
                                allNodes.forEach { interaction.recycleNode(it) }
                                interaction.recycleNode(root)
                                return true
                            }
                        }
                    }
                    allNodes.forEach { interaction.recycleNode(it) }
                } finally {
                    interaction.recycleNode(root)
                }
            }

            logger?.log("Không thể paste, thử nhập từng ký tự")
            return tryInputTextByCharacter(text)

        } catch (e: Exception) {
            logger?.log("Lỗi khi paste text: ${e.message}")
            return tryInputTextByCharacter(text)
        }
    }

    /**
     * Thử nhập văn bản từng ký tự (fallback cuối cùng)
     * @param text Văn bản cần nhập
     * @return true nếu thành công
     */
    private suspend fun tryInputTextByCharacter(text: String): Boolean {
        try {
            logger?.log("Thử nhập từng ký tự: $text")

            // Tìm EditText đang được focus
            val root = service.rootInActiveWindow
            if (root != null) {
                try {
                    val allNodes = interaction.getAllNodes(root)
                    for (node in allNodes) {
                        if (node.getClassNameString() == "android.widget.EditText" && node.isFocused) {
                            // Xóa nội dung hiện tại bằng cách set text rỗng trước
                            val clearArguments = Bundle()
                            clearArguments.putCharSequence(
                                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                ""
                            )
                            node.performAction(
                                AccessibilityNodeInfo.ACTION_SET_TEXT,
                                clearArguments
                            )
                            delay(200)

                            // Nhập toàn bộ text một lần thay vì từng ký tự
                            val arguments = Bundle()
                            arguments.putCharSequence(
                                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                text
                            )
                            val setTextSuccess =
                                node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)

                            if (setTextSuccess) {
                                logger?.log("Nhập text thành công bằng SET_TEXT")
                                allNodes.forEach { interaction.recycleNode(it) }
                                interaction.recycleNode(root)
                                return true
                            } else {
                                logger?.log("SET_TEXT thất bại, thử focus lại và nhập")
                                // Thử focus lại và nhập một lần nữa
                                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                                delay(300)
                                val retrySuccess = node.performAction(
                                    AccessibilityNodeInfo.ACTION_SET_TEXT,
                                    arguments
                                )
                                if (retrySuccess) {
                                    logger?.log("Nhập text thành công sau khi focus lại")
                                    allNodes.forEach { interaction.recycleNode(it) }
                                    interaction.recycleNode(root)
                                    return true
                                }
                            }
                        }
                    }
                    allNodes.forEach { interaction.recycleNode(it) }
                } finally {
                    interaction.recycleNode(root)
                }
            }

            return false
        } catch (e: Exception) {
            logger?.log("Lỗi khi nhập text bằng phương pháp cuối: ${e.message}")
            return false
        }
    }

    /**
     * Đợi văn bản được load và hiển thị hoàn toàn
     * @param expectedText Văn bản mong đợi
     * @param timeout Thời gian chờ tối đa
     * @return true nếu văn bản đã được load hoàn toàn
     */
    private suspend fun waitForTextLoadComplete(expectedText: String, timeout: Long): Boolean {
        try {
            logger?.log("Đang đợi văn bản '$expectedText' được load hoàn toàn...")

            val startTime = System.currentTimeMillis()
            var textFound = false

            while (System.currentTimeMillis() - startTime < timeout) {
                val root = service.rootInActiveWindow
                if (root != null) {
                    try {
                        // Tìm EditText có chứa văn bản đã nhập
                        val allNodes = interaction.getAllNodes(root)

                        for (node in allNodes) {
                            if (node.getClassNameString() == "android.widget.EditText") {
                                val nodeText = node.getTextString()
                                if (nodeText.contains(expectedText, ignoreCase = true)) {
                                    logger?.log("Đã tìm thấy văn bản trong EditText: '$nodeText'")
                                    textFound = true
                                    break
                                }
                            }
                        }

                        // Recycle các node
                        allNodes.forEach { interaction.recycleNode(it) }

                        if (textFound) {
                            logger?.log("Văn bản đã được load hoàn toàn")
                            break
                        }
                    } finally {
                        interaction.recycleNode(root)
                    }
                }

                delay(200)
            }

            if (!textFound) {
                logger?.log("Timeout đợi văn bản load, nhưng vẫn tiếp tục")
            }

            // Đợi thêm một chút để đảm bảo UI đã ổn định
            delay(500)

            return textFound
        } catch (e: Exception) {
            logger?.log("Lỗi khi đợi văn bản load: ${e.message}")
            return false
        }
    }

    /**
     * Tìm nút Home và click bằng tọa độ - CHỈ tiếng Anh (FALLBACK method)
     * @param timeout Thời gian chờ tối đa để tìm nút Home (ms)
     * @return true nếu tìm thấy và click thành công, false nếu không
     */
    fun findHomeButtonAndClickByCoordinate(timeout: Long = 5000L): Boolean {
        try {
            val displayMetrics = service.resources.displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            val latch = java.util.concurrent.CountDownLatch(1)
            var result = false

            interaction.waitForNodeNonBlocking(
                predicate = { node -> node.getContentDescString() == "Home" },
                timeout = timeout,
                callback = { node ->
                    if (node != null) {
                        logger?.log("✅ Found Home button (desc: Home)")

                        val bounds = node.getBoundsRect()
                        logNodeDetails(node)

                        if (bounds.width() > 0 && bounds.height() > 0 &&
                            bounds.width() < screenWidth * 0.5 && bounds.height() < screenHeight * 0.5
                        ) {
                            val centerX = bounds.exactCenterX()
                            val centerY = bounds.exactCenterY()

                            logger?.log("Clicking Home at coordinates: ($centerX, $centerY)")

                            interaction.clickAtPositionNonBlocking(
                                centerX,
                                centerY,
                                250
                            ) { success ->
                                result = success
                                latch.countDown()
                            }
                        } else {
                            logger?.log("Bounds của nút Home không hợp lệ: $bounds, sử dụng vị trí cố định")

                            val bottomBarHeight = screenHeight * 0.08f
                            val homeX = screenWidth * 0.1f
                            val homeY = screenHeight - (bottomBarHeight / 2)

                            logger?.log("Click vào nút Home tại vị trí cố định: ($homeX, $homeY)")

                            interaction.clickAtPositionNonBlocking(homeX, homeY, 250) { success ->
                                if (success) {
                                    result = true
                                    latch.countDown()
                                } else {
                                    logger?.log("Click vị trí đầu tiên không thành công, thử vị trí thứ hai")
                                    interaction.clickAtPositionNonBlocking(
                                        screenWidth * 0.15f,
                                        screenHeight - (bottomBarHeight * 0.7f),
                                        250
                                    ) { success2 ->
                                        result = success2
                                        latch.countDown()
                                    }
                                }
                            }
                        }
                        interaction.recycleNode(node)
                    } else {
                        logger?.log("Không tìm thấy nút Home, thử click vào vị trí mặc định")

                        val bottomBarHeight = screenHeight * 0.08f
                        val homeX = screenWidth * 0.1f
                        val homeY = screenHeight - (bottomBarHeight / 2)

                        logger?.log("Thử click vào vị trí mặc định của nút Home: ($homeX, $homeY)")

                        interaction.clickAtPositionNonBlocking(homeX, homeY, 250) { success ->
                            result = success
                            latch.countDown()
                        }
                    }
                }
            )

            latch.await(timeout + 3000, java.util.concurrent.TimeUnit.MILLISECONDS)
            return result

        } catch (e: Exception) {
            logger?.log("Lỗi khi tìm và click nút Home: ${e.message}")
            return false
        }
    }

    /**
     * Log tất cả các phần tử có thể click trên màn hình hiện tại
     * Hữu ích để tìm nút trong popup hoặc màn hình mới
     * @param includeInvisible Có bao gồm các phần tử không nhìn thấy được hay không (mặc định: false)
     * @param detailLevel Mức độ chi tiết khi log (0: cơ bản, 1: chi tiết (mặc định), 2: đầy đủ)
     * @return Số lượng phần tử clickable được tìm thấy
     */
    fun logClickableElements(includeInvisible: Boolean = false, detailLevel: Int = 1): Int {
        return interaction.logAllClickableElements(includeInvisible, detailLevel)
    }

    /**
     * Click vào phần tử clickable theo chỉ số sau khi đã log các phần tử bằng logClickableElements
     * @param index Chỉ số của phần tử cần click (như được hiển thị trong kết quả của logClickableElements)
     * @param includeInvisible Có bao gồm các phần tử không nhìn thấy được hay không (mặc định: false)
     * @return true nếu click thành công, false nếu không tìm thấy phần tử hoặc click thất bại
     */
    fun clickElementByIndex(index: Int, includeInvisible: Boolean = false): Boolean {
        try {
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                interaction.logError("Root node là null, không thể thực hiện click")
                return false
            }

            try {
                // Tìm tất cả các phần tử clickable
                val allNodes = interaction.getAllNodes(rootNode)
                val clickableElements = mutableListOf<AccessibilityNodeInfo>()

                for (node in allNodes) {
                    if (node.isClickable) {
                        val isVisible = interaction.isNodeVisible(node)
                        if (includeInvisible || isVisible) {
                            clickableElements.add(node)
                        }
                    }
                }

                // Kiểm tra xem index có hợp lệ không
                if (index < 0 || index >= clickableElements.size) {
                    interaction.logError("Chỉ số $index không hợp lệ. Phải từ 0 đến ${clickableElements.size - 1}")
                    return false
                }

                // Lấy phần tử tại chỉ số đã cho
                val targetElement = clickableElements[index]

                // Log thông tin về phần tử sẽ click
                val bounds = targetElement.getBoundsRect()
                val nodeId = targetElement.viewIdResourceName ?: "không có ID"
                val nodeText = targetElement.getTextString()
                val nodeClass = targetElement.getClassNameString()

                interaction.logInfo("Click vào phần tử [$index]: $nodeClass - ID: $nodeId - Text: '$nodeText' - Bounds: $bounds")

                // Thực hiện click
                val clickResult = interaction.clickNode(targetElement)

                if (clickResult) {
                    interaction.logInfo("Click thành công vào phần tử [$index]")
                } else {
                    // Thử phương pháp thứ hai: click theo tọa độ
                    interaction.logInfo("Click tiêu chuẩn thất bại, thử click theo tọa độ")
                    val centerX = bounds.exactCenterX()
                    val centerY = bounds.exactCenterY()

                    // Thực hiện click tại tọa độ
                    interaction.clickAtPositionNonBlocking(centerX, centerY, 150) { success ->
                        if (success) {
                            interaction.logInfo("Click theo tọa độ thành công tại ($centerX, $centerY)")
                        } else {
                            interaction.logError("Click theo tọa độ thất bại tại ($centerX, $centerY)")
                        }
                    }

                    // Giả định rằng click đã được gửi thành công
                    return true
                }

                return clickResult
            } finally {
                // Giải phóng tài nguyên
                rootNode.recycle()
            }
        } catch (e: Exception) {
            interaction.logError("Lỗi khi click vào phần tử theo index: ${e.message}", e)
            return false
        }
    }

    /**
     * Ghi log toàn bộ cây cấu trúc của màn hình hiện tại để gỡ lỗi.
     * @return Số lượng phần tử đã được ghi log.
     */
    fun logAllElementsOnScreen(): Int {
        val rootNode = service.rootInActiveWindow
        if (rootNode == null) {
            logger?.log("--- Màn hình trống hoặc không thể truy cập (root is null) ---")
            return 0
        }

        val logBuilder = StringBuilder()
        logBuilder.appendLine("---------- BẮT ĐẦU QUÉT CÂY GIAO DIỆN ----------")
        val count = logNodeTreeRecursive(rootNode, logBuilder, 0)
        logBuilder.appendLine("---------- KẾT THÚC QUÉT - TỔNG CỘNG $count PHẦN TỬ ----------")
        logger?.log(logBuilder.toString())

        rootNode.recycle()
        return count
    }

    private fun logNodeTreeRecursive(node: AccessibilityNodeInfo?, builder: StringBuilder, depth: Int): Int {
        node ?: return 0

        var count = 1
        val indent = "  ".repeat(depth)
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)

        builder.appendLine("$indent- Node Details (Depth: $depth):")
        val pIndent = "$indent  " // Indent for properties

        // Basic Properties
        builder.appendLine("${pIndent}Class: ${node.className ?: "N/A"}")
        builder.appendLine("${pIndent}Package: ${node.packageName ?: "N/A"}")
        builder.appendLine("${pIndent}Text: \"${node.text ?: ""}\"")
        builder.appendLine("${pIndent}Content-Desc: \"${node.contentDescription ?: ""}\"")
        builder.appendLine("${pIndent}View ID: ${node.viewIdResourceName ?: "N/A"}")
        builder.appendLine("${pIndent}Bounds in Screen: ${bounds.toShortString()}")
        
        // State Properties
        builder.appendLine("${pIndent}Is Visible: ${node.isVisibleToUser}")
        builder.appendLine("${pIndent}Is Enabled: ${node.isEnabled}")
        builder.appendLine("${pIndent}Is Clickable: ${node.isClickable}")
        builder.appendLine("${pIndent}Is Long-Clickable: ${node.isLongClickable}")
        builder.appendLine("${pIndent}Is Focusable: ${node.isFocusable}")
        builder.appendLine("${pIndent}Is Focused: ${node.isFocused}")
        builder.appendLine("${pIndent}Is Scrollable: ${node.isScrollable}")
        builder.appendLine("${pIndent}Is Checkable: ${node.isCheckable}")
        builder.appendLine("${pIndent}Is Checked: ${node.isChecked}")
        builder.appendLine("${pIndent}Is Password: ${node.isPassword}")
        builder.appendLine("${pIndent}Is Selected: ${node.isSelected}")
        builder.appendLine("${pIndent}Is Dismissable: ${node.isDismissable}")
        builder.appendLine("${pIndent}Is Editable: ${node.isEditable}")
        builder.appendLine("${pIndent}Is Multi-line: ${node.isMultiLine}")

        // Action List
        val actions = node.actionList
        if (actions.isNotEmpty()) {
            builder.appendLine("${pIndent}Actions: [")
            actions.forEach { action ->
                builder.appendLine("$pIndent  - ${actionToString(action)}")
            }
            builder.appendLine("$pIndent]")
        } else {
            builder.appendLine("${pIndent}Actions: []")
        }


        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            count += logNodeTreeRecursive(child, builder, depth + 1)
            child?.recycle()
        }
        return count
    }

    private fun actionToString(action: AccessibilityNodeInfo.AccessibilityAction): String {
        return when (action.id) {
            AccessibilityNodeInfo.ACTION_FOCUS -> "ACTION_FOCUS"
            AccessibilityNodeInfo.ACTION_CLEAR_FOCUS -> "ACTION_CLEAR_FOCUS"
            AccessibilityNodeInfo.ACTION_SELECT -> "ACTION_SELECT"
            AccessibilityNodeInfo.ACTION_CLEAR_SELECTION -> "ACTION_CLEAR_SELECTION"
            AccessibilityNodeInfo.ACTION_CLICK -> "ACTION_CLICK"
            AccessibilityNodeInfo.ACTION_LONG_CLICK -> "ACTION_LONG_CLICK"
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> "ACTION_ACCESSIBILITY_FOCUS"
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> "ACTION_CLEAR_ACCESSIBILITY_FOCUS"
            AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY -> "ACTION_NEXT_AT_MOVEMENT_GRANULARITY"
            AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY -> "ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY"
            AccessibilityNodeInfo.ACTION_NEXT_HTML_ELEMENT -> "ACTION_NEXT_HTML_ELEMENT"
            AccessibilityNodeInfo.ACTION_PREVIOUS_HTML_ELEMENT -> "ACTION_PREVIOUS_HTML_ELEMENT"
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> "ACTION_SCROLL_FORWARD"
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> "ACTION_SCROLL_BACKWARD"
            AccessibilityNodeInfo.ACTION_COPY -> "ACTION_COPY"
            AccessibilityNodeInfo.ACTION_PASTE -> "ACTION_PASTE"
            AccessibilityNodeInfo.ACTION_CUT -> "ACTION_CUT"
            AccessibilityNodeInfo.ACTION_SET_SELECTION -> "ACTION_SET_SELECTION"
            AccessibilityNodeInfo.ACTION_EXPAND -> "ACTION_EXPAND"
            AccessibilityNodeInfo.ACTION_COLLAPSE -> "ACTION_COLLAPSE"
            AccessibilityNodeInfo.ACTION_DISMISS -> "ACTION_DISMISS"
            AccessibilityNodeInfo.ACTION_SET_TEXT -> "ACTION_SET_TEXT"
            // Add other actions as needed
            else -> action.label?.toString() ?: "Unknown Action (ID: ${action.id})"
        }
    }

    // ===== HELPER FUNCTIONS =====

    private fun logNodeDetails(node: AccessibilityNodeInfo) {
        val nodeClassName = node.getClassNameString()
        val nodeId = node.viewIdResourceName ?: "null"
        val nodeText = node.getTextString()
        val nodeContentDesc = node.getContentDescString()
        val nodeBounds = node.getBoundsRect()
        interaction.logDebug(
            "Thông tin node: class=$nodeClassName, id=$nodeId, text=\'$nodeText\', " +
                    "contentDesc=\'$nodeContentDesc\', bounds=$nodeBounds, " +
                    "clickable=${node.isClickable}, visible=${node.isVisibleToUser}"
        )
    }

    private fun isValidBoundsForCoordinateClick(
        bounds: android.graphics.Rect,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        return bounds.width() > 0 && bounds.height() > 0 &&
                bounds.width() < screenWidth && bounds.height() < screenHeight
    }

    private fun tryClickNodeOrParents(
        initialNode: AccessibilityNodeInfo,
        maxParentDepth: Int
    ): Boolean {
        // Thử click trực tiếp vào node ban đầu
        interaction.logDebug("Thử click trực tiếp node (class: ${initialNode.getClassNameString()})")
        if (initialNode.isClickable) {
            if (interaction.clickNode(initialNode)) {
                interaction.logInfo("Click trực tiếp node (class: ${initialNode.getClassNameString()}) thành công.")
                return true
            }
            interaction.logInfo("Click trực tiếp node (class: ${initialNode.getClassNameString()}) thất bại.")
        } else {
            interaction.logInfo("Node (class: ${initialNode.getClassNameString()}) không thể click trực tiếp (isClickable=false).")
        }

        // Nếu không thành công, thử click các node cha
        interaction.logInfo("Thử click vào phần tử cha của node (class: ${initialNode.getClassNameString()}).")
        var currentParentNode: AccessibilityNodeInfo? = initialNode.parent

        for (i in 0 until maxParentDepth) {
            if (currentParentNode == null) {
                interaction.logDebug("Không còn phần tử cha để thử ở level ${i + 1}.")
                break
            }

            val parentClassName = currentParentNode.getClassNameString()
            val parentBounds = currentParentNode.getBoundsRect()
            interaction.logDebug("Thử click phần tử cha level ${i + 1} (class: $parentClassName, bounds: $parentBounds), clickable: ${currentParentNode.isClickable}")

            if (currentParentNode.isClickable) {
                if (interaction.clickNode(currentParentNode)) {
                    interaction.logInfo("Click phần tử cha level ${i + 1} (class: $parentClassName) thành công.")
                    interaction.recycleNode(currentParentNode) // Recycle node cha đã click thành công
                    return true
                }
                interaction.logInfo("Click phần tử cha level ${i + 1} (class: $parentClassName) thất bại.")
            } else {
                interaction.logInfo("Phần tử cha level ${i + 1} (class: $parentClassName) không clickable.")
            }

            val nextParentNode = currentParentNode.parent
            interaction.recycleNode(currentParentNode) // Recycle node cha hiện tại trước khi chuyển sang node cha tiếp theo
            currentParentNode = nextParentNode
        }
        interaction.recycleNode(currentParentNode) // Recycle node cha cuối cùng nếu vòng lặp kết thúc mà không click được
        return false
    }

     /**
     * Tạo bình luận với nội dung ngẫu nhiên từ danh sách
     * @param commentList Danh sách nội dung bình luận
     * @param commentTag Tag bổ sung (có thể null)
     * @param timeout Thời gian chờ tối đa
     * @return true nếu thực hiện bình luận thành công
     */
    suspend fun createRandomComment(
        commentList: List<String>,
        commentTag: String? = null,
        timeout: Long = 4000L,
        naturalTyping: Boolean = true
    ): Boolean {
        if (commentList.isEmpty()) {
            interaction.logInfo("Danh sách comment rỗng, không thể tạo bình luận")
            return false
        }

        try {
            val commentText = commentList.random()
            val finalComment = if (commentTag != null && commentTag.isNotEmpty()) {
                "$commentText $commentTag"
            } else {
                commentText
            }

            interaction.logInfo("Tạo bình luận ngẫu nhiên: $finalComment")
            return postCommentRobustly(finalComment, naturalTyping)

        } catch (e: Exception) {
            interaction.logError("Lỗi khi tạo bình luận ngẫu nhiên: ${e.message}", e)
            return false
        }
    }

    private suspend fun postCommentRobustly(commentText: String, naturalTyping: Boolean): Boolean {
        // 1. Click vào nút comment để mở ô nhập liệu
        if (!clickButtonComment()) {
            interaction.logError("Không thể mở ô bình luận", null)
            return false
        }
        interaction.logInfo("Đã mở giao diện bình luận, đang chờ ô nhập liệu xuất hiện...")
        delay(Random.nextLong(1000, 2000)) // Chờ ngẫu nhiên một chút

        // 2. Tìm EditText để nhập nội dung một cách đáng tin cậy với timeout
        val latch = CountDownLatch(1)
        var editText: AccessibilityNodeInfo? = null
        var operationSuccess = false

        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.className == "android.widget.EditText" &&
                (node.text?.contains("Thêm bình luận") == true || node.contentDescription?.contains("Thêm bình luận") == true || node.isFocused)
            },
            timeout = 7000L, // Chờ tối đa 7 giây
            callback = { foundNode ->
                if (foundNode == null) {
                    interaction.logError("Không tìm thấy ô nhập bình luận (EditText) sau khi chờ.", null)
                    latch.countDown()
                    return@waitForNodeNonBlocking
                }
                editText = foundNode
                latch.countDown()
            }
        )

        try {
            latch.await(7500, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("Bị gián đoạn khi chờ EditText", e)
        }

        if (editText == null) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            return false
        }

        // 3. Nhập nội dung vào EditText
        val setTextSuccess = if (naturalTyping) {
            inputText(editText!!, commentText)
        } else {
            typeTextNaturally(editText!!, commentText)
        }
        interaction.recycleNode(editText!!)

        if (!setTextSuccess) {
            interaction.logError("Nhập nội dung bình luận thất bại", null)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            return false
        }

        delay(1500) // Chờ sau khi nhập text

        // 4. Tìm và click nút "Đăng bình luận" một cách đáng tin cậy
        var sendButton: AccessibilityNodeInfo? = null
        try {
            val root = service.rootInActiveWindow ?: return false
            val allNodes = interaction.getAllNodes(root)
            sendButton = allNodes.firstOrNull {
                // Điều kiện tìm nút "Đăng" đáng tin cậy hơn
                it.className == "android.widget.Button" && 
                it.contentDescription == "Đăng bình luận" && 
                it.isClickable
            }
            allNodes.forEach { if (it != sendButton) interaction.recycleNode(it) }
            interaction.recycleNode(root)
        } catch (e: Exception) {
            interaction.logError("Lỗi khi tìm nút Đăng: ${e.message}", e)
        }

        if (sendButton != null) {
            val clickSuccess = interaction.clickNode(sendButton)
            interaction.recycleNode(sendButton)
            if (clickSuccess) {
                interaction.logInfo("Đã nhấn nút 'Đăng bình luận'")
                delay(3000) // Chờ bình luận được gửi đi
                // Không cần nhấn back nữa, vì giao diện sẽ tự đóng
                return true
            } else {
                interaction.logError("Click nút 'Đăng bình luận' thất bại", null)
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) // Cleanup
                return false
            }
        } else {
            interaction.logError("Không tìm thấy nút 'Đăng bình luận'", null)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) // Cleanup
            return false
        }
    }

    /**
     * Hàm tiện ích để click thủ công vào nút gửi comment
     * Sử dụng khi tự động tìm nút gửi thất bại
     * @param elementIndex Index của element trong danh sách clickable (từ debugListClickableElements)
     * @return true nếu thành công
     */
    fun clickSendButtonManually(elementIndex: Int): Boolean {
        logger?.log("Thử click thủ công vào element index $elementIndex")
        return clickElementByIndex(elementIndex, false)
    }

    /**
     * Hàm debug để list tất cả elements clickable hiện tại
     * Dùng để tìm index của nút gửi khi tự động thất bại
     * @return số lượng elements được tìm thấy
     */
    fun debugListClickableElements(): Int {
        logger?.log("=== DEBUG: DANH SÁCH TẤT CẢ ELEMENTS CLICKABLE ===")
        val count = interaction.logAllClickableElements(false, 2)
        logger?.log("=== Tổng cộng: $count elements ===")
        logger?.log("Sử dụng clickSendButtonManually(index) để click thử từng element")
        return count
    }

    /**
     * Click vào nút "Xem tất cả" trong thông báo
     */
    fun clickSeeAllInNotifications(timeout: Long = 5000L): Boolean {
        var result = false
        val latch = java.util.concurrent.CountDownLatch(1)

        val root = service.rootInActiveWindow
        if (root != null) {
            val allNodes = interaction.getAllNodes(root)
            var foundClickableNode: android.view.accessibility.AccessibilityNodeInfo? = null

            for (node in allNodes) {
                val text = node.getTextString()
                val desc = node.getContentDescString()
                if ((text.contains("Xem tất cả") || desc.contains("Xem tất cả"))) {
                    // Nếu node này clickable thì ưu tiên click luôn
                    if (node.isClickable) {
                        foundClickableNode = node
                        break
                    } else {
                        // Nếu không clickable, thử tìm parent clickable
                        var parent = node.parent
                        while (parent != null) {
                            if (parent.isClickable) {
                                foundClickableNode = parent
                                break
                            }
                            parent = parent.parent
                        }
                        if (foundClickableNode != null) break
                    }
                }
            }

            if (foundClickableNode != null) {
                interaction.logInfo("Tìm thấy node cha clickable của 'Xem tất cả', tiến hành click")
                result = interaction.clickNode(foundClickableNode)
                interaction.recycleNode(foundClickableNode)
            } else {
                interaction.logInfo("Không tìm thấy node 'Xem tất cả' nào có parent clickable hoặc text nằm ở contentDesc")
            }
            allNodes.forEach { interaction.recycleNode(it) }
            interaction.recycleNode(root)
            latch.countDown()
        } else {
            interaction.logError("Root node là null, không thể tìm node 'Xem tất cả'")
            latch.countDown()
        }

        try {
            latch.await(timeout + 500, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("clickSeeAllInNotifications bị gián đoạn", e)
        }
        return result
    }

    fun clickXemTatCaByTextOrId(service: AccessibilityService): Boolean {
        val root = service.rootInActiveWindow ?: return false

        val nodes = root.findAccessibilityNodeInfosByText("Xem tất cả")
        for (node in nodes) {
            if (node != null && node.isVisibleToUser) {
                val clicked = interaction.clickNearestClickableAncestor(node)
                if (clicked) {
                    Log.d("Notify", "✅ Đã ấn vào nút 'Xem tất cả'")
                    return true
                }
            }
        }

        // Nếu không tìm thấy theo text, thử theo resource-id
        val idNodes = root.findAccessibilityNodeInfosByViewId("com.ss.android.ugc.trill:id/tx0")
        for (node in idNodes) {
            if (node != null && node.isVisibleToUser) {
                val clicked = interaction.clickNearestClickableAncestor(node)
                if (clicked) {
                    Log.d("Notify", "✅ Đã ấn vào ID tx0")
                    return true
                }
            }
        }

        Log.d("Notify", "❌ Không tìm được nút 'Xem tất cả'")
        return false
    }

    /**
     * Tìm node và click vào node theo text hoặc resource-id.
     * Hàm này sẽ ưu tiên tìm theo text trước, nếu không thành công sẽ tìm theo resource-id.
     * Nó cũng sẽ tự động click vào node cha gần nhất có thể click nếu node tìm thấy không thể click được.
     */
    suspend fun clickNodeByTextOrId(
        service: AccessibilityService,
        textSearch: String? = null,
        resourceId: String? = null,
        className: String? = "android.widget.Button",
        timeout: Long = Random.nextLong(1000,2000),
        searchMatchText: Boolean? = false,
        logTag: String = "Bot",
        clickToNode: Boolean = true
    ): Boolean {
        val root = service.rootInActiveWindow ?: run {
            interaction.logError("⚠️ Root node là null")
            return false
        }

        val nodesToRecycle = mutableListOf<AccessibilityNodeInfo>()
        var foundNode: AccessibilityNodeInfo? = null
        var parentToLog: AccessibilityNodeInfo? = null

        try {
            // --- Search by Text ---
            if (!textSearch.isNullOrBlank()) {
                val allNodes = interaction.getAllNodes(root)
                for (node in allNodes) {
                    nodesToRecycle.add(node)
                    val text = node.getTextString()
                    val desc = node.getContentDescString()
                    val match = if (searchMatchText == true) {
                        text == textSearch || desc == textSearch
                    } else {
                        text.contains(textSearch, ignoreCase = true) || desc.contains(textSearch, ignoreCase = true)
                    }
                    if (match) {
                        if (foundNode == null || node.className == className) {
                            foundNode = node
                        }
                    }
                }
                if (foundNode != null) {
                    nodesToRecycle.remove(foundNode)
                    Log.d(logTag, "✅ Tìm thấy node theo text: '$textSearch'")
                    if (clickToNode) {
                        val clicked = interaction.clickNearestClickableAncestor(foundNode!!)
                        if (clicked) {
                            Log.d(logTag, "✅ Click thành công.")
                            return true
                        } else {
                            Log.d(logTag, "❌ Click thất bại.")
                            parentToLog = foundNode!!.parent
                        }
                    } else {
                        Log.d(logTag, "✅ Node được tìm thấy nhưng không click (clickToNode = false).")
                        return true
                    }
                } else {
                    Log.d(logTag, "❌ Không tìm thấy node theo text: '$textSearch'")
                }
            }

            // --- Search by ID ---
            if (!resourceId.isNullOrBlank()) {
                val nodesById = root.findAccessibilityNodeInfosByViewId(resourceId)
                for (node in nodesById) {
                    nodesToRecycle.add(node)
                    if (node.isVisibleToUser) {
                        foundNode = node
                        break
                    }
                }
                if (foundNode != null) {
                    nodesToRecycle.remove(foundNode)
                    Log.d(logTag, "✅ Tìm thấy node theo ID: '$resourceId'")
                    if (clickToNode) {
                        val clicked = interaction.clickNearestClickableAncestor(foundNode!!)
                        if (clicked) {
                            Log.d(logTag, "✅ Click thành công.")
                            return true
                        } else {
                            Log.d(logTag, "❌ Click thất bại.")
                            parentToLog = foundNode!!.parent
                        }
                    } else {
                        Log.d(logTag, "✅ Node được tìm thấy nhưng không click (clickToNode = false).")
                        return true
                    }
                } else {
                    Log.d(logTag, "❌ Không tìm thấy node với ID '$resourceId'.")
                }
            }

            // --- Log cha nếu cần ---
            parentToLog?.let {
                logInfo("--- Bắt đầu ghi log các node lân cận ---")
                val builder = StringBuilder()
                logNodeTreeRecursive(it, builder, 0)
                logInfo(builder.toString())
                logInfo("--- Kết thúc ghi log ---")
                it.recycle()
            }

            return false

        } finally {
            // Recycle tất cả nodes trừ foundNode (chỉ nếu nó còn hợp lệ)
            for (node in nodesToRecycle) {
                try {
                    node.recycle()
                } catch (_: Exception) {
                    Log.w(logTag, "⚠️ Bỏ qua lỗi recycle node phụ.")
                }
            }

            try {
                foundNode?.recycle()
            } catch (_: Exception) {
                Log.w(logTag, "⚠️ Không thể recycle foundNode.")
            }

            try {
                root.recycle()
            } catch (_: Exception) {
                Log.w(logTag, "⚠️ Không thể recycle root.")
            }
            delay(timeout)
        }
    }
    suspend fun clickNodeLynxFlattenUIByText(
        service: AccessibilityService,
        textSearch: String = "Mua",
        timeout: Long = Random.nextLong(1000, 2000),
        logTag: String = "Bot"
    ): Boolean {
        val root = service.rootInActiveWindow ?: run {
            Log.e(logTag, "⚠️ Root node null.")
            return false
        }

        val allNodes = interaction.getAllNodes(root)
        var foundNode: AccessibilityNodeInfo? = null

        try {
            for (node in allNodes) {
                val text = node.getTextString()
                val desc = node.getContentDescString()
                val className = node.className?.toString()

                val isMatchText = text == textSearch || desc == textSearch
                val isCorrectClass = className == "com.lynx.tasm.behavior.ui.LynxFlattenUI"

                if (isMatchText && isCorrectClass) {
                    foundNode = node
                    Log.d(logTag, "✅ Tìm thấy node LynxFlattenUI với text='$textSearch', bounds=${Rect().apply { node.getBoundsInScreen(this) }}")
                    break
                }
            }

            if (foundNode != null) {
                val isClickable = foundNode.isClickable && foundNode.isVisibleToUser

                if (isClickable) {
                    val result = foundNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    Log.d(logTag, if (result) "✅ Click trực tiếp node LynxFlattenUI thành công." else "❌ Click trực tiếp thất bại.")
                    return result
                } else {
                    // Không clickable → fallback: dùng gesture tap
                    val rect = Rect().apply { foundNode.getBoundsInScreen(this) }
                    val x = (rect.left + rect.right) / 2
                    val y = (rect.top + rect.bottom) / 2
                    Log.d(logTag, "⚠️ Node không clickable → dùng gesture tap tại ($x, $y)")
                    val gestureResult = service.gestureTap(x, y)
                    Log.d(logTag, if (gestureResult) "✅ Gesture tap thành công." else "❌ Gesture tap thất bại.")
                    return gestureResult
                }
            } else {
                Log.d(logTag, "❌ Không tìm thấy node LynxFlattenUI có text='$textSearch'")
            }

            return false

        } finally {
            allNodes.forEach { runCatching { it.recycle() } }
            runCatching { root.recycle() }
            delay(timeout)
        }
    }

    suspend fun clickNodeByTextAnywhere(
        service: AccessibilityService,
        text: String,
        exactMatch: Boolean = true,
        timeout: Long = Random.nextLong(1000, 2000),
        logTag: String = "Bot"
    ): Boolean {
        val root = service.rootInActiveWindow ?: run {
            Log.e(logTag, "⚠️ Root node null.")
            return false
        }

        val allNodes = interaction.getAllNodes(root)
        var foundNode: AccessibilityNodeInfo? = null

        try {
            for (node in allNodes) {
                val nodeText = node.getTextString()
                val nodeDesc = node.getContentDescString()

                val isMatch = if (exactMatch)
                    (nodeText == text || nodeDesc == text)
                else
                    (nodeText.contains(text, true) || nodeDesc.contains(text, true))

                if (isMatch) {
                    foundNode = node
                    val rect = Rect()
                    node.getBoundsInScreen(rect)
                    Log.d(logTag, "🎯 Tìm thấy node: ${node.className}, text=$nodeText, bounds=$rect")
                    break
                }
            }

            if (foundNode != null) {
                val clicked = interaction.clickNearestClickableAncestor(foundNode)
                        || foundNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)

                Log.d(logTag, if (clicked) "✅ Click thành công node 'Mua'" else "❌ Không thể click được node.")
                return clicked
            }

            Log.d(logTag, "❌ Không tìm thấy node có text/desc = '$text'")
            return false

        } finally {
            allNodes.forEach { runCatching { it.recycle() } }
            runCatching { root.recycle() }
            delay(timeout)
        }
    }
    suspend fun performHeartReaction() {
        Log.d(TAG, "❤️ Bắt đầu thả tim...")

        try {
            val root = service.rootInActiveWindow ?: return

            val bounds = Rect()
            root.getBoundsInScreen(bounds)

            val random = java.util.Random()
            val centerX = bounds.exactCenterX()
            val centerY = bounds.exactCenterY()

            val repeatTimes = (1..2).random()
            Log.d(TAG, "👉 Sẽ thực hiện $repeatTimes lần double tap")

            suspend fun singleTap(x: Float, y: Float): Boolean = suspendCancellableCoroutine { cont ->
                val path = Path().apply { moveTo(x, y) }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
                    .build()

                service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true) {}
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false) {}
                    }
                }, null)
            }

            repeat(repeatTimes) { i ->
                val offsetX = random.nextInt(80) - 40
                val offsetY = random.nextInt(80) - 40
                val x = centerX + offsetX
                val y = centerY + offsetY

                Log.d(TAG, "👉 Double tap lần ${i + 1} tại ($x, $y)")

                val first = singleTap(x, y)
                delay(80)
                val second = singleTap(x, y)

                if (first && second) {
                    Log.d(TAG, "✅ Lần ${i + 1} thả tim thành công")
                } else {
                    Log.w(TAG, "❌ Lần ${i + 1} thả tim thất bại")
                }

                delay((200..400).random().toLong()) // Delay giữa các lần double tap
            }

            root.recycle()
        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi trong quá trình thả tim: ${e.message}")
        }
    }


    suspend fun autoTapHeartLoop(
        durationMillis: Long = 5000L,
        intervalBetweenTaps: Long = 400L,
        tapRadiusPx: Int = 100
    ) {
        val startTime = System.currentTimeMillis()

        val root = service.rootInActiveWindow ?: return

        val screenBounds = Rect()
        root.getBoundsInScreen(screenBounds)

        val centerX = screenBounds.centerX()
        val centerY = screenBounds.centerY()

        while (System.currentTimeMillis() - startTime < durationMillis) {
            val randomX = centerX + (-tapRadiusPx..tapRadiusPx).random()
            val randomY = centerY + (-tapRadiusPx..tapRadiusPx).random()

            val path = Path().apply {
                moveTo(randomX.toFloat(), randomY.toFloat())
            }

            val gesture = GestureDescription.Builder()
                .addStroke(
                    GestureDescription.StrokeDescription(path, 0, 50)
                ).build()

            val success = suspendCancellableCoroutine<Boolean> { cont ->
                service.dispatchGesture(
                    gesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            try {
                                if (cont.isActive) cont.resume(true) {}
                            } catch (e: Exception) {
                                // Ignore
                            }
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            try {
                                if (cont.isActive) cont.resume(false) {}
                            } catch (e: Exception) {
                                // Ignore
                            }
                        }
                    },
                    null
                )
            }

            if (success) {
                Log.d("HeartLoop", "❤️ Tap tại [$randomX,$randomY] thành công")
            } else {
                Log.w("HeartLoop", "❌ Tap bị hủy")
            }

            delay(intervalBetweenTaps)
        }

        try {
            root.recycle()
        } catch (_: Exception) {
        }

        Log.d("HeartLoop", "✅ Kết thúc auto tap trong $durationMillis ms")
    }

    fun clickNodeByTextUsingCoordinates(
        service: AccessibilityService,
        text: String,
        className: String? = null,
        logTag: String = "ClickByCoord"
    ): Boolean {
        val root = service.rootInActiveWindow ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val nodeText = node.text?.toString() ?: ""
            val nodeDesc = node.contentDescription?.toString() ?: ""
            val isMatch = nodeText.contains(text, true) || nodeDesc.contains(text, true)

            if (isMatch && (className == null || node.className == className)) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)

                val centerX = bounds.centerX()
                val centerY = bounds.centerY()

                Log.d(logTag, "🎯 Click tại tọa độ: x=$centerX, y=$centerY, class=${node.className}")
                return service.clickAt(centerX, centerY)
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        return false
    }

    fun AccessibilityService.clickAt(x: Int, y: Int): Boolean {
        val path = Path().apply {
            moveTo(x.toFloat(), y.toFloat())
        }

        val gestureBuilder = GestureDescription.Builder().apply {
            addStroke(GestureDescription.StrokeDescription(path, 0, 100))
        }

        return dispatchGesture(gestureBuilder.build(), null, null)
    }

    /**
     * Tìm node theo text hoặc resource-id
     * @return AccessibilityNodeInfo? - Node tìm được hoặc null nếu không tìm thấy
     */
    fun findNodeByTextOrId(
        service: AccessibilityService,
        textSearch: String? = null,
        resourceId: String? = null,
        className: String? = "android.widget.Button",
        timeout: Long = 5000L,
        searchMatchText: Boolean = false,
        logTag: String = "Bot"
    ): AccessibilityNodeInfo? {
        val root = service.rootInActiveWindow ?: run {
            Log.e(logTag, "⚠️ Root node là null")
            return null
        }

        var foundNode: AccessibilityNodeInfo? = null
        val nodesToCleanUp = mutableListOf<AccessibilityNodeInfo>()

        try {
            // Tìm theo text nếu có
            if (!textSearch.isNullOrBlank()) {
                val allNodes = interaction.getAllNodes(root)
                nodesToCleanUp.addAll(allNodes)

                for (node in allNodes) {
                    val text = node.getTextString()
                    val desc = node.getContentDescString()
                    val match = if (searchMatchText) {
                        text.equals(textSearch, ignoreCase = true) || desc.equals(textSearch, ignoreCase = true)
                    } else {
                        text.contains(textSearch, ignoreCase = true) || desc.contains(textSearch, ignoreCase = true)
                    }

                    if (match) {
                        // Ưu tiên node có className khớp
                        if (className != null && node.className == className) {
                            foundNode = node
                            break
                        }
                        // Nếu chưa tìm thấy, lấy node đầu tiên khớp
                        if (foundNode == null) {
                            foundNode = node
                        }
                    }
                }
            }

            // Tìm theo resource-id nếu chưa tìm thấy
            if (foundNode == null && !resourceId.isNullOrBlank()) {
                val nodesById = root.findAccessibilityNodeInfosByViewId(resourceId)
                nodesToCleanUp.addAll(nodesById)
                foundNode = nodesById.firstOrNull { it.isVisibleToUser }
            }

            if (foundNode != null) {
                // Đã tìm thấy node, loại bỏ nó khỏi danh sách cần cleanup
                // vì nó sẽ được trả về và do bên gọi quản lý
                nodesToCleanUp.remove(foundNode)
                Log.d(logTag, "✅ Tìm thấy node: ${foundNode?.viewIdResourceName} / '${foundNode?.text}'")
                return foundNode
            } else {
                Log.d(logTag, "❌ Không tìm thấy node theo text='$textSearch' và id='$resourceId'")
                return null
            }

        } catch (e: Exception) {
            Log.e(logTag, "❌ Lỗi khi tìm node: ${e.message}", e)
            // Nếu có lỗi, vẫn phải cleanup node đã tìm thấy (nếu có)
            foundNode?.recycle()
            return null
        } finally {
            // Cleanup tất cả các node đã duyệt qua (trừ node được trả về)
            nodesToCleanUp.forEach {
                try {
                    it.recycle()
                } catch (e: IllegalStateException) {
                    // Bỏ qua lỗi "Already in the pool!" trong quá trình dọn dẹp
                }
            }
            try {
                root.recycle()
            } catch (e: IllegalStateException) {
                // Bỏ qua lỗi
            }
        }
    }

    /**
     * Tìm ancestor clickable gần nhất của một node
     */
    private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var parent: AccessibilityNodeInfo? = node.parent
        while (parent != null) {
            if (parent.isClickable) {
                return parent
            }
            val tempParent = parent.parent
            parent.recycle()
            parent = tempParent
        }
        return null
    }

    fun findNodesByTextOrId(
        service: AccessibilityService,
        textSearch: String? = null,
        resourceId: String? = null,
        searchMatchText: Boolean = false,
        logTag: String = "Bot",
        findOnlyClickable: Boolean = false,
        maxResults: Int = Int.MAX_VALUE
    ): List<AccessibilityNodeInfo> {
        val foundNodes = mutableListOf<AccessibilityNodeInfo>()
        val nodesToRecycle = mutableListOf<AccessibilityNodeInfo>()

        val root = service.rootInActiveWindow
        if (root == null) {
            Log.e(logTag, "⚠️ Root node là null")
            return foundNodes
        }

        try {
            // Tìm kiếm theo text
            if (!textSearch.isNullOrBlank()) {
                val allNodes = interaction.getAllNodes(root)
                nodesToRecycle.addAll(allNodes)

                for (node in allNodes) {
                    if (foundNodes.size >= maxResults) break

                    val text = node.getTextString()
                    val desc = node.getContentDescString()

                    val match = if (searchMatchText) {
                        text == textSearch || desc == textSearch
                    } else {
                        text.contains(textSearch, ignoreCase = true) ||
                                desc.contains(textSearch, ignoreCase = true)
                    }

                    if (match && node.isVisibleToUser) {
                        if (findOnlyClickable) {
                            if (node.isClickable) {
                                foundNodes.add(node)
                            } else {
                                val clickableParent = findClickableAncestor(node)
                                if (clickableParent != null) {
                                    foundNodes.add(clickableParent)
                                }
                            }
                        } else {
                            foundNodes.add(node)
                        }
                    }
                }
            }

            // Nếu chưa đủ và có resourceId, tìm thêm bằng id
            if (foundNodes.size < maxResults && !resourceId.isNullOrBlank()) {
                val nodesById = root.findAccessibilityNodeInfosByViewId(resourceId)
                nodesToRecycle.addAll(nodesById)

                for (node in nodesById) {
                    if (foundNodes.size >= maxResults) break
                    if (node.isVisibleToUser) {
                        if (findOnlyClickable) {
                            if (node.isClickable) {
                                foundNodes.add(node)
                            }
                        } else {
                            foundNodes.add(node)
                        }
                    }
                }
            }
        } finally {
            nodesToRecycle.removeAll(foundNodes)
            nodesToRecycle.forEach {
                try {
                    it.recycle()
                } catch (_: Exception) {}
            }
            try {
                root.recycle()
            } catch (_: Exception) {}
        }

        return foundNodes
    }

    /**
     * Extension function để lấy node clickable từ một node
     * Trả về chính node đó nếu clickable, hoặc parent clickable gần nhất
     * Trả về null nếu không tìm thấy
     */
    fun AccessibilityNodeInfo.getClickableNode(): AccessibilityNodeInfo? {
        if (this.isClickable) {
            return this
        }

        var parent = this.parent
        while (parent != null) {
            if (parent.isClickable) {
                return parent
            }
            val tempParent = parent.parent
            parent.recycle()
            parent = tempParent
        }

        return null
    }

    /**
     * Extension function để lấy thông tin text từ node
     */
    fun AccessibilityNodeInfo.getTextString(): String {
        return this.text?.toString() ?: ""
    }

    /**
     * Extension function để lấy content description từ node
     */
    fun AccessibilityNodeInfo.getContentDescString(): String {
        return this.contentDescription?.toString() ?: ""
    }

    fun findEditTextNode(
        textEdit: String,
        className: String = "android.widget.EditText",
        timeout: Long = 4000L
    ): AccessibilityNodeInfo? {
        val latch = java.util.concurrent.CountDownLatch(1)
        var foundNode: AccessibilityNodeInfo? = null

        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.className == className &&
                        (node.contentDescription?.toString()
                            ?.contains(textEdit, ignoreCase = true) == true ||
                                node.text?.toString()
                                    ?.contains(textEdit, ignoreCase = true) == true)
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    interaction.logInfo("Tìm thấy EditText phù hợp")
                    // Giữ lại node để return, không recycle ở đây
                    foundNode = node
                } else {
                    interaction.logInfo("Không tìm thấy EditText phù hợp")
                }
                latch.countDown()
            }
        )

        latch.await(timeout + 500, TimeUnit.MILLISECONDS)
        return foundNode
    }

    /**
     * Strategy 4: Click at expected coordinates
     */
    fun strategyCoordinateClick(): Boolean {
        logger?.log("📍 Strategy 4: Coordinate click")

        // Based on XML, button should be at bounds [120,2807][1320,2987]
        // But we'll calculate based on screen proportions
        val displayMetrics = service.resources.displayMetrics
        val screenHeight = displayMetrics.heightPixels.toFloat()
        val screenWidth = displayMetrics.widthPixels.toFloat()

        // Button is typically at bottom of form, around 90% down
        val clickX = screenWidth * 0.5f // Center horizontally
        val clickY = screenHeight * 0.98f // 95% down vertically

        logger?.log("👆 Clicking at coordinates: ($clickX, $clickY)")

        return performTapGesture(clickX, clickY)
    }

    /**
     * Perform tap gesture
     */
    private fun performTapGesture(x: Float, y: Float): Boolean {
        val path = Path()
        path.moveTo(x, y)

        val gestureBuilder = GestureDescription.Builder()
        gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 100))

        return service.dispatchGesture(gestureBuilder.build(), null, null)
    }

    /**
     * Click vào menu Shop
     */
    fun clickContinue(timeout: Long = 5000L): Boolean {
        var result = false
        val latch = CountDownLatch(1)
        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                node.getClassNameString() == "android.widget.Button" &&
                        node.getTextString() == "Tiếp tục"
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    interaction.logInfo("Tìm thấy nút Tiếp tục")
                    result = interaction.clickNode(node)
                    interaction.recycleNode(node)
                } else {
                    interaction.logInfo("Không tìm thấy nút Tiếp tục")
                }
                latch.countDown()
            }
        )
        try {
            latch.await(timeout + 500, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            interaction.logError("clickContinue bị gián đoạn", e)
        }
        return result
    }

    /**
     * Tìm tất cả các nodes có thể click và khớp với text truyền vào
     *
     * @param accessibilityService Service accessibility để lấy root node
     * @param targetText Text cần tìm kiếm
     * @param exactMatch true = khớp chính xác, false = chứa text (mặc định false)
     * @param ignoreCase true = không phân biệt hoa thường (mặc định true)
     * @param includeContentDesc true = tìm cả trong contentDescription (mặc định true)
     * @return Danh sách các AccessibilityNodeInfo có thể click và khớp với text
     */
    fun findClickableNodesByText(
        accessibilityService: AccessibilityService,
        targetText: String?,
        resourceId: String?,
        exactMatch: Boolean = false,
        ignoreCase: Boolean = true,
        includeContentDesc: Boolean = true
    ): List<AccessibilityNodeInfo> {

        // Danh sách kết quả
        val matchingNodes = mutableListOf<AccessibilityNodeInfo>()

        // Lấy root node từ accessibility service
        val rootNode = accessibilityService.rootInActiveWindow ?: return matchingNodes

        try {
            // Tìm kiếm đệ quy trong cây node
            searchNodesRecursive(
                rootNode,
                targetText,
                resourceId,
                exactMatch,
                ignoreCase,
                includeContentDesc,
                matchingNodes
            )
        } catch (e: Exception) {
            // Log lỗi nếu có
            android.util.Log.e("ClickableFinder", "Lỗi khi tìm kiếm nodes: ${e.message}")
        } finally {
            // Giải phóng root node
            rootNode.recycle()
        }

        return matchingNodes
    }

    /**
     * Tìm kiếm đệ quy trong cây node
     */
    private fun searchNodesRecursive(
        node: AccessibilityNodeInfo,
        targetText: String?,
        resourceId: String?,
        exactMatch: Boolean,
        ignoreCase: Boolean,
        includeContentDesc: Boolean,
        results: MutableList<AccessibilityNodeInfo>
    ) {

        // Kiểm tra node hiện tại có phù hợp không
        if (isNodeMatching(
                node,
                targetText,
                resourceId,
                exactMatch,
                ignoreCase,
                includeContentDesc
            )
        ) {
            results.add(node)
        }

        // Tìm kiếm trong các node con
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                try {
                    searchNodesRecursive(
                        child,
                        targetText,
                        resourceId,
                        exactMatch,
                        ignoreCase,
                        includeContentDesc,
                        results
                    )
                } catch (e: Exception) {
                    android.util.Log.w("ClickableFinder", "Lỗi khi tìm kiếm node con: ${e.message}")
                }
                // Không recycle child ở đây vì có thể được thêm vào results
            }
        }
    }

    /**
     * Kiểm tra node có phù hợp với điều kiện không
     */
    private fun isNodeMatching(
        node: AccessibilityNodeInfo,
        targetText: String?,
        resourceId: String?,
        exactMatch: Boolean,
        ignoreCase: Boolean,
        includeContentDesc: Boolean
    ): Boolean {

        // Phải là node có thể click và hiển thị
        if (!node.isClickable || !node.isVisibleToUser) {
            return false
        }

        // Phải có bounds hợp lệ
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() <= 0 || bounds.height() <= 0 || bounds.left < 0 || bounds.top < 0) {
            return false
        }

        // Lấy text từ node
        val nodeText = node.text?.toString() ?: ""
        val nodeContentDesc = node.contentDescription?.toString() ?: ""
        val nodeResourceId = node.viewIdResourceName
        // Kiểm tra text khớp
        val textMatches =
            isTextMatching(nodeText, nodeResourceId, resourceId, targetText, exactMatch, ignoreCase)
        val contentDescMatches = includeContentDesc && isTextMatching(
            nodeContentDesc,
            nodeResourceId,
            resourceId,
            targetText,
            exactMatch,
            ignoreCase
        )
        return textMatches || contentDescMatches
    }

    /**
     * Kiểm tra text có khớp với điều kiện không
     */
    private fun isTextMatching(
        nodeText: String,
        nodeResourceId: String?,
        resourceId: String?,
        targetText: String?,
        exactMatch: Boolean,
        ignoreCase: Boolean
    ): Boolean {
        if (nodeResourceId != null && nodeResourceId == resourceId) {
            logInfo("Match resource-id")
            return true
        }
        // Nếu text rỗng thì không khớp
        if (nodeText.isEmpty()) return false
        if (targetText == null) {
            return false
        }
        // Xử lý case sensitive
        val sourceText = if (ignoreCase) nodeText.lowercase() else nodeText
        val searchText = if (ignoreCase) targetText.lowercase() else targetText

        // Kiểm tra khớp chính xác hoặc chứa text
        return if (exactMatch) {
            sourceText == searchText
        } else {
            sourceText.contains(searchText)
        }
    }

    /**
     * Click lần lượt từng node trong danh sách
     *
     * @param nodes Danh sách các AccessibilityNodeInfo cần click
     * @param delayBetweenClicks Thời gian delay giữa các lần click (milliseconds)
     * @param stopOnFailure true = dừng khi click fail, false = tiếp tục click node tiếp theo
     * @param recycleAfterClick true = tự động recycle node sau khi click (mặc định true)
     * @return Số lượng nodes đã click thành công
     */
    suspend fun clickNodesSequentially(
        nodes: List<AccessibilityNodeInfo>,
        minReadInterval: Long = 500,
        maxReadInterval: Long = 500,
        stopOnFailure: Boolean = false,
        recycleAfterClick: Boolean = true,
        minNotificationCount: Int = 1,
        maxNotificationCount: Int = 1,
        service: AccessibilityService
    ): Int {
        var successCount = 0

        // Random số lượng cần click từ min -> max
        val targetClickCount = if (maxNotificationCount > minNotificationCount) {
            (minNotificationCount..maxNotificationCount).random()
        } else {
            minNotificationCount
        }

        // Giới hạn targetClickCount không vượt quá số lượng nodes thực tế
        val actualClickCount = minOf(targetClickCount, nodes.size)
        Log.d(
            "NodeClicker",
            "🚀 Bắt đầu click $actualClickCount/${nodes.size} nodes (random từ $minNotificationCount-$maxNotificationCount)"
        )
        Log.d("NodeClicker", "📊 Tổng nodes có sẵn: ${nodes.size}")

        // Chỉ lặp qua số lượng node cần click
        for (i in 0 until actualClickCount) {
            val node = nodes[i]
            val timeSeeding = Random.nextLong(minReadInterval * 1000, maxReadInterval * 1000)
            logInfo(
                "Thông báo ${i + 1}",
                "Random thông báo ${i + 1}/${actualClickCount}",
                "Đọc thông báo trong ${timeSeeding / 1000}s"
            )
            try {
                Log.d("NodeClicker", "🎯 Click node ${i + 1}/$actualClickCount (index $i)")

                // Lấy thông tin node để log
                val nodeText = node.text?.toString() ?: ""
                val nodeClass = node.className?.toString() ?: ""
                val bounds = android.graphics.Rect().apply {
                    node.getBoundsInScreen(this)
                }
                Log.d(
                    "NodeClicker",
                    "📝 Node info: text='$nodeText', class=$nodeClass, bounds=$bounds"
                )

                // Kiểm tra node có thể click không
                if (!node.isVisibleToUser) {
                    Log.w("NodeClicker", "⚠️ Node ${i + 1} không visible, bỏ qua")
                    if (recycleAfterClick) {
                        node.recycle()
                    }
                    continue
                }

                // Thực hiện click trực tiếp vào node
                val clickSuccess = if (node.isClickable) {
                    // Nếu node có thể click, click trực tiếp
                    node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } else {
                    // Nếu node không clickable, tìm parent clickable
                    var clickableParent: AccessibilityNodeInfo? = null
                    var parent = node.parent

                    while (parent != null) {
                        if (parent.isClickable) {
                            clickableParent = parent
                            break
                        }
                        val tempParent = parent.parent
                        parent.recycle()
                        parent = tempParent
                    }

                    if (clickableParent != null) {
                        val result =
                            clickableParent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        clickableParent.recycle()
                        result
                    } else {
                        false
                    }
                }

                if (clickSuccess) {
                    successCount++
                    Log.d("NodeClicker", "✅ Click thành công node ${i + 1}")

                    // Recycle node trước khi sleep
                    if (recycleAfterClick) {
                        node.recycle()
                    }

                    // Sleep 10s sau mỗi click để đợi trang load
                    Log.d("NodeClicker", "⏳ Đợi ${timeSeeding}s để xem")
                    delay(timeSeeding)

                    // Thực hiện back để quay lại màn hình trước
                    Log.d("NodeClicker", "🔙 Thực hiện back để quay lại...")
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    // Thực hiện back để quay lại màn hình trước
                    delay(Random.nextLong(3000,4000))
                    Log.d("NodeClicker", "🔙 Thực hiện back để quay lại...")
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    // Delay sau khi back để đảm bảo UI đã load xong
                    Log.d("NodeClicker", "⏳ Đợi 5s sau khi back...")
                    delay(Random.nextLong(3000,4000))

                } else {
                    Log.e("NodeClicker", "❌ Click thất bại node ${i + 1}")

                    // Dừng nếu cấu hình stopOnFailure = true
                    if (stopOnFailure) {
                        Log.w("NodeClicker", "🛑 Dừng click do thất bại")
                        if (recycleAfterClick) {
                            node.recycle()
                        }
                        // Recycle các node còn lại chưa xử lý
                        recycleRemainingNodes(nodes, i + 1, recycleAfterClick)
                        return successCount
                    }

                    // Recycle node sau khi xử lý xong
                    if (recycleAfterClick) {
                        node.recycle()
                    }
                }

            } catch (e: Exception) {
                Log.e("NodeClicker", "💥 Lỗi khi click node ${i + 1}: ${e.message}")

                // Recycle node ngay cả khi có lỗi
                if (recycleAfterClick) {
                    try {
                        node.recycle()
                    } catch (recycleError: Exception) {
                        Log.e("NodeClicker", "Lỗi khi recycle node: ${recycleError.message}")
                    }
                }

                // Dừng nếu cấu hình stopOnFailure = true
                if (stopOnFailure) {
                    Log.w("NodeClicker", "🛑 Dừng click do exception")
                    // Recycle các node còn lại chưa xử lý
                    recycleRemainingNodes(nodes, i + 1, recycleAfterClick)
                    return successCount
                }
            }
        }

        // Recycle các node không được click (từ actualClickCount đến nodes.size)
        recycleRemainingNodes(nodes, actualClickCount, recycleAfterClick)

        Log.d(
            "NodeClicker",
            "🏁 Hoàn thành! Đã click thành công $successCount/$actualClickCount nodes (target: $targetClickCount)"
        )
        return successCount
    }

    // Helper function để recycle các node còn lại
    private fun recycleRemainingNodes(
        nodes: List<AccessibilityNodeInfo>,
        startIndex: Int,
        recycleAfterClick: Boolean
    ) {
        if (!recycleAfterClick) return

        for (i in startIndex until nodes.size) {
            try {
                nodes[i].recycle()
            } catch (e: Exception) {
                Log.e("NodeClicker", "Lỗi khi recycle node $i: ${e.message}")
            }
        }
    }

    // Hàm performClickWithRetry cần được implement
    private suspend fun performClickWithRetry(node: AccessibilityNodeInfo): Boolean {
        // Thử click với retry logic
        var attempts = 0
        val maxAttempts = 3

        while (attempts < maxAttempts) {
            try {
                if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            } catch (e: Exception) {
                Log.e(
                    "NodeClicker",
                    "Lỗi khi thực hiện click attempt ${attempts + 1}: ${e.message}"
                )
            }

            attempts++
            if (attempts < maxAttempts) {
                delay(Random.nextLong(3000,4000)) // Delay nhỏ giữa các lần retry
            }
        }

        return false
    }

    /**
     * Click nodes với callback cho mỗi lần click
     */
    suspend fun clickNodesWithCallback(
        nodes: List<AccessibilityNodeInfo>,
        delayBetweenClicks: Long = 500,
        onNodeClick: (index: Int, node: AccessibilityNodeInfo, success: Boolean) -> Unit
    ): Int {

        var successCount = 0

        nodes.forEachIndexed { index, node ->
            try {
                val clickSuccess = performClickWithRetry(node)
                if (clickSuccess) {
                    successCount++
                }

                // Gọi callback
                onNodeClick(index, node, clickSuccess)

                // Delay trước node tiếp theo
                if (index < nodes.size - 1) {
                    delay(delayBetweenClicks)
                }

            } catch (e: Exception) {
                Log.e("NodeClicker", "Lỗi khi click node $index: ${e.message}")
                onNodeClick(index, node, false)
            }
        }

        return successCount
    }

    suspend fun scrollVideo() {
        logInfo("Lướt sang video tiếp theo", context.getString(R.string.action_scrolling))

        // Ghi nhận trạng thái video hiện tại trước khi scroll
        val currentVideoInfo = getCurrentVideoInfo()
        logInfo(
            "Video hiện tại: ${currentVideoInfo}",
            context.getString(R.string.action_scrolling),
            "Ghi nhận video"
        )

        var scrollSuccess = false
        var attempt = 0
        val maxScrollAttempts = 3

        // Chỉ sử dụng phương pháp Service Gesture Optimized
        while (!scrollSuccess && attempt < maxScrollAttempts) {
            attempt++
            logInfo(
                "Thử scroll lần $attempt/$maxScrollAttempts",
                context.getString(R.string.action_scrolling),
                "Thử lần $attempt"
            )

            // Sử dụng Service Gesture Optimized
            logInfo(
                "Phương pháp: Service gesture optimized",
                context.getString(R.string.action_scrolling),
                "Method 1"
            )
            scrollSuccess = scrollTikTokFeed()

            if (scrollSuccess) {
                logInfo(
                    "Phương pháp báo cáo thành công",
                    context.getString(R.string.action_scrolling),
                    "Method OK"
                )

                // Đợi UI cập nhật (tăng thời gian chờ)
                delay(5000) // Tăng từ 2000ms lên 3000ms

                // Kiểm tra thực tế xem video có thay đổi không (validation mạnh hơn)
                val newVideoInfo = getCurrentVideoInfoEnhanced()
                val actuallyScrolled = isVideoChangedEnhanced(currentVideoInfo, newVideoInfo)

                if (actuallyScrolled) {
                logInfo(
                    "✓ Xác nhận: Video đã chuyển thành công!",
                    context.getString(R.string.action_scrolling),
                    "✓ Thực sự scroll"
                )
                break
                } else {
                    logInfo("⚠ Cảnh báo: Scroll báo thành công nhưng video chưa thay đổi", context.getString(R.string.action_scrolling), "⚠ Giả scroll")
                    scrollSuccess = false

                    // Thêm recovery action giữa các attempt
                    if (attempt < maxScrollAttempts) {
                        logInfo("Thực hiện recovery action trước khi thử lại", context.getString(R.string.action_scrolling), "Recovery")
                        performRecoveryAction()
                        delay(2000)
                    }
                }
            } else {
                logInfo(
                    "Phương pháp thất bại",
                    context.getString(R.string.action_scrolling),
                    "Method FAIL"
                )
                if (attempt < maxScrollAttempts) {
                    delay(1500) // Chờ trước khi thử lại
                }
            }
        }

        if (scrollSuccess) {
            logInfo(
                "🎉 Scroll thành công sau $attempt lần thử",
                context.getString(R.string.action_scrolling),
                "🎉 Hoàn thành"
            )
            // Đợi video mới tải và ổn định (tăng thời gian)
            delay(Random.nextLong(3000, 4500))
        } else {
            logInfo(
                "❌ Không thể scroll sau $maxScrollAttempts lần thử",
                context.getString(R.string.error_workflow),
                "❌ Scroll thất bại"
            )
            // Last resort: Force app restart hoặc skip video này
            logInfo(
                "Thực hiện last resort recovery",
                context.getString(R.string.error_workflow),
                "Last resort"
            )
            performLastResortRecovery()
            delay(5000)
        }
    }

    private fun getCurrentVideoInfo(): String {
        return try {
            val latch = java.util.concurrent.CountDownLatch(1)
            var videoInfo = "unknown_${System.currentTimeMillis()}"

            // Tìm text/content của video hiện tại để làm identifier
            interaction.waitForNodeNonBlocking(
                predicate = { node ->
                    val text = node.getTextString()
                    val desc = node.getContentDescString()
                    val className = node.getClassNameString()

                    // Tìm các element có text hoặc description đặc trưng của video
                    (text.isNotEmpty() && text.length > 10 && !text.contains(
                        "tiktok",
                        ignoreCase = true
                    )) ||
                            (desc.isNotEmpty() && desc.length > 10) ||
                            (className.contains(
                                "video",
                                ignoreCase = true
                            ) && (text.isNotEmpty() || desc.isNotEmpty()))
                },
                timeout = 2000L,
                callback = { node ->
                    if (node != null) {
                        val text = node.getTextString()
                        val desc = node.getContentDescString()
                        videoInfo = "${text}_${desc}_${node.hashCode()}".take(100)
                        interaction.recycleNode(node)
                    }
                    latch.countDown()
                }
            )

            latch.await(2500, java.util.concurrent.TimeUnit.MILLISECONDS)
            videoInfo
        } catch (e: Exception) {
            "error_${System.currentTimeMillis()}"
        }
    }

     suspend fun scrollTikTokFeed(): Boolean {
        try {
            val rootNode = service.rootInActiveWindow ?: return false
            logInfo("Đang tìm kiếm RecyclerView của TikTok...")

            // Tìm RecyclerView chính hoặc ViewPager2
            val targetNode = findTikTokFeedView(rootNode)

            if (targetNode != null) {
                logInfo("Tìm thấy view chính: ${targetNode.className}")

                // Thử phương pháp ACTION trước
                if (targetNode.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                    logInfo("✅ Scroll thành công bằng ACTION")
                    return true
                }

                // Nếu không được, thử gesture trên node cụ thể
                val rect = Rect()
                targetNode.getBoundsInScreen(rect)

                // Tạo gesture trong phạm vi của view này
                val success = performPreciseGesture(
                    rect.centerX().toFloat(),
                    rect.bottom - 200f,  // Gần đáy của view
                    rect.centerX().toFloat(),
                    rect.top + 200f      // Gần đỉnh của view
                )

                return success
            } else {
                logInfo("❌ Không tìm thấy view chính của TikTok")

                // Fallback: Thử dùng gesture toàn màn hình
                return performTikTokSwipeGesture()
            }
        } catch (e: Exception) {
            logError("Lỗi khi tìm feed TikTok", e)
            return false
        }
    }

    /**
     * Enhanced video info detection với nhiều thuộc tính hơn
     */
    private fun getCurrentVideoInfoEnhanced(): String {
        return try {
            val latch = java.util.concurrent.CountDownLatch(1)
            var videoInfo = "unknown_${System.currentTimeMillis()}"
            val infoElements = mutableListOf<String>()

            // Tìm multiple elements để tạo fingerprint mạnh hơn
            interaction.waitForNodeNonBlocking(
                predicate = { node ->
                    val text = node.getTextString()
                    val desc = node.getContentDescString()
                    val className = node.getClassNameString()
                    val resourceId = node.viewIdResourceName ?: ""

                    // Collect various UI elements that can identify video
                    if (text.isNotEmpty() && text.length > 3 && !text.contains(
                            "tiktok",
                            ignoreCase = true
                        )
                    ) {
                        infoElements.add("txt:${text.take(20)}")
                    }
                    if (desc.isNotEmpty() && desc.length > 3) {
                        infoElements.add("desc:${desc.take(20)}")
                    }
                    if (resourceId.isNotEmpty()) {
                        infoElements.add("id:${resourceId.takeLast(10)}")
                    }

                    // Return true to continue collecting more elements
                    infoElements.isNotEmpty()
                },
                timeout = 1500L,
                callback = { node ->
                    if (node != null) {
                        interaction.recycleNode(node)
                    }
                    latch.countDown()
                }
            )

            latch.await(2000, java.util.concurrent.TimeUnit.MILLISECONDS)

            // Create fingerprint from collected elements
            if (infoElements.isNotEmpty()) {
                videoInfo = infoElements.take(5)
                    .joinToString("|") + "_${System.currentTimeMillis() % 10000}"
            }

            videoInfo
        } catch (e: Exception) {
            "error_${System.currentTimeMillis()}"
        }
    }

    /**
     * Enhanced video change detection
     */
    private fun isVideoChangedEnhanced(oldInfo: String, newInfo: String): Boolean {
        // Kiểm tra cơ bản
        if (oldInfo == newInfo) return false
        if (oldInfo.contains("unknown") || newInfo.contains("unknown")) return false
        if (oldInfo.contains("error") || newInfo.contains("error")) return false

        // So sánh các phần fingerprint
        val oldParts = oldInfo.split("|", "_")
        val newParts = newInfo.split("|", "_")

        // Nếu có ít nhất 2 phần khác nhau, coi như video đã thay đổi
        var differentParts = 0
        val minSize = if (oldParts.size < newParts.size) oldParts.size else newParts.size
        for (i in 0 until minSize) {
            if (oldParts[i] != newParts[i]) {
                differentParts++
            }
        }

        val changed = differentParts >= 2
        logInfo(
            "Video change check: $differentParts parts different, changed: $changed",
            context.getString(R.string.action_scrolling), "Change: $changed"
        )

        return changed
    }

    /**
     * Last resort recovery khi tất cả methods thất bại
     */
    private suspend fun performLastResortRecovery() {
        try {
            logInfo(
                "Thực hiện last resort recovery",
                context.getString(R.string.error_workflow),
                "Last resort"
            )

            // Option 1: Back + Forward để refresh
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(1000)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            delay(1000)

            // Mở lại TikTok
            logInfo(
                "Thử mở lại TikTok",
                context.getString(R.string.error_workflow),
                "Reopen TikTok"
            )
            for (packageName in tikTokPackages) {
                if (interaction.startApp(packageName)) {
                    delay(3000)
                    break
                }
            }

        } catch (e: Exception) {
            logError("Lỗi last resort recovery", e)
        }
    }

    // Tìm view chứa feed TikTok (thường là RecyclerView hoặc ViewPager2)
    private fun findTikTokFeedView(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = LinkedList<AccessibilityNodeInfo>()
        queue.add(root)

        while (queue.isNotEmpty()) {
            val node = queue.poll()
            val className = node.className?.toString() ?: ""

            // TikTok thường dùng ViewPager2 hoặc RecyclerView cho feed video
            if (className.contains("ViewPager", ignoreCase = true) ||
                className.contains("RecyclerView", ignoreCase = true)
            ) {
                logInfo("Tìm thấy potential feed view: $className")
                return node
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                queue.add(child)
            }
        }

        return null
    }

    // Thực hiện gesture chính xác cho TikTok
    private suspend fun performPreciseGesture(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ): Boolean {
        try {
            logInfo("Precise gesture: ($startX,$startY) → ($endX,$endY)")

            val path = Path()
            path.moveTo(startX, startY)

            // Thêm điểm ngẫu nhiên để tạo chuyển động tự nhiên
            val midY = (startY + endY) / 2
            val midX = startX + (Random.nextFloat() * 20 - 10) // ±10px
            path.quadTo(midX, midY, endX, endY)

            val duration = Random.nextLong(400, 600)

            val stroke = GestureDescription.StrokeDescription(path, 0, duration)
            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(stroke)

            val latch = CountDownLatch(1)
            var success = false

            val result = service.dispatchGesture(
                gestureBuilder.build(),
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        logInfo("✅ Precise gesture completed")
                        success = true
                        latch.countDown()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        logInfo("❌ Precise gesture cancelled")
                        success = false
                        latch.countDown()
                    }
                },
                null
            )

            if (!result) {
                logInfo("❌ Failed to dispatch precise gesture")
                return false
            }

            latch.await(2, TimeUnit.SECONDS)
            delay(500) // Đợi video tải

            return success
        } catch (e: Exception) {
            logError("Lỗi khi thực hiện precise gesture", e)
            return false
        }
    }

    // Fallback: Swipe màn hình từ dưới lên trên
    private fun performTikTokSwipeGesture(): Boolean {
        try {
            val displayMetrics = context.resources.displayMetrics
            val screenHeight = displayMetrics.heightPixels.toFloat()
            val screenWidth = displayMetrics.widthPixels.toFloat()

// TikTok: Vuốt từ dưới lên trên ở vùng trung tâm màn hình
            val startX = screenWidth / 2
            val startY = screenHeight * 0.7f // Bắt đầu ở 70% chiều cao
            val endX = screenWidth / 2
            val endY = screenHeight * 0.3f // Kết thúc ở 30% chiều cao

            logInfo("TikTok fallback swipe: ($startX,$startY) → ($endX,$endY)")

            val path = Path()
            path.moveTo(startX, startY)
            path.lineTo(endX, endY)

            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 450))

            return service.dispatchGesture(gestureBuilder.build(), null, null)
        } catch (e: Exception) {
            logError("Lỗi khi thực hiện swipe fallback", e)
            return false
        }
    }

    /**
     * Recovery action giữa các scroll attempts
     */
    private suspend fun performRecoveryAction() {
        try {
            logInfo(
                "Thực hiện recovery action",
                context.getString(R.string.action_scrolling),
                "Recovery"
            )

            val displayMetrics = context.resources.displayMetrics
            val screenHeight = displayMetrics.heightPixels
            val screenWidth = displayMetrics.widthPixels

            // Action 1: Tap để focus lại video
            interaction.clickAtPositionNonBlocking(screenWidth / 2f, screenHeight / 2f, 50) { }
            delay(500)

            // Action 2: Nhỏ swipe để "wake up" UI
            performSwipeGestureOptimized(
                screenWidth / 2f, screenHeight * 0.6f,
                screenWidth / 2f, screenHeight * 0.5f, 200L
            )

        } catch (e: Exception) {
            logError("Lỗi recovery action", e)
        }
    }

    /**
     * Gesture tối ưu với timeout ngắn hơn và error handling tốt hơn
     */
    private fun performSwipeGestureOptimized(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        duration: Long
    ): Boolean {
        return try {
            // Kiểm tra service capability
            val hasGestureCapability = try {
                (service.serviceInfo.capabilities and android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) != 0
            } catch (e: Exception) {
                logInfo(
                    "Cannot check gesture capability, assuming supported",
                    context.getString(R.string.action_scrolling),
                    "Assume gesture OK"
                )
                true
            }

            if (!hasGestureCapability) {
                logInfo(
                    "Service không hỗ trợ gesture",
                    context.getString(R.string.action_scrolling),
                    "No gesture support"
                )
                return false
            }

            // Tạo path cho gesture
            val path = Path()
            path.moveTo(startX, startY)
            path.lineTo(endX, endY)

            // Tạo gesture description
            val gestureDescription = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
                .build()

            // Sử dụng latch với timeout ngắn hơn
            val latch = java.util.concurrent.CountDownLatch(1)
            var gestureSuccess = false

            logInfo(
                "Dispatch gesture: ($startX, $startY) -> ($endX, $endY)",
                context.getString(R.string.action_scrolling),
                "Dispatching"
            )

            // Dispatch gesture
            val dispatchResult = service.dispatchGesture(
                gestureDescription,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription) {
                        logInfo(
                            "Gesture completed successfully",
                            context.getString(R.string.action_scrolling),
                            "Completed"
                        )
                        gestureSuccess = true
                        latch.countDown()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription) {
                        logInfo(
                            "Gesture cancelled",
                            context.getString(R.string.action_scrolling),
                            "Cancelled"
                        )
                        gestureSuccess = false
                        latch.countDown()
                    }
                },
                null
            )

            if (!dispatchResult) {
                logInfo(
                    "Failed to dispatch gesture",
                    context.getString(R.string.action_scrolling),
                    "Dispatch failed"
                )
                return false
            }

            // Đợi kết quả với timeout 1 giây thay vì 2 giây
            val waitResult = latch.await(1000, java.util.concurrent.TimeUnit.MILLISECONDS)

            if (!waitResult) {
                logInfo(
                    "Gesture timeout - assuming success",
                    context.getString(R.string.action_scrolling),
                    "Timeout OK"
                )
                return true // Assume success on timeout vì UI có thể đã phản ứng
            }

            gestureSuccess

        } catch (e: Exception) {
            logError("Lỗi khi thực hiện gesture tối ưu: ${e.message}", e)
            false
        }
    }

    /**
     * Cuộn xuống màn hình bằng gesture (thường dùng khi không tìm được node scrollable).
     */
    fun scrollDown(): Boolean {
        try {
            // Cấu hình vùng gesture để scroll từ giữa màn hình lên trên (tức là cuộn xuống)
            val displayMetrics = Resources.getSystem().displayMetrics
            val width = displayMetrics.widthPixels
            val height = displayMetrics.heightPixels

            // Tọa độ điểm bắt đầu và kết thúc của gesture
            val startX = width / 2f
            val startY = height * 0.6f
            val endX = width / 2f
            val endY = height * 0.3f

            val path = Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }

            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(
                GestureDescription.StrokeDescription(path, 0, 300)
            )

            val result = service.dispatchGesture(
                gestureBuilder.build(),
                null,
                null
            )

            return result
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi gesture scrollDown: ${e.message}")
            return false
        }
    }
    /**
     * Cuộn xuống màn hình bằng gesture và dừng khi gặp text "Tài khoản được đề xuất"
     */
    /**
     * Cuộn xuống màn hình bằng gesture và dừng khi gặp text "Tài khoản được đề xuất"
     */
    suspend fun scrollDownUntilSuggestedAccounts(): Boolean {
        try {
            val maxScrollAttempts = 10
            var scrollCount = 0

            while (scrollCount < maxScrollAttempts) {
                // Kiểm tra xem đã có text "Tài khoản được đề xuất" chưa
                if (checkForSuggestedAccountsText()) {
                    Log.d(TAG, "✅ Đã tìm thấy 'Tài khoản được đề xuất' sau $scrollCount lần scroll")
                    return true
                }

                // Thử 3 cách scroll khác nhau
                var scrollSuccess = false

                // Cách 1: Gesture scroll
                scrollSuccess = performScrollDown()
                if (!scrollSuccess) {
                    Log.w(TAG, "⚠️ Gesture scroll failed, thử cách khác...")

                    // Cách 2: Shell command scroll
                    scrollSuccess = performScrollDownAlternative()
                    if (!scrollSuccess) {
                        Log.w(TAG, "⚠️ Shell scroll failed, thử cách cuối...")

                        // Cách 3: Node action scroll
                        scrollSuccess = performScrollDownByNode()
                    }
                }

                if (!scrollSuccess) {
                    Log.e(TAG, "❌ Tất cả cách scroll đều thất bại, dừng lại")
                    return false
                }

                scrollCount++
                delay(1500) // Tăng thời gian chờ

                Log.d(TAG, "Scroll lần $scrollCount, chưa thấy 'Tài khoản được đề xuất'")
            }

            Log.w(
                TAG,
                "⚠️ Đã scroll $maxScrollAttempts lần nhưng không thấy 'Tài khoản được đề xuất'"
            )
            return false

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi khi scrollDownUntilSuggestedAccounts: ${e.message}")
            return false
        }
    }

    /**
     * Scroll bằng cách tìm và thao tác trực tiếp với scrollable view
     */
    fun performScrollDownByNode(): Boolean {
        try {
            Log.d(TAG, "Tìm scrollable node để scroll")

            val rootNode = service.rootInActiveWindow ?: return false
            val scrollableNode = this.findScrollableNode(rootNode)

            if (scrollableNode != null) {
                Log.d(TAG, "✅ Tìm thấy scrollable node: ${scrollableNode.className}")

                val result =
                    scrollableNode.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                Log.d(TAG, "Scroll action result: $result")

                scrollableNode.recycle()
                return result
            } else {
                Log.w(TAG, "❌ Không tìm thấy scrollable node")
                return false
            }

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi scroll by node: ${e.message}")
            return false
        }
    }

    /**
     * Thử scroll bằng cách khác nếu gesture không hoạt động
     */
    private fun performScrollDownAlternative(): Boolean {
        try {
            Log.d(TAG, "Thử scroll bằng shell command")

            val displayMetrics = Resources.getSystem().displayMetrics
            val width = displayMetrics.widthPixels
            val height = displayMetrics.heightPixels

            val startX = width / 2
            val startY = (height * 0.7).toInt()
            val endX = width / 2
            val endY = (height * 0.3).toInt()

            // Sử dụng shell command để scroll
            val command = "input swipe $startX $startY $endX $endY 500"
            Log.d(TAG, "Execute command: $command")

            val process = Runtime.getRuntime().exec(command)
            val exitCode = process.waitFor()

            Log.d(TAG, "Shell command exit code: $exitCode")
            return exitCode == 0

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi shell command scroll: ${e.message}")
            return false
        }
    }

    /**
     * Kiểm tra xem có text "Tài khoản được đề xuất" trên màn hình không
     */
    private fun checkForSuggestedAccountsText(): Boolean {
        val targetTexts = listOf(
            "Tài khoản được đề xuất",
            "Suggested accounts",
            "Suggested for you",
            "Gợi ý cho bạn"
        )

        for (text in targetTexts) {
            val node = findNodeByTextOrId(
                service,
                textSearch = text,
                resourceId = null,
                className = null
            )
            if (node != null) {
                Log.d(TAG, "✅ Tìm thấy text: '$text'")
                node.recycle()
                return true
            }
        }
        return false
    }

    /**
     * Thực hiện gesture scroll xuống
     */
    private fun performScrollDown(): Boolean {
        try {
            val displayMetrics = Resources.getSystem().displayMetrics
            val width = displayMetrics.widthPixels
            val height = displayMetrics.heightPixels

            // Tọa độ điểm bắt đầu và kết thúc của gesture
            val startX = width / 2f
            val startY = height * 0.7f  // Bắt đầu từ 70% chiều cao
            val endX = width / 2f
            val endY = height * 0.3f    // Kết thúc ở 30% chiều cao

            val path = Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }

            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(
                GestureDescription.StrokeDescription(
                    path,
                    0,
                    500
                ) // Tăng thời gian lên 500ms để smooth hơn
            )

            val result = service.dispatchGesture(
                gestureBuilder.build(),
                null,
                null
            )

            return result

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi khi performScrollDown: ${e.message}")
            return false
        }
    }

    /**
     * Phiên bản cải tiến với callback để xử lý khi tìm thấy
     */
    suspend fun scrollDownUntilSuggestedAccountsWithCallback(
        onFound: () -> Unit = {},
        onNotFound: () -> Unit = {},
        maxAttempts: Int = 10
    ): Boolean {
        try {
            var scrollCount = 0

            while (scrollCount < maxAttempts) {
                if (checkForSuggestedAccountsText()) {
                    Log.d(TAG, "✅ Tìm thấy 'Tài khoản được đề xuất' sau $scrollCount lần scroll")
                    onFound()
                    return true
                }

                if (!performScrollDown()) {
                    Log.e(TAG, "❌ Không thể scroll, dừng lại")
                    onNotFound()
                    return false
                }

                scrollCount++
                delay(1200) // Chờ lâu hơn để UI ổn định

                Log.d(TAG, "Scroll lần $scrollCount/$maxAttempts")
            }

            Log.w(TAG, "⚠️ Không tìm thấy 'Tài khoản được đề xuất' sau $maxAttempts lần scroll")
            onNotFound()
            return false

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi khi scrollDownUntilSuggestedAccountsWithCallback: ${e.message}")
            onNotFound()
            return false
        }
    }

    /**
     * Scroll với kiểm tra nhiều điều kiện dừng
     */
    suspend fun scrollDownUntilCondition(
        stopConditions: List<String>,
        maxAttempts: Int = 10,
        scrollDelay: Long = 1000
    ): Boolean {
        try {
            var scrollCount = 0

            while (scrollCount < maxAttempts) {
                // Kiểm tra tất cả điều kiện dừng
                for (condition in stopConditions) {
                    val node = findNodeByTextOrId(
                        service,
                        textSearch = condition,
                        resourceId = null,
                        className = null
                    )
                    if (node != null) {
                        Log.d(
                            TAG,
                            "✅ Tìm thấy điều kiện dừng: '$condition' sau $scrollCount lần scroll"
                        )
                        node.recycle()
                        return true
                    }
                }

                // Scroll xuống
                if (!performScrollDown()) {
                    Log.e(TAG, "❌ Không thể scroll, dừng lại")
                    return false
                }

                scrollCount++
                delay(scrollDelay)

                Log.d(
                    TAG,
                    "Scroll lần $scrollCount/$maxAttempts, kiểm tra: ${stopConditions.joinToString(", ")}"
                )
            }

            Log.w(TAG, "⚠️ Không tìm thấy điều kiện dừng sau $maxAttempts lần scroll")
            return false

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi khi scrollDownUntilCondition: ${e.message}")
            return false
        }
    }

    fun pressKey(keyCode: Int): Boolean {
        return try {
            // Gửi key event
            val instrumentation = Instrumentation()
            instrumentation.sendKeyDownUpSync(keyCode)
            true
        } catch (e: Exception) {
            Log.e("AutoBot", "Lỗi khi nhấn phím: ${e.message}")
            false
        }
    }

    /**
     * Scroll xuống trong danh sách người dùng TikTok
     */
    suspend fun scrollDownTikTokUserList(): Boolean {
        try {
            val displayMetrics = Resources.getSystem().displayMetrics
            val width = displayMetrics.widthPixels
            val height = displayMetrics.heightPixels

            Log.d(TAG, "TikTok scroll - Screen: ${width}x${height}")

            // Tọa độ scroll trong vùng danh sách user (tránh header và bottom nav)
            val startX = width / 2f  // Giữa màn hình
            val startY = height * 0.8f  // Bắt đầu từ 80% chiều cao (gần cuối danh sách)
            val endX = width / 2f    // Không đổi X
            val endY = height * 0.3f // Kết thúc ở 30% chiều cao (gần header)

            return performSwipeGesture(startX, startY, endX, endY, 100)

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi scroll TikTok user list: ${e.message}")
            return false
        }
    }

    /**
     * Scroll lên trong danh sách người dùng TikTok
     */
    suspend fun scrollUpTikTokUserList(): Boolean {
        try {
            val displayMetrics = Resources.getSystem().displayMetrics
            val width = displayMetrics.widthPixels
            val height = displayMetrics.heightPixels

            // Tọa độ scroll ngược lại
            val startX = width / 2f
            val startY = height * 0.3f  // Bắt đầu từ trên
            val endX = width / 2f
            val endY = height * 0.8f    // Kết thúc ở dưới

            return performSwipeGesture(startX, startY, endX, endY, 600)

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi scroll up TikTok: ${e.message}")
            return false
        }
    }

    /**
     * Scroll nhanh xuống (swipe mạnh)
     */
    suspend fun fastScrollDownTikTok(): Boolean {
        try {
            val displayMetrics = Resources.getSystem().displayMetrics
            val width = displayMetrics.widthPixels
            val height = displayMetrics.heightPixels

            // Scroll distance lớn hơn cho swipe nhanh
            val startX = width / 2f
            val startY = height * 0.85f  // Bắt đầu rất gần cuối
            val endX = width / 2f
            val endY = height * 0.15f    // Kết thúc rất gần đầu

            return performSwipeGesture(startX, startY, endX, endY, 300) // Thời gian ngắn = nhanh

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi fast scroll TikTok: ${e.message}")
            return false
        }
    }

    /**
     * Scroll chậm, mượt (để đọc content)
     */
    suspend fun slowScrollDownTikTok(): Boolean {
        try {
            val displayMetrics = Resources.getSystem().displayMetrics
            val width = displayMetrics.widthPixels
            val height = displayMetrics.heightPixels

            // Scroll distance nhỏ hơn, thời gian dài hơn
            val startX = width / 2f
            val startY = height * 0.7f
            val endX = width / 2f
            val endY = height * 0.4f

            return performSwipeGesture(startX, startY, endX, endY, 1000) // Thời gian dài = chậm

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi slow scroll TikTok: ${e.message}")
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
            Log.d(
                TAG,
                "Swipe from (${startX.toInt()}, ${startY.toInt()}) to (${endX.toInt()}, ${endY.toInt()}) in ${duration}ms"
            )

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

    /**
     * Scroll để load thêm users
     */
    fun scrollForMoreUsers(): Boolean {
        Log.d(TAG, "📜 Scroll để load thêm followers")

        try {
            val root = service.rootInActiveWindow ?: return false

            // Tìm RecyclerView hoặc ScrollView
            val scrollableNode = this.findScrollableNode(root)

            if (scrollableNode != null) {
                val scrolled = scrollableNode.performAction(
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                )
                scrollableNode.recycle()
                root.recycle()
                return scrolled
            }

            // Fallback: scroll bằng gesture
            root.recycle()
            return this.scrollDown()

        } catch (e: Exception) {
            Log.e(TAG, "Lỗi scroll: ${e.message}")
            return false
        }
    }

    /**
     * Tìm node có thể scroll
     */
    private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node == null) return null

        if (node.className == "androidx.recyclerview.widget.RecyclerView" && node.isScrollable) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = findScrollableNode(node.getChild(i))
            if (child != null) return child
        }

        return null
    }

    // Tìm tất cả nodes có ID này và chọn button bên phải
    fun clickSearchButtonRight(service: AccessibilityService): Boolean {
        try {
            val root = service.rootInActiveWindow ?: return false
            val nodes = root.findAccessibilityNodeInfosByViewId("com.ss.android.ugc.trill:id/he1")

            for (node in nodes) {
                if (node.isVisibleToUser) {
                    val rect = Rect()
                    node.getBoundsInScreen(rect)

                    // Button bên phải có x > 1000 (theo XML: [1230,104][1440,314])
                    if (rect.left > 1000) {
                        Log.d("Search", "Found right button at position: ${rect.left}")
                        val result = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)

                        // Clean up
                        nodes.forEach { it?.recycle() }
                        root.recycle()

                        return result
                    }
                }
            }

            // Clean up
            nodes.forEach { it?.recycle() }
            root.recycle()

        } catch (e: Exception) {
            Log.e("SearchBot", "Error clicking right search button: ${e.message}")
        }

        return false
    }

    /**
     * Mở profile TikTok user bằng app TikTok nếu có. Không fallback.
     */
    suspend fun openUserProfileDirectly(username: String): Boolean {
        val tiktokUrl = "https://www.tiktok.com/@$username"
        Log.d(TAG, "🔗 Mở profile TikTok: @$username")

        // Danh sách các package khả dụng của TikTok
        val possiblePackages = listOf(
            "com.ss.android.ugc.trill",       // TikTok quốc tế
            "com.zhiliaoapp.musically",       // Bản cũ
            "com.ss.android.ugc.aweme"        // Douyin (TQ)
        )

        // Dò package đang cài
        val availablePackage = possiblePackages.firstOrNull {
            isPackageInstalled(it, context.packageManager)
        }

        if (availablePackage != null) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(tiktokUrl)).apply {
                setPackage(availablePackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (intent.resolveActivity(context.packageManager) != null) {
                return try {
                    context.startActivity(intent)
                    Log.d(TAG, "✅ Đã mở bằng TikTok app ($availablePackage)")
                    true
                } catch (e: Exception) {
                    Log.w(TAG, "⚠️ Lỗi khi mở TikTok app: ${e.message}")
                    false
                }
            }
        }

        Log.w(TAG, "📦 Không tìm thấy TikTok app khả dụng")
        return false
    }

    /**
     * Kiểm tra package TikTok có được cài trên thiết bị không.
     */
    private fun isPackageInstalled(packageName: String, packageManager:  PackageManager): Boolean {
        return try {
            packageManager.getPackageInfo(packageName, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    /**
     * Mở profile user qua tìm kiếm
     */
    suspend fun openUserProfileViaSearch(username: String): Boolean {
        try {
            Log.d(TAG, "🔍 Mở profile qua search: @$username")

            // Về trang chủ
            clickMenuHome()
            delay(2000)

            //click vào thanh tìm kiếm
            val searchClicked = clickMenuTopSearch()
            if (!searchClicked) {
                Log.e(TAG, "❌ Không thể mở tab Search")
                return false// Dừng nếu không mở được search
            }

            delay(1500)

            // Tìm EditText và nhập username
            val editText = findFocusedEditText() ?: return false

            // Clear text cũ
            val clearArgs = Bundle()
            clearArgs.putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                ""
            )
            editText.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
            delay(300)

            // Nhập username với @ ở đầu
            val searchText = if (username.startsWith("@")) username else "$username"
            val setArgs = Bundle()
            setArgs.putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                searchText
            )
            editText.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)
            delay(3000)

            // Thực hiện search
            // 3. Click nút tìm kiếm một cách chính xác
            val searchButtonClicked = clickSearchButtonReliably(5000L)
            if (!searchButtonClicked) {
                logError("Click nút Tìm kiếm thất bại. Dừng xử lý từ khóa này.", null)
                return false
            }

            logInfo("Tìm kiếm thành công", "Đã tìm kiếm $username", "Đang xử lý")
            delay(4000) // Đợi kết quả

            // Click vào tab Users
            val userTabClicked = findAndClickNode(
                texts = listOf("Users", "Người dùng"),
                className = "android.widget.FrameLayout",
                exactMatch = true
            )
            if (!userTabClicked) {
                logError("Click tab Người dùng thất bại. Dừng xử lý từ khóa này.", null)
                return false
            }

            delay(2000)

            // Click vào user đầu tiên trong kết quả
            return clickFirstUserResult(username)

        } catch (e: Exception) {
            Log.e(TAG, "❌ Lỗi mở profile qua search: ${e.message}")
            return false
        }
    }
    private suspend fun findAndClickNode(texts: List<String> = emptyList(), ids: List<String> = emptyList(), className: String? = null, exactMatch: Boolean = false): Boolean {
        for (text in texts) {
            if (clickNodeByTextOrId(service, textSearch = text, className = className, logTag = TAG, clickToNode = true, searchMatchText = exactMatch)) {
                return true
            }
        }
        for (id in ids) {
            if (clickNodeByTextOrId(service, resourceId = id, className = className, logTag = TAG, clickToNode = true)) {
                return true
            }
        }
        return false
    }
    /**
     * Lấy danh sách Button và tìm theo text chính xác, có fallback click theo tọa độ.
     */
    internal suspend fun clickSearchButtonReliably(timeout: Long = 5000L): Boolean {
        val latch = java.util.concurrent.CountDownLatch(1)
        var result = false

        interaction.waitForNodeNonBlocking(
            predicate = { node ->
                // Lọc các phần tử là Button và có text chính xác là "Tìm kiếm"
                val nodeText = node.text?.toString()?.trim() ?: ""
                node.className == "android.widget.Button" && nodeText == "Tìm kiếm"
            },
            timeout = timeout,
            callback = { node ->
                if (node != null) {
                    logInfo("Đã tìm thấy Button 'Tìm kiếm', tiến hành click.")
                    val clicked = interaction.clickNearestClickableAncestor(node)

                    if (clicked) {
                        result = true
                        interaction.recycleNode(node)
                        latch.countDown()
                    } else {
                        // Nếu click tiêu chuẩn thất bại, thử click vào tọa độ trung tâm
                        logInfo("Click tiêu chuẩn thất bại, thử click theo tọa độ.")
                        val bounds = node.getBoundsRect()
                        if (bounds.width() > 0 && bounds.height() > 0) {
                            val centerX = bounds.exactCenterX()
                            val centerY = bounds.exactCenterY()
                            interaction.clickAtPositionNonBlocking(centerX, centerY, 150) { success ->
                                result = success
                                if (success) {
                                    logInfo("Click theo tọa độ thành công.")
                                } else {
                                    logError("Click theo tọa độ cũng thất bại.", null)
                                }
                                interaction.recycleNode(node)
                                latch.countDown()
                            }
                        } else {
                            logError("Node 'Tìm kiếm' có bounds không hợp lệ, không thể click theo tọa độ.", null)
                            result = false
                            interaction.recycleNode(node)
                            latch.countDown()
                        }
                    }
                } else {
                    logError("Không tìm thấy Button 'Tìm kiếm' sau khi chờ $timeout ms.", null)
                    latch.countDown()
                }
            }
        )

        try {
            latch.await(timeout + 1000, java.util.concurrent.TimeUnit.MILLISECONDS) // Tăng thời gian chờ để xử lý callback lồng nhau
        } catch (e: InterruptedException) {
            logError("Bị gián đoạn khi chờ click nút tìm kiếm.", e)
        }

        return result
    }
    /**
     * Tìm EditText đang focus
     */
    fun findFocusedEditText(): AccessibilityNodeInfo? {
        val root = service.rootInActiveWindow ?: return null
        val queue = mutableListOf(root)

        while (queue.isNotEmpty()) {
            val node = queue.removeAt(0)

            if (node.className == "android.widget.EditText" &&
                (node.isFocused || node.isAccessibilityFocused)
            ) {
                return node
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        root.recycle()
        return null
    }

    /**
     * Thực hiện search
     */
    private fun performSearch() {
        // Tìm và click nút search
        val searchButton = findNodeByTextOrId(
            service,
            textSearch = "Search",
            resourceId = "com.ss.android.ugc.trill:id/pbd",
            className = "android.widget.TextView"
        )

        if (searchButton != null) {
            searchButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            searchButton.recycle()
        }
    }

    /**
     * Click vào user đầu tiên trong kết quả
     */
    private suspend fun clickFirstUserResult(username: String): Boolean {
        // Tìm user trong kết quả
        return clickNodeByTextOrId(
            service,
            textSearch = "Follow",
            className = "android.widget.Button",
            clickToNode = true,
            searchMatchText = true,
            logTag = TAG
        )
    }


    suspend fun clickUserAvatarOnProfileHeader(): Boolean {
        return clickNodeByTextOrId(
            service,
            resourceId = "com.ss.android.ugc.trill:id/lnh", // ID của avatar khi ở trang profile
            className = "android.widget.Button",
            logTag = "TikTokBaseService",
            clickToNode = true
        )
    }

    suspend fun clickUploadButton(): Boolean {
        return clickNodeByTextOrId(
            service,
            resourceId = "com.ss.android.ugc.trill:id/d9j", // ID nút "+" hoặc "Tạo"
            textSearch = "Tạo", // backup nếu ID thay đổi
            logTag = "TikTokUpload",
            clickToNode = true
        )
    }

    suspend fun selectMediaByPath(path: String): Boolean {
        // Giả lập chọn item đầu tiên trong thư viện (có thể thay thành click tại toạ độ cố định)
        return clickNodeByTextOrId(
            service,
            resourceId = "com.ss.android.ugc.trill:id/efx", // item thư viện
            className = "android.widget.FrameLayout",
            logTag = "TikTokUpload",
            clickToNode = true
        )
    }

    suspend fun clickAutoCutButton(): Boolean {
        return clickNodeByTextOrId(
            service,
            textSearch = "AutoCut",
            logTag = "TikTokUpload",
            clickToNode = true
        )
    }

    suspend fun openFilterMenu(): Boolean {
        return clickNodeByTextOrId(
            service,
            textSearch = "Filter",
            resourceId = "com.ss.android.ugc.trill:id/d0b", // nút mở bộ lọc
            logTag = "TikTokFilter",
            clickToNode = true
        )
    }

    suspend fun applyFilterByName(name: String): Boolean {
        return clickNodeByTextOrId(
            service,
            textSearch = name,
            logTag = "TikTokFilter",
            clickToNode = true
        )
    }

    suspend fun openMusicLibrary(): Boolean {
        return clickNodeByTextOrId(
            service,
            textSearch = "Âm thanh", // hoặc "Add Sound"
            logTag = "TikTokMusic",
            clickToNode = true
        )
    }

    suspend fun selectTrendingMusic(): Boolean {
        return clickNodeByTextOrId(
            service,
            textSearch = "Thịnh hành", // hoặc "Trending"
            logTag = "TikTokMusic",
            clickToNode = true
        )
    }

    fun inputPostText(text: String): Boolean {
        val editTextNode = findFocusedEditText() ?: return false
        val args = android.os.Bundle().apply {
            putCharSequence(
                android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text
            )
        }
        return editTextNode.performAction(
            android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,
            args
        )
    }

    suspend fun attachProductTag(): Boolean {
        return clickNodeByTextOrId(
            service,
            textSearch = "Gắn sản phẩm", // Hoặc "Thêm sản phẩm"
            logTag = "TikTokShop",
            clickToNode = true
        )
    }

    suspend fun clickPostButton(): Boolean {
        return clickNodeByTextOrId(
            service,
            textSearch = "Đăng", // nút Đăng bài
            logTag = "TikTokPost",
            clickToNode = true
        )
    }

    suspend fun clickEditProfileButton(): Boolean {
        return clickNodeByTextOrId(
            service,
            textSearch = "Sửa hồ sơ",
            clickToNode = true,
            logTag = "TikTokBaseService"
        )
    }

    suspend fun changeProfileName(newName: String): Boolean {
        if (!clickNodeByTextOrId(
                service,
                textSearch = "Tên",
                logTag = "ChangeName",
                clickToNode = true
            )
        ) {
            return false
        }

        delay(Random.nextLong(3000,4000))
        val nameInput = findFocusedEditText() ?: return false
        clearEditText(nameInput)
        delay(Random.nextLong(3000,4000))
        inputText(nameInput, newName)
        delay(Random.nextLong(3000,4000))
        clickNodeByTextOrId(
            service,
            textSearch = "Lưu",
            logTag = "ChangeName",
            clickToNode = true
        )
        delay(Random.nextLong(3000,4000))

        return clickNodeByTextOrId(
            service,
            textSearch = "Xác nhận",
            logTag = "ChangeName",
            clickToNode = true
        )
    }

    /**
     * Nhập text vào EditText, mô phỏng hành vi của con người với các lỗi gõ và sửa lỗi ngẫu nhiên.
     */
    suspend fun inputText(editText: AccessibilityNodeInfo, text: String): Boolean {
        val typoChars = "abcdefghijklmnopqrstuvwxyz,." // Các ký tự có thể gõ nhầm
        val typoChance = 0.1f // 10% cơ hội gõ sai một ký tự

        try {
            // Focus và xóa text cũ nếu cần
            if (!editText.isFocused && !editText.isAccessibilityFocused) {
                if (!editText.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) {
                    logError("Không thể focus vào EditText để nhập text.", null)
                    return false
                }
                delay(Random.nextLong(200, 400))
            }
            clearEditText(editText) // Sử dụng hàm đã có
            delay(Random.nextLong(100, 300))


            val currentText = StringBuilder()
            for (char in text) {
                // Thỉnh thoảng gõ sai
                if (Random.nextFloat() < typoChance) {
                    val typoChar = typoChars.random()
                    logInfo("Gõ nhầm ký tự: '$typoChar'", "Đang nhập liệu", "Gõ nhầm...")

                    // Gõ ký tự sai
                    currentText.append(typoChar)
                    val setTypoArgs = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, currentText.toString())
                    }
                    if (!editText.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setTypoArgs)) {
                        logError("Gõ nhầm ký tự '$typoChar' thất bại.", null)
                        // Vẫn tiếp tục thay vì dừng lại
                    }
                    delay(Random.nextLong(150, 400)) // Thời gian "nhận ra" lỗi

                    // Sửa lỗi (xóa ký tự sai)
                    currentText.deleteCharAt(currentText.length - 1)
                    val setOriginalArgs = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, currentText.toString())
                    }
                    editText.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setOriginalArgs)
                    logInfo("Đã sửa lỗi gõ nhầm", "Đang nhập liệu", "Sửa lỗi...")
                    delay(Random.nextLong(200, 500)) // Thời gian sau khi sửa lỗi
                }

                // Gõ ký tự đúng
                currentText.append(char)
                val setCorrectArgs = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, currentText.toString())
                }
                if (!editText.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setCorrectArgs)) {
                    logError("Gõ ký tự đúng '$char' thất bại.", null)
                    return false
                }

                // Delay ngẫu nhiên giữa các ký tự
                val typingDelay = when {
                    char == ' ' -> Random.nextLong(120, 350)
                    else -> Random.nextLong(70, 200)
                }
                delay(typingDelay)
            }
            logInfo("Hoàn thành nhập text: '$text'", "Nhập liệu xong")
            return true
        } catch (e: Exception) {
            logError("Lỗi trong quá trình nhập text mô phỏng người dùng: ${e.message}", e)
            return false
        }
    }

    /**
     * Clear text trong EditText
     */
    fun clearEditText(editText: AccessibilityNodeInfo) {
        val clearArgs = Bundle()
        clearArgs.putCharSequence(
            AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
            ""
        )
        editText.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
    }

    /**
     * Click vào nút Sửa ảnh đại diện.
     * Ưu tiên tìm bằng contentDescription, sau đó là ID, cuối cùng là tìm theo lớp và tọa độ.
     */
    suspend fun clickAvatarEditButton(): Boolean {
        logInfo("Đang tìm nút để thay đổi ảnh đại diện...")
    
        // Cách 1: Tìm bằng Content Description
        var clicked = interaction.clickNodeWith(
            predicate = { it.contentDescription == "Thay đổi ảnh" || it.contentDescription == "Ảnh hồ sơ" },
            description = "nút Sửa ảnh đại diện bằng Content Description"
        )
        if (clicked) return true
    
        // Cách 2: Tìm bằng ID tài nguyên
        clicked = interaction.clickNodeWith(
            predicate = { it.viewIdResourceName == "com.ss.android.ugc.trill:id/awh" },
            description = "nút Sửa ảnh đại diện bằng ID (com.ss.android.ugc.trill:id/awh)"
        )
        if (clicked) return true
    
        // Cách 3: Tìm nút Button trong một khu vực cụ thể (dựa trên phân tích UI)
        logInfo("Không tìm thấy bằng ID hoặc content description, thử tìm bằng class và vị trí...")
        
        val screenWidth = Resources.getSystem().displayMetrics.widthPixels
        val screenHeight = Resources.getSystem().displayMetrics.heightPixels
        val targetRect = Rect(screenWidth * 1 / 3, screenHeight / 4, screenWidth * 2 / 3, screenHeight / 2)
    
        // Sử dụng một coroutine để đợi và tìm node
        val nodeFound = CompletableDeferred<AccessibilityNodeInfo?>()
        interaction.waitForNodeNonBlocking(
            predicate = { 
                val nodeRect = it.getBoundsRect()
                it.className == "android.widget.Button" && nodeRect != null && targetRect.contains(nodeRect) 
            },
            timeout = 2000,
            callback = { node -> nodeFound.complete(node) }
        )
    
        val nodeToClick = nodeFound.await()
        if (nodeToClick != null) {
            logInfo("Tìm thấy một nút Button trong khu vực dự kiến, thử click...")
            clicked = interaction.clickNode(nodeToClick)
            interaction.recycleNode(nodeToClick)
            if (clicked) return true
        }
    
        logError("Không thể tìm thấy nút Sửa ảnh đại diện sau khi thử nhiều cách.", null)
        return false
    }


    /**
     * Nhập text từng ký tự một cách tự nhiên giống người dùng thật
     * @param node EditText node để nhập
     * @param text Nội dung cần nhập
     * @return true nếu thành công
     */
    suspend fun typeTextNaturally(node: AccessibilityNodeInfo, text: String): Boolean {
        try {
            logger?.log("Bắt đầu nhập text tự nhiên: '$text'")

            // Focus vào EditText trước, nếu nó chưa được focus
            if (!node.isFocused && !node.isAccessibilityFocused) {
                logger?.log("EditText chưa được focus, đang thử focus...")
                if (!node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) {
                    logger?.log("Không thể focus vào EditText")
                    return false
                }
            } else {
                logger?.log("EditText đã được focus, bỏ qua bước focus lại.")
            }

            delay(kotlin.random.Random.nextLong(300, 800)) // Delay sau focus

            // Xóa nội dung hiện tại nếu có
            val clearArgs = Bundle()
            clearArgs.putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                ""
            )
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
            delay(200)

            // Nhập từng ký tự
            for (i in text.indices) {
                val currentText = text.substring(0, i + 1)

                // Set text từng ký tự
                val setArgs = Bundle()
                setArgs.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    currentText
                )
                val success = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)

                if (!success) {
                    logger?.log("Thất bại khi nhập ký tự '${text[i]}' tại vị trí $i")
                    return false
                }

                // Delay ngẫu nhiên giữa các ký tự để mô phỏng tốc độ gõ tự nhiên
                val charDelay = when {
                    text[i] == ' ' -> kotlin.random.Random.nextLong(
                        150,
                        400
                    ) // Khoảng trắng gõ chậm hơn
                    text[i].isDigit() -> kotlin.random.Random.nextLong(100, 250) // Số gõ nhanh
                    text[i].isLetter() -> kotlin.random.Random.nextLong(
                        80,
                        200
                    ) // Chữ cái bình thường
                    else -> kotlin.random.Random.nextLong(120, 300) // Ký tự đặc biệt
                }

                delay(charDelay)

                // Thỉnh thoảng có delay dài hơn để mô phỏng suy nghĩ
                if (kotlin.random.Random.nextFloat() < 0.1f) { // 10% chance
                    delay(kotlin.random.Random.nextLong(300, 800))
                }
            }

            // Delay cuối sau khi gõ xong
            delay(kotlin.random.Random.nextLong(200, 600))

            logger?.log("Hoàn thành nhập text tự nhiên: '$text'")
            return true

        } catch (e: Exception) {
            logger?.log("Lỗi khi nhập text tự nhiên: ${e.message}")
            return false
        }
    }

    /**
     * Trả về username đang login (hoặc null nếu không lấy được).
     * Chạy trên Dispatcher Default vì có delay và thao tác UI.
     */
    suspend fun getLoggedInUsername(
        targetUsername: String
    ): Boolean {
        try {
            WorkflowOverlayService.startWorkflowOverlayService(context)
            // 1. thực hiện đóng ứng dụng trước khi đăng nhập
            showWorkflowStatus("Chuẩn bị đăng nhập...")
            // Đảm bảo TikTok đã được khởi động sạch sẽ giống RandomVideoInteractionWorkflow

            if (!startTikTokApp()) {
                logError("Không thể khởi động TikTok, dừng workflow.", null)
            }
            delay(Random.nextLong(3000,4000))

            //showWorkflowStatus(service.getString(R.string.preparing))
            // 2) Vào Profile
            // click vaof hoof so
            clickNodeByTextOrId(
                service,
                textSearch = "Hồ sơ",
                searchMatchText = true,
                logTag = "Login"
            )

            // timf xem cos chu dang nhap vao tiktok khong
            delay(Random.nextLong(3000,4000))
            var checkLogin = clickNodeByTextOrId(
                service,
                textSearch = "Đăng nhập vào TikTok",
                className = "android.widget.TextView",
                clickToNode = false,
                logTag = "TikTokBaseService"
            )
            // nếu có thực hiện break trả veef false luôn
            delay(Random.nextLong(3000,4000))
            if (checkLogin) {
                logInfo(TAG, "Thiết bị chưa đăng nhập account nào")
                return false
            } else {
                // kiem tra xem có phải đang đăng nhập rồi hay không
                val found = clickNodeByTextOrId(
                    service,
                    textSearch = targetUsername,
                    className = "android.widget.TextView",
                    clickToNode = false
                )

                Log.d(TAG, "Is current user = $targetUsername ? $found")
                if(!found){
                    // mở switch account
                    var loginFirstTime = findNodeByRelativeXPath("RelativeLayout[0]/LinearLayout[0]/FrameLayout[0]/ViewGroup[0]/LinearLayout[1]/Button[0]")
                    if(loginFirstTime == null){
                        delay(Random.nextLong(3000,4000))
                        var checkSwitchAccount = clickNodeByRelativeXPath("LinearLayout[0]/LinearLayout[0]/LinearLayout[0]/RelativeLayout[0]/LinearLayout[0]/FrameLayout[0]/Button[0]")
                        if(!checkSwitchAccount){
                            delay(Random.nextLong(3000,4000))
                            Log.d(TAG,"loginFirstTime khong mo duoc")
                            clickNodeByTextOrId(
                                service,
                                textSearch = "Menu hồ sơ",
                                className = "android.widget.Button"
                            )
                            delay(Random.nextLong(3000,4000))
                            // click caif dat va quyen rieng tu
                            clickNodeByTextOrId(
                                service,
                                textSearch = "Cài đặt và quyền riêng tư",
                                className = "android.widget.TextView"
                            )
                            delay(Random.nextLong(3000,4000))
                            val maxAttempts = 4
                            var found = false
                            scrollDown()
                            delay(Random.nextLong(3000,4000))
                            scrollDown()
                            delay(Random.nextLong(3000,4000))
                            scrollDown()
                            delay(Random.nextLong(3000,4000))
                            scrollDown()
                            delay(Random.nextLong(3000,4000))
                            val node = clickNodeByTextOrId(
                                service,
                                textSearch = "Chuyển đổi tài khoản",
                                className = "android.widget.TextView",
                                clickToNode = false
                            )
                            delay(Random.nextLong(3000,4000))
                            if (node) {
                                found = true
                                clickNodeByTextOrId(
                                    service,
                                    textSearch = "Chuyển đổi tài khoản",
                                    className = "android.widget.TextView",
                                    clickToNode = true
                                )
                            }

                            if (!found) {
                                Log.e("AutoScript", "Không tìm thấy nút 'Chuyển đổi tài khoản' sau $maxAttempts lần.")
                            }

                            delay(Random.nextLong(3000,4000))
                            clickNodeByTextOrId(
                                service,
                                textSearch = "Thêm tài khoản",
                                clickToNode = true
                            )
                            delay(Random.nextLong(3000,4000))
                            val comebackLogin = clickNodeByTextOrId(
                                service,
                                textSearch = "Chào mừng bạn trở lại",
                                className = "android.widget.TextView",
                                clickToNode = false
                            )
                            if (comebackLogin) {
                                logInfo(
                                    "Chào mừng bạn trở lại",
                                    "Chào mừng bạn trở lại",
                                    "Sử dụng Thêm tài khoản khác"
                                )
                                delay(Random.nextLong(3000,4000))
                                val addAnotherAccount = clickNodeByTextOrId(
                                    service,
                                    textSearch = "Thêm tài khoản khác",
                                    clickToNode = false
                                )

                                if (addAnotherAccount) {
                                    clickNodeByTextOrId(
                                        service,
                                        textSearch = "Thêm tài khoản khác",
                                        clickToNode = true
                                    )
                                    return false
                                }
                            }
                            return false
                        }
                            // Nếu mở được thì check xem có đã đăng nhập hay không
                        else {
                            Log.d(TAG,"loginFirstTime mo duoc roi")
                            delay(Random.nextLong(3000,4000))
                            // switch account khi đã đăng nhập
                            // 3) Tìm node chứa đúng targetUsername (không click, chỉ kiểm tra existence)
                            val found = clickNodeByTextOrId(
                                service,
                                textSearch = targetUsername,
                                className = "android.widget.TextView",
                            )

                            // nếu không thấy thì thêm account
                            if(!found){
                                delay(Random.nextLong(3000,4000))
                                clickNodeByTextOrId(
                                    service,
                                    textSearch = "Thêm tài khoản",
                                    clickToNode = true
                                )
                                delay(Random.nextLong(3000,4000))
                                val comebackLogin = clickNodeByTextOrId(
                                    service,
                                    textSearch = "Chào mừng bạn trở lại",
                                    className = "android.widget.TextView",
                                    clickToNode = false
                                )
                                if (comebackLogin) {
                                    logInfo(
                                        "Chào mừng bạn trở lại",
                                        "Chào mừng bạn trở lại",
                                        "Sử dụng Thêm tài khoản khác"
                                    )
                                    delay(Random.nextLong(3000,4000))
                                    val addAnotherAccount = clickNodeByTextOrId(
                                        service,
                                        textSearch = "Thêm tài khoản khác",
                                        clickToNode = false
                                    )

                                    if (addAnotherAccount) {
                                        clickNodeByTextOrId(
                                            service,
                                            textSearch = "Thêm tài khoản khác",
                                            clickToNode = true
                                        )
                                        return false
                                    }
                                }
                            }
                            Log.d(TAG, "Is current2 user = $targetUsername ? $found")
                            return found
                        }
                    }
                    else {
                        clickNodeByRelativeXPath("RelativeLayout[0]/LinearLayout[0]/FrameLayout[0]/ViewGroup[0]/LinearLayout[1]/Button[0]")
                        Log.d(TAG,"loginFirstTime mo duoc roi")
                        delay(Random.nextLong(3000,4000))
                        // switch account khi đã đăng nhập
                        // 3) Tìm node chứa đúng targetUsername (không click, chỉ kiểm tra existence)
                        val found = clickNodeByTextOrId(
                            service,
                            textSearch = targetUsername,
                            className = "android.widget.TextView",
                        )
                        // nếu không thấy thì thêm account
                        if(!found){
                            delay(Random.nextLong(3000,4000))
                            clickNodeByTextOrId(
                                service,
                                textSearch = "Thêm tài khoản",
                                clickToNode = true
                            )
                            delay(Random.nextLong(3000,4000))
                            val comebackLogin = clickNodeByTextOrId(
                                service,
                                textSearch = "Chào mừng bạn trở lại",
                                className = "android.widget.TextView",
                                clickToNode = false
                            )
                            if (comebackLogin) {
                                logInfo(
                                    "Chào mừng bạn trở lại",
                                    "Chào mừng bạn trở lại",
                                    "Sử dụng Thêm tài khoản khác"
                                )
                                delay(Random.nextLong(3000,4000))
                                val addAnotherAccount = clickNodeByTextOrId(
                                    service,
                                    textSearch = "Thêm tài khoản khác",
                                    clickToNode = false
                                )

                                if (addAnotherAccount) {
                                    clickNodeByTextOrId(
                                        service,
                                        textSearch = "Thêm tài khoản khác",
                                        clickToNode = true
                                    )
                                    return false
                                }
                            }
                        }
                        Log.d(TAG, "Is current2 user = $targetUsername ? $found")
                        return found
                    }
                }else{
                    return true
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi lấy currentUser", e)
            false
        }
        return false
    }
    /**
     * Xóa comment sau khi đã đăng thành công
     * @param commentContent Nội dung comment đã đăng
     * @param contentGroupId ID của content group để xóa comment
     * @return true nếu xóa thành công, false nếu thất bại
     */
        suspend fun deleteCommentAfterPosting(commentContent: String, contentGroupId: Int, bearerToken: String? = null): Boolean {
        return try {
            logInfo("🗑️ Đang xóa comment: '$commentContent' , contenGroup: '$contentGroupId'", context.getString(R.string.action_commenting), "Deleting comment")

            // Lấy API token từ tham số hoặc từ SharedPreferences
            val apiToken = bearerToken ?: context.getSharedPreferences("AutoBotTikTok", Context.MODE_PRIVATE).getString("BearerToken", null)
            
            if (apiToken.isNullOrEmpty()) {
                logError("❌ API token không tìm thấy trong SharedPreferences", null)
                return false
            }

            // Gọi API để xóa comment theo API doc mới
            val deleteUrl = ApiConfig.buildUrl(ApiConfig.Endpoints.REMOVE_CONTENTS, "contentGroupId" to contentGroupId.toString())
            val headers = ApiConfig.getDefaultHeaders(apiToken)

            // Body request theo API doc: sử dụng name để xóa comment
            val requestBody = JSONObject().apply {
                put("name", commentContent) // Sử dụng name để xóa comment cụ thể
            }

            val mediaType = "application/json".toMediaType()
            val body = RequestBody.create(mediaType, requestBody.toString())

            val response = callHttpWithoutProxy(
                url = deleteUrl,
                method = "POST",
                headers = headers,
                body = body,
                tag = "DeleteComment"
            )

            if (response != null) {
                try {
                    val responseJson = JSONObject(response)
                    val deleted = responseJson.optInt("deleted", 0)

                    if (deleted > 0) {
                        logInfo("✅ API xóa comment thành công: đã xóa $deleted comment", context.getString(R.string.action_commenting), "API Success")
                        true
                    } else {
                        logInfo("⚠️ API xóa comment: không có comment nào bị xóa", context.getString(R.string.action_commenting), "API No Deletion")
                        false
                    }
                } catch (e: Exception) {
                    logInfo("⚠️ Không thể parse response API: ${e.message}", context.getString(R.string.action_commenting), "Parse Error")
                    // Nếu không parse được JSON, coi như thành công nếu có response
                    true
                }
            } else {
                logInfo("⚠️ Không nhận được response từ API xóa comment", context.getString(R.string.action_commenting), "No Response")
                false
            }

        } catch (e: Exception) {
            logError("❌ Lỗi khi xóa comment: ${e.message}", e)
            false
        }
    }

    suspend fun findAndScrollToAccountSwitch(service: AccessibilityService) {
        var attempt = 0
        val maxAttempts = 5
        var found = false

        while (attempt < maxAttempts && !found) {
            val node = clickNodeByTextOrId(
                service,
                textSearch = "Chuyển đổi tài khoản",
                resourceId = "com.ss.android.ugc.trill:id/tf",
                className = "android.widget.TextView",
                clickToNode = false
            )
            delay(1000L)
            if (node) {
                found = true
                clickNodeByTextOrId(
                    service,
                    textSearch = "Chuyển đổi tài khoản",
                    resourceId = "com.ss.android.ugc.trill:id/tf",
                    className = "android.widget.TextView",
                    clickToNode = true
                )
            } else {
                scrollDown()
                delay(3000)
                attempt++
            }
        }

        if (!found) {
            Log.e("AutoScript", "Không tìm thấy nút 'Chuyển đổi tài khoản' sau $maxAttempts lần.")
        }
    }
    suspend fun goHomePage() : Boolean{
        logInfo("Đang kiểm tra ngữ cảnh trang hiện tại...", "Kiểm tra ngữ cảnh")
        
        // 1. Kiểm tra xem đã ở Home chưa bằng cách phân tích ngữ cảnh
        if (isOnHomePageByContext()) {
            logInfo("Đã ở trang Home (xác nhận bằng ngữ cảnh).", "Đã ở Home")
            return true
        }
        
        logInfo("Chưa ở trang Home, đang dùng vòng lặp BACK để về...", "Vòng lặp BACK")
        
        // 2. Vòng lặp BACK cho đến khi về được Home
        var attempts = 0
        val maxBackAttempts = 10 // Số lần BACK tối đa
        
        while (attempts < maxBackAttempts) {
            attempts++
            logInfo("Thử BACK lần $attempts/$maxBackAttempts", "BACK ($attempts)")
            
            // Thực hiện BACK
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(1500) // Chờ UI cập nhật
            
            // Kiểm tra lại ngữ cảnh sau khi BACK
            if (isOnHomePageByContext()) {
                logInfo("Đã về trang Home thành công sau $attempts lần BACK.", "Về Home thành công")
                return true
            }
            
            logInfo("Vẫn chưa về Home sau lần BACK $attempts, tiếp tục...", "Tiếp tục BACK")
            delay(1000) // Chờ trước khi BACK tiếp
        }
        
        // 3. Nếu BACK không thành công, thử click Home trực tiếp
        logInfo("BACK không thành công, thử click Home trực tiếp...", "Thử click Home")
        if (clickMenuHome()) {
            delay(2000)
            if (isOnHomePageByContext()) {
                logInfo("Đã về Home bằng click menu.", "Về Home thành công")
                return true
            }
        }
        
        // 4. Thử click bằng tọa độ
        if (findHomeButtonAndClickByCoordinate()) {
            delay(2000)
            if (isOnHomePageByContext()) {
                logInfo("Đã về Home bằng tọa độ.", "Về Home thành công")
                return true
            }
        }
        
        logError("Không thể về trang Home sau khi thử tất cả cách.", null)
        return false
    }
    
    /**
     * Kiểm tra xem có đang ở trang Home bằng cách phân tích ngữ cảnh - CHỈ tiếng Anh
     * Required keywords: "For You", "Following" (2 tabs on Home page)
     */
    private suspend fun isOnHomePageByContext(): Boolean {
        try {
            val rootNode = service.rootInActiveWindow ?: return false
            
            // Thu thập tất cả text trên màn hình
            val allTexts = mutableListOf<String>()
            collectAllTexts(rootNode, allTexts)
            
            // Kiểm tra keywords của Home page (tiếng Anh)
            val requiredHomeKeywords = listOf("For You", "Following")
            
            val foundRequiredKeywords = requiredHomeKeywords.filter { keyword ->
                allTexts.any { text ->
                    text.contains(keyword, ignoreCase = true)
                }
            }
            
            // Phải tìm thấy đầy đủ 2 keywords mới được coi là ở Home
            val isHome = foundRequiredKeywords.size == 2
            
            if (isHome) {
                logInfo("✅ Confirmed on Home page - found: ${foundRequiredKeywords.joinToString(", ")}", 
                       context.getString(R.string.preparing), "On Home")
            } else {
                logInfo("❌ Not on Home page - missing: ${(requiredHomeKeywords - foundRequiredKeywords.toSet()).joinToString(", ")}", 
                       context.getString(R.string.preparing), "Not Home")
            }
            
            rootNode.recycle()
            return isHome
            
        } catch (e: Exception) {
            logError("Error checking page context: ${e.message}", e)
            // Fallback
            return isMenuHomeVisible()
        }
    }
    
    /**
     * Thu thập tất cả text trên màn hình một cách đệ quy
     */
    private fun collectAllTexts(node: AccessibilityNodeInfo, texts: MutableList<String>) {
        try {
            // Thêm text của node hiện tại
            node.text?.toString()?.let { text ->
                if (text.isNotBlank() && text.length > 1) {
                    texts.add(text)
                }
            }
            
            // Thêm content description
            node.contentDescription?.toString()?.let { desc ->
                if (desc.isNotBlank() && desc.length > 1) {
                    texts.add(desc)
                }
            }
            
            // Thu thập text từ các node con
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    collectAllTexts(child, texts)
                    child.recycle()
                }
            }
        } catch (e: Exception) {
            // Bỏ qua lỗi và tiếp tục
        }
    }

    /**
     * Nhập văn bản vào một ô EditText tìm được bằng text hoặc content description.
     * @param fieldIdentifier Đoạn text hoặc content description để tìm ô EditText.
     * @param textToType Nội dung cần nhập.
     * @param naturalTyping True nếu muốn giả lập gõ từng ký tự.
     * @param exactMatch True nếu muốn tìm chính xác tuyệt đối, False để tìm kiếm tương đối (chứa chuỗi).
     * @return True nếu nhập thành công, ngược lại False.
     */
    suspend fun typeTextIntoField(fieldIdentifier: String, textToType: String, naturalTyping: Boolean = true, exactMatch: Boolean = false): Boolean {
        val editTextNode = interaction.findNodeByText(fieldIdentifier, "android.widget.EditText", exactMatch = exactMatch)
        if (editTextNode == null) {
            interaction.logError("Không tìm thấy ô EditText với định danh: '$fieldIdentifier'", null)
            return false
        }

        interaction.logInfo("Đã tìm thấy ô nhập liệu. Bắt đầu nhập: '$textToType'")
        val success = typeTextNaturally(editTextNode, textToType)
        
        editTextNode.recycle()

        if (!success) {
            interaction.logError("Nhập văn bản vào ô '$fieldIdentifier' thất bại.", null)
        }
        
        return success
    }

    /**
     * Tìm một node bằng biểu thức XPath đơn giản.
     * XPath được hỗ trợ có dạng: /ClassName[index]/ClassName[index]/...
     *
     * @param xpath Biểu thức XPath để tìm node.
     * @return AccessibilityNodeInfo nếu tìm thấy, ngược lại là null. Node này cần được recycle bởi người gọi.
     */
    fun findNodeByXPath(xpath: String, timeoutMillis: Long = 7000L): AccessibilityNodeInfo? {
        val startTime = System.currentTimeMillis()
        var elapsedTime: Long

        interaction.logInfo("Bắt đầu tìm kiếm theo XPath: $xpath với timeout $timeoutMillis ms")

        do {
            // Lấy root node trong mỗi lần lặp để đảm bảo nhận được cây UI mới nhất
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                interaction.logError("Không thể tìm theo XPath: root node là null. Thử lại...", null)
                Thread.sleep(500) // Chờ một chút trước khi thử lại
                elapsedTime = System.currentTimeMillis() - startTime
                continue
            }

            val resultNode = parseAndTraverseXPath(rootNode, xpath)

            if (resultNode != null) {
                interaction.logInfo("Đã tìm thấy node với XPath: $xpath")
                // Không recycle rootNode vì resultNode là con của nó và cần được trả về
                return resultNode
            }

            // Nếu không tìm thấy, recycle root node của lần lặp này
            rootNode.recycle()

            elapsedTime = System.currentTimeMillis() - startTime
            if (elapsedTime < timeoutMillis) {
                Thread.sleep(500) // Chờ trước khi thử lại
            }
        } while (elapsedTime < timeoutMillis)

        interaction.logInfo("Không tìm thấy node nào với XPath: $xpath sau khi chờ $timeoutMillis ms.")
        return null
    }

    /**
     * Click vào một node được tìm thấy bằng biểu thức XPath.
     *
     * @param xpath Biểu thức XPath của node cần click.
     * @return true nếu tìm thấy và click thành công, ngược lại là false.
     */
    fun clickNodeByXPath(xpath: String, timeoutMillis: Long = 7000L): Boolean {
        val nodeToClick = findNodeByXPath(xpath, timeoutMillis)

        if (nodeToClick == null) {
            return false
        }

        try {
            interaction.logInfo("Đang click vào node từ XPath: $xpath")
            val result = interaction.clickNode(nodeToClick)
            if (!result) {
                interaction.logError("Click vào node từ XPath thất bại (hàm clickNode trả về false).", null)
            }
            return result
        } catch (e: Exception) {
            interaction.logError("Lỗi khi click node từ XPath: $xpath", e)
            return false
        } finally {
            interaction.recycleNode(nodeToClick)
        }
    }

    /**
     * Phân tích cú pháp chuỗi XPath và duyệt cây UI.
     *
     * @param startNode Node bắt đầu để duyệt.
     * @param xpath Biểu thức XPath.
     * @return Node cuối cùng tìm được, hoặc null nếu không tìm thấy.
     */
    private fun parseAndTraverseXPath(startNode: AccessibilityNodeInfo, xpath: String): AccessibilityNodeInfo? {
        // Regex được cập nhật để linh hoạt hơn với các tên lớp không chuẩn (ví dụ: '0p55')
        val pattern = Pattern.compile("([^/\\[\\]]+)(?:\\[(\\d+)\\])?")

        val segments = xpath.split('/').filter { it.isNotEmpty() }
        
        var currentNode: AccessibilityNodeInfo? = startNode
        var isRoot = true

        for ((depth, segment) in segments.withIndex()) {
            if (currentNode == null) {
                interaction.logError("Duyệt XPath thất bại: node ở độ sâu ${depth - 1} là null.", null)
                return null
            }

            val matcher = pattern.matcher(segment)
            if (!matcher.matches()) {
                interaction.logError("Phân tích XPath thất bại: segment '$segment' không hợp lệ.", null)
                if (!isRoot) currentNode?.recycle()
                return null
            }

            val className = matcher.group(1)
            val index = matcher.group(2)?.toIntOrNull() ?: 0

            val matchingChildren = mutableListOf<AccessibilityNodeInfo>()
            for (i in 0 until currentNode.childCount) {
                val child = currentNode.getChild(i)
                if (child != null) {
                    val childClassName = child.className?.toString() ?: ""
                    // Cải tiến: Chỉ so sánh với tên lớp đơn giản để khớp chính xác với logic của generator.
                    if (childClassName.substringAfterLast('.') == className) {
                        matchingChildren.add(child)
                    } else {
                        child.recycle()
                    }
                }
            }
            
            if (!isRoot) {
                currentNode.recycle()
            }

            if (index >= matchingChildren.size) {
                interaction.logError("Duyệt XPath thất bại: không tìm thấy index $index cho class '$className' ở độ sâu $depth. Chỉ có ${matchingChildren.size} node khớp.", null)
                matchingChildren.forEach { it.recycle() }
                return null
            }

            val nextNode = matchingChildren[index]

            for (i in matchingChildren.indices) {
                if (i != index) {
                    matchingChildren[i].recycle()
                }
            }

            currentNode = nextNode
            isRoot = false
        }

        return currentNode
    }

    /**
     * Tìm một node bằng biểu thức XPath tương đối.
     * Hàm này sẽ quét toàn bộ cây UI để tìm một node khớp với phần đầu của chuỗi XPath,
     * sau đó duyệt phần còn lại của đường dẫn từ node đó.
     *
     * @param relativeXpath Biểu thức XPath tương đối, ví dụ: "TabHost[0]/FrameLayout[1]/...".
     * @return AccessibilityNodeInfo nếu tìm thấy, ngược lại là null. Node này cần được recycle bởi người gọi.
     */
    fun findNodeByRelativeXPath(relativeXpath: String, timeoutMillis: Long = 3000L): AccessibilityNodeInfo? {
        val startTime = System.currentTimeMillis()
        var elapsedTime: Long

        interaction.logInfo("Bắt đầu tìm kiếm theo XPath tương đối: $relativeXpath với timeout $timeoutMillis ms")

        do {
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                interaction.logError("Không thể tìm theo XPath tương đối: root node là null. Thử lại...", null)
                Thread.sleep(500)
                elapsedTime = System.currentTimeMillis() - startTime
                continue
            }

            // Gọi hàm tìm kiếm đệ quy
            val resultNode = findAndTraverseRelativePath(rootNode, relativeXpath)

            if (resultNode != null) {
                interaction.logInfo("Đã tìm thấy node với XPath tương đối: $relativeXpath")
                // Không recycle rootNode vì resultNode có thể là con của nó
                return resultNode
            }

            rootNode.recycle()

            elapsedTime = System.currentTimeMillis() - startTime
            if (elapsedTime < timeoutMillis) {
                Thread.sleep(500)
            }
        } while (elapsedTime < timeoutMillis)

        interaction.logInfo("Không tìm thấy node nào với XPath tương đối: $relativeXpath sau khi chờ $timeoutMillis ms")
        return null
    }

    /**
     * Click vào một node được tìm thấy bằng biểu thức XPath tương đối.
     *
     * @param relativeXpath Biểu thức XPath tương đối của node cần click.
     * @return true nếu tìm thấy và click thành công, ngược lại là false.
     */
    fun clickNodeByRelativeXPath(relativeXpath: String, timeoutMillis: Long = 7000): Boolean {
        val nodeToClick = findNodeByRelativeXPath(relativeXpath, timeoutMillis)
        interaction.logInfo("nodeToClick: $nodeToClick")
        if (nodeToClick == null) {
            interaction.logError("lỗi không click được")
            return false
        }

        try {
            interaction.logInfo("Đang click vào node từ XPath tương đối: $relativeXpath")
            val result = interaction.clickNode(nodeToClick)
            if (!result) {
                interaction.logError("Click vào node từ XPath tương đối thất bại.", null)
            }
            return result
        } catch (e: Exception) {
            interaction.logError("Lỗi khi click node từ XPath tương đối: $relativeXpath", e)
            return false
        } finally {
            interaction.recycleNode(nodeToClick)
        }
    }

    /**
     * Hàm đệ quy để tìm điểm bắt đầu của một XPath tương đối và duyệt nó.
     */
    private fun findAndTraverseRelativePath(startNode: AccessibilityNodeInfo, relativeXpath: String): AccessibilityNodeInfo? {
        // Cố gắng duyệt từ node hiện tại
        // `parseAndTraverseXPath` sẽ trả về một node mới, hoặc null nếu không khớp
        val foundNode = parseAndTraverseXPath(startNode, relativeXpath)
        if (foundNode != null) {
            // Nếu thành công, trả về node tìm được
            // Không recycle startNode vì nó có thể là node cha của foundNode
            return foundNode
        }

        // Nếu không khớp từ node hiện tại, tìm kiếm ở các node con
        for (i in 0 until startNode.childCount) {
            val child = startNode.getChild(i)
            if (child != null) {
                val result = findAndTraverseRelativePath(child, relativeXpath)
                if (result != null) {
                    // Nếu tìm thấy ở nhánh con, trả về kết quả
                    child.recycle() // Recycle child vì đã có result
                    return result
                }
                child.recycle()
            }
        }
        
        return null
    }

    /**
     * Kiểm tra xem bàn phím (Input Method Editor) có đang hiển thị trên màn hình không.
     * @return true nếu bàn phím đang hiển thị, false nếu không.
     */
    fun isKeyboardVisible(): Boolean {
        try {
            // Lấy danh sách các cửa sổ hiện tại mà service có thể truy cập
            val windows = service.windows
            logInfo("Kiểm tra bàn phím, tìm thấy ${windows.size} cửa sổ.", "Debug Keyboard", "Window count: ${windows.size}")
            
            for (window in windows) {
                // Log thông tin của từng cửa sổ để debug
                val windowType = when(window.type) {
                    android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION -> "APPLICATION"
                    android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD -> "INPUT_METHOD"
                    android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM -> "SYSTEM"
                    android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> "ACCESSIBILITY_OVERLAY"
                    else -> "UNKNOWN (${window.type})"
                }
                logInfo("Cửa sổ: type=$windowType, layer=${window.layer}, focused=${window.isFocused}", "Debug Keyboard", "Window: $windowType")

                // Bàn phím ảo thường là một cửa sổ riêng với loại TYPE_INPUT_METHOD
                if (window.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    logInfo("✅ Phát hiện cửa sổ bàn phím (TYPE_INPUT_METHOD).", "Debug Keyboard", "Keyboard Found")
                    return true
                }
            }
            
            logInfo("❌ Không tìm thấy cửa sổ bàn phím.", "Debug Keyboard", "Keyboard Not Found")
            return false
        } catch (e: Exception) {
            logError("Lỗi khi kiểm tra trạng thái bàn phím", e)
            return false // Nếu có lỗi, giả định là bàn phím không hiển thị
        }
    }

    suspend fun waitForVideoPage(timeout: Long = 15000L): Boolean {
        logInfo("Đang chờ trang video tải xong (tối đa ${timeout/1000}s)...", "Đang tải video", "Waiting for UI")
        val startTime = System.currentTimeMillis()

        while (System.currentTimeMillis() - startTime < timeout) {
            val root = service.rootInActiveWindow
            if (root == null) {
                delay(500)
                continue
            }

            val allNodes = interaction.getAllNodes(root)
            var pageLoaded = false

            for (node in allNodes) {
                val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                if (desc.contains("like video") || desc.contains("thích video") || desc.contains("comment") || desc.contains("bình luận")) {
                    pageLoaded = true
                    break
                }
            }

            root.recycle()

            if (pageLoaded) {
                logInfo("✅ Trang video đã được tải!", "Tải xong", "Sẵn sàng tương tác")
                delay(1500) // Đợi thêm một chút cho UI ổn định hoàn toàn
                return true
            }

            delay(1000) // Đợi 1 giây trước khi kiểm tra lại
        }

        logError("❌ Hết thời gian chờ trang video tải. Không thể tìm thấy các nút tương tác.", null)
        return false
    }

    suspend fun clickLastNodeByTextOrId(
        service: AccessibilityService,
        textSearch: String? = null,
        resourceId: String? = null,
        className: String? = "android.widget.Button",
        timeout: Long = Random.nextLong(1000,2000),
        searchMatchText: Boolean? = false,
        logTag: String = "Bot",
        clickToNode: Boolean = true
    ): Boolean {
        val root = service.rootInActiveWindow ?: run {
            interaction.logError("⚠️ Root node là null")
            return false
        }

        val nodesToRecycle = mutableListOf<AccessibilityNodeInfo>()
        var foundNodes = mutableListOf<AccessibilityNodeInfo>()
        var parentToLog: AccessibilityNodeInfo? = null

        try {
            // --- Search by Text ---
            if (!textSearch.isNullOrBlank()) {
                val allNodes = interaction.getAllNodes(root)
                for (node in allNodes) {
                    nodesToRecycle.add(node)
                    val text = node.getTextString()
                    val desc = node.getContentDescString()
                    val match = if (searchMatchText == true) {
                        text == textSearch || desc == textSearch
                    } else {
                        text.contains(textSearch, ignoreCase = true) || desc.contains(textSearch, ignoreCase = true)
                    }
                    if (match) {
                        if (className == null || node.className == className) {
                            foundNodes.add(node)
                        }
                    }
                }
                if (foundNodes.isNotEmpty()) {
                    val lastNode = foundNodes.last()
                    nodesToRecycle.remove(lastNode)
                    Log.d(logTag, "✅ Tìm thấy ${foundNodes.size} node(s) theo text: '$textSearch'. Chọn node cuối cùng.")
                    if (clickToNode) {
                        val clicked = interaction.clickNearestClickableAncestor(lastNode)
                        if (clicked) {
                            Log.d(logTag, "✅ Click thành công.")
                            return true
                        } else {
                            Log.d(logTag, "❌ Click thất bại.")
                            parentToLog = lastNode.parent
                        }
                    } else {
                        Log.d(logTag, "✅ Node được tìm thấy nhưng không click (clickToNode = false).")
                        return true
                    }
                } else {
                    Log.d(logTag, "❌ Không tìm thấy node theo text: '$textSearch'")
                }
            }

            // --- Search by ID ---
            if (!resourceId.isNullOrBlank()) {
                val nodesById = root.findAccessibilityNodeInfosByViewId(resourceId)
                foundNodes.clear() // Xóa kết quả tìm theo text trước đó
                for (node in nodesById) {
                    nodesToRecycle.add(node)
                    if (node.isVisibleToUser) {
                        foundNodes.add(node)
                    }
                }
                if (foundNodes.isNotEmpty()) {
                    val lastNode = foundNodes.last()
                    nodesToRecycle.remove(lastNode)
                    Log.d(logTag, "✅ Tìm thấy ${foundNodes.size} node(s) theo ID: '$resourceId'. Chọn node cuối cùng.")
                    if (clickToNode) {
                        val clicked = interaction.clickNearestClickableAncestor(lastNode)
                        if (clicked) {
                            Log.d(logTag, "✅ Click thành công.")
                            return true
                        } else {
                            Log.d(logTag, "❌ Click thất bại.")
                            parentToLog = lastNode.parent
                        }
                    } else {
                        Log.d(logTag, "✅ Node được tìm thấy nhưng không click (clickToNode = false).")
                        return true
                    }
                } else {
                    Log.d(logTag, "❌ Không tìm thấy node với ID '$resourceId'.")
                }
            }

            // --- Log cha nếu cần ---
            parentToLog?.let {
                logInfo("--- Bắt đầu ghi log các node lân cận ---")
                val builder = StringBuilder()
                logNodeTreeRecursive(it, builder, 0)
                logInfo(builder.toString())
                logInfo("--- Kết thúc ghi log ---")
                it.recycle()
            }

            return false

        } finally {
            // Recycle tất cả nodes trừ foundNode (chỉ nếu nó còn hợp lệ)
            for (node in nodesToRecycle) {
                try {
                    node.recycle()
                } catch (_: Exception) {
                    Log.w(logTag, "⚠️ Bỏ qua lỗi recycle node phụ.")
                }
            }

            try {
                // foundNodes đã được xử lý hoặc rỗng
            } catch (_: Exception) {
                Log.w(logTag, "⚠️ Không thể recycle foundNode.")
            }

            try {
                root.recycle()
            } catch (_: Exception) {
                Log.w(logTag, "⚠️ Không thể recycle root.")
            }
            delay(timeout)
        }
    }
    fun clickFisrtImage(row: Int,col: Int): Boolean{
        return service.gestureTapOnGridCell(row = row, col = col)
    }
    fun AccessibilityService.gestureTapOnGridCell(
        row: Int,
        col: Int,
        gridLeft: Int = 0,
        gridTop: Int = 200,
        gridRight: Int = Resources.getSystem().displayMetrics.widthPixels,
        cellWidth: Int = 250,
        cellHeight: Int = 250,
        spacing: Int = 10,
        logTag: String = "Bot"
    ): Boolean {
        // Tính toán toạ độ trung tâm của cell
        val x = gridLeft + col * (cellWidth + spacing) + cellWidth / 2
        val y = gridTop + row * (cellHeight + spacing) + cellHeight / 2

        Log.d(logTag, "👉 Tap vào cell hàng=$row, cột=$col tại tọa độ ($x, $y)")

        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 100))
            .build()

        var result = false
        val latch = CountDownLatch(1)

        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                result = true
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                result = false
                latch.countDown()
            }
        }, null)

        latch.await(300, TimeUnit.MILLISECONDS)
        return result
    }
    fun tapCenterOfScreen(logTag: String): Boolean{
        return service.tapCenterOfScreen(logTag)
    }
    fun AccessibilityService.tapCenterOfScreen(logTag: String = "Bot"): Boolean {
        val displayMetrics = Resources.getSystem().displayMetrics
        val centerX = displayMetrics.widthPixels / 2
        val centerY = displayMetrics.heightPixels / 2

        Log.d(logTag, "👉 Tap vào giữa màn hình tại tọa độ ($centerX, $centerY)")

        val path = Path().apply { moveTo(centerX.toFloat(), centerY.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 100))
            .build()

        var result = false
        val latch = CountDownLatch(1)

        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                result = true
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                result = false
                latch.countDown()
            }
        }, null)

        latch.await(300, TimeUnit.MILLISECONDS)
        return result
    }
    /**
     * Chờ cho đến khi một node với text cụ thể biến mất khỏi màn hình.
     * @param textSearch Text của node cần kiểm tra.
     * @param timeoutMillis Thời gian chờ tối đa (tính bằng mili giây).
     * @param checkIntervalMillis Khoảng thời gian giữa mỗi lần kiểm tra.
     * @return true nếu node đã biến mất trong thời gian chờ, false nếu vẫn còn hoặc có lỗi.
     */
    suspend fun waitForNodeToDisappear(
        textSearch: String,
        timeoutMillis: Long = 60000L, // Chờ tối đa 1 phút
        checkIntervalMillis: Long = 1000L // Kiểm tra mỗi giây
    ): Boolean {
        val startTime = System.currentTimeMillis()
        var nodeIsVisible = true

        logInfo("Đang chờ cho '$textSearch' biến mất...", "Processing", "Chờ xử lý")

        while (nodeIsVisible && System.currentTimeMillis() - startTime < timeoutMillis) {
            // Sử dụng clickNodeByTextOrId với clickToNode = false để chỉ kiểm tra
            nodeIsVisible = clickNodeByTextOrId(
                service = service,
                textSearch = textSearch,
                className = "android.widget.TextView",
                clickToNode = false,
                timeout = 500 // Timeout ngắn cho mỗi lần kiểm tra
            )

            if (nodeIsVisible) {
                logInfo("'$textSearch' vẫn còn hiển thị. Chờ ${checkIntervalMillis}ms...", "Processing", "Đang xử lý...")
                delay(checkIntervalMillis)
            }
        }

        if (!nodeIsVisible) {
            logInfo("'$textSearch' đã biến mất.", "Processing", "Xử lý xong")
            return true
        } else {
            logError("Hết thời gian chờ nhưng '$textSearch' vẫn còn hiển thị.", null)
            return false
        }
    }
    fun clickTiepButton(context: Context) {
        val displayMetrics = DisplayMetrics()
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager.defaultDisplay.getRealMetrics(displayMetrics)

        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels

        val x = (screenWidth * 0.90).toInt()  // 90% chiều rộng
        val y = (screenHeight * 0.95).toInt() // 95% chiều cao

        service.gestureTap(x, y)
    }

    // ===== UI CHANGE DETECTION & STABILITY FUNCTIONS =====
    // Các hàm này có thể tái sử dụng cho nhiều workflow khác
    // NOTE: Tạm thời chỉ giữ lại detectUIChange vì R8 có vấn đề với các hàm suspend có lambda

    /**
     * Phát hiện UI đã thay đổi bằng cách so sánh hash của root node
     * @param previousRootHash Hash của root node trước đó (null nếu lần đầu)
     * @return Pair<hasChanged, currentHash> - true nếu UI đã thay đổi, và hash hiện tại
     */
    suspend fun detectUIChange(previousRootHash: Int?): Pair<Boolean, Int?> {
        return try {
            val currentRoot = service.rootInActiveWindow ?: return Pair(false, previousRootHash)
            
            // Tính hash dựa trên số lượng children và một số thuộc tính quan trọng
            val childCount = currentRoot.childCount
            val className = currentRoot.className?.toString() ?: ""
            val packageName = currentRoot.packageName?.toString() ?: ""
            val bounds = android.graphics.Rect()
            currentRoot.getBoundsInScreen(bounds)
            
            // Hash dựa trên nhiều thuộc tính để tăng độ chính xác
            val currentHash = (childCount * 31 + 
                              className.hashCode() + 
                              packageName.hashCode() + 
                              bounds.width() * 17 + 
                              bounds.height() * 23).hashCode()
            
            val hasChanged = previousRootHash == null || currentHash != previousRootHash
            
            if (hasChanged && previousRootHash != null) {
                logInfo("🔄 UI đã thay đổi: hash $previousRootHash → $currentHash (children: $childCount, class: ${className.takeLast(30)})", 
                    context.getString(R.string.preparing), "UI changed")
            }
            
            currentRoot.recycle()
            Pair(hasChanged, currentHash)
        } catch (e: Exception) {
            logError("❌ Lỗi khi phát hiện UI change: ${e.message}", e)
            Pair(false, previousRootHash)
        }
    }

    /*
    NOTE: Các hàm sau đây tạm thời bị comment vì R8 có vấn đề với suspend functions có lambda parameters
    Sẽ được uncomment và tối ưu lại sau khi giải quyết vấn đề R8
    
    /**
     * Đợi UI ổn định (không thay đổi trong một khoảng thời gian)
     * Hữu ích sau khi click button hoặc mở dialog để đảm bảo UI đã load xong
     */
    suspend fun waitForUIStableInternal(...) { ... }
    suspend fun waitForUIStable(...) { ... }

    /**
     * Đợi element xuất hiện với predicate tùy chỉnh
     * Hữu ích để đợi một element cụ thể xuất hiện sau khi thao tác UI
     * 
     * @param predicate Điều kiện để tìm element (trả về true nếu tìm thấy)
     * @param timeout Thời gian tối đa để đợi (ms) - mặc định 8000ms
     * @param checkInterval Khoảng thời gian giữa các lần kiểm tra (ms) - mặc định 400ms
     * @param description Mô tả element đang tìm (để log) - mặc định "element"
     * @param skipCacheClear Nếu true, không clear cache trước mỗi lần kiểm tra (tối ưu hơn)
     * @return AccessibilityNodeInfo? Element tìm thấy hoặc null nếu timeout
     */
    suspend fun waitForElement(
        predicate: (AccessibilityNodeInfo) -> Boolean,
        timeout: Long,
        checkInterval: Long,
        description: String,
        skipCacheClear: Boolean
    ): AccessibilityNodeInfo? {
        return try {
            logInfo("🔍 Đang tìm '$description' (timeout: ${timeout}ms, interval: ${checkInterval}ms)...", 
                context.getString(R.string.preparing), "Searching element")
            
            val startTime = System.currentTimeMillis()
            var attempt = 0
            
            while (System.currentTimeMillis() - startTime < timeout) {
                attempt++
                
                // Chỉ recycle root cũ, không clear ViewTreeCache (tối ưu hơn)
                if (!skipCacheClear && attempt > 1) {
                    try {
                        service.rootInActiveWindow?.recycle()
                    } catch (_: Exception) {}
                    delay(100L) // Đợi ngắn để root mới được cập nhật
                }
                
                val root = service.rootInActiveWindow ?: continue
                val allNodes = try {
                    interaction.getAllVisibleNodes(root)
                } catch (e: Exception) {
                    logError("Lỗi khi lấy nodes: ${e.message}", e)
                    root.recycle()
                    continue
                }
                
                val foundNode = try {
                    allNodes.firstOrNull { predicate(it) }
                } catch (e: Exception) {
                    logError("Lỗi trong predicate: ${e.message}", e)
                    allNodes.forEach { interaction.recycleNode(it) }
                    interaction.recycleNode(root)
                    continue
                }
                
                // Cleanup các node khác
                allNodes.filter { it != foundNode }.forEach { 
                    try {
                        interaction.recycleNode(it)
                    } catch (e: Exception) {
                        // Ignore recycle errors
                    }
                }
                
                if (foundNode != null) {
                    val elapsed = System.currentTimeMillis() - startTime
                    logInfo("✅ Tìm thấy '$description' sau ${elapsed}ms (attempt $attempt)", 
                        context.getString(R.string.preparing), "Element found")
                    try {
                        interaction.recycleNode(root)
                    } catch (e: Exception) {
                        // Ignore recycle errors
                    }
                    return foundNode
                }
                
                try {
                    interaction.recycleNode(root)
                } catch (e: Exception) {
                    // Ignore recycle errors
                }
                
                val elapsed = System.currentTimeMillis() - startTime
                val remaining = timeout - elapsed
                if (remaining > 0 && attempt % 3 == 0) { // Log mỗi 3 lần để không spam
                    logInfo("⏳ Chưa thấy '$description' (${elapsed}ms/${timeout}ms, attempt $attempt)...", 
                        context.getString(R.string.preparing), "Still searching")
                }
                
                delay(checkInterval)
            }
            
            val elapsed = System.currentTimeMillis() - startTime
            logInfo("❌ Không tìm thấy '$description' sau ${elapsed}ms (attempt $attempt)", 
                context.getString(R.string.error_workflow), "Element not found")
            null
        } catch (e: Exception) {
            logError("❌ Lỗi khi tìm '$description': ${e.message}", e)
            null
        }
    }
    */

    /**
     * Đợi UI thay đổi (từ trạng thái cũ sang trạng thái mới)
     * Hữu ích sau khi click button để đảm bảo UI đã phản ứng
     */
    suspend fun waitForUIChange(
        initialHash: Int?,
        timeout: Long,
        checkInterval: Long
    ): Pair<Boolean, Int?> {
        return try {
            val startHash = initialHash ?: detectUIChange(null).second
            logInfo("⏳ Đợi UI thay đổi từ hash $startHash (timeout: ${timeout}ms)...", 
                context.getString(R.string.preparing), "Wait for UI change")
            
            val startTime = System.currentTimeMillis()
            var attempt = 0
            
            while (System.currentTimeMillis() - startTime < timeout) {
                attempt++
                val (hasChanged, currentHash) = detectUIChange(startHash)
                
                if (hasChanged && currentHash != null) {
                    val elapsed = System.currentTimeMillis() - startTime
                    logInfo("✅ UI đã thay đổi sau ${elapsed}ms (attempt $attempt): $startHash → $currentHash", 
                        context.getString(R.string.preparing), "UI changed")
                    return Pair(true, currentHash)
                }
                
                delay(checkInterval)
            }
            
            val elapsed = System.currentTimeMillis() - startTime
            logInfo("⚠️ Timeout đợi UI thay đổi sau ${elapsed}ms (attempt $attempt)", 
                context.getString(R.string.preparing), "Timeout")
            Pair(false, startHash)
        } catch (e: Exception) {
            logError("❌ Lỗi khi đợi UI thay đổi: ${e.message}", e)
            Pair(false, initialHash)
        }
    }

    /*
    /**
     * Đợi element biến mất khỏi màn hình
     * Hữu ích để đợi dialog/loading đóng lại
     * 
     * @param predicate Điều kiện để tìm element (trả về true nếu tìm thấy)
     * @param timeout Thời gian tối đa để đợi (ms) - mặc định 10000ms
     * @param checkInterval Khoảng thời gian giữa các lần kiểm tra (ms) - mặc định 500ms
     * @param description Mô tả element đang tìm (để log)
     * @return true nếu element đã biến mất, false nếu vẫn còn hoặc timeout
     */
    suspend fun waitForElementToDisappear(
        predicate: (AccessibilityNodeInfo) -> Boolean,
        timeout: Long,
        checkInterval: Long,
        description: String
    ): Boolean {
        return try {
            logInfo("⏳ Đợi '$description' biến mất (timeout: ${timeout}ms)...", 
                context.getString(R.string.preparing), "Wait for disappear")
            
            val startTime = System.currentTimeMillis()
            var attempt = 0
            
            while (System.currentTimeMillis() - startTime < timeout) {
                attempt++
                
                // Chỉ recycle root cũ, không clear ViewTreeCache
                if (attempt > 1) {
                    try {
                        service.rootInActiveWindow?.recycle()
                    } catch (_: Exception) {}
                    delay(100L)
                }
                
                val root = service.rootInActiveWindow ?: continue
                val allNodes = try {
                    interaction.getAllVisibleNodes(root)
                } catch (e: Exception) {
                    logError("Lỗi khi lấy nodes: ${e.message}", e)
                    root.recycle()
                    continue
                }
                
                val foundNode = try {
                    allNodes.firstOrNull { predicate(it) }
                } catch (e: Exception) {
                    logError("Lỗi trong predicate: ${e.message}", e)
                    allNodes.forEach { 
                        try {
                            interaction.recycleNode(it)
                        } catch (_: Exception) {}
                    }
                    interaction.recycleNode(root)
                    continue
                }
                
                // Cleanup
                allNodes.forEach { 
                    try {
                        interaction.recycleNode(it)
                    } catch (e: Exception) {
                        // Ignore recycle errors
                    }
                }
                try {
                    interaction.recycleNode(root)
                } catch (e: Exception) {
                    // Ignore recycle errors
                }
                
                if (foundNode == null) {
                    val elapsed = System.currentTimeMillis() - startTime
                    logInfo("✅ '$description' đã biến mất sau ${elapsed}ms (attempt $attempt)", 
                        context.getString(R.string.preparing), "Element disappeared")
                    return true
                }
                
                if (attempt % 3 == 0) { // Log mỗi 3 lần
                    val elapsed = System.currentTimeMillis() - startTime
                    logInfo("⏳ '$description' vẫn còn hiển thị (${elapsed}ms/${timeout}ms, attempt $attempt)...", 
                        context.getString(R.string.preparing), "Still visible")
                }
                
                delay(checkInterval)
            }
            
            val elapsed = System.currentTimeMillis() - startTime
            logInfo("⚠️ Timeout đợi '$description' biến mất sau ${elapsed}ms", 
                context.getString(R.string.error_workflow), "Timeout")
            false
        } catch (e: Exception) {
            logError("❌ Lỗi khi đợi '$description' biến mất: ${e.message}", e)
            false
        }
    }
    */

    /*
    /**
     * Đợi UI load xong sau một thao tác (kết hợp waitForUIChange + waitForUIStable)
     * Hàm này tối ưu cho các trường hợp sau khi click button hoặc mở dialog
     * 
     * @param waitForChange Nếu true, đợi UI thay đổi trước (mặc định true)
     * @param changeTimeout Thời gian tối đa để đợi UI thay đổi (ms) - mặc định 5000ms
     * @param stabilityDuration Thời gian UI phải ổn định (ms) - mặc định 1000ms
     * @param maxWaitTime Thời gian tối đa để đợi UI ổn định (ms) - mặc định 8000ms
     * @return true nếu UI đã load xong và ổn định, false nếu timeout
     */
    suspend fun waitForUILoadComplete(
        waitForChange: Boolean,
        changeTimeout: Long,
        stabilityDuration: Long,
        maxWaitTime: Long
    ): Boolean {
        return try {
            logInfo("⏳ Đợi UI load hoàn toàn...", 
                context.getString(R.string.preparing), "Wait for UI load")
            
            // Bước 1: Đợi UI thay đổi (nếu cần)
            if (waitForChange) {
                val (hasChanged, _) = waitForUIChange(null, changeTimeout, 300L)
                if (hasChanged == false) {
                    logInfo("⚠️ UI không thay đổi sau ${changeTimeout}ms, tiếp tục đợi ổn định...", 
                        context.getString(R.string.preparing), "No change detected")
                }
            }
            
            // Bước 2: Đợi UI ổn định
            val isStable = waitForUIStableInternal(stabilityDuration, 300L, maxWaitTime)
            
            if (isStable) {
                logInfo("✅ UI đã load hoàn toàn và ổn định", 
                    context.getString(R.string.preparing), "UI loaded")
            } else {
                logInfo("⚠️ UI chưa ổn định hoàn toàn nhưng vẫn tiếp tục", 
                    context.getString(R.string.preparing), "UI partially loaded")
            }
            
            isStable
        } catch (e: Exception) {
            logError("❌ Lỗi khi đợi UI load: ${e.message}", e)
            false
        }
    }
    */
}
fun AccessibilityService.gestureTap(x: Int, y: Int): Boolean {
    val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
    val gesture = GestureDescription.Builder()
        .addStroke(GestureDescription.StrokeDescription(path, 0, 100))
        .build()

    var result = false
    val latch = CountDownLatch(1)

    this.dispatchGesture(gesture, object : GestureResultCallback() {
        override fun onCompleted(gestureDescription: GestureDescription?) {
            result = true
            latch.countDown()
        }

        override fun onCancelled(gestureDescription: GestureDescription?) {
            result = false
            latch.countDown()
        }
    }, null)

    latch.await(500, TimeUnit.MILLISECONDS)
    return result
}


