package com.tencongty.autobottiktok.service.facebook

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.tencongty.autobottiktok.core.BaseAppInteraction
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.websocket.WebSocketManager
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.random.Random
import android.graphics.Path
import android.accessibilityservice.GestureDescription
import android.util.Log
import com.tencongty.autobottiktok.MainActivity
import com.tencongty.autobottiktok.R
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
import com.tencongty.autobottiktok.service.WorkflowOverlayService

open class FacebookBaseService(protected val service: AccessibilityService) {
    val interaction = BaseAppInteraction(service)
    val elementInteraction = FacebookElementInteraction(service)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun analyzeAndLogCurrentPage(logTag: String = "AnalyzeUI") {
        interaction.analyzeAndLogCurrentPage(logTag)
    }

    // Các package name của Facebook
    private val facebookPackages = listOf("com.facebook.katana", "com.facebook.orca", "com.facebook.lite")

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
        logTag: String = "FacebookServiceClick"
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

    suspend fun startFacebookApp(forceRestart: Boolean = true): Boolean {
        try {
            if (forceRestart) {
                // Đảm bảo đóng hoàn toàn Facebook trước khi bắt đầu
                logInfo(
                    "Đang đóng Facebook nếu đang mở để đảm bảo trạng thái sạch.",
                    context.getString(R.string.preparing),
                    "Khởi động lại ứng dụng"
                )
                forceStopFacebook()
            } else {
                val isRunning = facebookPackages.any { interaction.isAppInForeground(it) }
                if (isRunning) {
                    logInfo("Facebook đã đang chạy, sẽ không khởi động lại.", "Chuẩn bị", "Bỏ qua khởi động lại")
                    return true // Đã chạy, không cần làm gì thêm
                }
                logInfo("Facebook chưa chạy, sẽ khởi động.", "Chuẩn bị", "Khởi động")
            }

            // Mở ứng dụng Facebook
            logInfo("Đang mở Facebook", context.getString(R.string.action_opening_tiktok))
            if (!launchFacebook()) {
                logError("Không thể mở Facebook", null)
                return false
            }
            delay(Random.nextLong(10000, 15000))
            return true
        } catch (e: Exception) {
            logError("Lỗi khi khởi động Facebook", e)
            return false
        }
    }

    suspend fun launchFacebook(): Boolean {
        // Thử khởi động Facebook
        var started = false
        for (packageName in facebookPackages) {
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
            logError("Không thể mở Facebook bằng startApp của BaseAppInteraction", null)
            return false
        } else {
            delay(300L)
            // Kiểm tra xem Facebook đã được mở thành công chưa
            logInfo(
                "Đang chờ Facebook khởi động",
                context.getString(R.string.action_opening_tiktok),
                "Chờ 5 giây..."
            )
            return true
        }
    }

    fun logError(message: String, exception: Exception?) {
        val fullMessage = if (exception != null) "$message: ${exception.message}" else message
        Log.e("FacebookService", fullMessage, exception)
        logger?.log(fullMessage)
        WebSocketManager.sendLog(fullMessage)

        // Cập nhật overlay nếu có lỗi
        showWorkflowStatus("Có lỗi xảy ra", fullMessage)
    }

    // Log helper functions
    fun logInfo(message: String, overlayStatus: String? = null, overlayDetails: String? = "") {
        Log.d("FacebookService", message)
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

    private fun forceStopFacebook() {
        logInfo(
            "Bắt đầu quy trình đóng ứng dụng Facebook",
            context.getString(R.string.preparing),
            "Đóng ứng dụng cũ"
        )

        try {
            // Thử từng package Facebook có thể có
            var success = false
            for (packageName in facebookPackages) {
                try {
                    @Suppress("DEPRECATION")
                    service.packageManager.getPackageInfo(packageName, 0)
                    // Tìm thấy Facebook đã cài đặt, dùng BaseAppInteraction để đóng app
                    logInfo(
                        "Tìm thấy Facebook đã cài đặt: $packageName",
                        context.getString(R.string.preparing),
                        "Đóng $packageName"
                    )

                    // Sử dụng phương thức forceStopApp mới để mở App Info và nhấn Force Stop
                    success = interaction.forceStopApp(packageName)

                    if (success) {
                        logInfo(
                            "Đã đóng Facebook ($packageName) thành công",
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
                    "Không thể đóng ứng dụng Facebook, tiếp tục quá trình",
                    context.getString(R.string.preparing)
                )
            }
        } catch (e: Exception) {
            logError("Lỗi khi đóng ứng dụng Facebook", e)
        }
    }

    // Phương thức hiển thị overlay
    fun showWorkflowStatus(status: String, details: String = "") {
        // Gửi thông tin tới overlay service
        WorkflowOverlayService.updateStatus(context, status, details)
    }


    // ========== FACEBOOK SCROLL METHODS ==========

    /**
     * Scroll xuống trong Facebook Feed
     */
    suspend fun scrollFacebookFeed(): Boolean {
        logInfo("Đang scroll xuống Facebook Feed", "Scroll", "Feed")
        
        try {
            val displayMetrics = DisplayMetrics()
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getMetrics(displayMetrics)
            
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels
            
            val startX = screenWidth / 2
            val startY = screenHeight * 0.7f
            val endY = screenHeight * 0.3f
            
            val path = Path().apply {
                moveTo(startX.toFloat(), startY)
                lineTo(startX.toFloat(), endY)
            }
            
            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 800))
            
            val gestureResult = CompletableDeferred<Boolean>()
            
            service.dispatchGesture(gestureBuilder.build(), object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gestureResult.complete(true)
                }
                
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    gestureResult.complete(false)
                }
            }, null)
            
            val result = gestureResult.await()
            if (result) {
                logInfo("Scroll Facebook Feed thành công", "Scroll", "Feed")
                delay(1000L)
            }
            return result
        } catch (e: Exception) {
            logError("Lỗi khi scroll Facebook Feed", e)
            return false
        }
    }

    /**
     * Scroll chậm từng chút trong Facebook Feed để canh đúng vị trí post.
     */
    suspend fun scrollFacebookFeedSlow(
        startYFraction: Float = 0.80f,
        endYFraction: Float = 0.20f,
        durationMs: Long = 900L,
        waitAfterMs: Long = 450L
    ): Boolean {
        logInfo("Đang scroll chậm Facebook Feed", "Scroll", "FeedSlow")
        return try {
            val displayMetrics = DisplayMetrics()
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getMetrics(displayMetrics)

            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            val startX = screenWidth / 2
            val startY = (screenHeight * startYFraction)
            val endY = (screenHeight * endYFraction)

            val path = Path().apply {
                moveTo(startX.toFloat(), startY)
                lineTo(startX.toFloat(), endY)
            }

            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))

            val gestureResult = CompletableDeferred<Boolean>()

            service.dispatchGesture(gestureBuilder.build(), object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gestureResult.complete(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    gestureResult.complete(false)
                }
            }, null)

            val result = gestureResult.await()
            if (result) {
                logInfo("Scroll chậm Facebook Feed thành công", "Scroll", "FeedSlow")
                delay(waitAfterMs)
            }
            result
        } catch (e: Exception) {
            logError("Lỗi khi scroll chậm Facebook Feed", e)
            false
        }
    }

    /**
     * Cố gắng làm mới cây Accessibility để tránh dùng dữ liệu cache.
     */
    suspend fun clearAccessibilityCache(waitMs: Long = 120L): Boolean {
        return try {
            val root = service.rootInActiveWindow ?: return false
            val ok = try { root.refresh() } catch (_: Exception) { false }
            try { root.recycle() } catch (_: Exception) {}
            if (waitMs > 0) delay(waitMs)
            ok
        } catch (_: Exception) { false }
    }

    /**
     * Scroll lên trong Facebook Feed
     */
    suspend fun scrollUpFacebookFeed(): Boolean {
        logInfo("Đang scroll lên Facebook Feed", "Scroll", "Feed")
        
        try {
            val displayMetrics = DisplayMetrics()
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getMetrics(displayMetrics)
            
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels
            
            val startX = screenWidth / 2
            val startY = screenHeight * 0.3f
            val endY = screenHeight * 0.7f
            
            val path = Path().apply {
                moveTo(startX.toFloat(), startY)
                lineTo(startX.toFloat(), endY)
            }
            
            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 800))
            
            val gestureResult = CompletableDeferred<Boolean>()
            
            service.dispatchGesture(gestureBuilder.build(), object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gestureResult.complete(true)
                }
                
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    gestureResult.complete(false)
                }
            }, null)
            
            val result = gestureResult.await()
            if (result) {
                logInfo("Scroll lên Facebook Feed thành công", "Scroll", "Feed")
                delay(1000L)
            }
            return result
        } catch (e: Exception) {
            logError("Lỗi khi scroll lên Facebook Feed", e)
            return false
        }
    }
    /**
     * Log tất cả elements trên màn hình
     */
    fun logAllElementsOnScreen() {
        logInfo("=== LOGGING ALL ELEMENTS ON SCREEN ===", "Debug", "Elements")
        interaction.analyzeAndLogCurrentPage("FacebookDebug")
    }

    /**
     * Click vào element theo text hoặc ID (sử dụng FacebookElementInteraction)
     */
    private fun clickNodeByTextOrId(
        service: AccessibilityService,
        textSearch: String,
        clickToNode: Boolean,
        logTag: String = "FacebookServiceClick"
    ): Boolean {
        logInfo("Tìm kiếm element với text: '$textSearch', clickToNode: $clickToNode", logTag)
        if (clickToNode) {
            return elementInteraction.clickElementByText(textSearch)
        } else {
            return elementInteraction.isElementExists(text = textSearch)
        }
    }

    /**
     * Thực hiện tap gesture tại tọa độ
     */
    @kotlinx.coroutines.ExperimentalCoroutinesApi
    suspend fun singleTap(x: Float, y: Float): Boolean = suspendCancellableCoroutine { cont ->
        val path = Path().apply {
            moveTo(x, y)
        }
        
        val gestureBuilder = GestureDescription.Builder()
        gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 100))
        
        service.dispatchGesture(gestureBuilder.build(), object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                cont.resume(true) {}
            }
            
            override fun onCancelled(gestureDescription: GestureDescription?) {
                cont.resume(false) {}
            }
        }, null)
        
        cont.invokeOnCancellation {
            // Handle cancellation if needed
        }
    }

    /**
     * Click tại tọa độ cụ thể
     */
    fun AccessibilityService.clickAt(x: Int, y: Int): Boolean {
        return try {
            val path = Path().apply {
                moveTo(x.toFloat(), y.toFloat())
            }
            
            val gestureBuilder = GestureDescription.Builder()
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 100))
            
            var success = false
            val latch = CountDownLatch(1)
            
            dispatchGesture(gestureBuilder.build(), object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    success = true
                    latch.countDown()
                }
                
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    success = false
                    latch.countDown()
                }
            }, null)
            
            latch.await(2, TimeUnit.SECONDS)
            success
        } catch (e: Exception) {
            logError("Lỗi khi click tại tọa độ ($x, $y)", e)
            false
        }
    }

    // ========== ENHANCED ELEMENT INTERACTION METHODS ==========

    /**
     * Tìm và click element theo nhiều tiêu chí
     */
    fun clickElementByMultipleCriteria(
        text: String? = null,
        resourceId: String? = null,
        className: String? = null,
        contentDescription: String? = null
    ): Boolean {
        val element = elementInteraction.findElementByMultipleCriteria(text, resourceId, className, contentDescription)
        return if (element != null) {
            logInfo("Click vào element với tiêu chí: text=$text, resourceId=$resourceId, className=$className, contentDescription=$contentDescription")
            interaction.clickNode(element)
        } else {
            logError("Không tìm thấy element với tiêu chí đã cho", null)
            false
        }
    }

    /**
     * Tìm và click element theo partial text
     */
    fun clickElementByPartialText(partialText: String): Boolean {
        val element = elementInteraction.findElementByPartialText(partialText)
        return if (element != null) {
            logInfo("Click vào element với partial text: '$partialText'")
            interaction.clickNode(element)
        } else {
            logError("Không tìm thấy element với partial text: '$partialText'", null)
            false
        }
    }

    /**
     * Tìm và click element theo regex
     */
    fun clickElementByRegex(pattern: String): Boolean {
        val element = elementInteraction.findElementByRegex(pattern)
        return if (element != null) {
            logInfo("Click vào element với regex pattern: '$pattern'")
            interaction.clickNode(element)
        } else {
            logError("Không tìm thấy element với regex pattern: '$pattern'", null)
            false
        }
    }

    /**
     * Tìm và nhập text vào element có thể edit
     */
    fun inputTextToElement(text: String, hint: String? = null, resourceId: String? = null): Boolean {
        return elementInteraction.inputTextToEditableElement(text, hint)
    }

    /**
     * Tìm và nhập text vào element theo content description
     */
    fun inputTextToElementByContentDescription(text: String, contentDescription: String): Boolean {
        logInfo("🔍 Tìm element với content description: '$contentDescription'")
        
        val element = elementInteraction.findElementByContentDescription(contentDescription)
        return if (element != null) {
            // Log thông tin chi tiết element trước khi tương tác
            val bounds = android.graphics.Rect()
            element.getBoundsInScreen(bounds)
            val centerX = bounds.centerX()
            val centerY = bounds.centerY()
            val className = element.className?.toString() ?: "Unknown"
            val elementText = element.text?.toString() ?: ""
            val elementDesc = element.contentDescription?.toString() ?: ""
            val isEditable = element.isEditable
            val isClickable = element.isClickable
            val isEnabled = element.isEnabled
            
            logInfo("✅ Tìm thấy element:")
            logInfo("  - Content Description: '$elementDesc'")
            logInfo("  - Class Name: $className")
            logInfo("  - Text: '$elementText'")
            logInfo("  - Bounds: [${bounds.left},${bounds.top}][${bounds.right},${bounds.bottom}]")
            logInfo("  - Center: ($centerX, $centerY)")
            logInfo("  - Editable: $isEditable, Clickable: $isClickable, Enabled: $isEnabled")
            
            logInfo("📝 Nhập text '$text' vào element với content description: '$contentDescription'")
            
            // Nhập trực tiếp vào element đã tìm thấy
            val result = interaction.setTextToNode(element, text)
            
            if (result) {
                logInfo("✅ Nhập text thành công!")
            } else {
                logError("❌ Nhập text thất bại", null)
            }
            
            result
        } else {
            logError("❌ Không tìm thấy element với content description: '$contentDescription'", null)
            false
        }
    }

    /**
     * Tìm và nhập text vào element theo class name
     */
    fun inputTextToElementByClassName(text: String, className: String): Boolean {
        val element = elementInteraction.findElementByClassName(className)
        return if (element != null) {
            logInfo("Nhập text '$text' vào element với class name: '$className'")
            // Nhập trực tiếp vào element đã tìm thấy
            interaction.setTextToNode(element, text)
        } else {
            logError("Không tìm thấy element với class name: '$className'", null)
            false
        }
    }

    /**
     * Tìm và nhập text vào element theo exact text
     */
    fun inputTextToElementByExactText(text: String, exactText: String): Boolean {
        val element = elementInteraction.findElementByExactText(exactText)
        return if (element != null) {
            logInfo("Nhập text '$text' vào element với exact text: '$exactText'")
            // Nhập trực tiếp vào element đã tìm thấy
            interaction.setTextToNode(element, text)
        } else {
            logError("Không tìm thấy element với exact text: '$exactText'", null)
            false
        }
    }

    /**
     * Tìm và nhập text vào element theo resource ID
     */
    fun inputTextToElementByResourceId(text: String, resourceId: String): Boolean {
        val element = elementInteraction.findElementByResourceId(resourceId)
        return if (element != null) {
            logInfo("Nhập text '$text' vào element với resource ID: '$resourceId'")
            // Nhập trực tiếp vào element đã tìm thấy
            interaction.setTextToNode(element, text)
        } else {
            logError("Không tìm thấy element với resource ID: '$resourceId'", null)
            false
        }
    }

    // ========== ADVANCED ELEMENT FINDING ==========

    /**
     * Tìm element thông minh với nhiều tiêu chí
     * @param text Text để tìm kiếm
     * @param contentDescription Content description để tìm kiếm
     * @param className Class name để tìm kiếm
     * @param resourceId Resource ID để tìm kiếm
     * @param exactMatch Có tìm kiếm chính xác hay không
     * @param clickableOnly Chỉ tìm element có thể click được
     * @param editableOnly Chỉ tìm element có thể edit được
     * @return Element tìm thấy hoặc null
     */
    fun findElementAdvanced(
        text: String? = null,
        contentDescription: String? = null,
        className: String? = null,
        resourceId: String? = null,
        exactMatch: Boolean = true,
        clickableOnly: Boolean = false,
        editableOnly: Boolean = false
    ): android.view.accessibility.AccessibilityNodeInfo? {
        return try {
            logInfo("🔍 Tìm element nâng cao với tiêu chí:")
            logInfo("  - Text: $text")
            logInfo("  - Content Description: $contentDescription")
            logInfo("  - Class Name: $className")
            logInfo("  - Resource ID: $resourceId")
            logInfo("  - Exact Match: $exactMatch")
            logInfo("  - Clickable Only: $clickableOnly")
            logInfo("  - Editable Only: $editableOnly")

            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("❌ Không thể lấy root node", null)
                return null
            }

            val foundElement = searchElementAdvanced(
                rootNode,
                text,
                contentDescription,
                className,
                resourceId,
                exactMatch,
                clickableOnly,
                editableOnly
            )

            rootNode.recycle()

            if (foundElement != null) {
                logInfo("✅ Tìm thấy element nâng cao!")
                logElementInfo(foundElement)
            } else {
                logInfo("❌ Không tìm thấy element với tiêu chí đã cho")
            }

            foundElement

        } catch (e: Exception) {
            logError("❌ Lỗi khi tìm element nâng cao", e)
            null
        }
    }

    /**
     * Tìm kiếm element nâng cao trong node tree
     */
    private fun searchElementAdvanced(
        node: android.view.accessibility.AccessibilityNodeInfo,
        text: String?,
        contentDescription: String?,
        className: String?,
        resourceId: String?,
        exactMatch: Boolean,
        clickableOnly: Boolean,
        editableOnly: Boolean
    ): android.view.accessibility.AccessibilityNodeInfo? {
        try {
            // Kiểm tra các điều kiện cơ bản
            if (clickableOnly && !node.isClickable) return null
            if (editableOnly && !node.isEditable) return null

            // Kiểm tra text
            if (text != null) {
                val nodeText = node.text?.toString() ?: ""
                val textMatch = if (exactMatch) {
                    nodeText.equals(text, ignoreCase = true)
                } else {
                    nodeText.contains(text, ignoreCase = true)
                }
                if (!textMatch) return null
            }

            // Kiểm tra content description
            if (contentDescription != null) {
                val nodeContentDesc = node.contentDescription?.toString() ?: ""
                val descMatch = if (exactMatch) {
                    nodeContentDesc.equals(contentDescription, ignoreCase = true)
                } else {
                    nodeContentDesc.contains(contentDescription, ignoreCase = true)
                }
                if (!descMatch) return null
            }

            // Kiểm tra class name
            if (className != null) {
                val nodeClassName = node.className?.toString() ?: ""
                val classMatch = if (exactMatch) {
                    nodeClassName.equals(className, ignoreCase = true)
                } else {
                    nodeClassName.contains(className, ignoreCase = true)
                }
                if (!classMatch) return null
            }

            // Kiểm tra resource ID
            if (resourceId != null) {
                val nodeResourceId = node.viewIdResourceName ?: ""
                val idMatch = if (exactMatch) {
                    nodeResourceId.equals(resourceId, ignoreCase = true)
                } else {
                    nodeResourceId.contains(resourceId, ignoreCase = true)
                }
                if (!idMatch) return null
            }

            // Nếu tất cả điều kiện đều thỏa mãn
            return node

        } catch (e: Exception) {
            logError("❌ Lỗi khi tìm kiếm element trong node", e)
            return null
        } finally {
            // Tìm kiếm trong các node con
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    val result = searchElementAdvanced(
                        child,
                        text,
                        contentDescription,
                        className,
                        resourceId,
                        exactMatch,
                        clickableOnly,
                        editableOnly
                    )
                    if (result != null) {
                        return result
                    }
                }
            }
        }
    }

    /**
     * Click element thông minh với nhiều tiêu chí
     */
    fun clickElementAdvanced(
        text: String? = null,
        contentDescription: String? = null,
        className: String? = null,
        resourceId: String? = null,
        exactMatch: Boolean = true,
        clickableOnly: Boolean = true
    ): Boolean {
        return try {
            val element = findElementAdvanced(
                text = text,
                contentDescription = contentDescription,
                className = className,
                resourceId = resourceId,
                exactMatch = exactMatch,
                clickableOnly = clickableOnly,
                editableOnly = false
            )

            if (element != null) {
                logInfo("🖱️ Click element nâng cao...")
                val clickResult = element.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                if (clickResult) {
                    logInfo("✅ Click element nâng cao thành công!")
                } else {
                    logError("❌ Click element nâng cao thất bại", null)
                }
                clickResult
            } else {
                logError("❌ Không tìm thấy element để click", null)
                false
            }

        } catch (e: Exception) {
            logError("❌ Lỗi khi click element nâng cao", e)
            false
        }
    }

    /**
     * Nhập text vào element thông minh với nhiều tiêu chí
     */
    fun inputTextToElementAdvanced(
        text: String,
        targetText: String? = null,
        contentDescription: String? = null,
        className: String? = null,
        resourceId: String? = null,
        exactMatch: Boolean = true,
        editableOnly: Boolean = true
    ): Boolean {
        return try {
            val element = findElementAdvanced(
                text = targetText,
                contentDescription = contentDescription,
                className = className,
                resourceId = resourceId,
                exactMatch = exactMatch,
                clickableOnly = false,
                editableOnly = editableOnly
            )

            if (element != null) {
                logInfo("📝 Nhập text '$text' vào element nâng cao...")
                // Sử dụng setTextToNode trực tiếp
                val inputResult = try {
                    element.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_FOCUS)
                    element.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLEAR_SELECTION)
                    element.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, android.os.Bundle().apply {
                        putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                    })
                } catch (e: Exception) {
                    logError("❌ Lỗi khi nhập text vào element", e)
                    false
                }
                
                if (inputResult) {
                    logInfo("✅ Nhập text vào element nâng cao thành công!")
                } else {
                    logError("❌ Nhập text vào element nâng cao thất bại", null)
                }
                inputResult
            } else {
                logError("❌ Không tìm thấy element để nhập text", null)
                false
            }

        } catch (e: Exception) {
            logError("❌ Lỗi khi nhập text vào element nâng cao", e)
            false
        }
    }

    /**
     * Log thông tin chi tiết của element
     */
    private fun logElementInfo(element: android.view.accessibility.AccessibilityNodeInfo) {
        try {
            val bounds = android.graphics.Rect()
            element.getBoundsInScreen(bounds)
            
            logInfo("📋 Thông tin element:")
            logInfo("  - Class: ${element.className}")
            logInfo("  - Text: ${element.text}")
            logInfo("  - Content Description: ${element.contentDescription}")
            logInfo("  - Resource ID: ${element.viewIdResourceName}")
            logInfo("  - Bounds: $bounds")
            logInfo("  - Clickable: ${element.isClickable}")
            logInfo("  - Editable: ${element.isEditable}")
            logInfo("  - Visible: ${element.isVisibleToUser}")
        } catch (e: Exception) {
            logError("❌ Lỗi khi log thông tin element", e)
        }
    }

    /**
     * Tìm element gần tọa độ và click
     */
    fun clickElementNearCoordinates(x: Int, y: Int, maxDistance: Int = 100): Boolean {
        val element = elementInteraction.findElementNearCoordinates(x, y, maxDistance)
        return if (element != null) {
            logInfo("Click vào element gần tọa độ ($x, $y)")
            interaction.clickNode(element)
        } else {
            logError("Không tìm thấy element gần tọa độ ($x, $y)", null)
            false
        }
    }

    /**
     * Kiểm tra element có tồn tại với nhiều tiêu chí
     */
    fun checkElementExists(
        text: String? = null,
        resourceId: String? = null,
        className: String? = null,
        contentDescription: String? = null
    ): Boolean {
        return elementInteraction.isElementExists(text, resourceId, className)
    }

    /**
     * Lấy thông tin chi tiết của element
     */
    fun getElementInfo(text: String? = null, resourceId: String? = null): String? {
        val element = elementInteraction.findElementByMultipleCriteria(text, resourceId)
        return if (element != null) {
            val bounds = elementInteraction.getElementBounds(element)
            val isVisible = elementInteraction.isElementVisible(element)
            val isEnabled = elementInteraction.isElementEnabled(element)
            val isClickable = elementInteraction.isElementClickable(element)
            
            "Element Info: bounds=$bounds, visible=$isVisible, enabled=$isEnabled, clickable=$isClickable"
        } else {
            null
        }
    }

    /**
     * Tìm tất cả elements với text và log thông tin
     */
    fun logAllElementsWithText(text: String) {
        val elements = elementInteraction.findAllElementsByText(text)
        logInfo("Tìm thấy ${elements.size} elements với text '$text'")
        
        elements.forEachIndexed { index, element ->
            val bounds = elementInteraction.getElementBounds(element)
            val isVisible = elementInteraction.isElementVisible(element)
            val isClickable = elementInteraction.isElementClickable(element)
            
            logInfo("Element $index: bounds=$bounds, visible=$isVisible, clickable=$isClickable")
        }
    }

    /**
     * Tìm và click tất cả elements có cùng content description
     */
    fun clickAllElementsByContentDescription(contentDescription: String): Boolean {
        return try {
            logInfo("🔍 Tìm tất cả elements với content description: '$contentDescription'")
            
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("❌ Không tìm thấy root node", null)
                return false
            }
            
            val matchingElements = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
            findAllElementsByDescription(rootNode, contentDescription, matchingElements)
            
            logInfo("🔍 Tìm thấy ${matchingElements.size} elements với content description: '$contentDescription'")
            
            if (matchingElements.isEmpty()) {
                logError("❌ Không tìm thấy elements nào với content description: '$contentDescription'", null)
                return false
            }
            
            // Click tất cả elements tìm thấy
            var successCount = 0
            matchingElements.forEachIndexed { index, element ->
                try {
                    logInfo("🖱️ Click element ${index + 1}/${matchingElements.size}")
                    
                    val clickResult = element.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    if (clickResult) {
                        successCount++
                        logInfo("✅ Click element ${index + 1} thành công")
                    } else {
                        logError("❌ Click element ${index + 1} thất bại", null)
                    }
                    
                    // Delay nhỏ giữa các clicks
                    Thread.sleep(500)
                    
                } catch (e: Exception) {
                    logError("❌ Lỗi khi click element ${index + 1}", e)
                }
            }
            
            val result = successCount == matchingElements.size
            logInfo("📊 Kết quả: $successCount/${matchingElements.size} elements được click thành công")
            
            result
            
        } catch (e: Exception) {
            logError("❌ Lỗi khi click tất cả elements theo content description", e)
            false
        }
    }
    
    /**
     * Tìm tất cả elements có content description phù hợp
     */
    private fun findAllElementsByDescription(
        node: android.view.accessibility.AccessibilityNodeInfo,
        targetDescription: String,
        result: MutableList<android.view.accessibility.AccessibilityNodeInfo>
    ) {
        try {
            // Kiểm tra node hiện tại
            if (node.contentDescription?.toString()?.contains(targetDescription, ignoreCase = true) == true) {
                result.add(node)
            }
            
            // Duyệt qua các node con
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    findAllElementsByDescription(child, targetDescription, result)
                    child.recycle()
                }
            }
        } catch (e: Exception) {
            logError("❌ Lỗi khi tìm elements theo description", e)
        }
    }
    
    /**
     * Tìm và click tất cả elements có cùng text
     */
    fun clickAllElementsByText(text: String): Boolean {
        return try {
            logInfo("🔍 Tìm tất cả elements với text: '$text'")
            
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("❌ Không tìm thấy root node", null)
                return false
            }
            
            val matchingElements = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
            findAllElementsByText(rootNode, text, matchingElements)
            
            logInfo("🔍 Tìm thấy ${matchingElements.size} elements với text: '$text'")
            
            if (matchingElements.isEmpty()) {
                logError("❌ Không tìm thấy elements nào với text: '$text'", null)
                return false
            }
            
            // Click tất cả elements tìm thấy
            var successCount = 0
            matchingElements.forEachIndexed { index, element ->
                try {
                    logInfo("🖱️ Click element ${index + 1}/${matchingElements.size}")
                    
                    val clickResult = element.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    if (clickResult) {
                        successCount++
                        logInfo("✅ Click element ${index + 1} thành công")
                    } else {
                        logError("❌ Click element ${index + 1} thất bại", null)
                    }
                    
                    // Delay nhỏ giữa các clicks
                    Thread.sleep(500)
                    
                } catch (e: Exception) {
                    logError("❌ Lỗi khi click element ${index + 1}", e)
                }
            }
            
            val result = successCount == matchingElements.size
            logInfo("📊 Kết quả: $successCount/${matchingElements.size} elements được click thành công")
            
            result
            
        } catch (e: Exception) {
            logError("❌ Lỗi khi click tất cả elements theo text", e)
            false
        }
    }
    
    /**
     * Tìm tất cả elements có text phù hợp
     */
    private fun findAllElementsByText(
        node: android.view.accessibility.AccessibilityNodeInfo,
        targetText: String,
        result: MutableList<android.view.accessibility.AccessibilityNodeInfo>
    ) {
        try {
            // Kiểm tra node hiện tại
            if (node.text?.toString()?.contains(targetText, ignoreCase = true) == true) {
                result.add(node)
            }
            
            // Duyệt qua các node con
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    findAllElementsByText(child, targetText, result)
                    child.recycle()
                }
            }
        } catch (e: Exception) {
            logError("❌ Lỗi khi tìm elements theo text", e)
        }
    }
    
    /**
     * Tìm và click tất cả elements có cùng class name
     */
    fun clickAllElementsByClassName(className: String): Boolean {
        return try {
            logInfo("🔍 Tìm tất cả elements với class name: '$className'")
            
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("❌ Không tìm thấy root node", null)
                return false
            }
            
            val matchingElements = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
            findAllElementsByClassName(rootNode, className, matchingElements)
            
            logInfo("🔍 Tìm thấy ${matchingElements.size} elements với class name: '$className'")
            
            if (matchingElements.isEmpty()) {
                logError("❌ Không tìm thấy elements nào với class name: '$className'", null)
                return false
            }
            
            // Click tất cả elements tìm thấy
            var successCount = 0
            matchingElements.forEachIndexed { index, element ->
                try {
                    logInfo("🖱️ Click element ${index + 1}/${matchingElements.size}")
                    
                    val clickResult = element.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    if (clickResult) {
                        successCount++
                        logInfo("✅ Click element ${index + 1} thành công")
                    } else {
                        logError("❌ Click element ${index + 1} thất bại", null)
                    }
                    
                    // Delay nhỏ giữa các clicks
                    Thread.sleep(500)
                    
                } catch (e: Exception) {
                    logError("❌ Lỗi khi click element ${index + 1}", e)
                }
            }
            
            val result = successCount == matchingElements.size
            logInfo("📊 Kết quả: $successCount/${matchingElements.size} elements được click thành công")
            
            result
            
        } catch (e: Exception) {
            logError("❌ Lỗi khi click tất cả elements theo class name", e)
            false
        }
    }
    
    /**
     * Tìm tất cả elements có class name phù hợp
     */
    private fun findAllElementsByClassName(
        node: android.view.accessibility.AccessibilityNodeInfo,
        targetClassName: String,
        result: MutableList<android.view.accessibility.AccessibilityNodeInfo>
    ) {
        try {
            // Kiểm tra node hiện tại
            if (node.className?.toString()?.contains(targetClassName, ignoreCase = true) == true) {
                result.add(node)
            }
            
            // Duyệt qua các node con
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    findAllElementsByClassName(child, targetClassName, result)
                    child.recycle()
                }
            }
        } catch (e: Exception) {
            logError("❌ Lỗi khi tìm elements theo class name", e)
        }
    }

    /**
     * Tìm và click element theo content description
     */
    fun clickElementByContentDescription(contentDescription: String): Boolean {
        val element = elementInteraction.findElementByContentDescription(contentDescription)
        return if (element != null) {
            logInfo("Click vào element với content description: '$contentDescription'")
            interaction.clickNode(element)
        } else {
            logError("Không tìm thấy element với content description: '$contentDescription'", null)
            false
        }
    }

    /**
     * Tìm và click tất cả elements theo content description với class name cụ thể
     */
    fun clickAllElementsByContentDescriptionWithClass(contentDescription: String, className: String): Boolean {
        return try {
            logInfo("🔍 Tìm tất cả elements với content description: '$contentDescription' và class: '$className'")
            
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("❌ Không tìm thấy root node", null)
                return false
            }
            
            val matchingElements = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
            findAllElementsByDescriptionAndClass(rootNode, contentDescription, className, matchingElements)
            
            logInfo("🔍 Tìm thấy ${matchingElements.size} elements với content description: '$contentDescription' và class: '$className'")
            
            if (matchingElements.isEmpty()) {
                logError("❌ Không tìm thấy elements nào với content description: '$contentDescription' và class: '$className'", null)
                return false
            }
            
            // Click tất cả elements tìm thấy
            var successCount = 0
            matchingElements.forEachIndexed { index, element ->
                try {
                    logInfo("🖱️ Click element ${index + 1}/${matchingElements.size}")
                    
                    val clickResult = element.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    if (clickResult) {
                        successCount++
                        logInfo("✅ Click element ${index + 1} thành công")
                    } else {
                        logError("❌ Click element ${index + 1} thất bại", null)
                    }
                    
                    // Delay nhỏ giữa các clicks
                    Thread.sleep(500)
                    
                } catch (e: Exception) {
                    logError("❌ Lỗi khi click element ${index + 1}", e)
                }
            }
            
            val result = successCount == matchingElements.size
            logInfo("📊 Kết quả: $successCount/${matchingElements.size} elements được click thành công")
            
            result
            
        } catch (e: Exception) {
            logError("❌ Lỗi khi click tất cả elements theo content description và class", e)
            false
        }
    }
    
    /**
     * Tìm tất cả elements có content description và class name phù hợp
     */
    private fun findAllElementsByDescriptionAndClass(
        node: android.view.accessibility.AccessibilityNodeInfo,
        targetDescription: String,
        targetClassName: String,
        result: MutableList<android.view.accessibility.AccessibilityNodeInfo>
    ) {
        try {
            // Kiểm tra node hiện tại
            val nodeContentDesc = node.contentDescription?.toString() ?: ""
            val nodeClassName = node.className?.toString() ?: ""
            
            if (nodeContentDesc.contains(targetDescription, ignoreCase = true) && 
                nodeClassName.contains(targetClassName, ignoreCase = true) &&
                node.isClickable) { // Chỉ lấy elements có thể click được
                result.add(node)
            }
            
            // Duyệt qua các node con
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    findAllElementsByDescriptionAndClass(child, targetDescription, targetClassName, result)
                    child.recycle()
                }
            }
        } catch (e: Exception) {
            logError("❌ Lỗi khi tìm elements theo description và class", e)
        }
    }

    /**
     * Đếm số elements khớp content description và class name (hỗ trợ exact/contains).
     */
    fun countElementsByDescriptionAndClass(
        targetDescription: String,
        targetClassName: String,
        exactMatch: Boolean = true
    ): Int {
        return try {
            val rootNode = service.rootInActiveWindow ?: return 0
            val count = countByDescAndClassRecursive(rootNode, targetDescription, targetClassName, exactMatch)
            rootNode.recycle()
            count
        } catch (_: Exception) { 0 }
    }

    private fun countByDescAndClassRecursive(
        node: android.view.accessibility.AccessibilityNodeInfo,
        targetDescription: String,
        targetClassName: String,
        exactMatch: Boolean
    ): Int {
        var total = 0
        try {
            val nodeContentDesc = node.contentDescription?.toString() ?: ""
            val nodeClassName = node.className?.toString() ?: ""

            val descOk = if (exactMatch) nodeContentDesc.equals(targetDescription, true)
            else nodeContentDesc.contains(targetDescription, true)
            val classOk = if (exactMatch) nodeClassName.equals(targetClassName, true)
            else nodeClassName.contains(targetClassName, true)

            if (descOk && classOk) total++
        } catch (_: Exception) {}
        finally {
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    total += countByDescAndClassRecursive(child, targetDescription, targetClassName, exactMatch)
                    child.recycle()
                }
            }
        }
        return total
    }

    /**
     * Tìm và click element theo class name
     */
    fun clickElementByClassName(className: String): Boolean {
        val element = elementInteraction.findElementByClassName(className)
        return if (element != null) {
            logInfo("Click vào element với class name: '$className'")
            interaction.clickNode(element)
        } else {
            logError("Không tìm thấy element với class name: '$className'", null)
            false
        }
    }

    /**
     * Tìm và click element theo resource ID
     */
    fun clickElementByResourceId(resourceId: String): Boolean {
        val element = elementInteraction.findElementByResourceId(resourceId)
        return if (element != null) {
            logInfo("Click vào element với resource ID: '$resourceId'")
            interaction.clickNode(element)
        } else {
            logError("Không tìm thấy element với resource ID: '$resourceId'", null)
            false
        }
    }

    /**
     * Click vào composer "Write something…" theo content description (desc-only)
     * - Hỗ trợ cả “…” (unicode ellipsis) và "..." (3 dấu chấm)
     * - Ưu tiên element clickable; fallback: tìm non-clickable rồi click theo tọa độ trung tâm
     */
    fun clickWriteSomethingByDesc(): Boolean {
        return try {
            val variants = listOf(
                "Write something…",
                "Write something..."
            )

            // 1) Tìm theo content-desc bằng elementInteraction (không dùng advanced)
            variants.forEach { v ->
                val el = elementInteraction.findElementByContentDescription(v)
                if (el != null) {
                    logInfo("🖱️ Thấy composer desc='$v' (clickable=${el.isClickable})")
                    if (el.isClickable) {
                        val ok = interaction.clickNode(el)
                        if (ok) return true
                    }
                    // Fallback: click tọa độ trung tâm của node
                    val bounds = android.graphics.Rect()
                    el.getBoundsInScreen(bounds)
                    val cx = bounds.centerX()
                    val cy = bounds.centerY()
                    logInfo("📍 Fallback click tọa độ composer tại ($cx,$cy)")
                    val ok = clickAtCoordinates(cx, cy)
                    if (ok) return true
                }
            }

            logError("Không tìm thấy composer 'Write something…' theo desc", null)
            false
        } catch (e: Exception) {
            logError("Lỗi click composer theo desc", e)
            false
        }
    }

    /**
     * Tìm và click element theo exact text
     */
    fun clickElementByExactText(text: String): Boolean {
        val element = elementInteraction.findElementByExactText(text)
        return if (element != null) {
            logInfo("Click vào element với exact text: '$text'")
            interaction.clickNode(element)
        } else {
            logError("Không tìm thấy element với exact text: '$text'", null)
            false
        }
    }

    /**
     * Kiểm tra element có tồn tại theo content description
     */
    fun isElementExistsByContentDescription(contentDescription: String): Boolean {
        val element = elementInteraction.findElementByContentDescription(contentDescription)
        val exists = element != null
        logInfo("Element với content description '$contentDescription' exists: $exists")
        return exists
    }

    /**
     * Kiểm tra element có tồn tại theo class name
     */
    fun isElementExistsByClassName(className: String): Boolean {
        val element = elementInteraction.findElementByClassName(className)
        val exists = element != null
        logInfo("Element với class name '$className' exists: $exists")
        return exists
    }

    /**
     * Kiểm tra element có tồn tại theo resource ID
     */
    fun isElementExistsByResourceId(resourceId: String): Boolean {
        val element = elementInteraction.findElementByResourceId(resourceId)
        val exists = element != null
        logInfo("Element với resource ID '$resourceId' exists: $exists")
        return exists
    }

    /**
     * Kiểm tra element có tồn tại theo exact text
     */
    fun isElementExistsByExactText(text: String): Boolean {
        val element = elementInteraction.findElementByExactText(text)
        val exists = element != null
        logInfo("Element với exact text '$text' exists: $exists")
        return exists
    }

    /**
     * Lấy thông tin element theo content description
     */
    fun getElementInfoByContentDescription(contentDescription: String): String? {
        val element = elementInteraction.findElementByContentDescription(contentDescription)
        return if (element != null) {
            val bounds = elementInteraction.getElementBounds(element)
            val isVisible = elementInteraction.isElementVisible(element)
            val isEnabled = elementInteraction.isElementEnabled(element)
            val isClickable = elementInteraction.isElementClickable(element)
            
            "Element Info (content-desc='$contentDescription'): bounds=$bounds, visible=$isVisible, enabled=$isEnabled, clickable=$isClickable"
        } else {
            null
        }
    }

    /**
     * Lấy thông tin element theo class name
     */
    fun getElementInfoByClassName(className: String): String? {
        val element = elementInteraction.findElementByClassName(className)
        return if (element != null) {
            val bounds = elementInteraction.getElementBounds(element)
            val isVisible = elementInteraction.isElementVisible(element)
            val isEnabled = elementInteraction.isElementEnabled(element)
            val isClickable = elementInteraction.isElementClickable(element)
            
            "Element Info (class='$className'): bounds=$bounds, visible=$isVisible, enabled=$isEnabled, clickable=$isClickable"
        } else {
            null
        }
    }

    /**
     * Lấy thông tin element theo resource ID
     */
    fun getElementInfoByResourceId(resourceId: String): String? {
        val element = elementInteraction.findElementByResourceId(resourceId)
        return if (element != null) {
            val bounds = elementInteraction.getElementBounds(element)
            val isVisible = elementInteraction.isElementVisible(element)
            val isEnabled = elementInteraction.isElementEnabled(element)
            val isClickable = elementInteraction.isElementClickable(element)
            
            "Element Info (resource-id='$resourceId'): bounds=$bounds, visible=$isVisible, enabled=$isEnabled, clickable=$isClickable"
        } else {
            null
        }
    }

    /**
     * Lấy thông tin element theo exact text
     */
    fun getElementInfoByExactText(text: String): String? {
        val element = elementInteraction.findElementByExactText(text)
        return if (element != null) {
            val bounds = elementInteraction.getElementBounds(element)
            val isVisible = elementInteraction.isElementVisible(element)
            val isEnabled = elementInteraction.isElementEnabled(element)
            val isClickable = elementInteraction.isElementClickable(element)
            
            "Element Info (text='$text'): bounds=$bounds, visible=$isVisible, enabled=$isEnabled, clickable=$isClickable"
        } else {
            null
        }
    }

    /**
     * Tìm tất cả elements theo content description và log thông tin
     */
    fun logAllElementsByContentDescription(contentDescription: String) {
        val elements = elementInteraction.findAllElementsByMultipleCriteria(contentDescription = contentDescription)
        logInfo("Tìm thấy ${elements.size} elements với content description '$contentDescription'")
        
        elements.forEachIndexed { index, element ->
            val bounds = elementInteraction.getElementBounds(element)
            val isVisible = elementInteraction.isElementVisible(element)
            val isClickable = elementInteraction.isElementClickable(element)
            
            logInfo("Element $index: bounds=$bounds, visible=$isVisible, clickable=$isClickable")
        }
    }

    /**
     * Tìm tất cả elements theo class name và log thông tin
     */
    fun logAllElementsByClassName(className: String) {
        val elements = elementInteraction.findAllElementsByMultipleCriteria(className = className)
        logInfo("Tìm thấy ${elements.size} elements với class name '$className'")
        
        elements.forEachIndexed { index, element ->
            val bounds = elementInteraction.getElementBounds(element)
            val isVisible = elementInteraction.isElementVisible(element)
            val isClickable = elementInteraction.isElementClickable(element)
            
            logInfo("Element $index: bounds=$bounds, visible=$isVisible, clickable=$isClickable")
        }
    }

    /**
     * Tìm tất cả elements theo resource ID và log thông tin
     */
    fun logAllElementsByResourceId(resourceId: String) {
        val elements = elementInteraction.findAllElementsByMultipleCriteria(resourceId = resourceId)
        logInfo("Tìm thấy ${elements.size} elements với resource ID '$resourceId'")
        
        elements.forEachIndexed { index, element ->
            val bounds = elementInteraction.getElementBounds(element)
            val isVisible = elementInteraction.isElementVisible(element)
            val isClickable = elementInteraction.isElementClickable(element)
            
            logInfo("Element $index: bounds=$bounds, visible=$isVisible, clickable=$isClickable")
        }
    }

    /**
     * Click element với validation sau khi click
     */
    fun clickElementWithValidationByContentDescription(
        contentDescription: String,
        validateAfterClick: (() -> Boolean)? = null
    ): Boolean {
        val element = elementInteraction.findElementByContentDescription(contentDescription)
        if (element == null) {
            logError("Không tìm thấy element với content description: '$contentDescription'", null)
            return false
        }
        
        if (!element.isClickable) {
            logError("Element với content description '$contentDescription' không thể click được", null)
            return false
        }
        
        logInfo("Click vào element với content description: '$contentDescription'")
        val clickResult = interaction.clickNode(element)
        
        if (clickResult && validateAfterClick != null) {
            Thread.sleep(500) // Wait for UI update
            val validationResult = validateAfterClick()
            logInfo("Validation sau click (content-desc='$contentDescription'): $validationResult")
            return validationResult
        }
        
        return clickResult
    }

    /**
     * Click element với validation sau khi click
     */
    fun clickElementWithValidationByClassName(
        className: String,
        validateAfterClick: (() -> Boolean)? = null
    ): Boolean {
        val element = elementInteraction.findElementByClassName(className)
        if (element == null) {
            logError("Không tìm thấy element với class name: '$className'", null)
            return false
        }
        
        if (!element.isClickable) {
            logError("Element với class name '$className' không thể click được", null)
            return false
        }
        
        logInfo("Click vào element với class name: '$className'")
        val clickResult = interaction.clickNode(element)
        
        if (clickResult && validateAfterClick != null) {
            Thread.sleep(500) // Wait for UI update
            val validationResult = validateAfterClick()
            logInfo("Validation sau click (class='$className'): $validationResult")
            return validationResult
        }
        
        return clickResult
    }

    // ========== HOME NAVIGATION METHODS ==========

    /**
     * Back về trang chủ Facebook bằng cách tìm và click nút Home
     * Nếu không tìm được nút Home, sẽ ấn nút Back cho đến khi tìm được
     */
    suspend fun backToHome(): Boolean {
        return backToHomeWithRetry(maxRetries = 3)
    }

    /**
     * Back về trang chủ Facebook với giới hạn số lần thử
     * @param maxRetries Số lần thử tối đa (mặc định 3)
     */
    suspend fun backToHomeWithRetry(maxRetries: Int = 3): Boolean {
        logInfo("🏠 Bắt đầu back về trang chủ Facebook (tối đa $maxRetries lần thử)...")
        
        return try {
            val homeButtonDesc6 = "Home, tab 1 of 6"
            val homeButtonDesc5 = "Home, tab 1 of 5"
            var retryCount = 0
            
            while (retryCount < maxRetries) {
                logInfo("🔍 Lần thử ${retryCount + 1}/$maxRetries: Tìm nút Home với content description: '$homeButtonDesc6' hoặc '$homeButtonDesc5'")
                
                // Kiểm tra xem đã ở trang chủ chưa
                if (isElementExistsByContentDescription(homeButtonDesc6) || isElementExistsByContentDescription(homeButtonDesc5)) {
                    logInfo("✅ Đã ở trang chủ Facebook")
                    return true
                }
                
                // Tìm nút Home theo content description
                val homeElement = elementInteraction.findElementByContentDescription(homeButtonDesc6) 
                    ?: elementInteraction.findElementByContentDescription(homeButtonDesc5)
                if (homeElement != null) {
                    logInfo("✅ Tìm thấy nút Home")
                    
                    // Kiểm tra element có thể click được không
                    if (!homeElement.isClickable) {
                        logError("❌ Nút Home không thể click được", null)
                        return false
                    }
                    
                    // Click vào nút Home
                    logInfo("🖱️ Click vào nút Home...")
                    val clickResult = interaction.clickNode(homeElement)
                    
                    if (clickResult) {
                        logInfo("✅ Click nút Home thành công!")
                        delay(2000) // Đợi UI cập nhật
                        
                        // Kiểm tra lại xem đã về trang chủ chưa
                        if (isElementExistsByContentDescription(homeButtonDesc6) || isElementExistsByContentDescription(homeButtonDesc5)) {
                            logInfo("✅ Đã về trang chủ Facebook thành công!")
                            return true
                        } else {
                            logError("❌ Click nút Home nhưng chưa về trang chủ", null)
                            return false
                        }
                    } else {
                        logError("❌ Click nút Home thất bại", null)
                        return false
                    }
                }
                
                // Fallback: Thử tìm theo text "Home"
                logInfo("🔄 Thử tìm nút Home theo text 'Home'...")
                val homeByText = elementInteraction.findElementByExactText("Home")
                if (homeByText != null && homeByText.isClickable) {
                    logInfo("✅ Tìm thấy nút Home theo text")
                    val clickResult = interaction.clickNode(homeByText)
                    if (clickResult) {
                        logInfo("✅ Click nút Home theo text thành công!")
                        delay(2000)
                        return true
                    }
                }
                
                // Fallback: Thử tìm theo partial text
                logInfo("🔄 Thử tìm nút Home theo partial text...")
                val homeByPartial = elementInteraction.findElementByPartialText("Home")
                if (homeByPartial != null && homeByPartial.isClickable) {
                    logInfo("✅ Tìm thấy nút Home theo partial text")
                    val clickResult = interaction.clickNode(homeByPartial)
                    if (clickResult) {
                        logInfo("✅ Click nút Home theo partial text thành công!")
                        delay(2000)
                        return true
                    }
                }
                
                // Không tìm thấy nút Home, ấn nút Back
                logInfo("❌ Không tìm thấy nút Home, ấn nút Back lần ${retryCount + 1}...")
                val backResult = service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                
                if (backResult) {
                    logInfo("✅ Ấn nút Back thành công!")
                    delay(1000) // Đợi UI cập nhật
                    retryCount++
                } else {
                    logError("❌ Không thể ấn nút Back", null)
                    retryCount++ // Tăng retry count ngay cả khi back thất bại
                }
            }
            
            logError("❌ Đã thử $maxRetries lần nhưng vẫn không tìm thấy nút Home", null)
            false
            
        } catch (e: Exception) {
            logError("❌ Lỗi khi back về trang chủ", e)
            false
        }
    }

    /**
     * Kiểm tra xem có đang ở trang chủ Facebook không
     */
    fun isAtHomePage(): Boolean {
        val homeButtonDesc6 = "Home, tab 1 of 6"
        val homeButtonDesc5 = "Home, tab 1 of 5"
        val isAtHome = isElementExistsByContentDescription(homeButtonDesc6) || isElementExistsByContentDescription(homeButtonDesc5)
        
        if (isAtHome) {
            logInfo("✅ Đang ở trang chủ Facebook")
        } else {
            logInfo("❌ Không ở trang chủ Facebook")
        }
        
        return isAtHome
    }

    /**
     * Đợi và kiểm tra trang chủ với timeout
     */
    suspend fun waitForHomePage(timeoutMs: Long = 10000L): Boolean {
        logInfo("⏳ Đợi trang chủ Facebook (timeout: ${timeoutMs}ms)...")
        
        val startTime = System.currentTimeMillis()
        
        while (System.currentTimeMillis() - startTime < timeoutMs) {
            if (isAtHomePage()) {
                logInfo("✅ Đã về trang chủ Facebook!")
                return true
            }
            
            delay(500) // Kiểm tra mỗi 500ms
        }
        
        logError("❌ Timeout khi đợi trang chủ Facebook", null)
        return false
    }

    /**
     * Thực hiện back action để đóng bàn phím hoặc quay lại
     */
    fun performBackAction(): Boolean {
        return try {
            logInfo("🔙 Thực hiện back action...")
            val result = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            if (result) {
                logInfo("✅ Back action thành công")
            } else {
                logError("❌ Back action thất bại", null)
            }
            result
        } catch (e: Exception) {
            logError("❌ Lỗi khi thực hiện back action", e)
            false
        }
    }

    /**
     * Click tại tọa độ x, y
     */
    fun clickAtCoordinates(x: Int, y: Int): Boolean {
        return try {
            logInfo("🖱️ Click tại tọa độ ($x, $y)...")
            val result = service.clickAt(x, y)
            if (result) {
                logInfo("✅ Click tại tọa độ thành công")
            } else {
                logError("❌ Click tại tọa độ thất bại", null)
            }
            result
        } catch (e: Exception) {
            logError("❌ Lỗi khi click tại tọa độ", e)
            false
        }
    }

    // ========== XPATH METHODS ==========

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

        logInfo("Bắt đầu tìm kiếm theo XPath: $xpath với timeout $timeoutMillis ms")

        do {
            // Lấy root node trong mỗi lần lặp để đảm bảo nhận được cây UI mới nhất
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("Không thể tìm theo XPath: root node là null. Thử lại...", null)
                Thread.sleep(500) // Chờ một chút trước khi thử lại
                elapsedTime = System.currentTimeMillis() - startTime
                continue
            }

            val resultNode = parseAndTraverseXPath(rootNode, xpath)

            if (resultNode != null) {
                logInfo("Đã tìm thấy node với XPath: $xpath")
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

        logInfo("Không tìm thấy node nào với XPath: $xpath sau khi chờ $timeoutMillis ms.")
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
            logInfo("Đang click vào node từ XPath: $xpath")
            val result = interaction.clickNode(nodeToClick)
            if (!result) {
                logError("Click vào node từ XPath thất bại (hàm clickNode trả về false).", null)
            }
            return result
        } catch (e: Exception) {
            logError("Lỗi khi click node từ XPath: $xpath", e)
            return false
        } finally {
            try {
                nodeToClick.recycle()
            } catch (e: Exception) {
                logError("Lỗi khi recycle node", e)
            }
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

        // Debug: Log thông tin root node
        logInfo("🔍 Debug XPath: Bắt đầu với root node class: ${startNode.className}")
        logInfo("🔍 Debug XPath: Root node có ${startNode.childCount} children")

        for ((depth, segment) in segments.withIndex()) {
            if (currentNode == null) {
                logError("Duyệt XPath thất bại: node ở độ sâu ${depth - 1} là null.", null)
                return null
            }

            val matcher = pattern.matcher(segment)
            if (!matcher.matches()) {
                logError("Phân tích XPath thất bại: segment '$segment' không hợp lệ.", null)
                if (!isRoot) currentNode?.recycle()
                return null
            }

            val className = matcher.group(1)
            val index = matcher.group(2)?.toIntOrNull() ?: 0

            logInfo("🔍 Debug XPath: Tìm kiếm class '$className' với index $index ở độ sâu $depth")
            logInfo("🔍 Debug XPath: Node hiện tại có ${currentNode.childCount} children")

            val matchingChildren = mutableListOf<AccessibilityNodeInfo>()
            for (i in 0 until currentNode.childCount) {
                val child = currentNode.getChild(i)
                if (child != null) {
                    val childClassName = child.className?.toString() ?: ""
                    val simpleClassName = childClassName.substringAfterLast('.')
                    
                    logInfo("🔍 Debug XPath: Child $i: class='$childClassName', simple='$simpleClassName'")
                    
                    // Cải tiến: Chỉ so sánh với tên lớp đơn giản để khớp chính xác với logic của generator.
                    if (simpleClassName == className) {
                        matchingChildren.add(child)
                        logInfo("🔍 Debug XPath: ✅ Khớp với child $i")
                    } else {
                        child.recycle()
                    }
                }
            }
            
            logInfo("🔍 Debug XPath: Tìm thấy ${matchingChildren.size} children khớp với class '$className'")
            
            if (!isRoot) {
                currentNode.recycle()
            }

            if (index >= matchingChildren.size) {
                logError("Duyệt XPath thất bại: không tìm thấy index $index cho class '$className' ở độ sâu $depth. Chỉ có ${matchingChildren.size} node khớp.", null)
                
                // Debug: Log tất cả children để hiểu cấu trúc
                logInfo("🔍 Debug XPath: Danh sách tất cả children ở độ sâu $depth:")
                val childCount = currentNode?.childCount ?: 0
                for (i in 0 until childCount) {
                    val child = currentNode?.getChild(i)
                    if (child != null) {
                        val childClassName = child.className?.toString() ?: ""
                        val simpleClassName = childClassName.substringAfterLast('.')
                        logInfo("🔍 Debug XPath:   Child $i: class='$childClassName', simple='$simpleClassName'")
                        child.recycle()
                    }
                }
                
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

        logInfo("Bắt đầu tìm kiếm theo XPath tương đối: $relativeXpath với timeout $timeoutMillis ms")

        do {
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("Không thể tìm theo XPath tương đối: root node là null. Thử lại...", null)
                Thread.sleep(500)
                elapsedTime = System.currentTimeMillis() - startTime
                continue
            }

            // Gọi hàm tìm kiếm đệ quy
            val resultNode = findAndTraverseRelativePath(rootNode, relativeXpath)

            if (resultNode != null) {
                logInfo("Đã tìm thấy node với XPath tương đối: $relativeXpath")
                // Không recycle rootNode vì resultNode có thể là con của nó
                return resultNode
            }

            rootNode.recycle()

            elapsedTime = System.currentTimeMillis() - startTime
            if (elapsedTime < timeoutMillis) {
                Thread.sleep(500)
            }
        } while (elapsedTime < timeoutMillis)

        logInfo("Không tìm thấy node nào với XPath tương đối: $relativeXpath sau khi chờ $timeoutMillis ms")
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
        logInfo("nodeToClick: $nodeToClick")
        
        if (nodeToClick == null) {
            logError("lỗi không click được", null)
            return false
        }

        try {
            logInfo("Đang click vào node từ XPath tương đối: $relativeXpath")
            val result = interaction.clickNode(nodeToClick)
            if (!result) {
                logError("Click vào node từ XPath tương đối thất bại.", null)
            }
            return result
        } catch (e: Exception) {
            logError("Lỗi khi click node từ XPath tương đối: $relativeXpath", e)
            return false
        } finally {
            try {
                nodeToClick.recycle()
            } catch (e: Exception) {
                logError("Lỗi khi recycle node", e)
            }
        }
    }

    /**
     * Tìm node bằng XPath với phương pháp tìm từ con lên cha (Bottom-up search)
     * Phương pháp này sẽ tìm kiếm từ các node lá (leaf nodes) lên cha
     * 
     * @param xpath Biểu thức XPath cần tìm
     * @param timeoutMillis Thời gian timeout
     * @return AccessibilityNodeInfo nếu tìm thấy, null nếu không
     */
    fun findNodeByXPathBottomUp(xpath: String, timeoutMillis: Long = 5000L): AccessibilityNodeInfo? {
        val startTime = System.currentTimeMillis()
        var elapsedTime: Long

        logInfo("🔍 Bắt đầu tìm kiếm XPath từ con lên cha: $xpath với timeout $timeoutMillis ms")

        do {
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("Không thể tìm theo XPath bottom-up: root node là null. Thử lại...", null)
                Thread.sleep(500)
                elapsedTime = System.currentTimeMillis() - startTime
                continue
            }

            // Tìm kiếm từ con lên cha
            val resultNode = findNodeBottomUp(rootNode, xpath)

            if (resultNode != null) {
                logInfo("✅ Đã tìm thấy node với XPath bottom-up: $xpath")
                return resultNode
            }

            rootNode.recycle()

            elapsedTime = System.currentTimeMillis() - startTime
            if (elapsedTime < timeoutMillis) {
                Thread.sleep(500)
            }
        } while (elapsedTime < timeoutMillis)

        logInfo("❌ Không tìm thấy node nào với XPath bottom-up: $xpath sau khi chờ $timeoutMillis ms")
        return null
    }

    /**
     * Tìm kiếm từ con lên cha với XPath
     */
    private fun findNodeBottomUp(startNode: AccessibilityNodeInfo, xpath: String): AccessibilityNodeInfo? {
        // Lấy tất cả nodes trong cây
        val allNodes = getAllNodesInTree(startNode)
        
        // Tìm kiếm từ các node lá lên
        for (node in allNodes) {
            try {
                // Thử tìm kiếm từ node hiện tại lên cha
                val result = findNodeFromCurrentUp(node, xpath)
                if (result != null) {
                    // Recycle các node không cần thiết
                    allNodes.filter { it != result }.forEach { it.recycle() }
                    return result
                }
            } catch (e: Exception) {
                logError("Lỗi khi tìm kiếm từ node: ${node.className}", e)
            }
        }
        
        // Recycle tất cả nodes
        allNodes.forEach { it.recycle() }
        return null
    }

    /**
     * Tìm kiếm từ node hiện tại lên cha theo XPath
     */
    private fun findNodeFromCurrentUp(currentNode: AccessibilityNodeInfo, xpath: String): AccessibilityNodeInfo? {
        val segments = xpath.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null

        // Bắt đầu từ node hiện tại
        var node: AccessibilityNodeInfo? = currentNode
        val path = mutableListOf<AccessibilityNodeInfo>()

        // Xây dựng đường dẫn từ node hiện tại lên root
        while (node != null) {
            path.add(node)
            node = node.parent
        }

        // Tìm kiếm ngược từ cuối path
        for (i in path.size - 1 downTo 0) {
            val startNode = path[i]
            try {
                val result = parseAndTraverseXPath(startNode, xpath)
                if (result != null) {
                    // Recycle các node trong path trừ result
                    path.filter { it != result }.forEach { it.recycle() }
                    return result
                }
            } catch (e: Exception) {
                logError("Lỗi khi parse XPath từ node: ${startNode.className}", e)
            }
        }

        // Recycle path
        path.forEach { it.recycle() }
        return null
    }

    /**
     * Lấy tất cả nodes trong cây UI
     */
    private fun getAllNodesInTree(rootNode: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val allNodes = mutableListOf<AccessibilityNodeInfo>()
        
        fun traverseNode(node: AccessibilityNodeInfo) {
            allNodes.add(AccessibilityNodeInfo.obtain(node))
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    traverseNode(child)
                }
            }
        }
        
        traverseNode(rootNode)
        return allNodes
    }

    /**
     * Tìm kiếm XPath với phương pháp hybrid (kết hợp top-down và bottom-up)
     */
    fun findNodeByXPathHybrid(xpath: String, timeoutMillis: Long = 5000L): AccessibilityNodeInfo? {
        logInfo("🔍 Bắt đầu tìm kiếm XPath hybrid: $xpath")
        
        // Thử phương pháp top-down trước
        val topDownResult = findNodeByXPath(xpath, timeoutMillis / 2)
        if (topDownResult != null) {
            logInfo("✅ Tìm thấy bằng phương pháp top-down")
            return topDownResult
        }
        
        // Nếu không tìm thấy, thử phương pháp bottom-up
        logInfo("🔄 Thử phương pháp bottom-up...")
        val bottomUpResult = findNodeByXPathBottomUp(xpath, timeoutMillis / 2)
        if (bottomUpResult != null) {
            logInfo("✅ Tìm thấy bằng phương pháp bottom-up")
            return bottomUpResult
        }
        
        logInfo("❌ Không tìm thấy bằng cả hai phương pháp")
        return null
    }

    /**
     * Tìm kiếm node dựa trên text content và class name
     * Phương pháp này tìm kiếm từ con lên cha dựa trên nội dung text
     */
    fun findNodeByTextAndClass(text: String, className: String, timeoutMillis: Long = 5000L): AccessibilityNodeInfo? {
        val startTime = System.currentTimeMillis()
        var elapsedTime: Long

        logInfo("🔍 Tìm kiếm node theo text '$text' và class '$className'")

        do {
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("Không thể tìm theo text: root node là null. Thử lại...", null)
                Thread.sleep(500)
                elapsedTime = System.currentTimeMillis() - startTime
                continue
            }

            val resultNode = findNodeByTextAndClassRecursive(rootNode, text, className)

            if (resultNode != null) {
                logInfo("✅ Đã tìm thấy node với text '$text' và class '$className'")
                return resultNode
            }

            rootNode.recycle()

            elapsedTime = System.currentTimeMillis() - startTime
            if (elapsedTime < timeoutMillis) {
                Thread.sleep(500)
            }
        } while (elapsedTime < timeoutMillis)

        logInfo("❌ Không tìm thấy node nào với text '$text' và class '$className' sau khi chờ $timeoutMillis ms")
        return null
    }

    /**
     * Tìm kiếm đệ quy theo text và class
     */
    private fun findNodeByTextAndClassRecursive(node: AccessibilityNodeInfo, text: String, className: String): AccessibilityNodeInfo? {
        // Kiểm tra node hiện tại
        val nodeText = node.text?.toString() ?: ""
        val nodeClassName = node.className?.toString()?.substringAfterLast('.') ?: ""
        
        if (nodeText.contains(text, ignoreCase = true) && nodeClassName.contains(className, ignoreCase = true)) {
            logInfo("✅ Tìm thấy node khớp: text='$nodeText', class='$nodeClassName'")
            return AccessibilityNodeInfo.obtain(node)
        }

        // Tìm kiếm trong các node con
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                val result = findNodeByTextAndClassRecursive(child, text, className)
                if (result != null) {
                    return result
                }
                child.recycle()
            }
        }

        return null
    }

    /**
     * Tìm kiếm node dựa trên text content với fallback methods
     */
    fun findNodeByTextSmart(text: String, timeoutMillis: Long = 5000L): AccessibilityNodeInfo? {
        logInfo("🔍 Tìm kiếm node thông minh theo text: '$text'")
        
        // Thử tìm kiếm trực tiếp theo text
        val directResult = findNodeByTextAndClass(text, "", timeoutMillis / 3)
        if (directResult != null) {
            logInfo("✅ Tìm thấy bằng tìm kiếm trực tiếp")
            return directResult
        }
        
        // Thử tìm kiếm với các class name phổ biến
        val commonClasses = listOf("TextView", "View", "ViewGroup", "LinearLayout", "RelativeLayout")
        for (className in commonClasses) {
            val result = findNodeByTextAndClass(text, className, timeoutMillis / 5)
            if (result != null) {
                logInfo("✅ Tìm thấy với class '$className'")
                return result
            }
        }
        
        logInfo("❌ Không tìm thấy node nào với text '$text'")
        return null
    }

    /**
     * Hàm đệ quy để tìm điểm bắt đầu của một XPath tương đối và duyệt nó.
     */
    private fun findAndTraverseRelativePath(startNode: AccessibilityNodeInfo, relativeXpath: String): AccessibilityNodeInfo? {
        logInfo("🔍 Debug Relative XPath: Tìm kiếm '$relativeXpath' từ node class: ${startNode.className}")
        
        // Cố gắng duyệt từ node hiện tại
        // `parseAndTraverseXPath` sẽ trả về một node mới, hoặc null nếu không khớp
        val foundNode = parseAndTraverseXPath(startNode, relativeXpath)
        if (foundNode != null) {
            logInfo("🔍 Debug Relative XPath: ✅ Tìm thấy node từ startNode")
            // Nếu thành công, trả về node tìm được
            // Không recycle startNode vì nó có thể là node cha của foundNode
            return foundNode
        }

        logInfo("🔍 Debug Relative XPath: Không tìm thấy từ startNode, tìm kiếm trong ${startNode.childCount} children...")

        // Nếu không khớp từ node hiện tại, tìm kiếm ở các node con
        for (i in 0 until startNode.childCount) {
            val child = startNode.getChild(i)
            if (child != null) {
                logInfo("🔍 Debug Relative XPath: Kiểm tra child $i: ${child.className}")
                val result = findAndTraverseRelativePath(child, relativeXpath)
                if (result != null) {
                    logInfo("🔍 Debug Relative XPath: ✅ Tìm thấy node từ child $i")
                    // Nếu tìm thấy ở nhánh con, trả về kết quả
                    child.recycle() // Recycle child vì đã có result
                    return result
                }
                child.recycle()
            }
        }
        
        logInfo("🔍 Debug Relative XPath: ❌ Không tìm thấy node nào")
        return null
    }

    /**
     * Tìm element bằng XPath với tìm kiếm gần đúng (fuzzy matching)
     * Hỗ trợ tìm kiếm không cần khớp 100% chính xác
     * 
     * @param xpath Biểu thức XPath gốc
     * @param fuzzyMatch Cho phép tìm kiếm gần đúng
     * @param timeoutMillis Thời gian timeout
     * @return AccessibilityNodeInfo nếu tìm thấy
     */
    fun findNodeByXPathFuzzy(xpath: String, fuzzyMatch: Boolean = true, timeoutMillis: Long = 7000L): AccessibilityNodeInfo? {
        if (!fuzzyMatch) {
            return findNodeByXPath(xpath, timeoutMillis)
        }

        val startTime = System.currentTimeMillis()
        var elapsedTime: Long

        logInfo("Bắt đầu tìm kiếm theo XPath gần đúng: $xpath với timeout $timeoutMillis ms")

        do {
            val rootNode = service.rootInActiveWindow
            if (rootNode == null) {
                logError("Không thể tìm theo XPath gần đúng: root node là null. Thử lại...", null)
                Thread.sleep(500)
                elapsedTime = System.currentTimeMillis() - startTime
                continue
            }

            val resultNode = parseAndTraverseXPathFuzzy(rootNode, xpath)

            if (resultNode != null) {
                logInfo("Đã tìm thấy node với XPath gần đúng: $xpath")
                return resultNode
            }

            rootNode.recycle()

            elapsedTime = System.currentTimeMillis() - startTime
            if (elapsedTime < timeoutMillis) {
                Thread.sleep(500)
            }
        } while (elapsedTime < timeoutMillis)

        logInfo("Không tìm thấy node nào với XPath gần đúng: $xpath sau khi chờ $timeoutMillis ms.")
        return null
    }

    /**
     * Phân tích cú pháp chuỗi XPath với tìm kiếm gần đúng
     */
    private fun parseAndTraverseXPathFuzzy(startNode: AccessibilityNodeInfo, xpath: String): AccessibilityNodeInfo? {
        val pattern = Pattern.compile("([^/\\[\\]]+)(?:\\[(\\d+)\\])?")

        val segments = xpath.split('/').filter { it.isNotEmpty() }
        
        var currentNode: AccessibilityNodeInfo? = startNode
        var isRoot = true

        for ((depth, segment) in segments.withIndex()) {
            if (currentNode == null) {
                logError("Duyệt XPath gần đúng thất bại: node ở độ sâu ${depth - 1} là null.", null)
                return null
            }

            val matcher = pattern.matcher(segment)
            if (!matcher.matches()) {
                logError("Phân tích XPath gần đúng thất bại: segment '$segment' không hợp lệ.", null)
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
                    val simpleClassName = childClassName.substringAfterLast('.')
                    
                    // Tìm kiếm gần đúng: khớp một phần tên class
                    if (simpleClassName.contains(className, ignoreCase = true) || 
                        className.contains(simpleClassName, ignoreCase = true)) {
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
                logError("Duyệt XPath gần đúng thất bại: không tìm thấy index $index cho class '$className' ở độ sâu $depth. Chỉ có ${matchingChildren.size} node khớp.", null)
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
     * Click element bằng XPath với tìm kiếm gần đúng
     */
    fun clickNodeByXPathFuzzy(xpath: String, fuzzyMatch: Boolean = true, timeoutMillis: Long = 7000L): Boolean {
        val nodeToClick = findNodeByXPathFuzzy(xpath, fuzzyMatch, timeoutMillis)

        if (nodeToClick == null) {
            return false
        }

        try {
            logInfo("Đang click vào node từ XPath gần đúng: $xpath")
            val result = interaction.clickNode(nodeToClick)
            if (!result) {
                logError("Click vào node từ XPath gần đúng thất bại.", null)
            }
            return result
        } catch (e: Exception) {
            logError("Lỗi khi click node từ XPath gần đúng: $xpath", e)
            return false
        } finally {
            try {
                nodeToClick.recycle()
            } catch (e: Exception) {
                logError("Lỗi khi recycle node", e)
            }
        }
    }
}
