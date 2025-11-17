package com.tencongty.autobottiktok.storage

import java.util.Date

/**
 * Data class cho thông tin tài khoản đăng nhập
 */
data class AccountData(
    val id: String,
    val platform: Platform,
    val email: String,
    val password: String,
    val twoFactorCode: String = "",
    val userId: String = "",
    val displayName: String = "",
    val isActive: Boolean = true,
    val lastLoginTime: Date? = null,
    val createdAt: Date = Date(),
    val updatedAt: Date = Date(),
    val metadata: Map<String, String> = emptyMap()
) {
    /**
     * Kiểm tra tài khoản có hợp lệ không
     */
    fun isValid(): Boolean {
        return email.isNotBlank() && password.isNotBlank() && isActive
    }
    
    /**
     * Lấy thông tin hiển thị
     */
    fun getDisplayInfo(): String {
        return "$platform: $email (${if (isActive) "Active" else "Inactive"})"
    }
    
    /**
     * Cập nhật thời gian đăng nhập cuối
     */
    fun updateLastLogin(): AccountData {
        return this.copy(
            lastLoginTime = Date(),
            updatedAt = Date()
        )
    }
    
    /**
     * Cập nhật trạng thái active
     */
    fun setActive(active: Boolean): AccountData {
        return this.copy(
            isActive = active,
            updatedAt = Date()
        )
    }
}

/**
 * Enum cho các platform
 */
enum class Platform {
    FACEBOOK,
    TIKTOK,
    INSTAGRAM,
    YOUTUBE,
    TWITTER
}

/**
 * Data class cho kết quả lưu trữ
 */
data class StorageResult(
    val success: Boolean,
    val message: String,
    val accountId: String? = null,
    val error: Exception? = null
) {
    companion object {
        fun success(accountId: String, message: String = "Thành công"): StorageResult {
            return StorageResult(true, message, accountId)
        }
        
        fun error(message: String, error: Exception? = null): StorageResult {
            return StorageResult(false, message, error = error)
        }
    }
}

/**
 * Data class cho tìm kiếm tài khoản
 */
data class AccountSearchCriteria(
    val platform: Platform? = null,
    val email: String? = null,
    val isActive: Boolean? = null,
    val userId: String? = null
)

/**
 * Data class cho kết quả tìm kiếm
 */
data class AccountSearchResult(
    val accounts: List<AccountData>,
    val totalCount: Int,
    val hasMore: Boolean = false
)
