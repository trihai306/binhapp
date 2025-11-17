package com.tencongty.autobottiktok.core

import android.accessibilityservice.AccessibilityService
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.GestureDescription
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.websocket.WebSocketManager
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import android.content.Intent
import android.content.res.Resources
import android.graphics.Rect
import android.net.Uri
import android.provider.Settings
import android.util.Log
import com.tencongty.autobottiktok.logger.Logger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.Collections
import java.util.HashSet
import java.util.ArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import java.lang.Math
import android.os.Environment
import android.content.ContentValues
import android.provider.MediaStore
import kotlin.random.Random
import kotlinx.coroutines.withTimeoutOrNull
import java.util.LinkedList
import java.util.regex.Pattern

/**
 * Extensions cho AccessibilityNodeInfo để làm gọn hơn
 */
fun AccessibilityNodeInfo.safeRecycle() {
    try {
        this.recycle()
    } catch (e: Exception) {
        // Ignore exceptions
    }
}

fun AccessibilityNodeInfo.getTextString(): String {
    val textValue = this.text
    return if (textValue != null) textValue.toString() else ""
}

fun AccessibilityNodeInfo.getContentDescString(): String {
    return this.contentDescription?.toString() ?: ""
}

fun AccessibilityNodeInfo.getClassNameString(): String {
    return this.className?.toString() ?: ""
}

fun AccessibilityNodeInfo.getBoundsRect(): android.graphics.Rect {
    val rect = android.graphics.Rect()
    this.getBoundsInScreen(rect)
    return rect
}

/**
 * Lớp cơ sở cung cấp các tương tác với ứng dụng thông qua AccessibilityService
 */
open class BaseAppInteraction(val service: AccessibilityService) {

    companion object {
        private const val LOG_NODE_COLLECTION = false
    }

    // Handler để thực hiện các tác vụ trên UI thread
    private val handler = Handler(Looper.getMainLooper())

    // Cache lưu trữ ánh xạ giữa elementId và thông tin node
    private val elementIdNodeCache = mutableMapOf<String, String>()

    // Danh sách các Runnable đang chạy trên Handler để có thể hủy khi cần
    private val pendingRunnables = Collections.synchronizedList(ArrayList<Runnable>())

    // Mức độ chi tiết của log
    enum class LogLevel {
        ERROR, INFO, DEBUG, VERBOSE
    }

    // Mức độ log hiện tại
    private var currentLogLevel = LogLevel.INFO

    // Ưu tiên tương tác bằng shell (input tap/swipe/text/key)
    private var preferShellInteraction: Boolean = false

    fun setPreferShellInteraction(prefer: Boolean) {
        preferShellInteraction = prefer
        logDebug("preferShellInteraction=$preferShellInteraction")
    }

    // Thời gian timeout mặc định (ms)
    private val DEFAULT_TIMEOUT = 5000L

    // Trạng thái service còn sống hay không
    @Volatile
    private var isServiceAlive = true

    /**
     * Đặt mức độ log
     */
    fun setLogLevel(level: LogLevel) {
        currentLogLevel = level
    }

    /**
     * Ghi log theo mức độ
     */
    private fun logInternal(message: String, level: LogLevel = LogLevel.INFO) {
        if (level.ordinal <= currentLogLevel.ordinal) {
            val prefix = when (level) {
                LogLevel.ERROR -> "ERROR"
                LogLevel.INFO -> "INFO"
                LogLevel.DEBUG -> "DEBUG"
                LogLevel.VERBOSE -> "VERBOSE"
            }
            val formattedMessage = "[$prefix] $message"
            logger?.log(formattedMessage)
            WebSocketManager.sendLog(formattedMessage)
        }
    }

    /**
     * Public log cho lớp khác sử dụng
     */
    fun logInfo(message: String) {
        logInternal(message, LogLevel.INFO)
    }

    /**
     * Log lỗi
     */
    fun logError(message: String, exception: Exception? = null) {
        val errorMessage = if (exception != null) "$message: ${exception.message}" else message
        logInternal(errorMessage, LogLevel.ERROR)
    }

    /**
     * Log debug
     */
    fun logDebug(message: String) {
        logInternal(message, LogLevel.DEBUG)
    }

    /**
     * Theo dõi node để dọn dẹp sau này
     */
    fun trackNode(node: AccessibilityNodeInfo?) {
        if (node != null) {
            trackedNodes.add(node)
        }
    }

    /**
     * Thu hồi node khỏi danh sách theo dõi
     */
    fun untrackNode(node: AccessibilityNodeInfo?) {
        if (node != null) {
            trackedNodes.remove(node)
        }
    }

    /**
     * Thu hồi và recycle node
     */
    fun recycleNode(node: AccessibilityNodeInfo?) {
        if (node != null) {
            untrackNode(node)
            node.safeRecycle()
        }
    }

    /**
     * Thu hồi tất cả các node đang được theo dõi
     */
    fun recycleAllTrackedNodes() {
        logDebug("Recycling ${trackedNodes.size} tracked nodes.")
        val iterator = trackedNodes.iterator()
        while (iterator.hasNext()) {
            val node = iterator.next()
            node.safeRecycle()
            iterator.remove()
        }
    }

    /**
     * Lấy bản sao của node và theo dõi để dọn dẹp
     */
    fun obtainAndTrackNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null

        try {
            val copy = AccessibilityNodeInfo.obtain(node)
            trackNode(copy)
            return copy
        } catch (e: Exception) {
            logError("Lỗi khi tạo bản sao node", e)
            return null
        }
    }

    /**
     * Kiểm tra tính hợp lệ của node
     */
    fun isNodeValid(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false

        try {
            // Thử truy cập thông tin của node để kiểm tra
            val isNull = node.className == null && node.packageName == null
            return !isNull
        } catch (e: Exception) {
            // Node không hợp lệ hoặc đã bị recycle
            return false
        }
    }

    /**
     * Hủy tất cả các tác vụ đang chờ xử lý
     */
    fun cancelAllPendingTasks() {
        synchronized(pendingRunnables) {
            for (runnable in pendingRunnables) {
                handler.removeCallbacks(runnable)
            }
            pendingRunnables.clear()
        }
    }

    /**
     * Đăng ký Runnable để theo dõi
     */
    private fun trackRunnable(runnable: Runnable): Runnable {
        synchronized(pendingRunnables) {
            pendingRunnables.add(runnable)
        }
        return runnable
    }

    /**
     * Hủy đăng ký Runnable
     */
    private fun untrackRunnable(runnable: Runnable) {
        synchronized(pendingRunnables) {
            pendingRunnables.remove(runnable)
        }
    }

    /**
     * Xử lý khi service bị hủy
     */
    fun onServiceDestroyed() {
        isServiceAlive = false
        cancelAllPendingTasks()
        recycleAllTrackedNodes()
    }

    /**
     * Tìm node theo text
     * @return node tìm thấy hoặc null nếu không tìm thấy (tự động theo dõi node trả về để dọn dẹp)
     */
    fun findNodeByText(root: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
        if (root == null) {
            logDebug("Root node is null when finding node by text: $text")
            return null
        }

        if (!isNodeValid(root)) {
            logError("Root node không hợp lệ khi tìm text: $text")
            return null
        }

        try {
            logInfo("Đang tìm node với text: '$text'")
            val nodes = root.findAccessibilityNodeInfosByText(text)
            val result = nodes.firstOrNull()

            if (result != null) {
                val bounds = result.getBoundsRect()
                val className = result.getClassNameString()
                val id = result.viewIdResourceName ?: "null"
                val nodeText = result.getTextString()
                logInfo("Đã tìm thấy node với text '$text'. Chi tiết: bounds=$bounds, class=$className, id=$id, text='$nodeText'")

                // Tạo bản sao và theo dõi node
                val trackedNode = obtainAndTrackNode(result)

                // Recycle tất cả các node không sử dụng
                result.safeRecycle()
                for (i in 1 until nodes.size) {
                    nodes[i].safeRecycle()
                }

                return trackedNode
            } else {
                logInfo("Không tìm thấy node với text '$text'")
                // Cập nhật node gốc để tránh dữ liệu cũ
                try { root.refresh() } catch (_: Exception) {}
                // Recycle tất cả các node không sử dụng
                nodes.forEach { it.safeRecycle() }
                return null
            }
        } catch (e: Exception) {
            logError("Lỗi khi tìm node theo text: $text", e)
            return null
        }
    }

    /**
     * Tìm node theo resource-id
     * @return node tìm thấy hoặc null nếu không tìm thấy (tự động theo dõi node trả về để dọn dẹp)
     */
    fun findNodeById(root: AccessibilityNodeInfo?, id: String): AccessibilityNodeInfo? {
        if (root == null) {
            logDebug("Root node is null when finding node by id: $id")
            return null
        }

        if (!isNodeValid(root)) {
            logError("Root node không hợp lệ khi tìm id: $id")
            return null
        }

        try {
            logInfo("Đang tìm node với id: '$id'")
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            val result = nodes.firstOrNull()

            if (result != null) {
                val bounds = result.getBoundsRect()
                val className = result.getClassNameString()
                val nodeText = result.getTextString()
                logInfo("Đã tìm thấy node với id '$id'. Chi tiết: bounds=$bounds, class=$className, text='$nodeText'")

                // Tạo bản sao và theo dõi node
                val trackedNode = obtainAndTrackNode(result)

                // Recycle tất cả các node không sử dụng
                result.safeRecycle()
                for (i in 1 until nodes.size) {
                    nodes[i].safeRecycle()
                }

                return trackedNode
            } else {
                logInfo("Không tìm thấy node với id '$id'")
                // Cập nhật node gốc để tránh dữ liệu cũ
                try { root.refresh() } catch (_: Exception) {}
                // Recycle tất cả các node không sử dụng
                nodes.forEach { it.safeRecycle() }
                return null
            }
        } catch (e: Exception) {
            logError("Lỗi khi tìm node theo id: $id", e)
            return null
        }
    }

    /**
     * Tìm node theo className
     * @return node tìm thấy hoặc null nếu không tìm thấy (KHÔNG tự recycle node)
     */
    fun findNodeByClass(root: AccessibilityNodeInfo?, className: String): AccessibilityNodeInfo? {
        if (root == null) {
            logger?.log("Root node is null when finding node by class: $className")
            return null
        }

        logInfo("Đang tìm node với class: '$className'")
        val result = mutableListOf<AccessibilityNodeInfo>()

        fun traverse(node: AccessibilityNodeInfo?) {
            if (node == null) return

            if (node.getClassNameString() == className) {
                // Tạo bản sao của node để trả về
                try {
                    result.add(AccessibilityNodeInfo.obtain(node))
                } catch (e: Exception) {
                    result.add(node)
                }
                return
            }

            for (i in 0 until node.childCount) {
                traverse(node.getChild(i))
                if (result.isNotEmpty()) return // Dừng duyệt khi tìm thấy
            }
        }

        traverse(root)

        return result.firstOrNull()?.also {
            val bounds = it.getBoundsRect()
            val nodeText = it.getTextString()
            val id = it.viewIdResourceName ?: "null"
            logInfo("Đã tìm thấy node với class '$className'. Chi tiết: bounds=$bounds, id=$id, text='$nodeText'")
        } ?: run {
            logInfo("Không tìm thấy node với class '$className'")
            // Cập nhật node gốc để tránh dữ liệu cũ
            try { root?.refresh() } catch (_: Exception) {}
            null
        }
    }

    /**
     * Click vào node
     * @param node Node cần click
     * @return true nếu thành công, false nếu thất bại
     * Note: KHÔNG tự recycle node sau khi click
     */
    fun clickNode(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) {
            logger?.log("Node is null when attempting to click")
            return false
        }

        // Log chi tiết thông tin node trước khi click
        try {
            val bounds = node.getBoundsRect()
            val className = node.getClassNameString()
            val id = node.viewIdResourceName ?: "null"
            val text = node.getTextString()
            val contentDesc = node.getContentDescString()
            logger?.log(
                "DEBUG - clickNode - Thông tin node: " + "class=$className, id=$id, text=$text, " + "contentDesc=$contentDesc, bounds=$bounds, " + "clickable=${node.isClickable}, visible=${node.isVisibleToUser}"
            )
            Log.d("BaseAppInteraction", "Clickable: ${node.isClickable}")
        } catch (e: Exception) {
            logger?.log("DEBUG - Lỗi khi log thông tin node: ${e.message}")
        }

        var targetNode = node
        while (targetNode != null && !targetNode.isClickable) {
            targetNode = targetNode.parent
        }

        // Thử phương thức click chuẩn trước
        val standardClick = targetNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        if (standardClick) {
            logger?.log("Clicked node successfully using standard method")
            return true
        }

        // Nếu không thành công, thử click vào trung tâm node
        logger?.log("Standard click failed, trying click at center")
        return clickNodeCenter(node)
    }

    /**
     * Click vào trung tâm của node
     * Phương pháp thay thế cho clickNode, đặc biệt hữu ích khi node có vấn đề về bounds
     * Note: KHÔNG tự recycle node sau khi click
     */
    fun clickNodeCenter(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) {
            logger?.log("Node is null when attempting to click center")
            return false
        }

        try {
            // Lấy tọa độ của node
            val bounds = node.getBoundsRect()

            // Debug để xem bounds thực tế
            logger?.log("Node bounds raw: $bounds")

            // Log thêm thông tin node để debug
            val className = node.getClassNameString()
            val contentDesc = node.getContentDescString()
            val text = node.getTextString()
            val resourceId = node.viewIdResourceName ?: ""

            logger?.log("DEBUG - clickNodeCenter - Chi tiết node: class=$className, text=$text, contentDesc=$contentDesc, id=$resourceId")

// Kiểm tra xem bounds có hợp lệ không
            if (bounds.width() <= 0 || bounds.height() <= 0 || bounds.width() >= 1080 || bounds.height() >= 2000) {
                logger?.log("Node has invalid bounds: $bounds")
                logger?.log("Invalid node info: class=$className, text=$text, contentDesc=$contentDesc, id=$resourceId")

// Nếu bounds không hợp lệ, trả về false
                logger?.log("Bounds không hợp lệ, không thể thực hiện click")
                return false
            }

// Click vào trung tâm của node nếu bounds hợp lệ
            val centerX = bounds.exactCenterX()
            val centerY = bounds.exactCenterY()

            logInfo("Click vào tọa độ trung tâm của node: ($centerX, $centerY), bounds: $bounds, class=$className, text=$text, id=$resourceId")
            return clickAtPositionNonBlocking(centerX, centerY, 100)
        } catch (e: Exception) {
            logger?.log("Error clicking node center: ${e.message}")
            e.printStackTrace()
            return false
        }
    }

    /**
     * Kiểm tra xem node có nằm trong viewport không
     */
    private fun isNodeInViewport(node: AccessibilityNodeInfo): Boolean {
        return try {
            val bounds = node.getBoundsRect()

            // FIXED: Sử dụng Resources.getSystem() thay vì context
            val displayMetrics = Resources.getSystem().displayMetrics
            val screenHeight = displayMetrics.heightPixels
            val screenWidth = displayMetrics.widthPixels

            // Log thông tin debug
            logger?.log("🔍 Viewport check - Node bounds: $bounds, Screen: ${screenWidth}x${screenHeight}")

            // Kiểm tra node có nằm trong màn hình không
            val isInViewport =
                bounds.left >= 0 && bounds.right <= screenWidth && bounds.top >= 0 && bounds.bottom <= screenHeight && bounds.width() > 0 && bounds.height() > 0

            logger?.log("📱 Node ${if (isInViewport) "TRONG" else "NGOÀI"} viewport")

            isInViewport
        } catch (e: Exception) {
            logger?.log("⚠️ Lỗi khi check viewport: ${e.message}")
            false // Assume not in viewport if error
        }
    }

    /**
     * Scroll để node hiển thị trong viewport
     */
    fun scrollToNode(node: AccessibilityNodeInfo): Boolean {
        // Tìm scrollable parent
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isScrollable) {
                logger?.log("🔍 Tìm thấy scrollable parent: ${current.getClassNameString()}")

                val nodeBounds = node.getBoundsRect()
                val scrollBounds = current.getBoundsRect()

                // Kiểm tra xem có cần scroll không
                val needsScroll = nodeBounds.top > scrollBounds.bottom || nodeBounds.bottom < scrollBounds.top
                
                if (needsScroll) {
                    // Nếu node ở dưới viewport → scroll down
                    if (nodeBounds.top > scrollBounds.bottom) {
                        logger?.log("📜 Scroll down để hiển thị node")
                        return current.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    }
                    // Nếu node ở trên viewport → scroll up
                    else if (nodeBounds.bottom < scrollBounds.top) {
                        logger?.log("📜 Scroll up để hiển thị node")
                        return current.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                    }
                } else {
                    logger?.log("✅ Node đã hiển thị trong viewport, không cần scroll")
                    return true
                }

                break
            }
            current = current.parent
        }

        return false
    }

    /**
     * Lấy tất cả các node CÓ THỂ NHÌN THẤY được trong cây giao diện.
     * Hàm này sẽ lọc ra các node không hiển thị hoặc có bounds không hợp lệ.
     * @param root Node gốc để bắt đầu duyệt.
     * @return Danh sách các node hiển thị.
     */
    fun getAllVisibleNodes(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> {
        val visibleNodes = ArrayList<AccessibilityNodeInfo>()
        if (root == null) return visibleNodes

        val screenWidth = Resources.getSystem().displayMetrics.widthPixels
        val screenHeight = Resources.getSystem().displayMetrics.heightPixels

        fun traverseNodes(node: AccessibilityNodeInfo?) {
            if (node == null) return

            // --- Logic kiểm tra hiển thị được tích hợp trực tiếp ---
            var isVisible = false
            if (node.isVisibleToUser) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                // Điều kiện:
                // 1. Phải có kích thước (width > 0, height > 0)
                // 2. Phải giao với màn hình (không hoàn toàn nằm ngoài)
                if (bounds.width() > 0 && bounds.height() > 0 && bounds.intersect(0, 0, screenWidth, screenHeight)) {
                    isVisible = true
                }
            }
            // ----------------------------------------------------

            if (isVisible) {
                visibleNodes.add(AccessibilityNodeInfo.obtain(node)) // Trả về bản sao
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                traverseNodes(child)
                // không recycle child ở đây vì nó sẽ được duyệt tiếp
            }
        }
        
        traverseNodes(root)
        // root không được recycle ở đây vì nó được truyền từ bên ngoài
        if (LOG_NODE_COLLECTION) logger?.log("Collected ${visibleNodes.size} VISIBLE nodes from UI tree")
        return visibleNodes
    }

    /**
     * Lấy root của ứng dụng đang hiển thị (loại trừ cửa sổ của chính app và SystemUI)
     * Trả về cửa sổ lớp cao nhất không thuộc self/system; fallback về rootInActiveWindow nếu không tìm thấy
     */
    protected fun getActiveForegroundRoot(): AccessibilityNodeInfo? {
        return try {
            val selfPackage = service.packageName
            val windows = service.windows ?: emptyList()
            var chosen: AccessibilityNodeInfo? = null
            var chosenPkg: String? = null
            var chosenLayer = Int.MIN_VALUE
            for (w in windows) {
                val r = w.root ?: continue
                val pkg = r.packageName?.toString() ?: ""
                val layer = try { w.layer } catch (_: Exception) { 0 }
                val isSelf = pkg == selfPackage
                val isSystem = pkg.contains("systemui", true) || pkg.contains("android", true)
                if (!isSelf && !isSystem) {
                    if (layer >= chosenLayer) {
                        chosen?.let { try { it.recycle() } catch (_: Exception) {} }
                        chosen = AccessibilityNodeInfo.obtain(r)
                        chosenPkg = pkg
                        chosenLayer = layer
                    } else {
                        try { r.recycle() } catch (_: Exception) {}
                    }
                } else {
                    try { r.recycle() } catch (_: Exception) {}
                }
            }
            logger?.log("getActiveForegroundRoot chọn pkg='$chosenPkg' layer=$chosenLayer (self=$selfPackage)")
            chosen ?: service.rootInActiveWindow
        } catch (e: Exception) {
            logger?.log("getActiveForegroundRoot lỗi: ${e.message}")
            service.rootInActiveWindow
        }
    }

    /**
     * Nhập nội dung vào ô nhập (EditText)
     * Note: KHÔNG tự recycle node sau khi thực hiện
     */
    fun setTextToNode(node: AccessibilityNodeInfo?, text: String): Boolean {
        if (node == null) {
            logger?.log("Node is null when attempting to set text: $text")
            return false
        }
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        val result = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (result) {
            logger?.log("Set text to node: $text")
        } else {
            logger?.log("Failed to set text to node: $text")
        }
        return result
    }

    /**
     * Generic suspending function đợi cho đến khi tìm thấy node theo điều kiện
     * @param predicate Điều kiện để kiểm tra node
     * @param timeout Thời gian tối đa chờ đợi (ms)
     * @param interval Khoảng thời gian giữa các lần kiểm tra (ms)
     * @return Node phù hợp hoặc null nếu hết thời gian chờ
     */
    suspend fun waitForNode(
        predicate: (AccessibilityNodeInfo) -> Boolean, timeout: Long = 5000L, interval: Long = 300L
    ): AccessibilityNodeInfo? = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()
        var node: AccessibilityNodeInfo? = null

        while (System.currentTimeMillis() - startTime < timeout) {
            val root = getActiveForegroundRoot()
            if (root != null) {
                try {
                    val allNodes = getAllNodes(root)
                    node = allNodes.firstOrNull { predicate(it) }

                    if (node != null) {
                        logger?.log("Tìm thấy node thỏa mãn điều kiện sau ${System.currentTimeMillis() - startTime}ms")
                        break
                    }
                } catch (e: Exception) {
                    logger?.log("Lỗi khi tìm node: ${e.message}")
                } finally {
                    if (node == null) {
                        root.safeRecycle()
                    }
                }
            }
            delay(interval)
        }

        if (node == null) {
            logger?.log("Hết thời gian chờ ($timeout ms) khi tìm node")
        }

        return@withContext node
    }

    /**
     * Đợi node xuất hiện theo text (suspending function)
     */
    suspend fun waitForNodeByText(
        text: String, timeout: Long = 5000L, interval: Long = 300L
    ): AccessibilityNodeInfo? {
        return waitForNode(
            predicate = { node -> node.getTextString() == text },
            timeout = timeout,
            interval = interval
        ).also { node ->
            if (node != null) {
                logger?.log("Đã tìm thấy node với text: $text")
            } else {
                logger?.log("Hết thời gian chờ khi tìm node với text: $text")
            }
        }
    }

    /**
     * Phiên bản không đồng bộ của waitForNodeByText
     */
    fun waitForNodeByTextNonBlocking(
        text: String,
        timeout: Long = 5000L,
        callback: (AccessibilityNodeInfo?) -> Unit,
        interval: Long = 300L
    ) {
        val startTime = System.currentTimeMillis()

        val checkRunnable = object : Runnable {
            override fun run() {
                try {
                    // Kiểm tra xem text có tồn tại trong giao diện hiện tại không
                    val rootNode = service.rootInActiveWindow
                    if (rootNode != null) {
                        val nodes = rootNode.findAccessibilityNodeInfosByText(text)
                        if (nodes.isNotEmpty()) {
                            val foundNode = nodes.firstOrNull()
                            if (foundNode != null) {
                                logger?.log("Đã tìm thấy node với text: $text")
                                // Trả về node đầu tiên tìm thấy
                                callback(foundNode)
                                // Recycle các node khác không sử dụng
                                for (i in 1 until nodes.size) {
                                    nodes[i].safeRecycle()
                                }
                                return
                            }
                        }

                        // Recycle tất cả node nếu không tìm thấy
                        nodes.forEach { it.safeRecycle() }
                    }

                    // Kiểm tra xem đã hết thời gian chờ chưa
                    if (System.currentTimeMillis() - startTime >= timeout) {
                        logger?.log("Hết thời gian chờ khi tìm node với text: $text")
                        callback(null)
                        return
                    }

                    // Lặp lại kiểm tra sau một khoảng thời gian
                    handler.postDelayed(this, interval)

                } catch (e: Exception) {
                    logger?.log("Lỗi khi tìm node theo text: ${e.message}")
                    // Tiếp tục lặp lại
                    handler.postDelayed(this, interval)
                }
            }
        }

        // Bắt đầu kiểm tra
        handler.post(checkRunnable)
    }

    /**
     * Đợi node xuất hiện theo một phần text (suspending function)
     */
    suspend fun waitForNodeByPartialText(
        partialText: String, timeout: Long = 5000L, interval: Long = 300L
    ): AccessibilityNodeInfo? {
        return waitForNode(
            predicate = { node -> node.getTextString().contains(partialText, ignoreCase = true) },
            timeout = timeout,
            interval = interval
        ).also { node ->
            if (node != null) {
                logger?.log("Đã tìm thấy node chứa text: $partialText")
            } else {
                logger?.log("Hết thời gian chờ khi tìm node chứa text: $partialText")
            }
        }
    }

    /**
     * Đợi node xuất hiện theo resource-id (suspending function)
     */
    suspend fun waitForNodeById(
        id: String, timeout: Long = 5000L, interval: Long = 300L
    ): AccessibilityNodeInfo? {
        return waitForNode(
            predicate = { node -> node.viewIdResourceName == id },
            timeout = timeout,
            interval = interval
        ).also { node ->
            if (node != null) {
                logger?.log("Đã tìm thấy node với id: $id")
            } else {
                logger?.log("Hết thời gian chờ khi tìm node với id: $id")
            }
        }
    }

    /**
     * Đợi node xuất hiện theo class name (suspending function)
     */
    suspend fun waitForNodeByClass(
        className: String, timeout: Long = 5000L, interval: Long = 300L
    ): AccessibilityNodeInfo? {
        return waitForNode(
            predicate = { node -> node.getClassNameString() == className },
            timeout = timeout,
            interval = interval
        ).also { node ->
            if (node != null) {
                logger?.log("Đã tìm thấy node với class: $className")
            } else {
                logger?.log("Hết thời gian chờ khi tìm node với class: $className")
            }
        }
    }

    /**
     * Phiên bản không đồng bộ của waitForNode cho các trường hợp không thể sử dụng coroutines
     * Sử dụng callback để trả kết quả
     */
    fun waitForNodeNonBlocking(
        predicate: (AccessibilityNodeInfo) -> Boolean,
        timeout: Long = 5000L,
        interval: Long = 300L,
        callback: (AccessibilityNodeInfo?) -> Unit
    ) {
        val startTime = System.currentTimeMillis()

        val searchRunnable = object : Runnable {
            override fun run() {
                if (System.currentTimeMillis() - startTime >= timeout) {
                    logger?.log("Hết thời gian chờ ($timeout ms) khi tìm node")
                    callback(null)
                    return
                }

                val root = service.rootInActiveWindow
                if (root != null) {
                    try {
                        val allNodes = getAllNodes(root)
                        val node = allNodes.firstOrNull { predicate(it) }

                        if (node != null) {
                            logger?.log("Tìm thấy node thỏa mãn điều kiện sau ${System.currentTimeMillis() - startTime}ms")
                            callback(node)
                            return
                        }
                    } catch (e: Exception) {
                        logger?.log("Lỗi khi tìm node: ${e.message}")
                    }
                }

                // Lặp lại tìm kiếm sau một khoảng thời gian
                handler.postDelayed(this, interval)
            }
        }

        // Bắt đầu tìm kiếm
        handler.post(searchRunnable)
    }

    /**
     * Đợi cho đến khi node biến mất (suspending function)
     */
    suspend fun waitForNodeToDisappear(
        findNode: () -> AccessibilityNodeInfo?, timeout: Long = 5000L, interval: Long = 300L
    ): Boolean = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()
        var disappeared = false

        while (System.currentTimeMillis() - startTime < timeout) {
            val node = findNode()
            if (node == null) {
                logger?.log("Node đã biến mất thành công")
                disappeared = true
                break
            }
            node.safeRecycle()
            delay(interval)
        }

        if (!disappeared) {
            logger?.log("Hết thời gian chờ khi đợi node biến mất")
        }

        return@withContext disappeared
    }

    /**
     * Scroll màn hình (vuốt từ vị trí start đến end) sử dụng coroutines
     * @return true nếu thao tác hoàn thành thành công
     */
    suspend fun scrollScreen(
        startX: Float, startY: Float, endX: Float, endY: Float, duration: Int = 300
    ): Boolean {
        return suspendCancellableCoroutine { continuation ->
            try {
                val path = Path().apply {
                    moveTo(startX, startY)
                    lineTo(endX, endY)
                }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0, duration.toLong()))
                    .build()

                service.dispatchGesture(
                    gesture, object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription) {
                            logger?.log("Scroll hoàn thành thành công từ ($startX, $startY) đến ($endX, $endY)")
                            if (continuation.isActive) continuation.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription) {
                            logger?.log("Scroll bị hủy từ ($startX, $startY) đến ($endX, $endY)")
                            if (continuation.isActive) continuation.resume(false)
                        }
                    }, null
                )

                continuation.invokeOnCancellation {
                    logger?.log("Coroutine bị hủy khi thực hiện scroll")
                }
            } catch (e: Exception) {
                logger?.log("Lỗi khi thực hiện scroll: ${e.message}")
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }
    }

    /**
     * Thực hiện click tại một vị trí cụ thể trên màn hình với xử lý lỗi và timeout
     * @param x Tọa độ X
     * @param y Tọa độ Y
     * @param duration Thời gian nhấn (ms)
     * @param timeout Thời gian timeout (ms)
     * @param callback Callback khi hoàn thành
     * @return true nếu lệnh được gửi đi thành công
     */
    fun clickAtPositionNonBlocking(
        x: Float,
        y: Float,
        duration: Long = 50,
        timeout: Long = DEFAULT_TIMEOUT,
        callback: ((Boolean) -> Unit)? = null
    ): Boolean {
        if (!isServiceAlive) {
            logError("Service đã bị hủy, không thể thực hiện click")
            callback?.invoke(false)
            return false
        }

        try {
            // Nếu ưu tiên shell interaction, thử shell tap trước
            if (preferShellInteraction) {
                val ok = performShellTap(x, y)
                if (ok) {
                    callback?.invoke(true)
                    return true
                }
            }

            // Đảm bảo tọa độ hợp lệ
            val displayMetrics = service.resources.displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            val safeX = x.coerceIn(0f, screenWidth.toFloat())
            val safeY = y.coerceIn(0f, screenHeight.toFloat())

            logInfo("Thực hiện click tại tọa độ: ($safeX, $safeY) với thời gian nhấn $duration ms")

            // Tạo path cho gesture
            val path = Path()
            path.moveTo(safeX, safeY)

            // Sử dụng thời gian nhấn giữ ngắn hơn để mô phỏng click nhanh
            val gestureDescription = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, duration)).build()

            // Tạo một biến để theo dõi trạng thái đã gọi callback hay chưa
            val callbackSent = AtomicBoolean(false)

            // Tạo Runnable cho timeout với thời gian ngắn hơn
            val timeoutRunnable = Runnable {
                if (callbackSent.compareAndSet(false, true)) {
                    // Thay vì báo lỗi, cho rằng click đã thành công (xử lý trường hợp service không phản hồi nhưng UI vẫn phản ứng)
                    logDebug("Click tại vị trí ($safeX, $safeY) không nhận được phản hồi nhưng có thể đã thành công")
                    callback?.invoke(true)
                }
            }

            // Đăng ký timeout với thời gian ngắn hơn để xử lý nhanh hơn
            val actualTimeout = min(timeout, 800L) // Giới hạn timeout tối đa là 800ms
            val timeoutCallback = trackRunnable(timeoutRunnable)
            handler.postDelayed(timeoutCallback, actualTimeout)

            // Theo dõi phản hồi từ gesture
            try {
                service.dispatchGesture(
                    gestureDescription, object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription) {
                            handler.removeCallbacks(timeoutCallback)
                            untrackRunnable(timeoutRunnable)

                            if (callbackSent.compareAndSet(false, true)) {
                                logDebug("Click tại vị trí ($safeX, $safeY) hoàn thành")
                                callback?.invoke(true)
                            }
                        }

                        override fun onCancelled(gestureDescription: GestureDescription) {
                            handler.removeCallbacks(timeoutCallback)
                            untrackRunnable(timeoutRunnable)

                            if (callbackSent.compareAndSet(false, true)) {
                                // Trong một số trường hợp, onCancelled được gọi nhưng click vẫn có hiệu lực
                                // Đặc biệt là trên một số thiết bị Samsung và Xiaomi
                                logDebug("Click tại vị trí ($safeX, $safeY) được báo là bị hủy, nhưng vẫn có thể có hiệu lực")
                                // Thử gửi true thay vì false để xem nếu UI vẫn phản ứng
                                callback?.invoke(true)
                            }
                        }
                    }, handler
                )
            } catch (e: Exception) {
                // Xử lý trường hợp service.dispatchGesture ném ngoại lệ
                handler.removeCallbacks(timeoutCallback)
                untrackRunnable(timeoutRunnable)

                logError("Lỗi khi gửi gesture: ${e.message}")
                if (callbackSent.compareAndSet(false, true)) {
                    callback?.invoke(false)
                }
                return false
            }

            return true // Lệnh được gửi đi thành công
        } catch (e: Exception) {
            logError("Lỗi khi click tại vị trí ($x, $y)", e)
            callback?.invoke(false)
            return false
        }
    }

    /**
     * Click vào các vị trí tiêu chuẩn nơi nút OK/Xác nhận thường xuất hiện trên dialog
     * Thử nhiều vị trí và đảm bảo nhấn vào các khu vực nhấn phổ biến
     */
    fun clickAtDialogButtonPosition(): Boolean {
        try {
            val displayMetrics = service.resources.displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            logger?.log("Thử nhấn vào các vị trí tiêu chuẩn của nút xác nhận...")

            // Danh sách các vị trí có khả năng chứa nút OK/Xác nhận, dựa trên vị trí tiêu chuẩn trên Android
            val possiblePositions = listOf(
                // Vị trí chuẩn cho nút OK trong Material Design Dialog
                Pair(screenWidth * 0.85f, screenHeight * 0.48f),  // Phía bên phải, Material Design
                Pair(
                    screenWidth * 0.9f, screenHeight * 0.48f
                ),   // Phía bên phải, Material Design (Vị trí thay thế)

                // Vị trí tiêu chuẩn các nút OK
                Pair(screenWidth * 0.85f, screenHeight * 0.55f),  // Phía bên phải, giữa màn hình
                Pair(screenWidth * 0.85f, screenHeight * 0.6f),   // Phía bên phải, hơi thấp
                Pair(screenWidth * 0.85f, screenHeight * 0.65f),  // Phía bên phải, thấp hơn

                // Vị trí cho nút OK/Xác nhận bên dưới dialog (kiểu cũ)
                Pair(screenWidth * 0.75f, screenHeight * 0.65f),  // Bên phải dưới
                Pair(screenWidth * 0.5f, screenHeight * 0.65f),   // Giữa dưới

                // Vị trí nút Positive (Material Design theo Android 12+)
                Pair(screenWidth * 0.8f, screenHeight * 0.5f),    // Bên phải (Material Design)

                // Vị trí nút ở thanh điều hướng dưới của một số thiết bị
                Pair(
                    screenWidth * 0.85f, screenHeight * 0.92f
                ),  // Góc dưới bên phải (thanh điều hướng)

                // Vị trí dựa trên dialog của Samsung One UI
                Pair(screenWidth * 0.75f, screenHeight * 0.58f),  // Samsung One UI

                // Vị trí trong MIUI của Xiaomi
                Pair(screenWidth * 0.75f, screenHeight * 0.55f),  // MIUI

                // Vị trí có thể xuất hiện trong dialog nhỏ, tập trung giữa màn hình
                Pair(screenWidth * 0.65f, screenHeight * 0.5f),   // Phần giữa hơi sang phải
                Pair(screenWidth * 0.5f, screenHeight * 0.55f)    // Chính giữa, hơi xuống dưới
            )

            var overallSuccess = false
            val waitForResponse = CompletableDeferred<Boolean>()

            // Thử click tuần tự vào tất cả các vị trí có thể
            var currentIndex = 0

            fun tryNextPosition() {
                if (currentIndex >= possiblePositions.size) {
                    // Đã thử hết các vị trí
                    waitForResponse.complete(overallSuccess)
                    return
                }

                val position = possiblePositions[currentIndex]
                val (x, y) = position
                logger?.log("Thử vị trí #${currentIndex + 1}: ($x, $y)")

                // Click với thời gian nhấn giữ ngắn (100ms) để giống với click người dùng
                val success = clickAtPositionNonBlocking(x, y, 100) { result ->
                    logger?.log("Kết quả click vị trí #${currentIndex + 1}: $result")
                    if (result) {
                        overallSuccess = true
                    }

                    // Tăng index và tiếp tục với vị trí tiếp theo
                    currentIndex++

                    // Đặt lịch cho vị trí tiếp theo sau một khoảng thời gian
                    handler.postDelayed(
                        {
                            //tryNextPosition()
                        }, 500
                    ) // Tăng thời gian chờ giữa các lần click
                }

                if (!success) {
                    // Nếu không thể gửi lệnh click, tiếp tục ngay lập tức
                    currentIndex++
                    //tryNextPosition()
                }
            }

            // Bắt đầu thử các vị trí
            //tryNextPosition()

            // Chờ hoàn thành việc thử tất cả các vị trí (với timeout)
            return try {
                kotlinx.coroutines.runBlocking {
                    kotlinx.coroutines.withTimeout(possiblePositions.size * 600L) { // Tính toán thời gian dựa trên số lượng vị trí
                        waitForResponse.await()
                    }
                }
            } catch (e: Exception) {
                logger?.log("Timeout khi thử click vào các vị trí nút xác nhận")
                overallSuccess
            }
        } catch (e: Exception) {
            logger?.log("Lỗi khi thử click vào các vị trí nút xác nhận: ${e.message}")
            e.printStackTrace()
            return false
        }
    }

    /**
     * Ấn nút back (trên AccessibilityService)
     */
    fun backPress() {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        logger?.log("Performed back press")
    }

    /**
     * Focus vào node (dùng cho EditText)
     * Note: KHÔNG tự recycle node sau khi thực hiện
     */
    fun focusNode(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) {
            logger?.log("Node is null when attempting to focus")
            return false
        }
        val result = node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        if (result) {
            logger?.log("Focused node successfully")
        } else {
            logger?.log("Failed to focus node")
        }
        return result
    }

    /**
     * Mở ứng dụng theo package name
     * @param packageName Tên package của ứng dụng cần mở
     * @return true nếu gửi intent thành công, false nếu thất bại
     */
    fun startApp(packageName: String): Boolean {
        return try {
            var launchIntent = service.packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent == null) {
                // Fallback: tự xây ACTION_MAIN + CATEGORY_LAUNCHER
                launchIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    setPackage(packageName)
                }
            }
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                service.startActivity(launchIntent)
                logger?.log("Đã gửi intent mở ứng dụng: $packageName")
                WebSocketManager.sendLog("Đã gửi intent mở ứng dụng: $packageName")
                true
            } else {
                logger?.log("Không tìm thấy intent để mở ứng dụng: $packageName")
                WebSocketManager.sendLog("Không tìm thấy intent để mở ứng dụng: $packageName")
                false
            }
        } catch (e: Exception) {
            logger?.log("Lỗi khi mở ứng dụng $packageName: " + e.message)
            WebSocketManager.sendLog("Lỗi khi mở ứng dụng $packageName: " + e.message)
            false
        }
    }

    /**
     * Lấy tất cả node trong cây giao diện
     */
    fun getAllNodes(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>()

        fun traverseNodes(node: AccessibilityNodeInfo?) {
            if (node == null) return
            // Luôn trả về bản sao để tránh giữ reference tới node cũ khi UI đổi
            result.add(AccessibilityNodeInfo.obtain(node))
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                traverseNodes(child)
                // Thu hồi child ngay sau khi duyệt để tránh rò rỉ/stale
                try { child?.recycle() } catch (_: Exception) {}
            }
        }

        // Luôn refresh node gốc trước khi thu thập để tránh danh sách node cũ
        try { root?.refresh() } catch (_: Exception) {}
        traverseNodes(root)
        if (LOG_NODE_COLLECTION) logger?.log("Collected ${result.size} nodes from UI tree")
        return result
    }

    /**
     * Click node con -> cha
     */
    fun clickNearestClickableAncestor(node: AccessibilityNodeInfo?): Boolean {
        var current = node
        while (current != null && !current.isClickable) {
            current = current.parent
        }
        return current?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    /**
     * Kiểm tra xem ứng dụng có đang chạy trong foreground
     */
    fun isAppInForeground(packageName: String): Boolean {
        val rootNode = getActiveForegroundRoot() ?: return false
        val currentPackage = rootNode.packageName?.toString() ?: ""
        val result = currentPackage == packageName
        logger?.log("App $packageName in foreground: $result (current: $currentPackage)")
        return result
    }

    /**
     * Lấy package đang ở foreground (dựa trên root hiện tại)
     */
    fun getCurrentForegroundPackage(): String? {
        return try {
            val rootNode = getActiveForegroundRoot() ?: service.rootInActiveWindow
            rootNode?.packageName?.toString()
        } catch (_: Exception) { null }
    }

    /**
     * Chờ cho đến khi ứng dụng mở và sẵn sàng sử dụng (suspending function)
     * @param packageNames Danh sách các tên package của ứng dụng cần chờ (hỗ trợ nhiều phiên bản)
     * @param maxWaitTime Thời gian chờ tối đa (ms)
     * @param checkInterval Khoảng thời gian giữa các lần kiểm tra (ms)
     * @return Pair<Boolean, String> (thành công hay không, package name đã mở)
     */
    suspend fun waitForAppToLaunch(
        packageNames: List<String>, maxWaitTime: Long = 10000L, checkInterval: Long = 300L
    ): Pair<Boolean, String> = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()
        var isLaunched = false
        var launchedPackage = ""

        while (System.currentTimeMillis() - startTime < maxWaitTime) {
            try {
                // Kiểm tra xem ứng dụng có đang chạy trong foreground không
                val rootNode = service.rootInActiveWindow
                if (rootNode != null) {
                    val currentPackage = rootNode.packageName?.toString() ?: ""

                    // Kiểm tra nếu package hiện tại khớp với bất kỳ package nào trong danh sách
                    if (packageNames.contains(currentPackage)) {
                        logger?.log("Ứng dụng $currentPackage đã mở thành công sau ${System.currentTimeMillis() - startTime}ms")
                        WebSocketManager.sendLog("Ứng dụng $currentPackage đã mở thành công")
                        isLaunched = true
                        launchedPackage = currentPackage
                        break
                    } else {
                        logger?.log("Đang chờ ứng dụng ${packageNames.joinToString("/")}, hiện tại là: $currentPackage")
                    }
                } else {
                    logger?.log("Root node chưa sẵn sàng, tiếp tục chờ...")
                }
            } catch (e: Exception) {
                logger?.log("Lỗi khi kiểm tra ứng dụng: ${e.message}")
                // Tiếp tục vòng lặp, không dừng quá trình chờ
            }

            // Đợi một khoảng thời gian ngắn trước khi kiểm tra lại
            delay(checkInterval)
        }

        if (!isLaunched) {
            logger?.log("Hết thời gian chờ khi mở ứng dụng ${packageNames.joinToString("/")} sau ${maxWaitTime}ms")
            WebSocketManager.sendLog(
                "Hết thời gian chờ khi mở ứng dụng ${
                    packageNames.joinToString(
                        "/"
                    )
                }"
            )
        }

        return@withContext Pair(isLaunched, launchedPackage)
    }

    /**
     * Phiên bản không đồng bộ của waitForAppToLaunch cho TikTokBaseService
     */
    fun waitForAppToLaunchNonBlocking(
        packageNames: List<String>,
        callback: (Boolean, String) -> Unit,
        maxWaitTime: Long = 10000L,
        checkInterval: Long = 300L
    ) {
        val startTime = System.currentTimeMillis()

        val checkRunnable = object : Runnable {
            override fun run() {
                try {
                    // Kiểm tra xem ứng dụng có đang chạy trong foreground không
                    val rootNode = service.rootInActiveWindow
                    if (rootNode != null) {
                        val currentPackage = rootNode.packageName?.toString() ?: ""

                        // Kiểm tra nếu package hiện tại khớp với bất kỳ package nào trong danh sách
                        if (packageNames.contains(currentPackage)) {
                            logger?.log("Ứng dụng $currentPackage đã mở thành công sau ${System.currentTimeMillis() - startTime}ms")
                            WebSocketManager.sendLog("Ứng dụng $currentPackage đã mở thành công")
                            callback(true, currentPackage)
                            return
                        } else {
                            logger?.log("Đang chờ ứng dụng ${packageNames.joinToString("/")}, hiện tại là: $currentPackage")
                        }
                    }

                    // Kiểm tra xem đã hết thời gian chờ chưa
                    if (System.currentTimeMillis() - startTime >= maxWaitTime) {
                        logger?.log("Hết thời gian chờ khi mở ứng dụng ${packageNames.joinToString("/")} sau ${maxWaitTime}ms")
                        WebSocketManager.sendLog(
                            "Hết thời gian chờ khi mở ứng dụng ${
                                packageNames.joinToString(
                                    "/"
                                )
                            }"
                        )
                        callback(false, "")
                        return
                    }

                    // Lặp lại kiểm tra sau một khoảng thời gian
                    handler.postDelayed(this, checkInterval)

                } catch (e: Exception) {
                    logger?.log("Lỗi khi kiểm tra ứng dụng: ${e.message}")
                    // Tiếp tục lặp lại
                    handler.postDelayed(this, checkInterval)
                }
            }
        }

        // Bắt đầu kiểm tra
        handler.post(checkRunnable)
    }

    /**
     * Phiên bản tương thích với phiên bản cũ chỉ hỗ trợ một package name
     */
    suspend fun waitForAppToLaunch(
        packageName: String, maxWaitTime: Long = 10000L, checkInterval: Long = 300L
    ): Boolean {
        return waitForAppToLaunch(listOf(packageName), maxWaitTime, checkInterval).first
    }

    /**
     * Mã hóa tài khoản
     */
    fun encrypt(data: String, key: String): String {
        return try {
            val cipher = Cipher.getInstance("AES")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(), "AES"))
            val encrypted = cipher.doFinal(data.toByteArray())
            val encoded = Base64.encodeToString(encrypted, Base64.DEFAULT)
            logger?.log("Encrypted data successfully")
            encoded
        } catch (e: Exception) {
            logger?.log("Encryption error: ${e.message}")
            WebSocketManager.sendLog("Encryption error: ${e.message}")
            throw e
        }
    }

    /**
     * Double tap - nhấn đúp vào node
     */
    fun doubleTapNode(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) {
            logger?.log("Node is null when attempting to double tap")
            return false
        }

        try {
            // Lấy tọa độ của node
            val bounds = node.getBoundsRect()

            // Kiểm tra xem bounds có hợp lệ không
            if (bounds.width() <= 0 || bounds.height() <= 0 || bounds.width() >= 1080 || bounds.height() >= 2000) {
                logger?.log("Node has invalid bounds for double tap: $bounds")
                return false
            }

            // Click vào trung tâm của node hai lần
            val centerX = bounds.exactCenterX()
            val centerY = bounds.exactCenterY()

            // Thực hiện click liên tiếp nhanh
            clickAtPositionNonBlocking(centerX, centerY, 50) { success1 ->
                if (success1) {
                    handler.postDelayed({
                        clickAtPositionNonBlocking(centerX, centerY, 50) { success2 ->
                            if (success2) {
                                logger?.log("Double tap thành công tại ($centerX, $centerY)")
                            } else {
                                logger?.log("Click thứ hai thất bại trong double tap")
                            }
                        }
                    }, 100)
                } else {
                    logger?.log("Click đầu tiên thất bại trong double tap")
                }
            }

            return true // Đã gửi lệnh thành công
        } catch (e: Exception) {
            logger?.log("Lỗi khi double tap node: ${e.message}")
            e.printStackTrace()
            return false
        }
    }

    /**
     * Kiểm tra xem node có hiển thị trên màn hình không
     */
    fun isNodeVisible(node: AccessibilityNodeInfo?): Boolean {
        if (node == null || !node.isVisibleToUser) return false

        // Lấy bounds của node
        val bounds = Rect()
        node.getBoundsInScreen(bounds)

        val screenWidth = Resources.getSystem().displayMetrics.widthPixels
        val screenHeight = Resources.getSystem().displayMetrics.heightPixels

        // Kiểm tra bounds có hợp lệ và giao với màn hình không
        return bounds.width() > 0 && bounds.height() > 0 &&
               bounds.intersect(0, 0, screenWidth, screenHeight)
    }

    /**
     * Log thông tin tất cả các phần tử có thể click trên màn hình hiện tại
     * Hữu ích để tìm nút trong popup hoặc màn hình mới
     * @param includeInvisible Có bao gồm các phần tử không nhìn thấy được hay không
     * @param detailLevel Mức độ chi tiết khi log (0: cơ bản, 1: chi tiết, 2: đầy đủ)
     * @return Số lượng phần tử clickable được tìm thấy
     */
    fun logAllClickableElements(includeInvisible: Boolean = false, detailLevel: Int = 1): Int {
        val rootNode = service.rootInActiveWindow
        if (rootNode == null) {
            logError("Root node là null, không thể tìm các phần tử clickable")
            return 0
        }

        // Danh sách để lưu các phần tử clickable
        val clickableElements = mutableListOf<AccessibilityNodeInfo>()

        try {
            // Log thông tin cơ bản về màn hình hiện tại
            val packageName = rootNode.packageName?.toString() ?: "không xác định"
            val className = rootNode.className?.toString() ?: "không xác định"
            logInfo("=== DANH SÁCH CÁC PHẦN TỬ CÓ THỂ NHẤN TRÊN MÀN HÌNH ($packageName, $className) ===")

            // Tìm tất cả các phần tử clickable trong cây UI
            val allNodes = getAllNodes(rootNode)

            for (node in allNodes) {
                // Lọc các phần tử clickable
                if (node.isClickable) {
                    // Kiểm tra tính hiển thị nếu cần
                    val isVisible = isNodeVisible(node)
                    if (includeInvisible || isVisible) {
                        clickableElements.add(node)
                    }
                }
            }

            // Log thông tin về các phần tử clickable
            logInfo("Tìm thấy ${clickableElements.size} phần tử có thể nhấn:")

            clickableElements.forEachIndexed { index, node ->
                val bounds = node.getBoundsRect()
                val nodeId = node.viewIdResourceName ?: "không có ID"
                val nodeText = node.getTextString()
                val nodeDesc = node.getContentDescString()
                val nodeClass = node.getClassNameString()
                val isVisible = isNodeVisible(node)

                val visibilityStatus = if (isVisible) "hiển thị" else "ẩn"

                val basicInfo =
                    "[$index] ${if (isVisible) "✓" else "✗"} $nodeClass - ID: $nodeId - Bounds: $bounds"

                when (detailLevel) {
                    0 -> logInfo(basicInfo)
                    1 -> {
                        val detailInfo =
                            "$basicInfo\n    Text: '$nodeText', ContentDesc: '$nodeDesc', Trạng thái: $visibilityStatus"
                        logInfo(detailInfo)
                    }

                    else -> {
                        val childCount = node.childCount
                        val parentClassName =
                            node.parent?.className?.toString() ?: "không có parent"
                        val fullInfo =
                            "$basicInfo\n    Text: '$nodeText', ContentDesc: '$nodeDesc'\n" + "    Trạng thái: $visibilityStatus, Số phần tử con: $childCount, Parent: $parentClassName"

                        // Thêm thuộc tính khác nếu có
                        val extraProps = StringBuilder()
                        extraProps.append("    Thuộc tính bổ sung: ")
                        extraProps.append("checkable=${node.isCheckable}, ")
                        extraProps.append("checked=${node.isChecked}, ")
                        extraProps.append("focusable=${node.isFocusable}, ")
                        extraProps.append("focused=${node.isFocused}, ")
                        extraProps.append("selected=${node.isSelected}, ")
                        extraProps.append("scrollable=${node.isScrollable}")

                        logInfo("$fullInfo\n$extraProps")
                    }
                }
            }

            logInfo("=== KẾT THÚC DANH SÁCH PHẦN TỬ CÓ THỂ NHẤN ===")
            WebSocketManager.sendLog("Đã log ${clickableElements.size} phần tử có thể nhấn trên màn hình hiện tại")

            return clickableElements.size

        } catch (e: Exception) {
            logError("Lỗi khi log các phần tử clickable: ${e.message}", e)
            return 0
        } finally {
            // Giải phóng tài nguyên
            rootNode.recycle()
        }
    }

    /**
     * Lấy tất cả text từ một node bao gồm cả các node con
     */
    fun getAllTextFromNode(node: AccessibilityNodeInfo?): String {
        if (node == null) return ""

        val result = StringBuilder()

        // Lấy text của node hiện tại
        val nodeText = node.getTextString()
        if (!nodeText.isNullOrEmpty()) {
            result.append(nodeText).append("\n")
        }

        // Lấy mô tả nội dung nếu có
        val contentDesc = node.getContentDescString()
        if (!contentDesc.isNullOrEmpty()) {
            result.append(contentDesc).append("\n")
        }

        // Duyệt qua tất cả các node con
        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) {
                result.append(getAllTextFromNode(childNode)).append(" ")
            }
        }

        return result.toString().trim()
    }

    /**
     * Dừng hoạt động ứng dụng theo package name bằng cách mở cài đặt ứng dụng và nhấn Force Stop
     * @param packageName Tên package của ứng dụng cần dừng
     * @return true nếu thành công, false nếu thất bại
     */
    fun forceStopApp(packageName: String): Boolean {
        try {
            // Mở cài đặt ứng dụng (App Info)
            logInfo("Đang mở cài đặt ứng dụng: $packageName")
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            intent.data = Uri.parse("package:$packageName")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            service.startActivity(intent)

            // Chờ màn hình cài đặt ứng dụng hiển thị và load hoàn toàn
            logInfo("⏳ Chờ Settings app load hoàn toàn...")
            Thread.sleep(5000) // Tăng thời gian chờ lên 5 giây
            
            // Kiểm tra xem Settings đã load xong chưa bằng cách tìm các element đặc trưng
            var settingsLoaded = false
            var retryCount = 0
            val maxRetries = 3
            
            while (!settingsLoaded && retryCount < maxRetries) {
                retryCount++
                logInfo("🔍 Kiểm tra Settings đã load chưa (lần $retryCount/$maxRetries)...")
                
                val root = service.rootInActiveWindow
                if (root != null) {
                    // Tìm các element đặc trưng của Settings app
                    val allNodes = getAllNodes(root)
                    val hasSettingsElements = allNodes.any { node ->
                        val text = node.text?.toString() ?: ""
                        val className = node.className?.toString() ?: ""
                        text.contains("App info", ignoreCase = true) || 
                        text.contains("Storage", ignoreCase = true) ||
                        text.contains("Permissions", ignoreCase = true) ||
                        className.contains("android.widget.TextView")
                    }
                    
                    if (hasSettingsElements) {
                        logInfo("✅ Settings app đã load xong")
                        settingsLoaded = true
                    } else {
                        logInfo("⏳ Settings chưa load xong, chờ thêm 2 giây...")
                        Thread.sleep(2000)
                    }
                    
                    root.recycle()
                } else {
                    logInfo("⏳ Root node chưa sẵn sàng, chờ thêm 2 giây...")
                    Thread.sleep(2000)
                }
            }
            
            if (!settingsLoaded) {
                logInfo("⚠️ Settings có thể chưa load hoàn toàn, tiếp tục thực hiện...")
            }

            // Ghi log UI để debug
            val root = service.rootInActiveWindow
            if (root != null) {
                dumpUIHierarchy(root)

                // Phương pháp thực tế: duyệt cây UI để tìm node Force stop và parent clickable
                logInfo("Duyệt cây UI để tìm Force stop và parent clickable")
                val allNodes = getAllNodes(root)

                // Tìm tất cả TextView có text "Force stop" hoặc các biến thể
                val forceStopTexts = listOf(
                    "Force stop",
                    "FORCE STOP",
                    "Dừng",
                    "Buộc dừng",
                    "Forzar detención",
                    "停止",
                    "강제 중지",
                    "Buộc đóng"
                )

                // Danh sách để lưu thông tin về các node Force stop và parents
                val nodeDetails = mutableListOf<String>()

                // Tìm tất cả TextView có text Force stop
                val forceStopNodes = allNodes.filter { node ->
                    node.className?.toString() == "android.widget.TextView" && forceStopTexts.contains(
                        node.text?.toString() ?: ""
                    )
                }

                logInfo("Tìm thấy ${forceStopNodes.size} node TextView có text Force stop")

                // Nếu không tìm thấy TextView, thử tìm Button có text Force stop
                val forceStopButtonNodes = if (forceStopNodes.isEmpty()) {
                    logInfo("Không tìm thấy TextView, đang tìm Button có text Force stop...")
                    allNodes.filter { node ->
                        node.className?.toString() == "android.widget.Button" && forceStopTexts.contains(
                            node.text?.toString() ?: ""
                        )
                    }
                } else {
                    emptyList()
                }

                logInfo("Tìm thấy ${forceStopButtonNodes.size} node Button có text Force stop")

                // Kết hợp cả TextView và Button
                val allForceStopNodes = forceStopNodes + forceStopButtonNodes

                if (allForceStopNodes.isNotEmpty()) {
                    logInfo("✅ Tìm thấy ${allForceStopNodes.size} nút Force Stop, không cần scroll")
                    // Duyệt qua mỗi node Force stop
                    for ((index, forceStopNode) in allForceStopNodes.withIndex()) {
                        val nodeClass = forceStopNode.className?.toString() ?: "unknown"
                        logInfo("=== Chi tiết node Force stop #${index + 1} ($nodeClass) ===")

                        val nodeText = forceStopNode.text?.toString() ?: ""
                        val bounds = forceStopNode.getBoundsRect()
                        logInfo("Text: '$nodeText', Bounds: $bounds, Clickable: ${forceStopNode.isClickable}")

                        nodeDetails.add("Node Force stop #${index + 1} ($nodeClass) - Text: '$nodeText', Bounds: $bounds")

                        // Xử lý khác nhau giữa Button và TextView
                        if (nodeClass == "android.widget.Button") {
                            // Nếu là Button, click trực tiếp
                            logInfo("Node là Button, click trực tiếp")
                            val clickSuccess = clickNode(forceStopNode)

                            if (clickSuccess) {
                                logInfo("Đã click thành công vào Button Force stop")
                            } else {
                                // Nếu click tiêu chuẩn thất bại, thử click bằng tọa độ
                                logInfo("Click tiêu chuẩn thất bại, thử click bằng tọa độ")
                                val centerX = bounds.exactCenterX()
                                val centerY = bounds.exactCenterY()
                                clickAtPositionNonBlocking(centerX, centerY, 250)
                            }

                            // Chờ dialog xác nhận xuất hiện
                            Thread.sleep(1500)

                            // Tìm và click vào nút xác nhận (OK)
                            logInfo("Tìm và click vào nút xác nhận...")
                            val confirmSuccess = findAndClickConfirmButton()

                            if (confirmSuccess) {
                                logInfo("Đã click thành công vào nút xác nhận")
                            } else {
                                // Nếu không tìm thấy nút xác nhận, thử phương pháp dự phòng
                                logInfo("Không tìm thấy nút xác nhận, thử phương pháp dự phòng")
                                //clickAtDialogButtonPosition()
                            }

                            Thread.sleep(2000)

                            // Nhấn HOME để trở về màn hình chính
                            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                            Thread.sleep(1000)

                            return true

                        } else if (nodeClass == "android.widget.TextView") {
                            // Nếu là TextView, tìm parent clickable
                            logInfo("Node là TextView, tìm parent clickable")

                            // Tìm tất cả parent node
                            var currentNode = forceStopNode
                            var parentLevel = 0

                            // Duyệt lên các parent nodes
                            while (currentNode.parent != null) {
                                parentLevel++
                                val parent = currentNode.parent
                                val parentClass = parent.className?.toString() ?: "unknown"
                                val parentBounds = parent.getBoundsRect()
                                val isClickable = parent.isClickable

                                nodeDetails.add("  Parent Level $parentLevel: $parentClass, Bounds: $parentBounds, Clickable: $isClickable")

                                // Tìm thấy parent clickable, thử click vào nó
                                if (isClickable) {
                                    logInfo("Tìm thấy parent clickable tại level $parentLevel: $parentClass")

                                    // Click vào parent clickable
                                    logInfo("Thử click vào parent clickable")
                                    val clickSuccess = clickNode(parent)

                                    if (clickSuccess) {
                                        logInfo("Đã click thành công vào parent clickable")
                                    } else {
                                        // Nếu click tiêu chuẩn thất bại, thử click bằng tọa độ
                                        logInfo("Click tiêu chuẩn thất bại, thử click bằng tọa độ")
                                        val centerX = parentBounds.exactCenterX()
                                        val centerY = parentBounds.exactCenterY()
                                        clickAtPositionNonBlocking(centerX, centerY, 250)
                                    }

                                    // Chờ dialog xác nhận xuất hiện
                                    Thread.sleep(1500)

                                    // Tìm và click vào nút xác nhận (OK) dùng cùng phương pháp
                                    logInfo("Tìm và click vào nút xác nhận...")
                                    val confirmSuccess = findAndClickConfirmButton()

                                    if (confirmSuccess) {
                                        logInfo("Đã click thành công vào nút xác nhận")
                                    } else {
                                        // Nếu không tìm thấy nút xác nhận, thử phương pháp dự phòng
                                        logInfo("Không tìm thấy nút xác nhận, thử phương pháp dự phòng")
                                        //clickAtDialogButtonPosition()
                                    }

                                    Thread.sleep(2000)

                                    // Nhấn HOME để trở về màn hình chính
                                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                                    Thread.sleep(1000)

                                    return true
                                }

                                // Di chuyển lên parent tiếp theo
                                currentNode = parent
                            }

                            // Nếu không tìm thấy parent clickable, thử click trực tiếp vào node TextView
                            logInfo("Không tìm thấy parent clickable, thử click trực tiếp vào TextView Force stop")
                            val forceStopCenterX = bounds.exactCenterX()
                            val forceStopCenterY = bounds.exactCenterY()
                            clickAtPositionNonBlocking(forceStopCenterX, forceStopCenterY, 250)

                            // Chờ dialog xác nhận xuất hiện
                            Thread.sleep(1500)

                            // Tìm và click vào nút xác nhận (OK)
                            logInfo("Tìm và click vào nút xác nhận...")
                            val confirmSuccess = findAndClickConfirmButton()

                            if (confirmSuccess) {
                                logInfo("Đã click thành công vào nút xác nhận")
                            } else {
                                // Nếu không tìm thấy nút xác nhận, thử nhấn vào các vị trí tiêu chuẩn
                                logInfo("Không tìm thấy nút xác nhận, thử phương pháp dự phòng")
                                //clickAtDialogButtonPosition()
                            }

                            Thread.sleep(2000)

                            // Nhấn HOME để trở về màn hình chính
                            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                            Thread.sleep(1000)

                            return true
                        }
                    }

                    // Log tất cả thông tin node đã thu thập được
                    logInfo("=== TẤT CẢ CHI TIẾT VỀ NODE FORCE STOP VÀ PARENTS ===")
                    nodeDetails.forEach { logInfo(it) }
                }

                // Không tìm được node, thử phương pháp cuối cùng với vị trí tiêu chuẩn
                logInfo("Không tìm thấy node Force stop, thử phương pháp cuối cùng")
                //clickAtDialogButtonPosition()
                Thread.sleep(2000)

                // Nhấn HOME để trở về màn hình chính
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                Thread.sleep(1000)
            }

            // Trường hợp không thể force stop, trở về màn hình chính
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            return false

        } catch (e: Exception) {
            logError("Lỗi khi dừng ứng dụng $packageName: ${e.message}", e)
            // Nhấn HOME để trở về màn hình chính trong trường hợp có lỗi
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            return false
        }
    }

    /**
     * Tính phần trăm diện tích chồng lấp giữa hai hình chữ nhật
     */
    private fun calculateRectOverlap(
        rect1: android.graphics.Rect, rect2: android.graphics.Rect
    ): Double {
        val left = Math.max(rect1.left, rect2.left)
        val right = Math.min(rect1.right, rect2.right)
        val top = Math.max(rect1.top, rect2.top)
        val bottom = Math.min(rect1.bottom, rect2.bottom)

        if (left >= right || top >= bottom) {
            return 0.0 // Không có phần chồng lấp
        }

        val intersectionArea = (right - left) * (bottom - top)
        val rect1Area = rect1.width() * rect1.height()
        val rect2Area = rect2.width() * rect2.height()

        return intersectionArea.toDouble() / Math.min(rect1Area, rect2Area)
    }

    /**
     * Tìm element chứa text "Force stop", lấy tọa độ và click vào nó
     * @return true nếu tìm thấy và click thành công
     */
    private fun findAndClickForceStopButton(): Boolean {
        try {
            logInfo("Tìm kiếm element Force stop...")
            val root = service.rootInActiveWindow ?: return false

            // Danh sách các text có thể xuất hiện cho nút Force stop
            val forceStopTexts = listOf(
                "Force stop", "FORCE STOP", "Dừng", "Buộc dừng", "Forzar detención", "停止", "강제 중지"
            )

            // Tìm tất cả TextView trong UI
            val allNodes = getAllNodes(root)

            // Tìm TextView có text là "Force stop"
            var forceStopTextNode: AccessibilityNodeInfo? = null

            for (node in allNodes) {
                // Chỉ kiểm tra các TextView
                if (node.className?.toString() == "android.widget.TextView") {
                    val nodeText = node.text?.toString() ?: ""

                    if (forceStopTexts.contains(nodeText)) {
                        logInfo("Đã tìm thấy TextView với text: '$nodeText'")
                        forceStopTextNode = node
                        break
                    }
                }
            }

            if (forceStopTextNode == null) {
                logInfo("Không tìm thấy text node Force stop")
                return false
            }

            // Tìm parent node clickable
            var clickableParent: AccessibilityNodeInfo? = null
            var currentNode = forceStopTextNode

            while (currentNode != null) {
                if (currentNode.isClickable) {
                    clickableParent = currentNode
                    break
                }
                currentNode = currentNode.parent
            }

            if (clickableParent == null) {
                logInfo("Không tìm thấy parent clickable của Force stop")

                // Nếu không tìm thấy parent clickable, thử lấy tọa độ của TextView
                val bounds = forceStopTextNode.getBoundsRect()
                val centerX = bounds.exactCenterX()
                val centerY = bounds.exactCenterY()

                logInfo("Click vào tọa độ trung tâm của text Force stop: ($centerX, $centerY)")
                return clickAtPositionNonBlocking(centerX, centerY, 150)
            }

            // Lấy tọa độ của parent clickable
            val bounds = clickableParent.getBoundsRect()
            val centerX = bounds.exactCenterX()
            val centerY = bounds.exactCenterY()

            logInfo("Đã tìm thấy parent clickable của Force stop với bounds: $bounds")
            logInfo("Click vào tọa độ trung tâm: ($centerX, $centerY)")

            // Click vào tọa độ trung tâm
            return clickAtPositionNonBlocking(centerX, centerY, 150)

        } catch (e: Exception) {
            logError("Lỗi khi tìm và click vào Force stop: ${e.message}", e)
            return false
        }
    }

    /**
     * Click vào nút Force stop dựa trên tọa độ cố định từ log
     */
    private fun clickForceStopButtonFromLog(): Boolean {
        try {
            // Tọa độ của Force stop từ log: Rect(707, 997 - 1036, 1240)
            val leftX = 707f
            val topY = 997f
            val rightX = 1036f
            val bottomY = 1240f

            // Tính tọa độ trung tâm
            val centerX = (leftX + rightX) / 2  // = 871.5f
            val centerY = (topY + bottomY) / 2  // = 1118.5f

            logInfo("Click vào tọa độ đã biết của Force stop: ($centerX, $centerY)")

            // Thử nhiều thời gian nhấn giữ khác nhau
            val clickDurations = listOf(150L, 250L, 400L)

            // Thử click vào điểm chính giữa với các thời gian nhấn khác nhau
            for (duration in clickDurations) {
                logInfo("Thử click với thời gian nhấn: $duration ms")
                val success = clickAtPositionNonBlocking(centerX, centerY, duration)

                if (success) {
                    Thread.sleep(1000)

                    // Kiểm tra xem dialog xác nhận có xuất hiện không
                    val dialogAppeared = checkForConfirmDialog()
                    if (dialogAppeared) {
                        return true
                    }
                }

                Thread.sleep(500)
            }

            // Thử click vào các vị trí khác nhau xung quanh Force stop
            val offsetPoints = listOf(
                // Trên nút
                Pair(centerX, topY + (bottomY - topY) * 0.25f),
                // Dưới nút
                Pair(centerX, topY + (bottomY - topY) * 0.75f),
                // Bên trái
                Pair(leftX + (rightX - leftX) * 0.25f, centerY),
                // Bên phải
                Pair(leftX + (rightX - leftX) * 0.75f, centerY),
                // Góc trên bên trái
                Pair(leftX + (rightX - leftX) * 0.25f, topY + (bottomY - topY) * 0.25f),
                // Góc trên bên phải
                Pair(leftX + (rightX - leftX) * 0.75f, topY + (bottomY - topY) * 0.25f),
                // Góc dưới bên trái
                Pair(leftX + (rightX - leftX) * 0.25f, topY + (bottomY - topY) * 0.75f),
                // Góc dưới bên phải
                Pair(leftX + (rightX - leftX) * 0.75f, topY + (bottomY - topY) * 0.75f)
            )

            // Thử với từng vị trí
            for ((index, point) in offsetPoints.withIndex()) {
                logInfo("Thử click vị trí ${index + 1}: (${point.first}, ${point.second})")
                val success = clickAtPositionNonBlocking(point.first, point.second, 200)

                if (success) {
                    Thread.sleep(1000)

                    // Kiểm tra xem dialog xác nhận có xuất hiện không
                    val dialogAppeared = checkForConfirmDialog()
                    if (dialogAppeared) {
                        return true
                    }
                }

                Thread.sleep(500)
            }

            // Thử một cách khác: sử dụng click với ACTION_DOWN và ACTION_UP riêng biệt
            try {
                logInfo("Thử phương pháp click với ACTION_DOWN/UP riêng biệt")

                val gestureDetector = object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription) {
                        logInfo("Gesture hoàn thành")
                    }

                    override fun onCancelled(gestureDescription: GestureDescription) {
                        logInfo("Gesture bị hủy")
                    }
                }

                // Tạo path cho ACTION_DOWN
                val downPath = Path()
                downPath.moveTo(centerX, centerY)

                // Tạo gesture cho DOWN
                val downStroke = GestureDescription.StrokeDescription(downPath, 0, 10)
                val downGesture = GestureDescription.Builder().addStroke(downStroke).build()

                // Thực hiện ACTION_DOWN
                service.dispatchGesture(downGesture, gestureDetector, null)

                // Chờ một khoảng thời gian
                Thread.sleep(200)

                // Tạo path cho ACTION_UP
                val upPath = Path()
                upPath.moveTo(centerX, centerY)

                // Tạo gesture cho UP
                val upStroke = GestureDescription.StrokeDescription(upPath, 0, 10)
                val upGesture = GestureDescription.Builder().addStroke(upStroke).build()

                // Thực hiện ACTION_UP
                service.dispatchGesture(upGesture, gestureDetector, null)

                // Chờ kiểm tra kết quả
                Thread.sleep(1000)

                // Kiểm tra xem dialog xác nhận có xuất hiện không
                val dialogAppeared = checkForConfirmDialog()
                if (dialogAppeared) {
                    return true
                }
            } catch (e: Exception) {
                logError("Lỗi khi thực hiện ACTION_DOWN/UP: ${e.message}", e)
            }

            // Nếu tất cả các phương pháp đều thất bại, báo lỗi
            logError("Không thể click vào Force stop sau khi thử tất cả phương pháp")
            return false

        } catch (e: Exception) {
            logError("Lỗi khi click vào tọa độ Force stop: ${e.message}", e)
            return false
        }
    }

    /**
     * Kiểm tra xem dialog xác nhận có xuất hiện không sau khi click Force stop
     */
    private fun checkForConfirmDialog(): Boolean {
        try {
            // Kiểm tra UI hiện tại xem có phải là dialog xác nhận không
            val root = service.rootInActiveWindow
            if (root != null) {
                // Tiêu chí 1: Package name khác với settings
                val packageName = root.packageName?.toString() ?: ""
                if (packageName != "com.android.settings") {
                    logInfo("Package name đã thay đổi sang $packageName, có thể là dialog xác nhận")
                    return true
                }

                // Tiêu chí 2: Tìm text "OK" hoặc các biến thể xác nhận
                val confirmTexts =
                    listOf("OK", "Ok", "ok", "Đồng ý", "Xác nhận", "Yes", "確定", "是", "예")
                for (text in confirmTexts) {
                    val nodes = root.findAccessibilityNodeInfosByText(text)
                    if (nodes.isNotEmpty()) {
                        logInfo("Tìm thấy text '$text' trong dialog")
                        nodes.forEach { it.safeRecycle() }
                        return true
                    }
                }

                // Tiêu chí 3: Đếm số lượng node ít hơn (dialog thường có ít node hơn)
                val nodeCount = getAllNodes(root).size
                logInfo("Số lượng node trong UI hiện tại: $nodeCount")
                if (nodeCount < 20) {  // Dialog thường có ít hơn 20 node
                    logInfo("Số lượng node ít, có thể là dialog xác nhận")
                    return true
                }
            }

            return false
        } catch (e: Exception) {
            logError("Lỗi khi kiểm tra dialog xác nhận: ${e.message}", e)
            return false
        }
    }

    /**
     * Ghi log chi tiết về cấu trúc UI hiện tại để debug
     */
    private fun dumpUIHierarchy(root: AccessibilityNodeInfo?) {
        if (root == null) return

        var nodeCount = 0
        val sb = StringBuilder()
        sb.appendLine("=== UI HIERARCHY DUMP ===")

        fun dumpNode(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null) return
            nodeCount++

            val indent = "  ".repeat(depth)
            val className = node.getClassNameString()
            val id = node.viewIdResourceName ?: "null"
            val text = node.getTextString()
            val contentDesc = node.getContentDescString()
            val bounds = node.getBoundsRect()
            val clickable = node.isClickable

            sb.appendLine("$indent[$depth] Class: $className")
            sb.appendLine("$indent     ID: $id")
            sb.appendLine("$indent     Text: '$text'")
            sb.appendLine("$indent     ContentDesc: '$contentDesc'")
            sb.appendLine("$indent     Bounds: $bounds")
            sb.appendLine("$indent     Clickable: $clickable")

            for (i in 0 until node.childCount) {
                dumpNode(node.getChild(i), depth + 1)
            }
        }

        dumpNode(root, 0)
        sb.appendLine("=== END DUMP (Nodes: $nodeCount) ===")
//        logInfo(sb.toString())
    }

    /**
     * Tìm tất cả các button trong UI
     */
    private fun findAllButtonsInUI(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> {
        val buttons = mutableListOf<AccessibilityNodeInfo>()

        if (root == null) return buttons

        // Hàm đệ quy để duyệt cây UI
        fun findButtons(node: AccessibilityNodeInfo?) {
            if (node == null) return

            // Kiểm tra nếu node là button
            val className = node.getClassNameString()
            if (className == "android.widget.Button") {
                buttons.add(node)
            }

            // Duyệt các node con
            for (i in 0 until node.childCount) {
                findButtons(node.getChild(i))
                if (buttons.isNotEmpty()) return // Dừng duyệt khi tìm thấy
            }
        }

        findButtons(root)
        return buttons
    }

    /**
     * Tìm và click vào nút xác nhận (OK, Đồng ý, v.v.) trong dialog
     * @return true nếu tìm thấy và click thành công
     */
    private fun findAndClickConfirmButton(): Boolean {
        try {
            logInfo("Bắt đầu tìm nút xác nhận trong dialog...")
            val root = service.rootInActiveWindow ?: return false

            // Ghi log toàn bộ cây UI để phân tích
            dumpUIHierarchy(root)

            // Danh sách các text xác nhận trong các ngôn ngữ khác nhau
            val confirmTexts = listOf(
                "OK",
                "Ok",
                "ok",
                "Đồng ý",
                "Xác nhận",
                "Yes",
                "Có",
                "確定",
                "是",
                "예",
                "Si",
                "Oui",
                "Bueno"
            )

            // Lấy tất cả node trong cây UI
            val allNodes = getAllNodes(root)
            logInfo("Tổng số nodes trong dialog: ${allNodes.size}")

            // Tìm tất cả node có text xác nhận (Button hoặc TextView)
            val confirmNodes = allNodes.filter { node ->
                val nodeText = node.text?.toString() ?: ""
                val nodeDesc = node.contentDescription?.toString() ?: ""

                confirmTexts.any {
                    nodeText == it || nodeText.contains(it) || nodeDesc == it || nodeDesc.contains(
                        it
                    )
                }
            }

            logInfo("Tìm thấy ${confirmNodes.size} node có text xác nhận")

            if (confirmNodes.isNotEmpty()) {
                // Duyệt qua các node có text xác nhận
                for ((index, confirmNode) in confirmNodes.withIndex()) {
                    val nodeText = confirmNode.text?.toString() ?: ""
                    val nodeDesc = confirmNode.contentDescription?.toString() ?: ""
                    val className = confirmNode.className?.toString() ?: "unknown"
                    val bounds = confirmNode.getBoundsRect()
                    val isClickable = confirmNode.isClickable

                    logInfo("Chi tiết node xác nhận #${index + 1}: class=$className, text='$nodeText', desc='$nodeDesc', bounds=$bounds, clickable=$isClickable")

                    // Nếu node đã clickable, thử click trực tiếp
                    if (isClickable) {
                        logInfo("Node xác nhận đã clickable, click trực tiếp")
                        val clickSuccess = clickNode(confirmNode)

                        if (clickSuccess) {
                            logInfo("Đã click thành công vào node xác nhận")
                            return true
                        } else {
                            // Nếu click tiêu chuẩn thất bại, thử click bằng tọa độ
                            logInfo("Click tiêu chuẩn thất bại, thử click bằng tọa độ")
                            val centerX = bounds.exactCenterX()
                            val centerY = bounds.exactCenterY()
                            clickAtPositionNonBlocking(centerX, centerY, 250)
                            Thread.sleep(1000)
                            return true
                        }
                    } else {
                        // Tìm parent clickable
                        logInfo("Node xác nhận không clickable, tìm parent clickable")
                        var currentNode = confirmNode
                        var parentLevel = 0

                        while (currentNode.parent != null) {
                            parentLevel++
                            val parent = currentNode.parent
                            val parentClass = parent.className?.toString() ?: "unknown"
                            val parentBounds = parent.getBoundsRect()
                            val parentClickable = parent.isClickable

                            logInfo("Parent Level $parentLevel: $parentClass, Bounds: $parentBounds, Clickable: $parentClickable")

                            if (parentClickable) {
                                logInfo("Tìm thấy parent clickable tại level $parentLevel")

                                // Click vào parent clickable
                                val clickSuccess = clickNode(parent)

                                if (clickSuccess) {
                                    logInfo("Đã click thành công vào parent clickable của node xác nhận")
                                    return true
                                } else {
                                    // Nếu click tiêu chuẩn thất bại, thử click bằng tọa độ
                                    logInfo("Click tiêu chuẩn thất bại, thử click bằng tọa độ")
                                    val centerX = parentBounds.exactCenterX()
                                    val centerY = parentBounds.exactCenterY()
                                    clickAtPositionNonBlocking(centerX, centerY, 250)
                                    Thread.sleep(1000)
                                    return true
                                }
                            }

                            // Di chuyển lên parent tiếp theo
                            currentNode = parent
                        }

                        // Nếu không tìm thấy parent clickable, thử click trực tiếp vào node
                        logInfo("Không tìm thấy parent clickable, thử click trực tiếp vào node xác nhận")
                        val centerX = bounds.exactCenterX()
                        val centerY = bounds.exactCenterY()
                        clickAtPositionNonBlocking(centerX, centerY, 250)
                        Thread.sleep(1000)
                        return true
                    }
                }
            } else {
                // Nếu không tìm thấy node xác nhận bằng text, thử các phương pháp khác

                // Phương pháp 1: Tìm các Button trong dialog
                logInfo("Không tìm thấy node xác nhận bằng text, tìm Button trong dialog")
                val buttons = allNodes.filter { node ->
                    val className = node.className?.toString() ?: ""
                    className == "android.widget.Button" || className.endsWith("Button")
                }

                if (buttons.isNotEmpty()) {
                    logInfo("Tìm thấy ${buttons.size} Button trong dialog")

                    // Ưu tiên các Button bên phải (thường là nút OK)
                    val sortedButtons = buttons.sortedByDescending { it.getBoundsRect().right }
                    val targetButton = sortedButtons.first()

                    val bounds = targetButton.getBoundsRect()
                    val className = targetButton.className?.toString() ?: "unknown"
                    val isClickable = targetButton.isClickable

                    logInfo("Thử click vào Button bên phải nhất: $className, bounds=$bounds, clickable=$isClickable")

                    if (isClickable) {
                        clickNode(targetButton)
                    } else {
                        // Click vào tọa độ trung tâm
                        val centerX = bounds.exactCenterX()
                        val centerY = bounds.exactCenterY()
                        clickAtPositionNonBlocking(centerX, centerY, 250)
                    }

                    Thread.sleep(1000)
                    return true
                }

                // Phương pháp 2: Dựa vào vị trí tiêu chuẩn của nút OK
                logInfo("Không tìm thấy Button, dùng vị trí tiêu chuẩn")
                //val clickSuccess = clickAtDialogButtonPosition()
                return false
            }

            return false
        } catch (e: Exception) {
            logError("Lỗi khi tìm và click nút xác nhận: ${e.message}", e)
            return false
        }
    }

    /**
     * Tìm node theo một phần của contentDescription
     * @return node tìm thấy hoặc null nếu không tìm thấy (tự động theo dõi node trả về để dọn dẹp)
     */
    fun findNodeByPartialDesc(
        root: AccessibilityNodeInfo?, partialDesc: String
    ): AccessibilityNodeInfo? {
        if (root == null) {
            logDebug("Root node is null when finding node by partial description: $partialDesc")
            return null
        }

        if (!isNodeValid(root)) {
            logError("Root node không hợp lệ khi tìm theo một phần contentDescription: $partialDesc")
            return null
        }

        try {
            logInfo("Đang tìm node với một phần contentDescription: '$partialDesc'")
            val allNodes = getAllNodes(root) // Lấy tất cả các node để duyệt
            val result = allNodes.firstOrNull { node ->
                node.getContentDescString().contains(partialDesc, ignoreCase = true)
            }

            if (result != null) {
                val bounds = result.getBoundsRect()
                val className = result.getClassNameString()
                val id = result.viewIdResourceName ?: "null"
                val nodeDesc = result.getContentDescString()
                logInfo("Đã tìm thấy node với một phần contentDescription '$partialDesc'. Chi tiết: bounds=$bounds, class=$className, id=$id, desc='$nodeDesc'")

                // Tạo bản sao và theo dõi node
                val trackedNode = obtainAndTrackNode(result)

                // Recycle node gốc nếu nó khác với bản sao (mặc dù obtainAndTrackNode đã tạo bản sao)
                // Tuy nhiên, allNodes chứa các node gốc, nên không cần recycle ở đây nếu trackedNode được trả về.
                // Chỉ cần đảm bảo các node không dùng trong allNodes được xử lý (nếu có)
                // Hiện tại getAllNodes không tạo bản sao, nên không cần recycle ở đây.

                return trackedNode
            } else {
                logInfo("Không tìm thấy node với một phần contentDescription '$partialDesc'")
                return null
            }
        } catch (e: Exception) {
            logError("Lỗi khi tìm node theo một phần contentDescription: $partialDesc", e)
            return null
        } finally {
            // Không recycle root ở đây vì nó được truyền từ bên ngoài
            // Các node trong allNodes cũng không nên recycle ở đây vì chúng có thể đang được sử dụng
        }
    }

    /**
     * Đợi node xuất hiện theo một phần contentDescription (suspending function)
     */
    suspend fun waitForNodeByPartialDesc(
        partialDesc: String, timeout: Long = 5000L, interval: Long = 300L
    ): AccessibilityNodeInfo? {
        return waitForNode(
            predicate = { node ->
                node.getContentDescString().contains(partialDesc, ignoreCase = true)
            }, timeout = timeout, interval = interval
        ).also { node ->
            if (node != null) {
                logger?.log("Đã tìm thấy node chứa contentDescription: $partialDesc")
            } else {
                logger?.log("Hết thời gian chờ khi tìm node chứa contentDescription: $partialDesc")
            }
        }
    }

    /**
     * Robust click handler để xử lý các trường hợp node có bounds không hợp lệ
     */
    fun clickNodeRobust(
        accessibilityService: AccessibilityService, targetResourceId: String, maxRetries: Int = 5
    ): Boolean {
        logger?.log("🎯 Bắt đầu click robust cho: $targetResourceId")

        for (attempt in 1..maxRetries) {
            logger?.log("🔄 Attempt $attempt/$maxRetries")

            // Tìm node mới mỗi lần thử
            val node = findNodeById(accessibilityService, targetResourceId)
            if (node == null) {
                logger?.log("❌ Không tìm thấy node ở attempt $attempt")
                Thread.sleep(1000)
                continue
            }

            val bounds = node.getBoundsRect()
            val text = node.getTextString()
            val isVisible = node.isVisibleToUser
            val isEnabled = node.isEnabled
            val isClickable = node.isClickable

            logger?.log("📊 Attempt $attempt - bounds=$bounds, visible=$isVisible, enabled=$isEnabled, clickable=$isClickable")

            // Kiểm tra bounds có hợp lệ không
            if (isValidBounds(bounds)) {
                logger?.log("✅ Bounds hợp lệ ở attempt $attempt")

                // Nếu node visible và enabled → thử click
                if (isVisible && isEnabled && isClickable) {
                    logger?.log("🎯 Node sẵn sàng, thử click...")
                    if (performClick(node)) {
                        node.recycle()
                        return true
                    }
                } else {
                    logger?.log("⚠️ Node chưa sẵn sàng: visible=$isVisible, enabled=$isEnabled, clickable=$isClickable")
                }

                // Thử scroll để đưa node vào view
                if (!isVisible) {
                    logger?.log("🔄 Node không visible, thử scroll...")
                    scrollToMakeNodeVisible(node)
                }

            } else {
                logger?.log("❌ Bounds không hợp lệ: $bounds")

                // Thử scroll page để refresh UI
                performPageScroll(accessibilityService)
            }

            node.recycle()

            // Đợi UI stable trước attempt tiếp theo
            val waitTime = when (attempt) {
                1 -> 500L
                2 -> 1000L
                3 -> 1500L
                else -> 2000L
            }
            logger?.log("⏳ Đợi ${waitTime}ms trước attempt tiếp theo...")
            Thread.sleep(waitTime)
        }

        logger?.log("❌ Thất bại sau $maxRetries attempts")
        return false
    }

    /**
     * Kiểm tra bounds có hợp lệ không
     */
    private fun isValidBounds(bounds: Rect): Boolean {
        return bounds.left >= 0 && bounds.top >= 0 && bounds.right > bounds.left && bounds.bottom > bounds.top && bounds.width() > 0 && bounds.height() > 0
    }

    /**
     * Thực hiện click với nhiều phương pháp
     */
    private fun performClick(node: AccessibilityNodeInfo): Boolean {
        // Phương pháp 1: Click tiêu chuẩn
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            logger?.log("✅ Click tiêu chuẩn thành công")
            return true
        }

        // Phương pháp 2: Click parent
        val parent = node.parent
        if (parent != null && parent.isClickable && parent.isVisibleToUser) {
            logger?.log("🔄 Thử click parent...")
            if (parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                logger?.log("✅ Click parent thành công")
                parent.recycle()
                return true
            }
            parent.recycle()
        }

        // Phương pháp 3: Click bằng tọa độ
        logger?.log("🔄 Thử click bằng tọa độ...")
        val bounds = node.getBoundsRect()
        if (isValidBounds(bounds)) {
            val success = clickAtPositionNonBlocking(bounds.exactCenterX(), bounds.exactCenterY(), 150)
            if (success) {
                logger?.log("✅ Click bằng tọa độ thành công")
                return true
            }
        }

        return false
    }

    /**
     * Scroll để node hiển thị
     */
    private fun scrollToMakeNodeVisible(node: AccessibilityNodeInfo) {
        var scrollableParent = node.parent
        while (scrollableParent != null && !scrollableParent.isScrollable) {
            scrollableParent = scrollableParent.parent
        }

        if (scrollableParent != null) {
            // Kiểm tra xem node có thực sự cần scroll không
            val nodeBounds = node.getBoundsRect()
            val scrollBounds = scrollableParent.getBoundsRect()
            val needsScroll = nodeBounds.top > scrollBounds.bottom || nodeBounds.bottom < scrollBounds.top
            
            if (needsScroll) {
                logger?.log("🔄 Node cần scroll, đang scroll...")
                scrollableParent.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            } else {
                logger?.log("✅ Node đã hiển thị, không cần scroll")
            }
            scrollableParent.recycle()
        }
    }

    /**
     * Scroll page
     */
    private fun performPageScroll(accessibilityService: AccessibilityService) {
        val displayMetrics = accessibilityService.resources.displayMetrics
        val height = displayMetrics.heightPixels
        val width = displayMetrics.widthPixels

        val startX = width / 2f
        val startY = height * 0.8f
        val endY = height * 0.2f

        logger?.log("🔄 Đang scroll page...")
        val path = Path()
        path.moveTo(startX, startY)
        path.lineTo(startX, endY)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 500))
            .build()
        accessibilityService.dispatchGesture(gesture, null, null)
    }

    // =============== Shell interaction APIs (tap, text, swipe, key) ===============
    private fun execShell(cmd: String): Boolean {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
            val exit = proc.waitFor()
            exit == 0
        } catch (e: Exception) {
            logDebug("Shell exec lỗi: ${e.message}")
            false
        }
    }

    fun performShellTap(x: Float, y: Float): Boolean {
        val cmd = "input tap ${x.toInt()} ${y.toInt()}"
        val ok = execShell(cmd)
        if (!ok) logDebug("Shell tap thất bại: $cmd")
        return ok
    }

    fun performShellSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 200L): Boolean {
        val cmd = "input swipe ${x1.toInt()} ${y1.toInt()} ${x2.toInt()} ${y2.toInt()} ${durationMs}"
        val ok = execShell(cmd)
        if (!ok) logDebug("Shell swipe thất bại: $cmd")
        return ok
    }

    fun performShellInputText(text: String): Boolean {
        val escaped = text.replace(" ", "%s")
        val cmd = "input text $escaped"
        val ok = execShell(cmd)
        if (!ok) logDebug("Shell input text thất bại: $cmd")
        return ok
    }

    fun performShellKeyEvent(keyCode: Int): Boolean {
        val cmd = "input keyevent $keyCode"
        val ok = execShell(cmd)
        if (!ok) logDebug("Shell keyevent thất bại: $cmd")
        return ok
    }

    // =============== Screencap and region crop ===============
    private fun performShellScreencap(outputPath: String): String {
        return try {
            val ok = execShell("screencap -p $outputPath")
            if (ok) outputPath else ""
        } catch (e: Exception) {
            logDebug("Không thể screencap: ${e.message}")
            ""
        }
    }

    fun captureFullScreenPng(): String {
        val dir = service.getExternalFilesDir("screens")
        if (dir == null) {
            logDebug("externalFilesDir null")
            return ""
        }
        if (!dir.exists()) dir.mkdirs()
        val filePath = java.io.File(dir, "screen_${System.currentTimeMillis()}.png").absolutePath
        val saved = performShellScreencap(filePath)
        if (saved.isNotEmpty()) logDebug("Đã lưu screencap: $saved")
        return saved
    }

    fun captureRegionToFile(screenLeft: Int, screenTop: Int, screenRight: Int, screenBottom: Int): String {
        val full = captureFullScreenPng()
        if (full.isEmpty()) return ""
        return try {
            val bmp = android.graphics.BitmapFactory.decodeFile(full) ?: return ""
            val left = screenLeft.coerceAtLeast(0)
            val top = screenTop.coerceAtLeast(0)
            val width = (screenRight - screenLeft).coerceAtLeast(1)
            val height = (screenBottom - screenTop).coerceAtLeast(1)
            val cropped = android.graphics.Bitmap.createBitmap(
                bmp,
                left.coerceAtMost(bmp.width - 1),
                top.coerceAtMost(bmp.height - 1),
                width.coerceAtMost(bmp.width - left),
                height.coerceAtMost(bmp.height - top)
            )
            val dir = service.getExternalFilesDir("screens") ?: return ""
            if (!dir.exists()) dir.mkdirs()
            val outFile = java.io.File(dir, "region_${System.currentTimeMillis()}.png")
            java.io.FileOutputStream(outFile).use { fos ->
                cropped.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos)
            }
            logDebug("Đã lưu region: ${outFile.absolutePath}")
            outFile.absolutePath
        } catch (e: Exception) {
            logDebug("captureRegionToFile lỗi: ${e.message}")
            ""
        }
    }

    fun captureElementToFile(boundsInScreen: Rect): String {
        return captureRegionToFile(boundsInScreen.left, boundsInScreen.top, boundsInScreen.right, boundsInScreen.bottom)
    }

    data class TemplateMatchResult(
        val found: Boolean,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val score: Double,
        val debugImagePath: String?
    )

    fun captureAndMatchTemplate(templatePngPath: String, threshold: Double = 0.85, autoTap: Boolean = true): Boolean {
        val screenPath = captureFullScreenPng()
        if (screenPath.isEmpty()) return false
        val result = tryMatchTemplate(screenPath, templatePngPath, threshold)
        if (result?.found == true) {
            logInfo("Match thành công tại (${result.x},${result.y}) size ${result.width}x${result.height} score=${"%.3f".format(result.score)}")
            if (autoTap) {
                val cx = (result.x + result.width / 2f)
                val cy = (result.y + result.height / 2f)
                if (preferShellInteraction) {
                    if (!performShellTap(cx, cy)) clickAtPositionNonBlocking(cx, cy, 100)
                } else {
                    clickAtPositionNonBlocking(cx, cy, 100)
                }
            }
            return true
        }
        return false
    }

    private fun tryMatchTemplate(screenPath: String, templatePath: String, threshold: Double): TemplateMatchResult? {
        // Chỉ sử dụng Bitmap matching (OpenCV đã được xóa)
        return tryMatchTemplateBitmap(screenPath, templatePath, threshold)
    }

    private fun tryMatchTemplateBitmap(screenPath: String, templatePath: String, threshold: Double): TemplateMatchResult? {
        val screen = android.graphics.BitmapFactory.decodeFile(screenPath) ?: return null
        val templ = android.graphics.BitmapFactory.decodeFile(templatePath) ?: return null
        if (templ.width > screen.width || templ.height > screen.height) return null
        val maxDim = 800
        val scaleS = maxOf(1.0, maxOf(screen.width, screen.height) / maxDim.toDouble())
        val scaleT = maxOf(1.0, maxOf(templ.width, templ.height) / maxDim.toDouble())
        val scale = maxOf(scaleS, scaleT)
        val sBmp = if (scale > 1.0) android.graphics.Bitmap.createScaledBitmap(screen, (screen.width/scale).toInt(), (screen.height/scale).toInt(), true) else screen
        val tBmp = if (scale > 1.0) android.graphics.Bitmap.createScaledBitmap(templ, (templ.width/scale).toInt(), (templ.height/scale).toInt(), true) else templ
        val sW = sBmp.width; val sH = sBmp.height
        val tW = tBmp.width; val tH = tBmp.height
        val sPixels = IntArray(sW * sH)
        val tPixels = IntArray(tW * tH)
        sBmp.getPixels(sPixels, 0, sW, 0, 0, sW, sH)
        tBmp.getPixels(tPixels, 0, tW, 0, 0, tW, tH)
        fun lum(c: Int): Int { val r=(c ushr 16) and 0xFF; val g=(c ushr 8) and 0xFF; val b=c and 0xFF; return (0.299*r + 0.587*g + 0.114*b).toInt() }
        val tMean = tPixels.asSequence().map { lum(it) }.average()
        var bestScore = -1.0; var bestX = 0; var bestY = 0
        val tNorm = kotlin.math.sqrt(tPixels.asSequence().map { val d = lum(it) - tMean; (d*d).toDouble() }.sum().coerceAtLeast(1e-6))
        for (y in 0..(sH - tH)) {
            for (x in 0..(sW - tW)) {
                var sMean = 0.0; var count = 0
                var idxS = y*sW + x
                for (j in 0 until tH) { var idxRow = idxS; for (i in 0 until tW) { sMean += lum(sPixels[idxRow]); idxRow++; count++ }; idxS += sW }
                sMean /= count
                var numerator = 0.0; var denomPart = 0.0
                idxS = y*sW + x; var idxT = 0
                for (j in 0 until tH) { var rowS = idxS; for (i in 0 until tW) { val sv = lum(sPixels[rowS]) - sMean; val tv = lum(tPixels[idxT]) - tMean; numerator += sv*tv; denomPart += sv*sv; rowS++; idxT++ }; idxS += sW }
                val denom = kotlin.math.sqrt(denomPart.coerceAtLeast(1e-6)) * tNorm
                val score = if (denom == 0.0) -1.0 else numerator / denom
                if (score > bestScore) { bestScore = score; bestX = x; bestY = y }
            }
        }
        val found = bestScore >= threshold
        val scaleF = scale.toFloat()
        val x0 = (bestX * scaleF).toInt(); val y0 = (bestY * scaleF).toInt(); val w0 = (tW * scaleF).toInt(); val h0 = (tH * scaleF).toInt()
        val debugPath = if (found) drawDebugRectOnBitmap(screen, x0, y0, w0, h0) else null
        return TemplateMatchResult(found, x0, y0, w0, h0, bestScore, debugPath)
    }

    private fun drawDebugRectOnBitmap(screenBmp: android.graphics.Bitmap, x: Int, y: Int, w: Int, h: Int): String? {
        return try {
            val dbg = screenBmp.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
            val c = android.graphics.Canvas(dbg)
            val p = android.graphics.Paint().apply { color = android.graphics.Color.RED; style = android.graphics.Paint.Style.STROKE; strokeWidth = 4f }
            c.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), p)
            val dir = service.getExternalFilesDir("screens") ?: return null
            if (!dir.exists()) dir.mkdirs()
            val outFile = java.io.File(dir, "match_${System.currentTimeMillis()}.png")
            java.io.FileOutputStream(outFile).use { fos -> dbg.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos) }
            logDebug("Đã lưu debug match: ${outFile.absolutePath}")
            outFile.absolutePath
        } catch (e: Exception) { logDebug("drawDebugRectOnBitmap lỗi: ${e.message}"); null }
    }

    /**
     * Helper function to find node by resource ID
     */
    private fun findNodeById(
        accessibilityService: AccessibilityService, resourceId: String
    ): AccessibilityNodeInfo? {
        val rootNode = accessibilityService.rootInActiveWindow ?: return null
        return findNodeByIdRecursive(rootNode, resourceId)
    }

    private fun findNodeByIdRecursive(
        node: AccessibilityNodeInfo, resourceId: String
    ): AccessibilityNodeInfo? {
        if (node.viewIdResourceName == resourceId) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            child?.let {
                val result = findNodeByIdRecursive(it, resourceId)
                if (result != null) {
                    return result
                }
                it.recycle()
            }
        }

        return null
    }

    /**
     * Extension functions for AccessibilityNodeInfo
     */
    fun AccessibilityNodeInfo?.getTextString(): String {
        return this?.text?.toString() ?: ""
    }

    fun AccessibilityNodeInfo?.getContentDescString(): String {
        return this?.contentDescription?.toString() ?: ""
    }

    fun AccessibilityNodeInfo?.getClassNameString(): String {
        return this?.className?.toString() ?: ""
    }

    fun AccessibilityNodeInfo?.getBoundsRect(): Rect {
        val rect = Rect()
        this?.getBoundsInScreen(rect)
        return rect
    }

    /**
     * Sử dụng robust click
     */
    fun clickContinueButtonRobust(
        accessibilityService: AccessibilityService, logger: Logger
    ): Boolean {
        return clickNodeRobust(
            accessibilityService, "com.ss.android.ugc.trill:id/dq8", maxRetries = 5
        )
    }

    private suspend fun humanizedDelay(min: Long = 200, max: Long = 500) {
        val delayTime = Random.nextLong(min, max)
        delay(delayTime)
        logDebug("Đã thêm độ trễ giống người dùng: ${delayTime}ms")
    }

    /**
     * Tải và lưu ảnh từ URL vào thư viện ảnh của thiết bị.
     * @param imageUrl URL của ảnh cần tải.
     * @param fileName Tên file để lưu (ví dụ: "my_image.jpg").
     * @return Đường dẫn của ảnh đã lưu hoặc null nếu thất bại.
     */
    suspend fun saveImageFromUrl(imageUrl: String, fileName: String): String? = withContext(Dispatchers.IO) {
        try {
            logInfo("Bắt đầu tải ảnh từ URL: $imageUrl")
            val url = java.net.URL(imageUrl)
            val connection = url.openConnection() as java.net.HttpURLConnection
            connection.doInput = true
            connection.connect()
            val inputStream = connection.inputStream
            val bitmap = android.graphics.BitmapFactory.decodeStream(inputStream)
            inputStream.close()

            if (bitmap == null) {
                logError("Không thể giải mã ảnh từ URL: $imageUrl")
                return@withContext null
            }

            logInfo("Đã tải và giải mã ảnh thành công. Bắt đầu lưu...")

            val savedImageUri: Uri?

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val resolver = service.contentResolver
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
                }
                savedImageUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                if (savedImageUri == null) {
                    logError("Không thể tạo file ảnh trong MediaStore.")
                    return@withContext null
                }
                resolver.openOutputStream(savedImageUri).use { outputStream ->
                    if (outputStream == null) {
                        logError("Không thể mở output stream cho: $savedImageUri")
                        return@withContext null
                    }
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 100, outputStream)
                    logInfo("Đã lưu ảnh thành công vào: $savedImageUri")
                }
            } else {
                @Suppress("DEPRECATION")
                val imagesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                if (!imagesDir.exists()) {
                    imagesDir.mkdirs()
                }
                val imageFile = java.io.File(imagesDir, fileName)
                java.io.FileOutputStream(imageFile).use { outputStream ->
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 100, outputStream)
                    logInfo("Đã lưu ảnh thành công vào: ${imageFile.absolutePath}")
                }

                // Quét file để hiển thị trong thư viện
                val mediaScanIntent = Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE)
                savedImageUri = Uri.fromFile(imageFile)
                mediaScanIntent.data = savedImageUri
                service.sendBroadcast(mediaScanIntent)
            }

            return@withContext savedImageUri.toString()
        } catch (e: Exception) {
            logError("Lỗi khi tải hoặc lưu ảnh từ URL: $imageUrl", e)
            e.printStackTrace()
            return@withContext null
        }
    }

    fun findNode(
        predicate: (AccessibilityNodeInfo) -> Boolean,
        timeout: Long = DEFAULT_TIMEOUT,
        startNode: AccessibilityNodeInfo? = null
    ): AccessibilityNodeInfo? {
        val root = startNode ?: service.rootInActiveWindow ?: return null
        val latch = java.util.concurrent.CountDownLatch(1)
        var foundNode: AccessibilityNodeInfo? = null

        val startTime = System.currentTimeMillis()
        val runnable = object : Runnable {
            override fun run() {
                if (System.currentTimeMillis() - startTime > timeout) {
                    latch.countDown()
                    return
                }

                val result = findNodeRecursive(root, predicate)
                if (result != null) {
                    foundNode = result
                    latch.countDown()
                } else {
                    handler.postDelayed(this, 100) // Check again
                }
            }
        }
        handler.post(runnable)
        latch.await(timeout + 500, java.util.concurrent.TimeUnit.MILLISECONDS)
        handler.removeCallbacks(runnable)

        if (foundNode == null) {
            // Cập nhật node gốc để tránh dữ liệu cũ cho lần quét tiếp theo
            try { root.refresh() } catch (_: Exception) {}
            root.recycle()
        }
        return foundNode
    }
    
    suspend fun clickNodeWith(
        predicate: (AccessibilityNodeInfo) -> Boolean,
        description: String,
        timeout: Long = DEFAULT_TIMEOUT
    ): Boolean {
        val node = findNode(predicate, timeout)
        if (node != null) {
            logInfo("Tìm thấy $description")
            val clicked = clickNode(node)
            recycleNode(node)
            return clicked
        }
        logInfo("Không tìm thấy $description")
        return false
    }

    private fun findNodeRecursive(node: AccessibilityNodeInfo, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        // Check current node. If it matches, return a new copy.
        if (predicate(node)) {
            return AccessibilityNodeInfo.obtain(node)
        }

        // Recursively check children
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                try {
                    val found = findNodeRecursive(child, predicate)
                    if (found != null) {
                        // Found in a descendant, return it up the call stack
                        return found
                    }
                } finally {
                    // We are done with this child (and its descendants), so recycle it.
                    child.recycle()
                }
            }
        }

        // Not found in this node or any of its descendants
        return null
    }

    /**
     * MỚI: Click vào một node dựa trên chỉ số của nó trên màn hình.
     * Rất hữu ích để debug hoặc khi các phương thức tìm kiếm khác thất bại.
     *
     * @param index Chỉ số của node cần click (tính từ 0).
     * @param logTag Tag để ghi log cho hành động này.
     * @return `true` nếu tìm thấy và click thành công, ngược lại `false`.
     */
    fun clickNodeByIndex(index: Int, logTag: String = "ClickByIndex"): Boolean {
        val rootNode = service.rootInActiveWindow ?: run {
            logError("[$logTag] Không thể lấy root node của cửa sổ đang hoạt động.", null)
            return false
        }

        val allNodes = mutableListOf<AccessibilityNodeInfo>()
        collectAllNodes(rootNode, allNodes)
        rootNode.recycle() // Dọn dẹp root node ngay sau khi dùng xong

        logInfo("[$logTag] Tổng số node trên màn hình: ${allNodes.size}. Đang tìm node ở chỉ số: $index")

        if (index < 0 || index >= allNodes.size) {
            logError("[$logTag] Chỉ số $index nằm ngoài phạm vi hợp lệ (0 đến ${allNodes.size - 1}).", null)
            allNodes.forEach { it.recycle() } // Dọn dẹp tất cả các node đã thu thập
            return false
        }

        val targetNode = allNodes[index]
        if (!isNodeValid(targetNode)) {
            logError("[$logTag] Node ở chỉ số $index không hợp lệ hoặc đã bị recycle.", null)
            allNodes.forEach { it.recycle() }
            return false
        }

        val isClickable = targetNode.isClickable
        val nodeText = targetNode.text ?: targetNode.contentDescription ?: "N/A"
        logInfo("[$logTag] Đã tìm thấy node ở chỉ số $index. Văn bản: '$nodeText'. Có thể click: $isClickable")

        val success = performClick(targetNode)

        if (success) {
            logInfo("[$logTag] Đã click thành công vào node ở chỉ số $index.")
        } else {
            logError("[$logTag] Click vào node ở chỉ số $index thất bại.", null)
        }

        // Dọn dẹp tất cả các node đã thu thập sau khi hoàn tất
        allNodes.forEach { it.recycle() }

        return success
    }

    /**
     * MỚI: Thu thập tất cả các node con một cách đệ quy vào một danh sách.
     * Hàm này tạo bản sao của các node để chúng không bị recycle sớm.
     */
    private fun collectAllNodes(node: AccessibilityNodeInfo?, list: MutableList<AccessibilityNodeInfo>) {
        node ?: return
        list.add(AccessibilityNodeInfo.obtain(node)) // Thêm bản sao
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            collectAllNodes(child, list)
            // Không recycle child ở đây vì chúng ta đang thu thập chúng
        }
    }

    fun analyzeAndLogCurrentPage(logTag: String = "AnalyzeUI") {
        val rootNode = service.rootInActiveWindow
        if (rootNode == null) {
            Log.e(logTag, "Không thể lấy được root node của cửa sổ hiện tại.")
            return
        }
        Log.d(logTag, "================ BẮT ĐẦU PHÂN TÍCH CÂY UI ================")
        logNodeHierarchy(rootNode, 0, logTag)
        Log.d(logTag, "================ KẾT THÚC PHÂN TÍCH CÂY UI ================")
        rootNode.recycle()
    }

    private fun logNodeHierarchy(node: AccessibilityNodeInfo?, depth: Int, logTag: String) {
        if (node == null) return
        val indent = "  ".repeat(depth)
        val bounds = Rect()
        node.getBoundsInScreen(bounds)

        val nodeInfo = StringBuilder()
        nodeInfo.append("ClassName: ${node.className}")
        node.text?.let { nodeInfo.append(", Text: \"$it\"") }
        node.contentDescription?.let { nodeInfo.append(", Desc: \"$it\"") }
        node.viewIdResourceName?.let { nodeInfo.append(", Res-ID: $it") }
        nodeInfo.append(", Bounds: $bounds")
        nodeInfo.append(", Clickable: ${node.isClickable}")

        Log.d(logTag, "$indent- $nodeInfo")

        for (i in 0 until node.childCount) {
            logNodeHierarchy(node.getChild(i), depth + 1, logTag)
        }
        node.recycle()
    }

    protected fun createClick(x: Float, y: Float): GestureDescription {
        val path = Path()
        path.moveTo(x, y)
        path.lineTo(x, y)
        return GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 10))
            .build()
    }

    fun findNodeByText(textToFind: String, className: String? = null, exactMatch: Boolean = false): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        var foundNode: AccessibilityNodeInfo? = null

        try {
            val allNodes = getAllNodes(rootNode)
            foundNode = allNodes.find { node ->
                val nodeText = node.text?.toString() ?: ""
                val nodeDesc = node.contentDescription?.toString() ?: ""
                val textMatches = if (exactMatch) {
                    nodeText == textToFind || nodeDesc == textToFind
                } else {
                    nodeText.contains(textToFind, ignoreCase = true) || nodeDesc.contains(textToFind, ignoreCase = true)
                }
                val classMatches = className == null || node.className == className
                textMatches && classMatches
            }
            // Nếu không tìm thấy, refresh root để tránh dữ liệu cũ
            if (foundNode == null) {
                try { rootNode.refresh() } catch (_: Exception) {}
            }
            // Recycle all nodes except the one we found
            allNodes.forEach { if (it != foundNode) it.recycle() }
        } finally {
            rootNode.recycle()
        }
        return foundNode
    }

    suspend fun typeTextNaturally(node: AccessibilityNodeInfo, text: String, minDelay: Long = 50, maxDelay: Long = 150): Boolean {
        if (!node.isEditable) {
            logError("Node không thể chỉnh sửa.", null)
            return false
        }

        // Focus vào node trước khi nhập
        if (!node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) {
            logError("Không thể focus vào node.", null)
            return false
        }
        delay(300) // Chờ focus ổn định

        // Xóa text cũ nếu có
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        })
        delay(200)

        var currentText = ""
        for (char in text) {
            currentText += char
            val bundle = Bundle()
            bundle.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, currentText)
            if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)) {
                logError("Nhập ký tự '$char' thất bại.", null)
                return false
            }
            delay(Random.nextLong(minDelay, maxDelay))
        }
        logInfo("Nhập văn bản tự nhiên thành công: '$text'")
        return true
    }

    /**
     * Kiểm tra xem node có hiển thị trên màn hình không, với thông tin màn hình được truyền vào
     */
    private fun isNodeVisibleInternal(node: AccessibilityNodeInfo?, screenWidth: Int, screenHeight: Int): Boolean {
        if (node == null || !node.isVisibleToUser) {
            return false
        }
        val bounds = Rect()
        node.getBoundsInScreen(bounds)

        // Điều kiện:
        // 1. Phải có kích thước (width > 0, height > 0)
        // 2. Phải giao với màn hình (không hoàn toàn nằm ngoài)
        return bounds.width() > 0 && bounds.height() > 0 &&
                bounds.intersect(0, 0, screenWidth, screenHeight)
    }

    // ... existing code ...

    private val trackedNodes = mutableListOf<AccessibilityNodeInfo>()

    /**
     * Lấy một danh sách "sạch" tất cả các node đang thực sự hiển thị trên màn hình.
     * Hàm này rất quan trọng để tránh tương tác với các node cũ (stale) từ cache.
     * @return Một danh sách các AccessibilityNodeInfo "tươi" và đang hiển thị.
     */
    fun getVisibleNodesOnScreen(): List<AccessibilityNodeInfo> {
        val visibleNodes = mutableListOf<AccessibilityNodeInfo>()
        val root = service.rootInActiveWindow ?: return emptyList()
        val rootCopy = AccessibilityNodeInfo.obtain(root)
        try {
            val queue = LinkedList<AccessibilityNodeInfo>()
            queue.add(rootCopy)
            while (queue.isNotEmpty()) {
                val node = queue.poll() ?: continue
                if (node.isVisibleToUser && node != rootCopy) {
                    visibleNodes.add(AccessibilityNodeInfo.obtain(node))
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { child ->
                        queue.add(child)
                    }
                }
            }
        } catch (e: Exception) {
            logError("Lỗi khi lấy các node đang hiển thị: ${e.message}", e)
            visibleNodes.forEach { it.recycle() }
            return emptyList()
        } finally {
            rootCopy.recycle()
        }
        return visibleNodes
    }

    /**
     * Kiểm tra "sức khỏe" của một node để xem nó có còn hợp lệ hay không.
     * Trả về false nếu node đã bị recycle hoặc không còn tồn tại trong cây giao diện.
     * @param node Node cần kiểm tra.
     * @return true nếu node còn "sống", false nếu không.
     */
    fun isNodeLive(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        return try {
            node.windowId
            true
        } catch (e: Exception) {
            logDebug("Node health check failed: ${e.message}")
            false
        }
    }

    /**
     * Phương thức tập trung để thu hồi một node một cách an toàn.
     * @param node Node cần thu hồi.
     */
    fun safeRecycleNode(node: AccessibilityNodeInfo?) {
        if (node != null) {
            untrackNode(node)
            node.safeRecycle()
        }
    }

    /**
     * Tìm một node bằng biểu thức XPath đơn giản.
     * XPath được hỗ trợ có dạng: /ClassName[index]/ClassName[index]/...
     *
     * @param xpath Biểu thức XPath để tìm node.
     * @param timeoutMillis Thời gian chờ tối đa (ms).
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
     * @param timeoutMillis Thời gian chờ tối đa (ms).
     * @return true nếu tìm thấy và click thành công, ngược lại là false.
     */
    fun clickNodeByXPath(xpath: String, timeoutMillis: Long = 7000L): Boolean {
        val nodeToClick = findNodeByXPath(xpath, timeoutMillis)

        if (nodeToClick == null) {
            return false
        }

        try {
            logInfo("Đang click vào node từ XPath: $xpath")
            val result = clickNode(nodeToClick)
            if (!result) {
                logError("Click vào node từ XPath thất bại (hàm clickNode trả về false).", null)
            }
            return result
        } catch (e: Exception) {
            logError("Lỗi khi click node từ XPath: $xpath", e)
            return false
        } finally {
            recycleNode(nodeToClick)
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
                logError("Duyệt XPath thất bại: không tìm thấy index $index cho class '$className' ở độ sâu $depth. Chỉ có ${matchingChildren.size} node khớp.", null)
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
}   