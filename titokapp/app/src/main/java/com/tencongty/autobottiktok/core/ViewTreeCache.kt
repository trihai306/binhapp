package com.tencongty.autobottiktok.core

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.BuildConfig

/**
 * Một lớp dữ liệu để giữ "ảnh chụp nhanh" các thuộc tính của AccessibilityNodeInfo.
 * Điều này "an toàn" vì nó không giữ tham chiếu đến node gốc, vốn sẽ bị tái chế.
 */
data class CachedNode(
    val className: String?,
    val text: String?,
    val contentDescription: String?,
    val viewIdResourceName: String?,
    val boundsInScreen: Rect,
    val isClickable: Boolean,
    val isEnabled: Boolean,
    val isFocusable: Boolean,
    val isScrollable: Boolean,
    val isCheckable: Boolean,
    val isChecked: Boolean,
    val isEditable: Boolean,
    val isLongClickable: Boolean,
    val isVisibleToUser: Boolean,
    val children: MutableList<CachedNode> = mutableListOf(),
    // Có thể thêm các thuộc tính khác ở đây nếu cần
)

/**
 * Một đối tượng singleton để quản lý việc lưu trữ cây giao diện người dùng.
 */
object ViewTreeCache {

    /**
     * Flag để tắt hoàn toàn tính năng cache
     * ĐỂ TẮT HOÀN TOÀN: Đặt VIEW_TREE_CACHE_FORCE_DISABLED = true
     */
    private const val VIEW_TREE_CACHE_FORCE_DISABLED = true

    private var latestCachedTree: CachedNode? = null
    private val lock = Any()

    /**
     * Kiểm tra xem cache có được bật không
     */
    private fun isCacheEnabled(): Boolean {
        if (VIEW_TREE_CACHE_FORCE_DISABLED) {
            return false
        }
        return BuildConfig.DEBUG
    }

    /**
     * Xóa bộ đệm cũ và tạo một bộ đệm mới từ node gốc được cung cấp.
     * Hàm này nên được gọi bất cứ khi nào phát hiện một trạng thái UI ổn định mới (ví dụ: WINDOW_STATE_CHANGED).
     * CHỈ hoạt động trong debug build.
     */
    fun updateCache(root: AccessibilityNodeInfo?) {
        // Tắt hoàn toàn cache nếu flag được bật
        if (!isCacheEnabled()) {
            // Clear cache ngay lập tức
            synchronized(lock) {
                latestCachedTree = null
            }
            return
        }
        
        if (root == null) return

        logger?.log("ViewTreeCache: Bắt đầu cập nhật cache giao diện...")
        val newCachedTree = buildCachedTree(root)
        // root.recycle() // ĐÃ XÓA: Node này đã được recycle bên trong buildCachedTree.

        synchronized(lock) {
            // Cây cũ không cần xóa rõ ràng vì nó sẽ được bộ thu gom rác dọn dẹp
            // khi latestCachedTree trỏ đến đối tượng mới.
            latestCachedTree = newCachedTree
            logger?.log("ViewTreeCache: Cache giao diện đã được cập nhật thành công.")
        }
    }
    
    /**
     * Lấy root node từ cache hiện tại
     */
    fun getLatestCachedTree(): CachedNode? {
        // Tắt hoàn toàn cache - luôn trả về null
        if (!isCacheEnabled()) {
            return null
        }
        return synchronized(lock) {
            latestCachedTree
        }
    }

    /**
     * Xây dựng một cây CachedNode một cách đệ quy từ cây AccessibilityNodeInfo.
     */
    private fun buildCachedTree(node: AccessibilityNodeInfo): CachedNode {
        val cachedNode = CachedNode(
            className = node.className?.toString(),
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            viewIdResourceName = node.viewIdResourceName,
            boundsInScreen = Rect().apply { node.getBoundsInScreen(this) },
            isClickable = node.isClickable,
            isEnabled = node.isEnabled,
            isFocusable = node.isFocusable,
            isScrollable = node.isScrollable,
            isCheckable = node.isCheckable,
            isChecked = node.isChecked,
            isEditable = node.isEditable,
            isLongClickable = node.isLongClickable,
            isVisibleToUser = node.isVisibleToUser
        )

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                cachedNode.children.add(buildCachedTree(child))
                // Không tái chế child ở đây vì buildCachedTree sẽ xử lý nó
            }
        }
        // Tái chế node sau khi đã xử lý xong nó và các con của nó
        node.recycle()
        return cachedNode
    }

    /**
     * MỚI: Duyệt qua cây đã lưu mới nhất và ghi log TOÀN BỘ các phần tử cùng với chỉ số của chúng.
     * Hàm này được gọi tự động mỗi khi có màn hình mới để hỗ trợ gỡ lỗi trực tiếp.
     * CHỈ hoạt động trong debug build.
     */
    fun logFullTreeFromCache() {
        // Tắt hoàn toàn cache - không log gì cả
        if (!isCacheEnabled()) {
            return
        }
        
        synchronized(lock) {
            if (latestCachedTree == null) {
                logger?.log("ViewTreeCache: Cache trống. Không thể ghi log cây.")
                return
            }

            logger?.log("======== Cấu trúc đầy đủ của UI đã lưu (Tự động) ========")
            val allNodes = mutableListOf<CachedNode>()
            collectAllNodesFromCache(latestCachedTree, allNodes)
            // MỚI: Tạo map để tra cứu node cha
            val parentMap = mutableMapOf<CachedNode, CachedNode>()
            buildParentMap(latestCachedTree, parentMap)

            if (allNodes.isEmpty()) {
                logger?.log("ViewTreeCache: Không tìm thấy node nào trong cây đã lưu.")
                return
            }

            // MỚI: Ước tính và ghi log ngữ cảnh của trang hiện tại
            val pageContextNodes = allNodes
                .asSequence() // Dùng sequence để tối ưu
                .filter { !it.text.isNullOrBlank() }
                .sortedBy { it.boundsInScreen.top }
                .take(5) // Lấy 5 text đầu tiên từ trên xuống
                .mapNotNull { it.text }
                .toList()

            val pageContext = if (pageContextNodes.isNotEmpty()) {
                "Ngữ cảnh trang (ước tính): \"${pageContextNodes.joinToString(" | ")}\""
            } else {
                "Không thể ước tính ngữ cảnh trang."
            }
            logger?.log(pageContext)
            logger?.log("----------------------------------------------------------")


            allNodes.forEachIndexed { index, cachedNode ->
                val clickableMarker = if (cachedNode.isClickable) "✔" else "✘"
                // Lấy tên gợi ý và ngữ cảnh
                val (name, type) = getBestNodeName(cachedNode)
                val context = getParentContext(parentMap[cachedNode])
                val flags = getNodeFlags(cachedNode)
                val xpath = getNodeXPath(cachedNode, parentMap)

                // Định dạng lại log để dễ đọc hơn
                val info = "--> Index [$index] $clickableMarker Name: \"$name\" ($type)$context\n" +
                        "    XPath: $xpath\n" +
                        "    Class: ${cachedNode.className ?: "N/A"}\n" +
                        "    Bounds: ${cachedNode.boundsInScreen}\n" +
                        "    Children: ${cachedNode.children.size}\n" +
                        "    Flags: [$flags]\n" +
                        "    Details: Text='${cachedNode.text ?: ""}', Desc='${cachedNode.contentDescription ?: ""}', ID='${cachedNode.viewIdResourceName ?: ""}'"
                logger?.log(info)
            }
            logger?.log("Cây giao diện có tổng cộng ${allNodes.size} phần tử.")
            logger?.log("==========================================================")
        }
    }

    /**
     * Duyệt qua cây đã lưu mới nhất và ghi log tất cả các phần tử có thể click cùng với chỉ số của chúng.
     * Hàm này được gọi bởi nút "Phân tích UI"
     * CHỈ hoạt động trong debug build.
     */
    fun logAllClickableElementsFromCache() {
        // Tắt hoàn toàn cache - không log gì cả
        if (!isCacheEnabled()) {
            return
        }
        
        synchronized(lock) {
            if (latestCachedTree == null) {
                logger?.log("ViewTreeCache: Cache trống. Không thể ghi log các phần tử.")
                return
            }

            logger?.log("======== Phân tích cây UI đã lưu ========")
            val allNodes = mutableListOf<CachedNode>()
            collectAllNodesFromCache(latestCachedTree, allNodes)
            // MỚI: Tạo map để tra cứu node cha
            val parentMap = mutableMapOf<CachedNode, CachedNode>()
            buildParentMap(latestCachedTree, parentMap)


            if (allNodes.isEmpty()) {
                logger?.log("ViewTreeCache: Không tìm thấy node nào trong cây đã lưu.")
                return
            }

            // MỚI: Ước tính và ghi log ngữ cảnh của trang hiện tại
            val pageContextNodes = allNodes
                .asSequence()
                .filter { !it.text.isNullOrBlank() }
                .sortedBy { it.boundsInScreen.top }
                .take(5)
                .mapNotNull { it.text }
                .toList()

            val pageContext = if (pageContextNodes.isNotEmpty()) {
                "Ngữ cảnh trang (ước tính): \"${pageContextNodes.joinToString(" | ")}\""
            } else {
                "Không thể ước tính ngữ cảnh trang."
            }
            logger?.log(pageContext)
            logger?.log("------------------------------------------")

            var clickableCount = 0
            allNodes.forEachIndexed { index, cachedNode ->
                // Chỉ log các phần tử có thể click để tránh nhiễu
                if (cachedNode.isClickable) {
                    clickableCount++
                    // Lấy tên gợi ý và ngữ cảnh
                    val (name, type) = getBestNodeName(cachedNode)
                    val context = getParentContext(parentMap[cachedNode])
                    val flags = getNodeFlags(cachedNode)
                    val xpath = getNodeXPath(cachedNode, parentMap)

                    // Định dạng lại log để dễ đọc hơn
                    val info = "--> Index [$index] Name: \"$name\" ($type)$context\n" +
                            "    XPath: $xpath\n" +
                            "    Class: ${cachedNode.className ?: "N/A"}\n" +
                            "    Bounds: ${cachedNode.boundsInScreen}\n" +
                            "    Children: ${cachedNode.children.size}\n" +
                            "    Flags: [$flags]\n" +
                            "    Details: Text='${cachedNode.text ?: ""}', Desc='${cachedNode.contentDescription ?: ""}', ID='${cachedNode.viewIdResourceName ?: ""}'"
                    logger?.log(info)
                }
            }
            logger?.log("Tìm thấy $clickableCount phần tử có thể click (trên tổng số ${allNodes.size} phần tử) trong cây đã lưu.")
            logger?.log("==========================================")
        }
    }

    /**
     * Thu thập tất cả các đối tượng CachedNode một cách đệ quy vào một danh sách phẳng.
     */
    fun collectAllNodesFromCache(list: MutableList<CachedNode>) {
        // Tắt hoàn toàn cache - không thu thập gì cả
        if (!isCacheEnabled()) {
            return
        }
        synchronized(lock) {
            collectAllNodesFromCache(latestCachedTree, list)
        }
    }
    
    /**
     * Thu thập tất cả các đối tượng CachedNode một cách đệ quy vào một danh sách phẳng (private helper).
     */
    private fun collectAllNodesFromCache(cachedNode: CachedNode?, list: MutableList<CachedNode>) {
        if (cachedNode == null) return
        list.add(cachedNode)
        cachedNode.children.forEach { child ->
            collectAllNodesFromCache(child, list)
        }
    }

    /**
     * MỚI: Xây dựng một map để tra cứu node cha của mỗi node.
     */
    private fun buildParentMap(node: CachedNode?, map: MutableMap<CachedNode, CachedNode>) {
        if (node == null) return
        node.children.forEach { child ->
            map[child] = node
            buildParentMap(child, map)
        }
    }

    /**
     * MỚI: Lấy một chuỗi mô tả ngữ cảnh từ node cha để hiển thị.
     * Điều này giúp xác định "trang" hoặc "vùng" mà một node thuộc về.
     */
    private fun getParentContext(parent: CachedNode?): String {
        if (parent == null) return ""
        // Ưu tiên text, content description, rồi đến resource ID để làm định danh cho vùng chứa
        val parentIdentifier = parent.text ?: parent.contentDescription ?: parent.viewIdResourceName

        val description = if (!parentIdentifier.isNullOrBlank()) {
            "'$parentIdentifier'"
        } else {
            // Nếu không có định danh, dùng tên class
            parent.className ?: "vùng không xác định"
        }

        // Cắt bớt nếu quá dài
        val truncatedDesc = if (description.length > 30) description.take(28) + "..." else description
        return " (trong $truncatedDesc)"
    }

    /**
     * MỚI: Lấy một chuỗi tóm tắt các trạng thái boolean của node.
     */
    private fun getNodeFlags(node: CachedNode): String {
        val flags = mutableListOf<String>()
        if (node.isClickable) flags.add("Clickable")
        if (node.isLongClickable) flags.add("LongClickable")
        if (node.isEditable) flags.add("Editable")
        if (node.isFocusable) flags.add("Focusable")
        if (node.isScrollable) flags.add("Scrollable")
        if (node.isCheckable) flags.add("Checkable")
        if (node.isChecked) flags.add("Checked")
        if (node.isEnabled) flags.add("Enabled")
        if (!node.isVisibleToUser) flags.add("NotVisible")
        return if (flags.isEmpty()) "None" else flags.joinToString(", ")
    }

    /**
     * MỚI: Tạo một đường dẫn giống XPath cho một node để dễ dàng xác định vị trí.
     */
    private fun getNodeXPath(node: CachedNode, parentMap: Map<CachedNode, CachedNode>): String {
        val pathSegments = mutableListOf<String>()
        var currentNode: CachedNode? = node

        while (currentNode != null) {
            val parent = parentMap[currentNode]
            val segment = if (parent != null) {
                val type = currentNode.className?.substringAfterLast('.') ?: "Unknown"

                // Lọc các node con của cha để chỉ lấy những node có cùng class
                val siblingsWithSameType = parent.children.filter {
                    (it.className?.substringAfterLast('.') ?: "Unknown") == type
                }
                // Tìm index của node hiện tại trong danh sách đã lọc đó
                val index = siblingsWithSameType.indexOf(currentNode)

                "$type[$index]"
            } else {
                // Đây là node gốc, xử lý nhất quán bằng cách lấy tên lớp đơn giản.
                currentNode.className?.substringAfterLast('.') ?: "Unknown"
            }
            pathSegments.add(0, segment) // Thêm vào đầu danh sách
            currentNode = parent
        }

        return "/" + pathSegments.joinToString("/")
    }

    /**
     * MỚI: Cố gắng tạo ra một "tên" dễ đọc cho một node để gỡ lỗi.
     * Ưu tiên: text > contentDescription > resource ID > "Unnamed".
     * Đồng thời trả về tên lớp đơn giản.
     */
    private fun getBestNodeName(node: CachedNode): Pair<String, String> {
        val name = when {
            !node.text.isNullOrBlank() -> node.text
            !node.contentDescription.isNullOrBlank() -> node.contentDescription
            !node.viewIdResourceName.isNullOrBlank() -> node.viewIdResourceName.substringAfterLast('/')
            else -> "Unnamed"
        }
        val type = node.className?.substringAfterLast('.') ?: "UnknownType"
        // Cắt bớt tên nếu quá dài
        val truncatedName = if (name.length > 50) name.take(47) + "..." else name
        return Pair(truncatedName, type)
    }

    /**
     * Lấy danh sách element có thể tương tác theo thứ tự ưu tiên
     * CHỈ hoạt động trong debug build.
     */
    fun getInteractiveElementsInOrder(): List<CachedNode> {
        // Tắt hoàn toàn cache - luôn trả về empty list
        if (!isCacheEnabled()) {
            return emptyList()
        }
        
        synchronized(lock) {
            if (latestCachedTree == null) {
                logger?.log("ViewTreeCache: Cache trống. Không thể lấy interactive elements.")
                return emptyList()
            }
            
            val allNodes = mutableListOf<CachedNode>()
            collectAllNodesFromCache(latestCachedTree, allNodes)
            
            // Lọc và sắp xếp theo thứ tự ưu tiên
            return allNodes
                .filter { isInteractiveNode(it) }
                .sortedWith(compareBy<CachedNode> { it.boundsInScreen.top }
                    .thenBy { it.boundsInScreen.left })
        }
    }
    
    /**
     * Kiểm tra node có thể tương tác không - cải thiện logic xác định
     */
    private fun isInteractiveNode(node: CachedNode): Boolean {
        // Kiểm tra các flag tương tác cơ bản
        val hasInteractionFlags = node.isClickable || 
                                 node.isLongClickable || 
                                 node.isScrollable || 
                                 node.isEditable || 
                                 node.isFocusable ||
                                 node.isCheckable
        
        // Kiểm tra kích thước hợp lý
        val hasReasonableSize = node.boundsInScreen.width() > 30 && node.boundsInScreen.height() > 20
        
        // Kiểm tra class name
        val className = node.className?.substringAfterLast('.') ?: ""
        
        // Các class có thể tương tác
        val interactiveClasses = listOf(
            "Button", "ImageButton", "CheckBox", "RadioButton", "Switch", "ToggleButton",
            "EditText", "AutoCompleteTextView", "MultiAutoCompleteTextView",
            "ListView", "RecyclerView", "ScrollView", "NestedScrollView", "ViewPager",
            "SeekBar", "ProgressBar", "RatingBar", "Spinner", "DatePicker", "TimePicker",
            "WebView", "VideoView", "SurfaceView", "TextureView",
            "CardView", "MaterialButton", "FloatingActionButton", "Chip", "ChipGroup",
            "TabLayout", "BottomNavigationView", "NavigationView", "DrawerLayout",
            "CoordinatorLayout", "AppBarLayout", "CollapsingToolbarLayout"
        )
        
        // Kiểm tra class có trong danh sách interactive
        val hasInteractiveClass = interactiveClasses.any { className.contains(it) }
        
        // Kiểm tra TextView có thể click
        val isClickableTextView = className.contains("TextView") && 
                                 (node.isClickable || node.isLongClickable || 
                                  !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank())
        
        // Kiểm tra có text hoặc content description
        val hasContent = !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()
        
        // Kiểm tra không phải là container rỗng
        val isNotEmptyContainer = !className.contains("LinearLayout") || 
                                 !className.contains("RelativeLayout") || 
                                 !className.contains("FrameLayout") ||
                                 node.children.isNotEmpty()
        
        // Kết hợp các điều kiện
        val isInteractive = hasInteractionFlags || hasInteractiveClass || isClickableTextView
        val isValidSize = hasReasonableSize
        val hasValidContent = hasContent || isInteractive
        val isValidContainer = isNotEmptyContainer
        
        val result = isInteractive && isValidSize && hasValidContent && isValidContainer
        
        // Log để debug
        if (result) {
            logger?.log("Interactive element found: ${className} - Clickable:${node.isClickable} Size:${node.boundsInScreen.width()}x${node.boundsInScreen.height()} Text:'${node.text}'")
        }
        
        return result
    }
    
    /**
     * Xóa cache hiện tại.
     * Luôn được phép gọi để clear cache khi không debug.
     */
    fun clearCache() {
        synchronized(lock) {
            latestCachedTree = null
            if (BuildConfig.DEBUG) {
                logger?.log("ViewTreeCache: Cache đã được xóa.")
            }
        }
    }
} 