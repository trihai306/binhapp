package com.tencongty.autobottiktok.manager

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.ProxyInfo
import android.net.VpnService
import android.net.VpnService.Builder
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.tencongty.autobottiktok.AutoBotTikTokApp.Companion.logger
import com.tencongty.autobottiktok.R
import com.tencongty.autobottiktok.websocket.WebSocketManager

class TikTokVpnService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    private var isVpnActive = false
    
    companion object {
        const val NOTIFICATION_ID = 1001
        const val CHANNEL_ID = "vpn_service_channel"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    /**
     * Thiết lập VPN với proxy HTTP cho toàn bộ thiết bị.
     * Tất cả traffic sẽ đi qua proxy này.
     */
    @SuppressLint("ForegroundServiceType")
    fun setupVpn(ip: String, port: Int, user: String?, pass: String?): Boolean {
        try {
            // Validate proxy parameters
            if (ip.isBlank()) {
                logger?.log("❌ Cannot setup VPN: IP address is empty")
                WebSocketManager.sendLog("❌ Cannot setup VPN: IP address is empty")
                return false
            }
            
            if (port <= 0 || port > 65535) {
                logger?.log("❌ Cannot setup VPN: Invalid port number $port")
                WebSocketManager.sendLog("❌ Cannot setup VPN: Invalid port number $port")
                return false
            }
            
            logger?.log("Setting up VPN with proxy $ip:$port")
            WebSocketManager.sendLog("Setting up VPN with proxy $ip:$port")
            
            // Đóng VPN interface cũ nếu có
            stopVpn()

            // Xây dựng VPN với cấu hình toàn diện
            val builder = Builder()
                .setSession("TikTokProxyVPN")
                .setMtu(1500)
                // Thiết lập địa chỉ IP cho VPN interface
                .addAddress("10.0.0.2", 32)
                // Route tất cả traffic qua VPN (0.0.0.0/0)
                .addRoute("0.0.0.0", 0)
                // Thêm DNS servers để đảm bảo DNS resolution hoạt động
                .addDnsServer("8.8.8.8")
                .addDnsServer("8.8.4.4")
                .addDnsServer("1.1.1.1")
                .addDnsServer("1.0.0.1")

            // Thiết lập HTTP proxy cho Android Q+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val proxyInfo = if (!user.isNullOrEmpty() && !pass.isNullOrEmpty()) {
                    // Proxy with authentication
                    ProxyInfo.buildDirectProxy(ip, port, listOf("127.0.0.1", "localhost"))
                } else {
                    // Proxy without authentication
                    ProxyInfo.buildDirectProxy(ip, port, listOf("127.0.0.1", "localhost"))
                }
                builder.setHttpProxy(proxyInfo)
                
                val proxyUri = if (!user.isNullOrEmpty() && !pass.isNullOrEmpty()) {
                    "http://$user:$pass@$ip:$port"
                } else {
                    "http://$ip:$port"
                }
                logger?.log("Configured HTTP proxy via VPN: $proxyUri")
                WebSocketManager.sendLog("Configured HTTP proxy via VPN: $proxyUri")
            } else {
                logger?.log("Android < Q: Limited proxy support - traffic will be routed through VPN")
                WebSocketManager.sendLog("Android < Q: Traffic routed through VPN interface")
            }

            // Cho phép ứng dụng hiện tại bypass VPN để tránh loop
            try {
                builder.addDisallowedApplication(packageName)
            } catch (e: Exception) {
                logger?.log("Warning: Could not exclude self from VPN: ${e.message}")
            }

            // Thiết lập VPN interface
            vpnInterface = builder.establish()
            
            return if (vpnInterface != null) {
                isVpnActive = true
                startForeground(NOTIFICATION_ID, createNotification("VPN Active - Proxy: $ip:$port"))
                logger?.log("VPN established successfully - All device traffic routing through proxy")
                WebSocketManager.sendLog("VPN established - Device-wide proxy active: $ip:$port")
                true
            } else {
                logger?.log("Failed to establish VPN interface")
                WebSocketManager.sendLog("Failed to establish VPN with proxy $ip:$port")
                false
            }
        } catch (e: Exception) {
            logger?.log("VPN setup error: ${e.message}")
            WebSocketManager.sendLog("VPN setup error: ${e.message}")
            e.printStackTrace()
            return false
        }
    }

    /**
     * Dừng VPN và ngừng routing traffic qua proxy
     */
    fun stopVpn() {
        try {
            vpnInterface?.close()
            vpnInterface = null
            isVpnActive = false
            logger?.log("VPN stopped - Normal network routing restored")
            WebSocketManager.sendLog("VPN stopped - Normal network routing restored")
        } catch (e: Exception) {
            logger?.log("Error stopping VPN: ${e.message}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            logger?.log("❌ VPN service started with null intent")
            WebSocketManager.sendLog("❌ VPN service started with null intent")
            stopSelf()
            return START_NOT_STICKY
        }
        
        when (intent.action) {
            "SETUP_VPN" -> {
                // Đọc thông tin proxy từ Intent extras
                val ip = intent.getStringExtra("ip")
                val port = intent.getIntExtra("port", -1)
                val user = intent.getStringExtra("user")
                val pass = intent.getStringExtra("pass")
                
                logger?.log("🔧 Received SETUP_VPN action with ip=$ip, port=$port")
                WebSocketManager.sendLog("🔧 Received SETUP_VPN action with ip=$ip, port=$port")
                
                if (!ip.isNullOrEmpty() && port > 0) {
                    val success = setupVpn(ip, port, user, pass)
                    if (!success) {
                        logger?.log("❌ VPN setup failed, stopping service")
                        WebSocketManager.sendLog("❌ VPN setup failed, stopping service")
                        stopSelf()
                        return START_NOT_STICKY
                    }
                } else {
                    logger?.log("❌ Invalid proxy parameters: ip=$ip, port=$port")
                    WebSocketManager.sendLog("❌ Invalid proxy parameters provided")
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
            "STOP_VPN" -> {
                logger?.log("🛑 Received STOP_VPN action")
                WebSocketManager.sendLog("🛑 Received STOP_VPN action")
                stopVpn()
                stopSelf()
                return START_NOT_STICKY
            }
            null -> {
                logger?.log("❌ VPN service started with null action")
                WebSocketManager.sendLog("❌ VPN service started with null action")
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                logger?.log("❌ VPN service received unknown action: ${intent.action}")
                WebSocketManager.sendLog("❌ VPN service received unknown action: ${intent.action}")
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopVpn()
        logger?.log("VPN service destroyed")
        WebSocketManager.sendLog("VPN service destroyed")
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VPN Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "VPN service for proxy routing"
                setShowBadge(false)
            }
            
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(content: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("TikTok Proxy VPN")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock) // Sử dụng system icon
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    /**
     * Kiểm tra trạng thái VPN
     */
    fun isVpnConnected(): Boolean = isVpnActive && vpnInterface != null
}
