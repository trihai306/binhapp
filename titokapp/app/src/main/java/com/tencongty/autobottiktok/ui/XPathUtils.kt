package com.tencongty.autobottiktok.ui

import android.util.Log
import com.tencongty.autobottiktok.core.CachedNode

/**
 * Tiện ích xử lý XPath generation
 */
object XPathUtils {
    
    private const val TAG = "XPathUtils"
    
    /**
     * Tạo XPath đơn giản chỉ có node type và index
     */
    fun getNodeXPath(node: CachedNode, parentMap: Map<CachedNode, CachedNode>): String {
        val pathSegments = mutableListOf<String>()
        var currentNode: CachedNode? = node

        while (currentNode != null) {
            val parent = parentMap[currentNode]
            val segment = if (parent != null) {
                val type = currentNode.className?.substringAfterLast('.') ?: "Unknown"
                val actualIndex = parent.children.indexOf(currentNode)
                "$type[$actualIndex]"
            } else {
                currentNode.className?.substringAfterLast('.') ?: "Unknown"
            }
            pathSegments.add(0, segment)
            currentNode = parent
        }

        return "/" + pathSegments.joinToString("/")
    }
    
    /**
     * Tạo XPath chính xác chỉ có node type và index
     */
    fun getAccurateXPath(node: CachedNode, parentMap: Map<CachedNode, CachedNode>): String {
        val pathSegments = mutableListOf<String>()
        var currentNode: CachedNode? = node
        while (currentNode != null) {
            val type = currentNode.className?.substringAfterLast('.')?.ifBlank { "View" } ?: "View"
            val idAttr = currentNode.viewIdResourceName?.let { "[@resource-id='" + it + "']" } ?: ""
            val textAttr = currentNode.text?.takeIf { it.isNotBlank() }?.let { "[@text='" + it.replace("'", "&apos;") + "']" } ?: ""
            val descAttr = currentNode.contentDescription?.takeIf { it.isNotBlank() }?.let { "[@content-desc='" + it.replace("'", "&apos;") + "']" } ?: ""
            val parent = parentMap[currentNode]
            val indexPart = if (parent != null) {
                // Đếm index của node trong các anh em cùng loại (tính từ 1)
                val siblingsSameType = parent.children.filter { (it.className ?: "").substringAfterLast('.') == type }
                val idx1 = siblingsSameType.indexOf(currentNode) + 1
                "[$idx1]"
            } else ""
            val attrs = (idAttr + textAttr + descAttr)
            val segment = if (attrs.isNotEmpty()) "$type$indexPart$attrs" else "$type$indexPart"
            pathSegments.add(0, segment)
            currentNode = parent
        }
        return "/" + pathSegments.joinToString("/")
    }
    
    /**
     * Tạo Full XPath đơn giản chỉ có node type và index
     */
    fun getFullXPath(node: CachedNode, parentMap: Map<CachedNode, CachedNode>): String {
        // Full: ưu tiên id/text/desc để giảm nhầm lẫn; luôn kèm index sibling.
        return getAccurateXPath(node, parentMap)
    }
    
    /**
     * Tạo XPath đơn giản chỉ có node type và index
     */
    fun getSimpleFullXPath(node: CachedNode, parentMap: Map<CachedNode, CachedNode>): String {
        // Simple: chỉ class + index; giữ lại làm tuỳ chọn fallback
        val pathSegments = mutableListOf<String>()
        var currentNode: CachedNode? = node
        while (currentNode != null) {
            val type = currentNode.className?.substringAfterLast('.')?.ifBlank { "View" } ?: "View"
            val parent = parentMap[currentNode]
            val indexPart = if (parent != null) {
                val siblingsSameType = parent.children.filter { (it.className ?: "").substringAfterLast('.') == type }
                val idx1 = siblingsSameType.indexOf(currentNode) + 1
                "[$idx1]"
            } else ""
            pathSegments.add(0, "$type$indexPart")
            currentNode = parent
        }
        return "/" + pathSegments.joinToString("/")
    }
    
    /**
     * Xây dựng parent map để tra cứu node cha (giống ViewTreeCache.kt)
     */
    fun buildParentMap(nodes: List<CachedNode>): Map<CachedNode, CachedNode> {
        val parentMap = mutableMapOf<CachedNode, CachedNode>()
        
        // Xây dựng parent map từ cây hierarchy (giống ViewTreeCache.kt)
        nodes.forEach { node ->
            buildParentMapRecursive(node, parentMap)
        }
        
        return parentMap
    }
    
    /**
     * Xây dựng parent map một cách đệ quy (giống ViewTreeCache.kt)
     */
    private fun buildParentMapRecursive(node: CachedNode, map: MutableMap<CachedNode, CachedNode>) {
        if (node == null) return
        node.children.forEach { child ->
            map[child] = node
            buildParentMapRecursive(child, map)
        }
    }
    
    /**
     * Tạo element info JSON cho script action - chỉ Basic XPath và Full XPath
     */
    fun createElementInfoJson(element: CachedNode, parentMap: Map<CachedNode, CachedNode>): String {
        val basicXPath = getNodeXPath(element, parentMap)
        val fullXPath = getSimpleFullXPath(element, parentMap) // Full XPath không có ID, chỉ có index
        
        return org.json.JSONObject().apply {
            put("name", getElementName(element))
            put("class", element.className ?: "")
            put("viewId", element.viewIdResourceName ?: "")
            put("text", element.text ?: "")
            put("contentDescription", element.contentDescription ?: "")
            put("bounds", "${element.boundsInScreen.left},${element.boundsInScreen.top},${element.boundsInScreen.right},${element.boundsInScreen.bottom}")
            put("basicXPath", basicXPath)
            put("fullXPath", fullXPath)
        }.toString()
    }
    
    /**
     * Lấy tên element để hiển thị
     */
    fun getElementName(element: CachedNode): String {
        return when {
            !element.text.isNullOrBlank() -> element.text
            !element.contentDescription.isNullOrBlank() -> element.contentDescription
            !element.viewIdResourceName.isNullOrBlank() -> element.viewIdResourceName.substringAfterLast('/')
            else -> {
                element.className?.substringAfterLast('.') ?: "Unknown"
            }
        }
    }
    
    /**
     * Tạo thông tin element cho dialog - chỉ hiển thị Basic XPath và Full XPath (không ID)
     */
    fun getElementInfoForDialog(element: CachedNode, index: Int, parentMap: Map<CachedNode, CachedNode>): String {
        val basicXPath = getNodeXPath(element, parentMap)
        val fullXPath = getSimpleFullXPath(element, parentMap) // Full XPath không có ID, chỉ có index
        val name = getElementName(element)
        val className = element.className?.substringAfterLast('.') ?: "Unknown"
        val bounds = element.boundsInScreen
        
        return buildString {
            appendLine("=== ELEMENT ${index + 1} INFO ===")
            appendLine("Name: $name")
            appendLine("Class: $className")
            appendLine("Basic XPath: $basicXPath")
            appendLine("Full XPath: $fullXPath")
            appendLine("Bounds: (${bounds.left},${bounds.top},${bounds.right},${bounds.bottom})")
            appendLine("Text: '${element.text ?: ""}'")
            appendLine("Description: '${element.contentDescription ?: ""}'")
            appendLine("Resource ID: '${element.viewIdResourceName ?: ""}'")
            appendLine("Flags: Clickable=${element.isClickable}, Editable=${element.isEditable}, Scrollable=${element.isScrollable}")
            appendLine("Enabled: ${element.isEnabled}, Visible: ${element.isVisibleToUser}")
            
            // Hiển thị thông tin children
            if (element.children.isNotEmpty()) {
                appendLine("")
                appendLine("--- CHILDREN (${element.children.size}) ---")
                element.children.forEachIndexed { childIndex, child ->
                    val childName = getElementName(child)
                    val childClass = child.className?.substringAfterLast('.') ?: "Unknown"
                    val childBounds = child.boundsInScreen
                    val childText = child.text ?: ""
                    val childDesc = child.contentDescription ?: ""
                    val childId = child.viewIdResourceName ?: ""
                    val childClickable = child.isClickable
                    
                    appendLine("Child[${childIndex + 1}]: $childName ($childClass)")
                    appendLine("  Bounds: (${childBounds.left},${childBounds.top},${childBounds.right},${childBounds.bottom})")
                    appendLine("  Text: '$childText'")
                    appendLine("  Desc: '$childDesc'")
                    appendLine("  ID: '$childId'")
                    appendLine("  Clickable: $childClickable")
                    appendLine("")
                }
            } else {
                appendLine("")
                appendLine("--- NO CHILDREN ---")
            }
            
            appendLine("================================")
        }
    }
}
