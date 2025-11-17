package com.tencongty.autobottiktok.ui

import android.content.Context
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import com.tencongty.autobottiktok.core.CachedNode
import com.tencongty.autobottiktok.manager.ServiceManager
import java.text.Normalizer

/**
 * Xử lý selector và click logic cho elements
 */
class ElementSelector(private val context: Context) {
    
    companion object {
        private const val TAG = "ElementSelector"
    }
    
    // Cache service reference để tránh log lặp
    private var cachedService: AccessibilityService? = null
    private var lastServiceCheckTime = 0L
    private val serviceCheckIntervalMs = 1000L // 1 giây
    private val minGestureIntervalMs = 120L
    @Volatile private var lastGestureTime = 0L

    // Worker thread để không chặn UI
    private val workerThread: android.os.HandlerThread = android.os.HandlerThread("ElementSelectorWorker").apply { start() }
    private val workerHandler: android.os.Handler = android.os.Handler(workerThread.looper)

    // Chống spam thao tác giống nhau (debounce theo loại + toạ độ)
    @Volatile private var lastGestureKey: String? = null
    @Volatile private var lastGestureTs: Long = 0L
    private val duplicateGestureWindowMs = 300L

    fun enqueueAction(action: () -> Unit) {
        workerHandler.post(action)
    }

    // Lưu cấu hình lần cuối & tuỳ chọn tìm kiếm/hành động
    data class FindOptions(
        val waitForAppearMs: Long = 0L,
        val retry: Int = 0,
        val scrollDirection: String = "none", // up|down|left|right|none
        val scrollMaxSteps: Int = 0,
        val scrollDelayMs: Long = 150L,
        val packageFilter: String? = null,
        val classFilter: String? = null,
        val preferClickable: Boolean = true,
        val preferFocusable: Boolean = true
    )

    data class ActionParams(
        val durationMs: Long = 300L,
        val distancePx: Float = 300f,
        val swipeAngleDeg: Float = 0f,
        val deltaX: Float = 0f,
        val deltaY: Float = 0f,
        val doubleGapMs: Long = 120L
    )

    data class LastActionConfig(
        val selectorType: String, // auto|id|text|desc|xpath
        val action: String, // click|long|double|focus|clear|swipe
        val find: FindOptions,
        val params: ActionParams
    )

    // Cấu hình: thứ tự ưu tiên selector có thể thay đổi trong runtime
    private var selectorPriority: MutableList<String> = mutableListOf(
        "xpath",
        "id",
        "desc",
        "text"
    )

    fun setSelectorPriority(order: List<String>) {
        val valid = listOf("xpath", "id", "desc", "text")
        selectorPriority = order.filter { it in valid }.toMutableList()
        if (selectorPriority.isEmpty()) selectorPriority = valid.toMutableList()
        Log.d(TAG, "Cập nhật thứ tự selector: $selectorPriority")
    }

    /**
     * Lấy service với cache để tránh log lặp
     */
    private fun getCachedService(): AccessibilityService? {
        val now = System.currentTimeMillis()
        if (cachedService == null || (now - lastServiceCheckTime) > serviceCheckIntervalMs) {
            cachedService = ServiceManager.getAccessibilityService()
            lastServiceCheckTime = now
        }
        return cachedService
    }

    /**
     * Thử click element theo thứ tự ưu tiên selector: Accurate XPath -> Resource ID -> Content-Desc -> Text.
     * Trả về true nếu đã thực hiện click thành công bằng một trong các cách.
     */
    fun tryClickBySelectors(node: CachedNode, xpathGenerator: (CachedNode) -> String): Boolean {
        return try {
            val service = getCachedService() ?: return false
            val root = service.rootInActiveWindow ?: return false

            // Thử cuộn nhẹ để đưa element vào vùng nhìn trước khi tìm (nếu cần)
            ensureNodeInView(node)

            // Chuẩn bị dữ liệu selector
            val accurateXPath = xpathGenerator(node)
            val viewId = node.viewIdResourceName
            val desc = node.contentDescription
            val txt = node.text

            // Thực thi theo thứ tự cấu hình
            for (key in selectorPriority) {
                when (key) {
                    "xpath" -> {
                        if (!accurateXPath.isNullOrBlank()) {
                            val found = findNodeByXPathFromRoot(root, accurateXPath)
                            if (found != null) {
                                logElementDetails(found, source = "xpath", accurateXPath = accurateXPath)
                                val success = performNodeClick(found)
                                found.recycle()
                                if (success) {
                                    Log.d(TAG, "Selector dùng: xpath")
                                    return true
                                }
                            }
                        }
                    }
                    "id" -> {
                        if (!viewId.isNullOrBlank()) {
                            val byId = root.findAccessibilityNodeInfosByViewId(viewId)
                            val target = byId?.firstOrNull()
                            if (target != null) {
                                logElementDetails(target, source = "id", accurateXPath = accurateXPath)
                                val success = performNodeClick(target)
                                target.recycle()
                                if (success) {
                                    Log.d(TAG, "Selector dùng: id")
                                    return true
                                }
                            }
                        }
                    }
                    "desc" -> {
                        if (!desc.isNullOrBlank()) {
                            val candidate = findByFuzzyText(root, desc, matchContentDesc = true)
                            if (candidate != null) {
                                logElementDetails(candidate, source = "desc", accurateXPath = accurateXPath)
                                val success = performNodeClick(candidate)
                                candidate.recycle()
                                if (success) {
                                    Log.d(TAG, "Selector dùng: desc (fuzzy)")
                                    return true
                                }
                            }
                        }
                    }
                    "text" -> {
                        if (!txt.isNullOrBlank()) {
                            val candidate = findByFuzzyText(root, txt, matchContentDesc = false)
                            if (candidate != null) {
                                logElementDetails(candidate, source = "text", accurateXPath = accurateXPath)
                                val success = performNodeClick(candidate)
                                candidate.recycle()
                                if (success) {
                                    Log.d(TAG, "Selector dùng: text (fuzzy)")
                                    return true
                                }
                            }
                        }
                    }
                }
            }

            false
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi tryClickBySelectors", e)
            false
        }
    }

    // Phiên bản cho phép truyền FindOptions với chờ/scroll/retry/filter
    fun tryClickBySelectors(
        node: CachedNode,
        xpathGenerator: (CachedNode) -> String,
        find: FindOptions
    ): Boolean {
        val resolved = resolveNodeBySelectors(node, xpathGenerator, find)
        val ok = resolved?.let {
            logElementDetails(it, source = "auto", accurateXPath = try { xpathGenerator(node) } catch (_: Exception) { null })
            performNodeClick(it).also { _ -> try { it.recycle() } catch (_: Exception) {} }
        } == true
        return ok
    }

    data class SelectorCounts(val id: Int, val text: Int, val desc: Int, val xpath: Int)

    fun countSelectorMatches(node: CachedNode, xpathGenerator: (CachedNode) -> String): SelectorCounts {
        return try {
            val service = getCachedService()
            val root = service?.rootInActiveWindow
            if (service == null || root == null) return SelectorCounts(0, 0, 0, 0)
            val id = node.viewIdResourceName
            val txt = node.text
            val desc = node.contentDescription
            val xp = xpathGenerator(node)
            val idCount = if (!id.isNullOrBlank()) root.findAccessibilityNodeInfosByViewId(id)?.size ?: 0 else 0
            val textList = if (!txt.isNullOrBlank()) root.findAccessibilityNodeInfosByText(txt) ?: emptyList() else emptyList()
            val textCount = textList.size
            val descCount = if (!desc.isNullOrBlank()) countByContentDesc(root, desc) else 0
            val xpathCount = if (xp.isNotBlank()) if (findNodeByXPathFromRoot(root, xp) != null) 1 else 0 else 0
            // recycle text list
            textList.forEach { try { it.recycle() } catch (_: Exception) {} }
            SelectorCounts(idCount, textCount, descCount, xpathCount)
        } catch (_: Exception) { SelectorCounts(0, 0, 0, 0) }
    }

    private fun countByContentDesc(root: AccessibilityNodeInfo, raw: String): Int {
        var count = 0
        val needle = normalizeText(raw)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 800) {
            val n = queue.removeFirst(); visited++
            val d = n.contentDescription?.toString()
            if (!d.isNullOrBlank() && normalizeText(d).contains(needle)) count++
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
            if (n !== root) try { n.recycle() } catch (_: Exception) {}
        }
        return count
    }

    fun resolveNodeBySelectors(
        node: CachedNode,
        xpathGenerator: (CachedNode) -> String,
        find: FindOptions
    ): AccessibilityNodeInfo? {
        try {
            val service = getCachedService() ?: return null
            var attempt = 0
            var scrolledSteps = 0
            val deadline = if (find.waitForAppearMs > 0) System.currentTimeMillis() + find.waitForAppearMs else Long.MIN_VALUE
            while (true) {
                val root = service.rootInActiveWindow ?: return null
                ensureNodeInViewAdvanced(node)
                val candidate = resolveOnce(root, node, xpathGenerator, find)
                if (candidate != null) return candidate
                // Dừng nếu quá retry hoặc hết thời gian đợi
                val timeUp = (deadline != Long.MIN_VALUE && System.currentTimeMillis() >= deadline)
                if (attempt >= find.retry && timeUp) break
                attempt++
                // Scroll nếu cấu hình
                if (find.scrollDirection != "none" && scrolledSteps < find.scrollMaxSteps) {
                    performDirectionalScroll(find.scrollDirection)
                    scrolledSteps++
                }
                // Delay giữa lần thử
                if (find.scrollDelayMs > 0) try { Thread.sleep(find.scrollDelayMs) } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi resolveNodeBySelectors", e)
        }
        return null
    }

    private fun resolveOnce(
        root: AccessibilityNodeInfo,
        node: CachedNode,
        xpathGenerator: (CachedNode) -> String,
        find: FindOptions
    ): AccessibilityNodeInfo? {
        val accurateXPath = xpathGenerator(node)
        val viewId = node.viewIdResourceName
        val desc = node.contentDescription
        val txt = node.text

        val candidates = mutableListOf<AccessibilityNodeInfo>()
        for (key in selectorPriority) {
            when (key) {
                "xpath" -> if (!accurateXPath.isNullOrBlank()) {
                    findNodeByXPathFromRoot(root, accurateXPath)?.let { candidates.add(it) }
                }
                "id" -> if (!viewId.isNullOrBlank()) {
                    root.findAccessibilityNodeInfosByViewId(viewId)?.firstOrNull()?.let { candidates.add(it) }
                }
                "desc" -> if (!desc.isNullOrBlank()) {
                    findByFuzzyText(root, desc, matchContentDesc = true)?.let { candidates.add(it) }
                }
                "text" -> if (!txt.isNullOrBlank()) {
                    findByFuzzyText(root, txt, matchContentDesc = false)?.let { candidates.add(it) }
                }
            }
        }
        val ranked = rankAndFilterCandidates(candidates, find)
        // recycle những node rớt hạng
        ranked.drop(1).forEach { try { it.recycle() } catch (_: Exception) {} }
        return ranked.firstOrNull()
    }

    private fun rankAndFilterCandidates(
        candidates: List<AccessibilityNodeInfo>,
        find: FindOptions
    ): List<AccessibilityNodeInfo> {
        val filtered = candidates.filter { node ->
            val pkgOk = find.packageFilter.isNullOrBlank() || (node.packageName?.toString()?.contains(find.packageFilter!!, ignoreCase = true) == true)
            val classOk = find.classFilter.isNullOrBlank() || ((node.className?.toString() ?: "").substringAfterLast('.').contains(find.classFilter!!, ignoreCase = true))
            pkgOk && classOk
        }
        return filtered.sortedWith(compareByDescending<AccessibilityNodeInfo> {
            if (find.preferClickable && it.isClickable) 1 else 0
        }.thenByDescending {
            if (find.preferFocusable && it.isFocusable) 1 else 0
        })
    }

    /**
     * Log đầy đủ thông tin nhận diện của một element để phục vụ debug và tương tác chính xác
     */
    private fun logElementDetails(target: AccessibilityNodeInfo, source: String, accurateXPath: String?) {
        try {
            val b = android.graphics.Rect(); target.getBoundsInScreen(b)
            val centerX = b.exactCenterX()
            val centerY = b.exactCenterY()
            val sb = StringBuilder()
            sb.appendLine("──────── Element Selected ($source) ────────")
            sb.appendLine("class: ${target.className}")
            sb.appendLine("id: ${target.viewIdResourceName}")
            sb.appendLine("text: ${target.text}")
            sb.appendLine("desc: ${target.contentDescription}")
            sb.appendLine("pkg: ${target.packageName}")
            sb.appendLine("state: clickable=${target.isClickable}, focusable=${target.isFocusable}, enabled=${target.isEnabled}, selected=${target.isSelected}, checked=${target.isChecked}")
            sb.appendLine("bounds: [${b.left},${b.top} - ${b.right},${b.bottom}] center=(${centerX}, ${centerY})")
            sb.appendLine("childCount: ${target.childCount}")
            if (!accurateXPath.isNullOrBlank()) sb.appendLine("xpath: $accurateXPath")
            sb.append("────────────────────────────────────────────")
            Log.d(TAG, sb.toString())
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi logElementDetails", e)
        }
    }

    /**
     * Click vào một AccessibilityNodeInfo, nếu node không clickable thì bubble lên cha gần nhất clickable.
     */
    private fun performNodeClick(node: AccessibilityNodeInfo): Boolean {
        try {
            var cur: AccessibilityNodeInfo? = node
            while (cur != null) {
                if (cur.isClickable) {
                    val ok = cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (ok) {
                        Log.d(TAG, "✅ Click node thành công qua performAction")
                        return true
                    }
                }
                val parent = cur.parent
                if (cur !== node) cur.recycle()
                cur = parent
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi performNodeClick", e)
        }
        return false
    }

    /**
     * Tìm node theo XPath đơn giản từ root đang hoạt động (cùng format với getAccurateXPath/getSimpleFullXPath).
     */
    private fun findNodeByXPathFromRoot(root: AccessibilityNodeInfo, xpath: String): AccessibilityNodeInfo? {
        try {
            val segments = xpath.split('/')
                .filter { it.isNotBlank() }
                .map {
                    val name = it.substringBefore('[')
                    val idx = it.substringAfter('[', missingDelimiterValue = "0").substringBefore(']').toIntOrNull() ?: 0
                    name to idx
                }

            var current: AccessibilityNodeInfo? = root
            var isRoot = true
            for ((classSimple, index) in segments) {
                if (current == null) return null
                val matches = mutableListOf<AccessibilityNodeInfo>()
                for (i in 0 until current.childCount) {
                    val child = current.getChild(i)
                    if (child != null) {
                        val simple = (child.className?.toString() ?: "").substringAfterLast('.')
                        if (simple == classSimple) matches.add(child) else child.recycle()
                    }
                }
                if (!isRoot) current.recycle()
                if (index < 0 || index >= matches.size) {
                    matches.forEach { it.recycle() }
                    return null
                }
                current = matches[index]
                for (i in matches.indices) if (i != index) matches[i].recycle()
                isRoot = false
            }
            return current
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi findNodeByXPathFromRoot", e)
            return null
        }
    }

    // Chạy lại hành động cuối dựa trên cấu hình đã lưu
    fun runLastAction(
        node: CachedNode,
        xpathGenerator: (CachedNode) -> String,
        config: LastActionConfig
    ): Boolean {
        try {
            val service = getCachedService() ?: return false
            val root = service.rootInActiveWindow ?: return false
            val target = resolveForSelectorType(root, node, xpathGenerator, config.selectorType, config.find)
                ?: return false
            val ok = performActionOnNode(target, config.action, config.params)
            try { target.recycle() } catch (_: Exception) {}
            return ok
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi runLastAction", e)
            return false
        }
    }

    private fun resolveForSelectorType(
        root: AccessibilityNodeInfo,
        node: CachedNode,
        xpathGenerator: (CachedNode) -> String,
        selectorType: String,
        find: FindOptions
    ): AccessibilityNodeInfo? {
        val accurateXPath = xpathGenerator(node)
        val viewId = node.viewIdResourceName
        val desc = node.contentDescription
        val txt = node.text
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        when (selectorType.lowercase()) {
            "auto" -> return resolveOnce(root, node, xpathGenerator, find)
            "xpath" -> if (!accurateXPath.isNullOrBlank()) findNodeByXPathFromRoot(root, accurateXPath)?.let { candidates.add(it) }
            "id" -> if (!viewId.isNullOrBlank()) root.findAccessibilityNodeInfosByViewId(viewId)?.firstOrNull()?.let { candidates.add(it) }
            "desc" -> if (!desc.isNullOrBlank()) findByFuzzyText(root, desc, matchContentDesc = true)?.let { candidates.add(it) }
            "text" -> if (!txt.isNullOrBlank()) findByFuzzyText(root, txt, matchContentDesc = false)?.let { candidates.add(it) }
        }
        val ranked = rankAndFilterCandidates(candidates, find)
        ranked.drop(1).forEach { try { it.recycle() } catch (_: Exception) {} }
        return ranked.firstOrNull()
    }

    private fun performActionOnNode(node: AccessibilityNodeInfo, action: String, params: ActionParams): Boolean {
        return try {
            val b = android.graphics.Rect(); node.getBoundsInScreen(b)
            val cx = b.exactCenterX() + params.deltaX
            val cy = b.exactCenterY() + params.deltaY
            when (action.lowercase()) {
                "click" -> performNodeClick(node)
                "long" -> { performLongPress(cx, cy); true }
                "double" -> { performTap(cx, cy); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ performTap(cx, cy) }, params.doubleGapMs); true }
                "focus" -> node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                "clear" -> node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "") })
                "swipe" -> {
                    val rad = Math.toRadians(params.swipeAngleDeg.toDouble())
                    val dx = (kotlin.math.cos(rad) * params.distancePx).toFloat()
                    val dy = (kotlin.math.sin(rad) * params.distancePx).toFloat()
                    performSwipe(cx, cy, cx + dx, cy + dy, params.durationMs)
                    true
                }
                else -> false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi performActionOnNode", e)
            false
        }
    }

    // ========= Tiện ích fuzzy & chuẩn hoá =========
    private fun normalizeText(input: String): String {
        val noDiacritics = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace("\\p{Mn}".toRegex(), "")
        return noDiacritics.lowercase().trim().replace("\\s+".toRegex(), " ")
    }

    private fun findByFuzzyText(root: AccessibilityNodeInfo, raw: String, matchContentDesc: Boolean): AccessibilityNodeInfo? {
        val needle = normalizeText(raw)
        // Dùng API byText để có danh sách ứng viên nhanh
        val seeds = root.findAccessibilityNodeInfosByText(raw) ?: emptyList()
        val all = mutableListOf<AccessibilityNodeInfo>()
        // gom: seeds + duyệt cục bộ từ seeds để bắt được content-desc
        seeds.forEach { all.add(it) }
        // fallback: nếu rỗng, duyệt BFS nông (giới hạn) để tìm text/desc gần giống
        if (all.isEmpty()) collectShallowNodes(root, all, maxDepth = 3, maxNodes = 500)

        val candidate = all.maxByOrNull { node ->
            val t = node.text?.toString()
            val d = node.contentDescription?.toString()
            val target = if (matchContentDesc) d else (t ?: d)
            fuzzyScore(normalizeText(target ?: ""), needle)
        }

        // Recycle những node không dùng
        all.forEach { if (it !== candidate) it.recycle() }
        return candidate
    }

    private fun collectShallowNodes(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>, maxDepth: Int, maxNodes: Int, depth: Int = 0) {
        if (out.size >= maxNodes || depth > maxDepth) return
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            out.add(child)
            if (out.size >= maxNodes) return
            collectShallowNodes(child, out, maxDepth, maxNodes, depth + 1)
        }
    }

    // Fuzzy score nâng cao đơn giản
    private fun fuzzyScore(hay: String, needle: String): Int {
        if (hay.isEmpty() || needle.isEmpty()) return 0
        var score = 0
        if (hay.contains(needle)) score += 50
        if (hay.startsWith(needle)) score += 20
        val lenDiff = kotlin.math.abs(hay.length - needle.length)
        score += (20 - lenDiff.coerceAtMost(20))
        score += (100 - levenshtein(hay.take(64), needle.take(64)).coerceAtMost(100)) / 5
        return score
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                dp[j] = minOf(
                    dp[j] + 1,
                    dp[j - 1] + 1,
                    prev + if (a[i - 1] == b[j - 1]) 0 else 1
                )
                prev = temp
            }
        }
        return dp[b.length]
    }

    // ========= Scroll-into-view đơn giản =========
    private fun ensureNodeInView(node: CachedNode) {
        try {
            val service = getCachedService() ?: return
            val displayCenterY = context.resources.displayMetrics.heightPixels / 2f
            val centerY = node.boundsInScreen.centerY().toFloat()
            val dy = centerY - displayCenterY
            // Nếu lệch quá lớn, kéo nhẹ lên/xuống
            if (kotlin.math.abs(dy) > 200) {
                val startX = (context.resources.displayMetrics.widthPixels * 0.5f)
                val startY = (displayCenterY + kotlin.math.sign(dy) * 200f)
                val endY = (displayCenterY - kotlin.math.sign(dy) * 200f)
                performSwipe(startX, startY, startX, endY, 250L)
                // Không sleep trên UI thread
            }
        } catch (_: Exception) {}
    }

    // Cải tiến: cố gắng cuộn theo container scrollable cha trước khi swipe toàn màn
    private fun ensureNodeInViewAdvanced(node: CachedNode) {
        try {
            val service = getCachedService() ?: return
            val root = service.rootInActiveWindow ?: return
            val approx = findNearestNodeByBounds(root, node.boundsInScreen)
            if (approx != null) {
                var cur: AccessibilityNodeInfo? = approx
                while (cur != null) {
                    if (cur.isScrollable) {
                        if (cur.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                            try { approx.recycle() } catch (_: Exception) {}
                            return
                        }
                    }
                    val p = cur.parent
                    if (cur !== approx) try { cur.recycle() } catch (_: Exception) {}
                    cur = p
                }
                try { approx.recycle() } catch (_: Exception) {}
            }
            ensureNodeInView(node)
        } catch (_: Exception) {}
    }

    private fun findNearestNodeByBounds(root: AccessibilityNodeInfo, target: android.graphics.Rect): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestScore = Float.NEGATIVE_INFINITY
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val n = stack.removeFirst()
            val r = android.graphics.Rect(); n.getBoundsInScreen(r)
            val score = -rectDistance(r, target)
            if (score > bestScore) {
                bestScore = score
                if (best != null && best !== root) try { best?.recycle() } catch (_: Exception) {}
                best = n
            } else {
                if (n !== root) try { n.recycle() } catch (_: Exception) {}
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { stack.add(it) }
        }
        return best
    }

    private fun rectDistance(a: android.graphics.Rect, b: android.graphics.Rect): Float {
        val ax = a.centerX().toFloat(); val ay = a.centerY().toFloat()
        val bx = b.centerX().toFloat(); val by = b.centerY().toFloat()
        val dx = ax - bx; val dy = ay - by
        return kotlin.math.hypot(dx, dy)
    }

    private fun performDirectionalScroll(direction: String) {
        val w = context.resources.displayMetrics.widthPixels.toFloat()
        val h = context.resources.displayMetrics.heightPixels.toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val dist = h * 0.25f
        when (direction.lowercase()) {
            "up" -> performSwipe(cx, cy + dist, cx, cy - dist, 300)
            "down" -> performSwipe(cx, cy - dist, cx, cy + dist, 300)
            "left" -> performSwipe(cx + dist, cy, cx - dist, cy, 300)
            "right" -> performSwipe(cx - dist, cy, cx + dist, cy, 300)
        }
    }

    /**
     * Thực hiện tap thật sự
     */
    fun performTap(x: Float, y: Float) {
        try {
            // Bỏ qua nếu cùng một thao tác tap tại gần cùng vị trí trong thời gian rất ngắn
            val now = System.currentTimeMillis()
            val key = "tap:${x.toInt()}:${y.toInt()}"
            if (lastGestureKey == key && (now - lastGestureTs) < duplicateGestureWindowMs) {
                return
            }
            waitRateLimit()
            val service = getCachedService()
            if (service == null) {
                Log.e(TAG, "AccessibilityService không khả dụng")
                return
            }
            
            val path = Path().apply { moveTo(x, y) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 100))
                .build()
            
            service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    // Giảm log spam: chỉ log khi thao tác thực sự mới
                    if (lastGestureKey != key || (System.currentTimeMillis() - lastGestureTs) >= duplicateGestureWindowMs) {
                        Log.d(TAG, "✅ Tap thành công tại ($x, $y)")
                    }
                    lastGestureKey = key
                    lastGestureTs = System.currentTimeMillis()
                }
                
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    Log.w(TAG, "❌ Tap bị hủy tại ($x, $y)")
                }
            }, null)
            
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi thực hiện tap", e)
        }
    }

    /**
     * Thực hiện long press thật sự
     */
    fun performLongPress(x: Float, y: Float) {
        try {
            val nowKey = "long:${x.toInt()}:${y.toInt()}"
            val nowTs = System.currentTimeMillis()
            if (lastGestureKey == nowKey && (nowTs - lastGestureTs) < duplicateGestureWindowMs) return
            waitRateLimit()
            val service = getCachedService()
            if (service == null) {
                Log.e(TAG, "AccessibilityService không khả dụng")
                return
            }
            
            val path = Path().apply { moveTo(x, y) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 1000)) // 1 giây
                .build()
            
            service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    Log.d(TAG, "✅ Long press thành công tại ($x, $y)")
                    lastGestureKey = nowKey
                    lastGestureTs = System.currentTimeMillis()
                }
                
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    Log.w(TAG, "❌ Long press bị hủy tại ($x, $y)")
                }
            }, null)
            
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi thực hiện long press", e)
        }
    }

    /**
     * Thực hiện swipe
     */
    fun performSwipe(startX: Float, startY: Float, endX: Float, endY: Float, duration: Long = 500) {
        try {
            val nowKey = "swipe:${startX.toInt()}:${startY.toInt()}:${endX.toInt()}:${endY.toInt()}"
            val nowTs = System.currentTimeMillis()
            if (lastGestureKey == nowKey && (nowTs - lastGestureTs) < duplicateGestureWindowMs) return
            waitRateLimit()
            val service = getCachedService()
            if (service == null) {
                Log.e(TAG, "AccessibilityService không khả dụng")
                return
            }
            
            val path = Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
                .build()
            
            service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    Log.d(TAG, "✅ Swipe thành công từ ($startX, $startY) đến ($endX, $endY)")
                    lastGestureKey = nowKey
                    lastGestureTs = System.currentTimeMillis()
                }
                
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    Log.w(TAG, "❌ Swipe bị hủy từ ($startX, $startY) đến ($endX, $endY)")
                }
            }, null)
            
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi thực hiện swipe", e)
        }
    }

    /**
     * Thực hiện double tap
     */
    fun performDoubleTap(x: Float, y: Float) {
        try {
            performTap(x, y)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                performTap(x, y)
            }, 100)
        } catch (e: Exception) {
            Log.e(TAG, "Lỗi khi thực hiện double tap", e)
        }
    }

    @Synchronized private fun waitRateLimit() {
        val now = System.currentTimeMillis()
        val diff = now - lastGestureTime
        if (diff < minGestureIntervalMs) {
            try { Thread.sleep(minGestureIntervalMs - diff) } catch (_: Exception) {}
        }
        lastGestureTime = System.currentTimeMillis()
    }
}
