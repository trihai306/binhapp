package com.tencongty.autobottiktok.manager

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.tencongty.autobottiktok.R

/**
 * UpdateDialogManager - Quản lý hiển thị dialog thông báo cập nhật
 */
class UpdateDialogManager(private val context: Context) {
    
    companion object {
        private const val TAG = "UpdateDialogManager"
    }
    
    private var currentDialog: AlertDialog? = null
    
    /**
     * Hiển thị dialog thông báo có bản cập nhật mới
     */
    fun showUpdateDialog(
        updateInfo: UpdateInfo,
        onUserAction: (UpdateAction) -> Unit
    ) {
        try {
            // Dismiss dialog cũ nếu có
            currentDialog?.dismiss()
            
            val dialogBuilder = AlertDialog.Builder(context)
                .setTitle("🚀 Cập nhật ứng dụng")
                .setMessage(buildUpdateMessage(updateInfo))
                .setCancelable(!updateInfo.forceUpdate) // Không cho cancel nếu force update
            
            // Nút "Cập nhật ngay"
            dialogBuilder.setPositiveButton("Cập nhật ngay") { _, _ ->
                onUserAction(UpdateAction.UPDATE_NOW)
            }
            
            // Nếu không phải force update, cho phép user chọn
            if (!updateInfo.forceUpdate) {
                dialogBuilder.setNegativeButton("Để sau") { _, _ ->
                    onUserAction(UpdateAction.REMIND_LATER)
                }
                
                dialogBuilder.setNeutralButton("Bỏ qua") { _, _ ->
                    onUserAction(UpdateAction.SKIP_VERSION)
                }
            }
            
            currentDialog = dialogBuilder.create()
            
            // Tùy chỉnh giao diện dialog
            currentDialog?.show()
            customizeDialogAppearance(currentDialog!!, updateInfo.forceUpdate)
            
            Log.d(TAG, "✅ Update dialog shown for version ${updateInfo.latestVersion}")
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error showing update dialog", e)
        }
    }
    
    /**
     * Xây dựng message cho dialog
     */
    private fun buildUpdateMessage(updateInfo: UpdateInfo): String {
        val messageBuilder = StringBuilder()
        
        // Thông báo chính
        messageBuilder.append(updateInfo.updateMessage)
        messageBuilder.append("\n\n")
        
        // Thông tin phiên bản
        messageBuilder.append("📱 Phiên bản hiện tại: ${updateInfo.currentVersion}\n")
        messageBuilder.append("🆕 Phiên bản mới: ${updateInfo.latestVersion}\n")
        
        // Cảnh báo nếu force update
        if (updateInfo.forceUpdate) {
            messageBuilder.append("\n⚠️ Cập nhật bắt buộc để tiếp tục sử dụng ứng dụng.")
        }
        
        return messageBuilder.toString()
    }
    
    /**
     * Tùy chỉnh giao diện dialog
     */
    private fun customizeDialogAppearance(dialog: AlertDialog, isForceUpdate: Boolean) {
        try {
            // Đổi màu nút positive thành accent color
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.let { button ->
                button.setTextColor(ContextCompat.getColor(context, android.R.color.holo_green_dark))
                button.textSize = 16f
            }
            
            // Nếu force update, highlight nhiều hơn
            if (isForceUpdate) {
                dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.let { button ->
                    button.setTextColor(ContextCompat.getColor(context, android.R.color.holo_red_dark))
                    button.text = "⚡ BẮT BUỘC CẬP NHẬT"
                }
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error customizing dialog appearance", e)
        }
    }
    
    /**
     * Hiển thị dialog progress khi đang tải APK
     */
    fun showDownloadProgressDialog(): AlertDialog? {
        try {
            currentDialog?.dismiss()
            
            val progressDialog = AlertDialog.Builder(context)
                .setTitle("📥 Đang tải bản cập nhật...")
                .setMessage("Vui lòng chờ trong giây lát...")
                .setCancelable(false)
                .create()
            
            progressDialog.show()
            currentDialog = progressDialog
            
            Log.d(TAG, "✅ Download progress dialog shown")
            return progressDialog
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error showing download progress dialog", e)
            return null
        }
    }
    
    /**
     * Cập nhật progress message
     */
    fun updateProgressMessage(message: String) {
        try {
            currentDialog?.setMessage(message)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error updating progress message", e)
        }
    }
    
    /**
     * Hiển thị dialog lỗi
     */
    fun showErrorDialog(title: String, message: String, onRetry: (() -> Unit)? = null) {
        try {
            currentDialog?.dismiss()
            
            val dialogBuilder = AlertDialog.Builder(context)
                .setTitle("❌ $title")
                .setMessage(message)
                .setPositiveButton("Đóng") { _, _ -> }
            
            // Nút retry nếu có
            if (onRetry != null) {
                dialogBuilder.setNegativeButton("Thử lại") { _, _ ->
                    onRetry()
                }
            }
            
            currentDialog = dialogBuilder.create()
            currentDialog?.show()
            
            Log.d(TAG, "✅ Error dialog shown: $title")
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error showing error dialog", e)
        }
    }
    
    /**
     * Hiển thị dialog hướng dẫn bật permission Unknown Sources
     */
    fun showPermissionRequiredDialog(onOpenSettings: () -> Unit, onCancel: () -> Unit) {
        try {
            currentDialog?.dismiss()
            
            val message = """
                📱 Để cài đặt APK từ nguồn bên ngoài, bạn cần bật quyền:
                
                "Cài đặt từ nguồn không xác định"
                
                ⚙️ Bấm "Mở Settings" để bật quyền này.
                
                💡 Sau khi bật, hãy quay lại và thử cập nhật lại.
            """.trimIndent()
            
            val dialogBuilder = AlertDialog.Builder(context)
                .setTitle("🔐 Cần quyền cài đặt")
                .setMessage(message)
                .setPositiveButton("Mở Settings") { _, _ ->
                    onOpenSettings()
                }
                .setNegativeButton("Hủy") { _, _ ->
                    onCancel()
                }
                .setCancelable(false)
            
            currentDialog = dialogBuilder.create()
            currentDialog?.show()
            
            // Highlight nút positive
            currentDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.let { button ->
                button.setTextColor(ContextCompat.getColor(context, android.R.color.holo_blue_dark))
            }
            
            Log.d(TAG, "✅ Permission required dialog shown")
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error showing permission dialog", e)
        }
    }
    
    /**
     * Dismiss dialog hiện tại
     */
    fun dismissCurrentDialog() {
        try {
            currentDialog?.dismiss()
            currentDialog = null
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error dismissing dialog", e)
        }
    }
    
    /**
     * Cleanup resources
     */
    fun cleanup() {
        dismissCurrentDialog()
    }
    
    /**
     * Hiển thị dialog để user tiếp tục update sau khi cấp quyền
     */
    fun showResumeUpdateDialog(
        updateInfo: UpdateInfo,
        onUserAction: (UpdateAction) -> Unit
    ) {
        try {
            // Dismiss dialog cũ nếu có
            currentDialog?.dismiss()
            
            val message = buildResumeUpdateMessage(updateInfo)
            val title = if (updateInfo.forceUpdate) "⚡ BẮT BUỘC CẬP NHẬT" else "🔄 Tiếp tục cập nhật"
            
            val dialogBuilder = AlertDialog.Builder(context)
                .setTitle(title)
                .setMessage(message)
                .setCancelable(!updateInfo.forceUpdate) // Không cho cancel nếu force update
            
            // Nút chính - luôn có
            val mainButtonText = if (updateInfo.forceUpdate) "⚡ BẮT BUỘC CẬP NHẬT" else "Tiếp tục cập nhật"
            dialogBuilder.setPositiveButton(mainButtonText) { _, _ ->
                onUserAction(UpdateAction.UPDATE_NOW)
            }
            
            // Nếu KHÔNG phải force update, cho phép user chọn khác
            if (!updateInfo.forceUpdate) {
                dialogBuilder.setNegativeButton("Để sau") { _, _ ->
                    onUserAction(UpdateAction.REMIND_LATER)
                }
                
                dialogBuilder.setNeutralButton("Bỏ qua") { _, _ ->
                    onUserAction(UpdateAction.SKIP_VERSION)
                }
            }
            
            currentDialog = dialogBuilder.create()
            currentDialog?.show()
            
            // Tùy chỉnh giao diện theo force_update
            customizeResumeDialogAppearance(currentDialog!!, updateInfo.forceUpdate)
            
            Log.d(TAG, "✅ Resume update dialog shown (force_update: ${updateInfo.forceUpdate})")
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error showing resume update dialog", e)
        }
    }
    
    /**
     * Xây dựng message cho resume dialog
     */
    private fun buildResumeUpdateMessage(updateInfo: UpdateInfo): String {
        val messageBuilder = StringBuilder()
        
        messageBuilder.append("✅ Quyền cài đặt đã được cấp!\n\n")
        
        if (updateInfo.forceUpdate) {
            messageBuilder.append("⚠️ PHẢI CẬP NHẬT NGAY để tiếp tục sử dụng ứng dụng.\n\n")
        } else {
            messageBuilder.append("Bạn có muốn tiếp tục cập nhật lên phiên bản ${updateInfo.latestVersion} không?\n\n")
        }
        
        messageBuilder.append("📝 ${updateInfo.updateMessage}\n\n")
        messageBuilder.append("📱 Phiên bản hiện tại: ${updateInfo.currentVersion}\n")
        messageBuilder.append("🆕 Phiên bản mới: ${updateInfo.latestVersion}")
        
        return messageBuilder.toString()
    }
    
    /**
     * Tùy chỉnh giao diện resume dialog theo force_update
     */
    private fun customizeResumeDialogAppearance(dialog: AlertDialog, isForceUpdate: Boolean) {
        try {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.let { button ->
                if (isForceUpdate) {
                    // Force update: màu đỏ, bold
                    button.setTextColor(ContextCompat.getColor(context, android.R.color.holo_red_dark))
                    button.textSize = 16f
                    button.text = "⚡ BẮT BUỘC CẬP NHẬT"
                } else {
                    // Normal update: màu xanh
                    button.setTextColor(ContextCompat.getColor(context, android.R.color.holo_green_dark))
                    button.textSize = 16f
                }
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error customizing resume dialog appearance", e)
        }
    }
}
