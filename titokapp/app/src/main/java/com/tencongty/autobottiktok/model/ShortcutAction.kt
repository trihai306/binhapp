package com.tencongty.autobottiktok.model

/**
 * Model đại diện cho một hành động trong shortcut
 */
data class ShortcutAction(
    val id: String,                    // ID duy nhất của hành động
    val nameResId: Int,                // Resource ID của tên hành động
    val descriptionResId: Int,         // Resource ID của mô tả hành động
    val iconResId: Int,                // Resource ID của biểu tượng hành động
    var isEnabled: Boolean = true,     // Trạng thái bật/tắt hành động
    var probability: Float = 0.5f,     // Xác suất thực hiện hành động (0.0f - 1.0f)
    var delayMin: Int = 1,             // Độ trễ tối thiểu (giây)
    var delayMax: Int = 3              // Độ trễ tối đa (giây)
) 