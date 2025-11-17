package com.tencongty.autobottiktok.util

import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.model.ShortcutAction

/**
 * Lớp tiện ích cung cấp danh sách các hành động có thể thực hiện trong shortcut
 */
object ShortcutActionsManager {

    /**
     * Danh sách tất cả các hành động có sẵn
     */
    fun getAvailableActions(): List<ShortcutAction> {
        return listOf(
            ShortcutAction(
                id = "like",
                nameResId = R.string.action_like_name,
                descriptionResId = R.string.action_like_desc,
                iconResId = R.drawable.ic_action_placeholder,
                isEnabled = true,
                probability = 0.5f,
                delayMin = 1,
                delayMax = 3
            ),
            ShortcutAction(
                id = "follow",
                nameResId = R.string.action_follow_name,
                descriptionResId = R.string.action_follow_desc,
                iconResId = R.drawable.ic_action_placeholder,
                isEnabled = true,
                probability = 0.3f,
                delayMin = 1,
                delayMax = 2
            ),
            ShortcutAction(
                id = "favorite",
                nameResId = R.string.action_favorite_name,
                descriptionResId = R.string.action_favorite_desc,
                iconResId = R.drawable.ic_action_placeholder,
                isEnabled = true,
                probability = 0.4f,
                delayMin = 1,
                delayMax = 2
            ),
            ShortcutAction(
                id = "repost",
                nameResId = R.string.action_repost_name,
                descriptionResId = R.string.action_repost_desc,
                iconResId = R.drawable.ic_action_placeholder,
                isEnabled = true,
                probability = 0.2f,
                delayMin = 1,
                delayMax = 2
            ),
            ShortcutAction(
                id = "comment",
                nameResId = R.string.action_comment_name,
                descriptionResId = R.string.action_comment_desc,
                iconResId = R.drawable.ic_action_placeholder,
                isEnabled = true,
                probability = 0.6f,
                delayMin = 1,
                delayMax = 2
            )
        )
    }
    
    /**
     * Lưu cấu hình actions vào SharedPreferences
     */
    fun saveActionsState(actions: List<ShortcutAction>) {
        // Implement lưu trạng thái vào SharedPreferences
    }
    
    /**
     * Đọc cấu hình actions từ SharedPreferences
     */
    fun loadActionsState(): List<ShortcutAction> {
        // Implement đọc trạng thái từ SharedPreferences
        return getAvailableActions()
    }
} 