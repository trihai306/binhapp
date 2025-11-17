package com.tencongty.autobottiktok.core

import android.view.accessibility.AccessibilityNodeInfo

/**
 * Data class chứa thông tin chi tiết về một element
 */
data class ElementInfo(
    val className: String,
    val text: String?,
    val contentDescription: String?,
    val resourceId: String?,
    val packageName: String?,
    val bounds: String,
    val xpath: String,
    val selector: String,
    val isClickable: Boolean,
    val isEnabled: Boolean,
    val isFocusable: Boolean,
    val isSelected: Boolean,
    val isChecked: Boolean,
    val isScrollable: Boolean,
    val isLongClickable: Boolean,
    val isEditable: Boolean,
    val childCount: Int,
    val parentInfo: String?,
    val siblingInfo: String?,
    val attributes: Map<String, String>
) {
    override fun toString(): String {
        return buildString {
            appendLine("=== ELEMENT INFO ===")
            appendLine("Class: $className")
            appendLine("Text: ${text ?: "null"}")
            appendLine("Content Description: ${contentDescription ?: "null"}")
            appendLine("Resource ID: ${resourceId ?: "null"}")
            appendLine("Package: $packageName")
            appendLine("Bounds: $bounds")
            appendLine("XPath: $xpath")
            appendLine("Selector: $selector")
            appendLine("Clickable: $isClickable")
            appendLine("Enabled: $isEnabled")
            appendLine("Focusable: $isFocusable")
            appendLine("Selected: $isSelected")
            appendLine("Checked: $isChecked")
            appendLine("Scrollable: $isScrollable")
            appendLine("Long Clickable: $isLongClickable")
            appendLine("Editable: $isEditable")
            appendLine("Child Count: $childCount")
            appendLine("Parent: ${parentInfo ?: "null"}")
            appendLine("Sibling: ${siblingInfo ?: "null"}")
            appendLine("Attributes: $attributes")
        }
    }
    
    /**
     * Tạo selector đơn giản để tìm element
     */
    fun getSimpleSelector(): String {
        return when {
            !resourceId.isNullOrBlank() -> "resourceId(\"$resourceId\")"
            !text.isNullOrBlank() -> "text(\"$text\")"
            !contentDescription.isNullOrBlank() -> "contentDescription(\"$contentDescription\")"
            else -> "className(\"$className\")"
        }
    }
    
    /**
     * Tạo selector với nhiều điều kiện
     */
    fun getAdvancedSelector(): String {
        val conditions = mutableListOf<String>()
        
        if (!resourceId.isNullOrBlank()) {
            conditions.add("resourceId(\"$resourceId\")")
        }
        
        if (!text.isNullOrBlank()) {
            conditions.add("text(\"$text\")")
        }
        
        if (!contentDescription.isNullOrBlank()) {
            conditions.add("contentDescription(\"$contentDescription\")")
        }
        
        if (isClickable) {
            conditions.add("clickable(true)")
        }
        
        if (isEnabled) {
            conditions.add("enabled(true)")
        }
        
        return conditions.joinToString(" && ")
    }
}
