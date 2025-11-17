package com.tencongty.autobottiktok.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger

class WorkflowOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var statusTextView: TextView? = null
    private var actionTextView: TextView? = null
    private var detailsTextView: TextView? = null
    
    // Lưu trữ thông tin tiến độ video
    private var currentVideoIndex = 0
    private var totalVideos = 0
    private var workflowName = "Workflow"
    
    
    // Broadcast receiver để nhận các cập nhật từ workflow
    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent?.let {
                when(it.action) {
                    ACTION_UPDATE_STATUS -> {
                        val status = it.getStringExtra(EXTRA_STATUS) ?: return
                        val details = it.getStringExtra(EXTRA_DETAILS) ?: ""
                        updateOverlay(status, details)
                    }
                    ACTION_UPDATE_VIDEO_PROGRESS -> {
                        val current = it.getIntExtra(EXTRA_CURRENT_VIDEO, 0)
                        val total = it.getIntExtra(EXTRA_TOTAL_VIDEOS, 0)
                        val workflow = it.getStringExtra(EXTRA_WORKFLOW_NAME) ?: workflowName
                        updateVideoProgress(current, total, workflow)
                    }
                    ACTION_HIDE_OVERLAY -> {
                        stopSelf()
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        logger?.log("WorkflowOverlayService: onCreate")
        isServiceRunning = true
        // 1. Tạo notification channel cho Android 8+
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channelId = "workflow_overlay_channel"
            val channel = android.app.NotificationChannel(
                channelId,
                "Workflow Overlay",
                android.app.NotificationManager.IMPORTANCE_MIN
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            manager.createNotificationChannel(channel)

            // 2. Tạo notification với proper foreground service behavior
            val notification = androidx.core.app.NotificationCompat.Builder(this, channelId)
                .setContentTitle("Workflow đang chạy")
                .setContentText("Overlay đang hiển thị trạng thái workflow...")
                .setSmallIcon(android.R.drawable.ic_dialog_info) // Thêm icon
                .setOngoing(true)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(androidx.core.app.NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()

            // 3. Bắt buộc: gọi startForeground
            startForeground(1001, notification)
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val inflater = LayoutInflater.from(this)
        overlayView = inflater.inflate(R.layout.workflow_overlay, null)

        // Ánh xạ các TextView từ layout
        statusTextView = overlayView?.findViewById(R.id.tv_workflow_status)
        actionTextView = overlayView?.findViewById(R.id.tv_current_action)
        detailsTextView = overlayView?.findViewById(R.id.tv_action_details)

        // Thiết lập layout params cho overlay
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        // Đặt ở góc trên bên phải màn hình, dễ nhìn hơn
        params.gravity = Gravity.TOP or Gravity.END
        params.x = 20
        params.y = 200

        // Thêm overlay vào window manager với try-catch để tránh crash nếu không có permission
        try {
            windowManager?.addView(overlayView, params)
            logger?.log("WorkflowOverlayService: Overlay window added successfully")
        } catch (e: Exception) {
            // Nếu không có overlay permission, service vẫn chạy được nhưng không hiển thị overlay
            logger?.log("WorkflowOverlayService: Failed to add overlay window (missing permission?): ${e.message}")
            // Không throw exception để service vẫn có thể chạy
            overlayView = null // Đánh dấu overlay không khả dụng
        }
        
        // Đăng ký broadcast receiver
        val filter = IntentFilter().apply {
            addAction(ACTION_UPDATE_STATUS)
            addAction(ACTION_UPDATE_VIDEO_PROGRESS)
            addAction(ACTION_HIDE_OVERLAY)
        }
        LocalBroadcastManager.getInstance(this).registerReceiver(actionReceiver, filter)
    }

    private fun updateOverlay(status: String, details: String = "") {
        try {
            // Chỉ cập nhật UI trên main thread
            actionTextView?.post {
                actionTextView?.text = status
                
                // Lọc và chỉ hiển thị thông tin quan trọng
                val filteredDetails = filterImportantDetails(details)
                if (filteredDetails.isNotEmpty() && showDetailedInfo) {
                    detailsTextView?.text = filteredDetails
                    detailsTextView?.visibility = View.VISIBLE
                } else {
                    detailsTextView?.visibility = View.GONE
                }
            }
        } catch (e: Exception) {
            logger?.log("Error updating overlay: ${e.message}")
        }
    }
    
    private fun updateVideoProgress(current: Int, total: Int, workflow: String) {
        try {
            currentVideoIndex = current
            totalVideos = total
            workflowName = workflow
            
            // Cập nhật status chính với tiến độ video
            statusTextView?.post {
                if (total > 0) {
                    statusTextView?.text = "Thực hiện video $current/$total"
                } else {
                    statusTextView?.text = workflowName
                }
            }
        } catch (e: Exception) {
            logger?.log("Error updating video progress: ${e.message}")
        }
    }
    
    /**
     * Lọc bỏ thông tin debug/thừa, chỉ giữ lại thông tin quan trọng
     */
    private fun filterImportantDetails(details: String): String {
        if (details.isBlank()) return ""
        
        // Danh sách từ khóa cần loại bỏ (thông tin debug/thừa)
        val skipKeywords = listOf(
            "thử lại", "retry", "delay", "chờ", "lần", "#", 
            "attempt", "thử", "thất bại", "debug", "log",
            "ms", "second", "giây", "wait", "kiểm tra",
            "đang chuẩn bị", "có lỗi xảy ra"
        )
        
        // Danh sách từ khóa quan trọng (giữ lại)
        val importantKeywords = listOf(
            "thành công", "hoàn tất", "đã", "ok", "completed",
            "bắt đầu", "kết thúc", "video", "live", "user",
            "follow", "like", "comment", "share"
        )
        
        // Nếu chứa từ khóa quan trọng, giữ lại
        val hasImportantInfo = importantKeywords.any { keyword ->
            details.contains(keyword, ignoreCase = true)
        }
        
        // Nếu chứa từ khóa cần bỏ và không có thông tin quan trọng, loại bỏ
        val hasSkipInfo = skipKeywords.any { keyword ->
            details.contains(keyword, ignoreCase = true)
        }
        
        return when {
            hasImportantInfo -> details.take(30) // Giữ lại nhưng rút gọn
            hasSkipInfo -> "" // Loại bỏ hoàn toàn
            details.length > 30 -> details.take(27) + "..." // Rút gọn nếu quá dài
            else -> details // Giữ nguyên nếu ngắn và không có từ khóa xấu
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        logger?.log("WorkflowOverlayService: onDestroy")
        isServiceRunning = false
        
        try {
            // Hủy đăng ký broadcast receiver
            try {
                LocalBroadcastManager.getInstance(this).unregisterReceiver(actionReceiver)
            } catch (e: Exception) {
                logger?.log("WorkflowOverlayService: Error unregistering receiver - ${e.message}")
            }
            
            // Xóa overlay khỏi window manager (chỉ khi overlay đã được add thành công)
            if (overlayView != null && overlayView!!.parent != null) {
                try {
                    windowManager?.removeView(overlayView)
                    logger?.log("WorkflowOverlayService: Overlay window removed successfully")
                } catch (e: Exception) {
                    logger?.log("WorkflowOverlayService: Error removing overlay - ${e.message}")
                }
            }
            overlayView = null
            windowManager = null
        } catch (e: Exception) {
            logger?.log("WorkflowOverlayService: Error on destroy - ${e.message}")
        }
    }
    
    companion object {
        // Cài đặt hiển thị - có thể thay đổi từ bên ngoài
        var showDetailedInfo = false // Mặc định ẩn thông tin chi tiết
        
        // Flag để kiểm tra service đã chạy chưa
        @Volatile
        private var isServiceRunning = false
        
        // Actions cho broadcast
        const val ACTION_UPDATE_STATUS = "com.tencongty.autobottiktok.ACTION_UPDATE_STATUS"
        const val ACTION_UPDATE_VIDEO_PROGRESS = "com.tencongty.autobottiktok.ACTION_UPDATE_VIDEO_PROGRESS"
        const val ACTION_HIDE_OVERLAY = "com.tencongty.autobottiktok.ACTION_HIDE_OVERLAY"

        // Extras cho broadcast
        const val EXTRA_STATUS = "status"
        const val EXTRA_DETAILS = "details"
        const val EXTRA_CURRENT_VIDEO = "current_video"
        const val EXTRA_TOTAL_VIDEOS = "total_videos"
        const val EXTRA_WORKFLOW_NAME = "workflow_name"

        /**
         * Bắt đầu service overlay (chỉ start nếu chưa chạy)
         */
        fun startWorkflowOverlayService(context: Context) {
            if (isServiceRunning) {
                logger?.log("WorkflowOverlayService: Service đã chạy, bỏ qua start")
                return
            }
            
            val intent = Intent(context, WorkflowOverlayService::class.java)
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                isServiceRunning = true
                logger?.log("WorkflowOverlayService: Service started")
            } catch (e: Exception) {
                logger?.log("WorkflowOverlayService: Error starting service - ${e.message}")
            }
        }

        /**
         * Gửi broadcast để cập nhật trạng thái của overlay
         */
        fun updateStatus(context: Context, status: String, details: String = "") {
            try {
                // Không update nếu status là "preparing" và details rỗng (tránh hiển thị "đang chuẩn bị" mãi)
                if (status.contains("preparing", ignoreCase = true) && details.isBlank()) {
                    return
                }
                
                val intent = Intent(ACTION_UPDATE_STATUS).apply {
                    putExtra(EXTRA_STATUS, status)
                    putExtra(EXTRA_DETAILS, details)
                }
                LocalBroadcastManager.getInstance(context).sendBroadcast(intent)
            } catch (e: Exception) {
                logger?.log("WorkflowOverlayService: Error updating status - ${e.message}")
            }
        }
        
        /**
         * Cập nhật tiến độ video hiện tại
         */
        fun updateVideoProgress(context: Context, currentVideo: Int, totalVideos: Int, workflowName: String = "Workflow") {
            val intent = Intent(ACTION_UPDATE_VIDEO_PROGRESS).apply {
                putExtra(EXTRA_CURRENT_VIDEO, currentVideo)
                putExtra(EXTRA_TOTAL_VIDEOS, totalVideos)
                putExtra(EXTRA_WORKFLOW_NAME, workflowName)
            }
            LocalBroadcastManager.getInstance(context).sendBroadcast(intent)
        }

        /**
         * Gửi broadcast để ẩn overlay
         */
        fun hideOverlay(context: Context) {
            try {
                val intent = Intent(ACTION_HIDE_OVERLAY)
                LocalBroadcastManager.getInstance(context).sendBroadcast(intent)
                // Không set isServiceRunning = false ở đây vì service sẽ tự stop trong onDestroy
            } catch (e: Exception) {
                logger?.log("WorkflowOverlayService: Error hiding overlay - ${e.message}")
            }
        }
        
        /**
         * Kiểm tra service đã chạy chưa
         */
        fun isRunning(): Boolean {
            return isServiceRunning
        }
        
        /**
         * Bật/tắt hiển thị thông tin chi tiết trong overlay
         */
        fun toggleDetailedInfo() {
            showDetailedInfo = !showDetailedInfo
        }
        
        /**
         * Đặt chế độ hiển thị thông tin chi tiết
         */
        fun setDetailedInfo(show: Boolean) {
            showDetailedInfo = show
        }
        
        /**
         * Hiển thị countdown cho action với format: "Action name (3, 2, 1)"
         * @param context Context để gửi broadcast
         * @param actionName Tên action (ví dụ: "Đợi UI ổn định", "Thực hiện like")
         * @param seconds Số giây countdown (mặc định 3)
         * @param onTick Callback mỗi giây với số giây còn lại
         * @param onFinish Callback khi countdown kết thúc
         */
        suspend fun showActionCountdown(
            context: Context,
            actionName: String,
            seconds: Int = 3,
            onTick: ((Int) -> Unit)? = null,
            onFinish: (() -> Unit)? = null
        ) {
            for (i in seconds downTo 1) {
                val countdownText = if (i > 1) {
                    "$actionName ($i)"
                } else {
                    "$actionName ($i)..."
                }
                
                updateStatus(context, countdownText, "")
                onTick?.invoke(i)
                
                kotlinx.coroutines.delay(1000)
            }
            
            updateStatus(context, "$actionName", "Đang thực hiện...")
            onFinish?.invoke()
        }
    }
} 